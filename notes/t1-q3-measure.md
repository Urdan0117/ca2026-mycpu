# T1 Q3 measurement: Dhrystone with 1400 and 1300 loops

The prediction is `notes/t1-q3.md`, pushed before these runs (commit 6cfc743).

## Commands

```bash
make -C ../software dhrystone LOOPS=1400 BUILD=../build/loops1400
make -C ../software dhrystone LOOPS=1300 BUILD=../build/loops1300
make sim ELF=../build/loops1400/sw/mycpu/rv32i/dhrystone.elf SIM_ARGS=+retire-log=q3-1400.log
make sim ELF=../build/loops1300/sw/mycpu/rv32i/dhrystone.elf
```

## Result

| `LOOPS` | | `perf: cycles` | `perf: instret` | `perf: cycles/loop` |
|---|---|---|---|---|
| 1400 | predicted | 684683 | 684682 | 489 |
| 1400 | measured | **684683** | **684682** | **489** |
| 1300 | predicted | 635783 | 635782 | 489 |
| 1300 | measured | **635783** | **635782** | **489** |

Both predictions are exact, and both runs print `check: PASS`.

## From the two measurements alone

- Cycles per loop: (684683 - 635783) / (1400 - 1300) = 48900 / 100 = **489**.
- Cycles outside the loop: 684683 - 1400 x 489 = **83**, and 635783 - 1300 x 489 = **83**.

The `perf: cycles/loop` line prints `cycles / LOOPS`, which contains the 83 cycles: 489.06 for both
builds, cut to 489 by the integer division. It is right here only because 83 is less than `LOOPS`.
With 83 loops or fewer, the line would print 490 or more.

## Why cycles and instret differ by 1

The four reads of the counters in `q3-1400.log`, with the number of the record in front:

```
11053:pc=80000044 val=00002b2b mem=r:10001008:4:00002b2b
11093:pc=80000044 val=00002b53 mem=r:10001010:4:00002b53
695736:pc=80000044 val=000a9db6 mem=r:10001008:4:000a9db6
695775:pc=80000044 val=000a9ddd mem=r:10001010:4:000a9ddd
```

`10001008` is `CYCLE` and `10001010` is `INSTRET`.

| Region | Records | Length |
|---|---|---|
| `CYCLE` | 11053 to 695736 | 684683 |
| `INSTRET` | 11093 to 695775 | 684682 |

- The region of `INSTRET` starts 40 records after that of `CYCLE` and ends 39 records after it, so
  it is one record shorter. No cycle is without an instruction.
- The compiler puts three instructions between the two calls at the start (`mv`, `sw` and `lui`,
  records 11070 to 11072) and two at the end (`mv` and `mv`, records 695753 and 695754). The rest
  of the path is the same code.
- The reads are outside the loop. That is why the difference is 1 for 500, 1300 and 1400 loops.

The log also shows 1400 calls of `Proc5`, one per loop, and all 1399 distances between them are 489.
