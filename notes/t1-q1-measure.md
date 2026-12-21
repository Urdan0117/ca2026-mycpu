# T1 Q1 measurement: the UART as console, UART_DIVIDER = 8

The prediction is `notes/t1-q1.md` (commit 75818a8, pushed before this run). This file holds the
measurement and the comparison only; the prediction is unchanged.

## Commands

```bash
cd 1-single-cycle
make verilator UART_DIVIDER=8
make sim UART_DIVIDER=8 ELF=../build/uart/sw/mycpu/rv32i/strings.elf SIM_ARGS=+retire-log=q1-d8-retire.log
```

The UART build of `strings` comes from `make -C ../software strings CONSOLE_UART=1 BUILD=../build/uart`.
Its 9 lines of output match `programs/strings/expected.txt`.

## Result

| | SimCtrl console | UART, divider 8 (predicted) | UART, divider 8 (measured) |
|---|---|---|---|
| `cycles` | 33624 | about 37332 | **41658** |
| `instret` | 33624 | about 37332 | **41658** |
| `cycles` = `instret`? | yes | yes | **yes** |

**The core never waited for the UART**, as predicted: `uart_putc` writes `TXDATA` only when
`TX_READY` is 1, so the UART answers every write at once and every cycle retires an instruction.
All the time spent waiting for the UART is spent in the polling loop, as instructions.

## Where the 8034 extra instructions come from

Counted in the retire log (the first instruction of the polling loop, `lw`, is at `8000133c`; the
`sw` to `TXDATA` is at `80001358`):

| Item | Count | Instructions |
|---|---|---|
| writes to `TXDATA`, one per character | 232 | |
| iterations of the polling loop | 982 | |
| fixed cost per character (`platform_putchar`: 4 -> 16) | 232 x 12 | 2784 |
| extra iterations k = 982 - 232 | 750 x 7 | 5250 |
| total | | **8034** = 41658 - 33624 |

- The fixed cost (12 more per character, 36408 without waiting) is **exact**.
- The whole error is in k: predicted about 132, measured **750**.

## Where k differs: extra iterations per line of output

"First character that waits" counts from the first character of its line; "characters that
wait" are those whose loop ran more than once.

| Line | Output | Characters (with newline) | Extra iterations | First character that waits | Characters that wait |
|---|---|---|---|---|---|
| 0 | `strings: .rodata is loaded` | 27 | 136 | 12th | `odata is loaded` |
| 1 | `0: alpha (5 bytes)` | 19 | 81 | 6th | `pha (` `bytes)` |
| 2 | `1: bravo (5 bytes)` | 19 | 73 | 7th | `vo (` `bytes)` |
| 3 | `2: charlie (7 bytes)` | 21 | 87 | 7th | `rlie (` `bytes)` |
| 4 | `3: delta (5 bytes)` | 19 | 72 | 7th | `ta (` `bytes)` |
| 5 | `4: echo (4 bytes)` | 18 | 67 | 7th | `o (` `bytes)` |
| 6 | `snprintf: alpha-echo` | 21 | 78 | 10th | ` lpha-echo` |
| 7 | `checksum=0x8d1ff097` | 20 | 71 | 2nd | `hecksum=0x` |
| 8 | `   42\|42   \|00042\|beef\|...\|18446744073709551615` | 68 | 85 | 45th | `23` `09551615` |
| | **total** | 232 | **750** | | |

### `puts(banner)`: the prediction holds

- Characters 1 to 11 do not wait, and **the 12th is the first that waits**, as the timeline of
  the prediction says.
- Characters 12 to 27 run the loop 152 times, 152 - 16 = **136** extra iterations against the
  predicted 132: 4 more, in the direction the prediction expected ("slightly more").

### Each `printf` line: what the prediction missed

The prediction argued from the average gap of the whole program (about 145 cycles per
character, more than 80) that `printf` never fills the FIFO. Yet **every `printf` line has a
stretch that waits**, 750 - 136 = **614** iterations in all.

The "characters that wait" column shows the pattern:

- The characters that wait are those of a `%s` string (`alpha`, `alpha-echo`) and the literal
  text of the format string (` (`, `bytes)`, `checksum=0x`).
- The characters that **do not wait** are those of a number conversion: the `5` of `%u`, the hex
  digits of `%08x`. A conversion divides or shifts, the gap grows beyond 80 cycles, and the FIFO
  drains in the meantime.
- Line 8 starts with a long stretch that does not wait: `%5d`, `%x`, `%lld` and `%llu` are all
  conversions, and `%lld` and `%llu` divide 64-bit numbers (`__udivdi3`).

So an average gap above 80 does not show that nothing waits: **a few slow number conversions
raise the average**, while literal text and `%s` strings go out one character after another, far
faster than one per 80 cycles. A long enough stretch of them fills the 9 places, just as `puts`
does.

## Second divider: UART_DIVIDER = 16

The prediction is `notes/t1-q1-divider16.md`, pushed before this run.

```bash
make verilator UART_DIVIDER=16
make sim UART_DIVIDER=16 ELF=../build/uart/sw/mycpu/rv32i/strings.elf SIM_ARGS=+retire-log=q1-d16-retire.log
```

| | predicted | measured |
|---|---|---|
| `cycles` = `instret`? | yes | **yes** |
| `cycles`, `instret` | about 56500 (56200 to 56900) | **56421** |
| extra polling iterations k | about 2900 (model 2829) | **2859** |
| characters that wait | more than 106 | **160** |

- 36408 + 2859 x 7 = 56421: the fixed cost of 12 instructions per character holds again, and
  the rest is the polling loop.
- The prediction is 79 cycles (0.14%) above the measurement. The model alone (56212) is 209
  cycles below it, about 1%, against 3% at divider 8; the correction by the error at divider 8
  (56850) overshoots. The error of the model is a few cycles at the start of each stretch that
  waits, and at divider 16 the stretches are fewer and longer.
- 160 characters wait instead of 106: as the rough estimate expected, characters whose gap lies
  between 80 and 160 cycles start to wait, which the rough estimate (50138) leaves out.

## Writing TXDATA without reading STATUS

A program that writes `TXDATA` without reading `STATUS` first has no polling loop:

- **`instret` drops**: the iterations of the polling loop disappear (750 x 7 = 5250
  instructions at divider 8, 2859 x 7 = 20013 at divider 16), and so do the reads of `STATUS`
  that remain when nothing waits.
- **`cycles` becomes larger than `instret`**: once the FIFO is full, the UART holds the write
  (`resp.valid` stays 0) and the core waits without retiring anything, as `T1UartSpec` checks.
  The waiting moves from instructions of the loop to cycles without a retire record. `cycles`
  stays about the same, because the UART still sets the speed of the stretches that wait.

Whether every character is printed, none lost and none sent twice, depends on three exercises:

- **1.6**: `req.valid` stays high with the same request until `resp.valid`, and `done` is 0
  until then, so the write is neither dropped nor repeated.
- **1.1**: the PC moves only on `commit`, so the store is not skipped while it waits.
- **1.7**: `DataBus` passes on the `resp.valid` of the selected device. With the bug, every
  request to a mapped device counted as answered at once, so the core never waited, and the
  characters written while the FIFO was full were lost.
