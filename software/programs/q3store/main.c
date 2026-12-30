// SPDX-License-Identifier: MIT
// T5 question Q3: the cycles of a store to a device register (SimCtrl PUTC)
// and of a store to the RAM, measured with mcycle, minstret and the hpm
// events 5 (flush bubble), 6 (I-side wait) and 7 (D-side wait) around a loop
// of three instructions: a store, a decrement and a taken branch.
//
// Each loop runs twice, N1 and N2 times: the difference of the two runs,
// divided by N2 - N1, is the cost of one turn without the set-up around it.

#include <mmio.h>
#include <stdint.h>
#include <stdio.h>

#define ZICSR_ON ".option push\n.option arch, +zicsr\n"
#define ZICSR_OFF "\n.option pop"
#define CSRR(csr)                                                         \
    ({                                                                    \
        uint32_t v_;                                                      \
        __asm__ volatile(ZICSR_ON "csrr %0, " #csr ZICSR_OFF : "=r"(v_)); \
        v_;                                                               \
    })
#define CSRW(csr, v) \
    __asm__ volatile(ZICSR_ON "csrw " #csr ", %0" ZICSR_OFF : : "r"(v))

#define INHIBIT_ALL 0x7fdu  // CY, IR, HPM3..HPM10
#define N1 100u
#define N2 200u

static volatile uint32_t sink;  // the RAM word that the RAM loop stores to

// Run the loop n times, storing value to addr; print the counters of the run.
static void run(const char *name, uint32_t addr, uint32_t n)
{
    uint32_t value = '.';

    // Freeze every counter, choose the three events, zero, then release.
    CSRW(mcountinhibit, INHIBIT_ALL);
    CSRW(mhpmevent3, HPM_EVENT_FLUSH_BUBBLE);      // mhpmcounter3 = event 5
    CSRW(mhpmevent4, HPM_EVENT_INSTRUCTION_WAIT);  // mhpmcounter4 = event 6
    CSRW(mhpmevent5, HPM_EVENT_DATA_WAIT);         // mhpmcounter5 = event 7
    CSRW(mcycle, 0);
    CSRW(minstret, 0);
    CSRW(mhpmcounter3, 0);
    CSRW(mhpmcounter4, 0);
    CSRW(mhpmcounter5, 0);
    CSRW(mcountinhibit, 0);

    // The measured loop. Operands: %0 = n (counted down to 0),
    // %1 = addr (where to store), %2 = value (what to store).
    // TODO: write the three instructions of your prediction, one per line,
    //       each as a string ending in \n, after "1:\n":
    //   - the store of %2 to 0(%1)
    //   - n minus 1
    //   - back to label 1 while n is not 0 (label 1 backwards is 1b)
    __asm__ volatile(
        "1:\n"
        "  sw %2, 0(%1)\n"
        "  addi %0, %0, -1\n"
        "  bnez %0, 1b\n"
        : "+r"(n)
        : "r"(addr), "r"(value)
        : "memory");

    CSRW(mcountinhibit, INHIBIT_ALL);
    uint32_t cycles = CSRR(mcycle);
    uint32_t instret = CSRR(minstret);
    uint32_t e5 = CSRR(mhpmcounter3);
    uint32_t e6 = CSRR(mhpmcounter4);
    uint32_t e7 = CSRR(mhpmcounter5);
    CSRW(mcountinhibit, 0);

    printf(
        "\nperf: q3 %s mcycle %u minstret %u event5 %u event6 %u event7 %u\n",
        name, (unsigned) cycles, (unsigned) instret, (unsigned) e5,
        (unsigned) e6, (unsigned) e7);
}

int main(void)
{
    uint32_t putc = SIMCTRL_BASE + SIMCTRL_PUTC;
    uint32_t ram = (uint32_t) &sink;

    run("putc-N1", putc, N1);
    run("putc-N2", putc, N2);
    run("ram-N1", ram, N1);
    run("ram-N2", ram, N2);
    return 0;
}
