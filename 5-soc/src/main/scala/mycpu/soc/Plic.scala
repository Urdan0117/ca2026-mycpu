// SPDX-License-Identifier: MIT

package mycpu.soc

import chisel3._
import chisel3.util._
import mycpu.common.MemMap

object Plic {
  val Sources = 7 // the sources are 1 to 7; 0 means "none"
}

/** The interrupt controller: which of seven sources the core serves next. The register table and
  * the life of a source are in `5-soc/README.md`.
  */
class Plic extends Module {
  import Plic._
  val io = IO(new Bundle {
    val port    = Flipped(new riscv.MemPort)
    val sources = Input(Vec(Sources + 1, Bool())) // the lines of the devices; 0 is not used
    val irq     = Output(Bool())                  // there is something to claim
    val direct  = Output(Bool())                  // the DIRECT register
  })

  // --- 1. what software set, and which sources are in service
  val priority  = RegInit(VecInit(Seq.fill(Sources + 1)(0.U(3.W))))
  val enable    = RegInit(VecInit(Seq.fill(Sources + 1)(false.B)))
  val threshold = RegInit(0.U(3.W))
  val direct    = RegInit(true.B)
  val inService = RegInit(VecInit(Seq.fill(Sources + 1)(false.B)))

  // --- 2. pending: the line is high and nobody serves the source yet
  val pending = Wire(Vec(Sources + 1, Bool()))
  pending(0) := false.B
  for (n <- 1 to Sources) {
    pending(n) := io.sources(n) && !inService(n)
  }

  // --- 3. the best source: bestId(n) and bestLevel(n) are the winner among sources 1 to n
  val bestId    = Wire(Vec(Sources + 1, UInt(3.W)))
  val bestLevel = Wire(Vec(Sources + 1, UInt(3.W)))
  bestId(0)    := 0.U
  bestLevel(0) := threshold
  for (n <- 1 to Sources) {
    val wins = pending(n) && enable(n) && priority(n) > bestLevel(n - 1)
    bestId(n)    := Mux(wins, n.U, bestId(n - 1))
    bestLevel(n) := Mux(wins, priority(n), bestLevel(n - 1))
  }
  val best = bestId(Sources)
  io.irq    := best =/= 0.U
  io.direct := direct

  // --- 4. the bus: one request, answered in the same cycle
  val req    = io.port.req
  val offset = req.bits.addr(21, 2) ## 0.U(2.W)
  val wdata  = req.bits.wdata
  val read   = req.valid && req.bits.wstrb === 0.U
  val write  = req.valid && req.bits.wstrb === "b1111".U

  req.ready               := true.B
  io.port.resp.valid      := req.valid
  io.port.resp.bits.error := false.B
  io.port.resp.bits.rdata := MuxLookup(offset, 0.U(32.W))(
    Seq(
      MemMap.Plic.Pending.U   -> pending.asUInt,
      MemMap.Plic.Enable.U    -> enable.asUInt,
      MemMap.Plic.Direct.U    -> direct.asUInt,
      MemMap.Plic.Threshold.U -> threshold,
      MemMap.Plic.Claim.U     -> best
    ) ++ (1 to Sources).map(n => (MemMap.Plic.Priority + 4 * n).U -> priority(n))
  )

  for (n <- 1 to Sources) {
    when(write && offset === (MemMap.Plic.Priority + 4 * n).U) { priority(n) := wdata(2, 0) }
    when(write && offset === MemMap.Plic.Enable.U) { enable(n) := wdata(n) }
  }
  when(write && offset === MemMap.Plic.Threshold.U) { threshold := wdata(2, 0) }
  when(write && offset === MemMap.Plic.Direct.U) { direct := wdata(0) }

  // --- 5. claim and complete
  for (n <- 1 to Sources) {
    when(read && offset === MemMap.Plic.Claim.U && best === n.U) { inService(n) := true.B }
    when(write && offset === MemMap.Plic.Claim.U && wdata === n.U) { inService(n) := false.B }
  }
}