// SPDX-License-Identifier: MIT

package mycpu.soc

import chisel3._
import chisel3.simulator.scalatest.ChiselSim
import mycpu.common.MemMap
import org.scalatest.flatspec.AnyFlatSpec

/** The interrupt controller ([[Plic]]) on its own: the spec plays both the devices and the core. */
class PlicSpec extends AnyFlatSpec with ChiselSim {
  import MemMap.Plic._

  def start(c: Plic): Unit = {
    c.io.port.req.valid.poke(false.B)
    c.io.sources.foreach(_.poke(false.B))
    c.reset.poke(true.B)
    c.clock.step(2)
    c.reset.poke(false.B)
  }

  /** One access of the bus: a read has strobe 0, a full-word write 0xf. */
  def request(c: Plic, offset: Int, wdata: Long, wstrb: Int): Long = {
    c.io.port.req.valid.poke(true.B)
    c.io.port.req.bits.addr.poke((MemMap.plicBase + offset).U)
    c.io.port.req.bits.wdata.poke(wdata.U)
    c.io.port.req.bits.wstrb.poke(wstrb.U)
    val data = c.io.port.resp.bits.rdata.peek().litValue.toLong
    c.clock.step()
    c.io.port.req.valid.poke(false.B)
    data
  }
  def read(c: Plic, offset: Int): Long                = request(c, offset, 0, 0)
  def write(c: Plic, offset: Int, data: Long): Unit   = request(c, offset, data, 0xf)
  def line(c: Plic, source: Int, high: Boolean): Unit = c.io.sources(source).poke(high.B)

  /** Sources 3 (priority 2), 4 (5) and 6 (5) are enabled, and their lines are high. */
  def three(c: Plic, threshold: Int): Unit = {
    start(c)
    for ((source, priority) <- Seq(3 -> 2, 4 -> 5, 6 -> 5)) {
      write(c, Priority + 4 * source, priority)
      line(c, source, high = true)
    }
    write(c, Enable, 0x58)
    write(c, Threshold, threshold)
  }

  "Plic" should "reset to the values of its table" in simulate(new Plic) { c =>
    start(c)
    for (offset <- Seq(Priority + 4, Pending, Enable, Threshold, Claim)) assert(read(c, offset) == 0)
    assert(read(c, Direct) == 1)
  }

  it should "claim the highest priority first, and the lowest number of equal ones" in simulate(new Plic) { c =>
    three(c, threshold = 0)
    assert(Seq.fill(4)(read(c, Claim)) == Seq(4, 6, 3, 0))
  }

  it should "claim only a priority above the threshold" in simulate(new Plic) { c =>
    three(c, threshold = 2)
    assert(Seq.fill(3)(read(c, Claim)) == Seq(4, 6, 0))
  }

  it should "stay silent from a claim to its complete" in simulate(new Plic) { c =>
    start(c)
    write(c, Priority + 4 * 3, 1)
    write(c, Enable, 0x08)
    line(c, 3, high = true)
    assert(read(c, Claim) == 3)
    line(c, 3, high = false) // the handler read the event
    c.clock.step()
    line(c, 3, high = true) // a new event, before the complete
    c.io.irq.expect(false.B)
    write(c, Claim, 3)
    c.io.irq.expect(true.B)
  }
}