// SPDX-License-Identifier: MIT
// MyCPU is freely redistributable under the MIT License. See the file
// "LICENSE" for information on usage and redistribution of this file.

package mycpu.singlecycle

import chisel3._
import riscv.{ASel, AluOp, BSel, Kind, Opcode}

/** 寫入 `rd` 的值來自何處。 */
object RdSource extends ChiselEnum {
  val Alu, Load, Link = Value
}

/** 這是資料路徑其餘部分所看到的指令。當 `legal` 為 false 時，這個指令字不是
  * RV32I_Zifencei 指令：以下所有旗標皆為 false，其餘欄位的值沒有意義。ALU 欄位來自
  * bootcamp 解碼器（`riscv.Control`）；只有會使用 ALU 的指令才會用到這些欄位（bootcamp 5.3）。
  */
class DecodedInst extends Bundle {
  val legal     = Bool()
  val rs1       = UInt(5.W)
  val rs2       = UInt(5.W)
  val rd        = UInt(5.W)
  val funct3    = UInt(3.W)
  val imm       = UInt(32.W)
  val alu_op    = AluOp()
  val op_a_sel  = ASel()
  val op_b_sel  = BSel()
  val load      = Bool()
  val store     = Bool()
  val branch    = Bool()
  val jal       = Bool()
  val jalr      = Bool()
  val ecall     = Bool()
  val ebreak    = Bool()
  val rd_write  = Bool() // 指令會寫入暫存器 `rd`（可能是 x0）
  val rd_source = RdSource()
}

/** 指令解碼。解碼表是學生在 bootcamp 5.3 自行完成的部分（`riscv.Decoder`，
  * 由 `riscv.DecodeRows.table` 建立），立即數則來自 bootcamp 的 `ImmGen`。
  * 此階段補上解碼表未涵蓋的資訊：Zifencei，以及各類指令如何處理 `rd`。
  */
class InstructionDecode extends Module {
  val io = IO(new Bundle {
    val inst    = Input(UInt(32.W))
    val decoded = Output(new DecodedInst)
  })

  val decoder = Module(new riscv.Decoder)
  decoder.io.inst := io.inst
  val ctrl = decoder.io.ctrl

  val imm_gen = Module(new riscv.ImmGen)
  imm_gen.io.inst   := io.inst
  imm_gen.io.format := ctrl.immFormat

  // [CA26: Exercise 1.3] 找出錯誤：指令對 rd 的操作
  // 規約：只有會將結果寫入暫存器 rd 的指令，`rd_write` 才為 true；此時 `rd_source` 會指出
  // 結果的來源：ALU、資料記憶體或連結位址。編碼中沒有 rd 欄位的指令不得寫入（bootcamp 5.1
  // 和 5.4；講義 §T1.2）。此類別的程式碼可以編譯，但其中一行違反了這項規則：請透過規格測試、
  // retire log 或波形找出並修正，並在報告中說明修正理由（哪一次執行、哪個週期與訊號顯示了問題，
  // 以及為什麼這項修正正確）。
  val d = io.decoded
  d.rs1      := io.inst(19, 15)
  d.rs2      := io.inst(24, 20)
  d.rd       := io.inst(11, 7)
  d.funct3   := io.inst(14, 12)
  d.imm      := imm_gen.io.imm
  d.alu_op   := ctrl.aluOp
  d.op_a_sel := ctrl.aSel
  d.op_b_sel := ctrl.bSel

  // [CA26: Exercise 1.2] Zifencei，以及 bootcamp 解碼器無法識別的指令字
  // 規約：FENCE.I 不在 bootcamp 的 RV32I 指令表中。在此核心裡，它是合法指令，除了 PC 之外不會
  // 改變任何狀態：RAM 會在提出取指請求的同一個週期內回應，因此 store 的結果會立即反映在下一次
  // 取指中，沒有需要清除的內容。非特權規格（「Zifencei」）說明了指令字中的哪些欄位代表 FENCE.I，
  // 以及其餘欄位應如何處理。`is_kind(k)`：此指令字屬於類別 `k`。請留意解碼表未涵蓋的指令字，
  // 其欄位會是什麼值（bootcamp 5.3；講義 §T1.6）。
  val is_fence_i = io.inst(14, 12) === "b001".U && io.inst(6, 0) === "b0001111".U
  d.legal := is_fence_i || ctrl.legal
  def is_kind(k: Kind.Type): Bool = ctrl.legal && ctrl.kind === k

  d.load   := is_kind(Kind.Load)
  d.store  := is_kind(Kind.Store)
  d.branch := is_kind(Kind.Branch)
  d.jal    := is_kind(Kind.Jal)
  d.jalr   := is_kind(Kind.Jalr)
  d.ecall  := is_kind(Kind.Ecall)
  d.ebreak := is_kind(Kind.Ebreak)

  d.rd_write  := is_kind(Kind.Alu) || d.load || d.jal || d.jalr
  d.rd_source := Mux(d.load, RdSource.Load, Mux(d.jal || d.jalr, RdSource.Link, RdSource.Alu))
}
