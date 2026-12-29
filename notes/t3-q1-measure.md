# T3 Q1 measurement: where the timer lands in `irqdiv`

The prediction is `notes/t3-q1.md`, pushed before this run (commit bbbaea5).
`irqdiv` is a copy of `irqtrap` with `PERIOD` = 1000 and `sum = sum ^ (x / (i + 1))` in the loop of
`checksum`.

## Commands

```bash
make -C ../software irqdiv ARCH=rv32im_zicsr
make sim ELF=../build/sw/mycpu/rv32im_zicsr/irqdiv.elf SIM_ARGS=+retire-log=irqdiv.log
```

## Result

The checksum is `4a728c41`, as in `expected.txt`: the interrupts did not change the result. The log
ends with `cycles=142675 instret=37550`, a difference of 105125.

| Source of `cycles - instret` | Predicted | Measured |
|---|---|---|
| Divisions of `checksum`, 3000 x 34 | 102000 | 102000 |
| Divisions of `printf`, 30 x 34 | 1020 | 1020 |
| Interrupts taken, 8 x 1 | 8 | 8 |
| WFI waits | 985 + 965 = 1950 | 984 + 965 = 1949 |
| Interrupted divisions | 4.7 x 17 = 79.9 | 23 + 5 x 25 = **148** |
| Total | 105058 | **105125** |

The prediction is 67 cycles too low. The interrupted divisions account for +68 and the first WFI
for -1.

## The interrupts

The first six are in `checksum`, as predicted. All six precede the `divu` at `80000244`, where the
prediction had four or five. The last two end the two WFIs, at `800002ec`.

| Interrupt | `mtime` reached `mtimecmp` in cycle | `mtimecmp` | Interrupt in cycle | Log line | Cycles lost |
|---|---|---|---|---|---|
| 1 | 1055 | 1054 | 1055 | 340 | 23 |
| 2 | 2094 | 2093 | 2094 | 662 | 25 |
| 3 | 3133 | 3132 | 3133 | 984 | 25 |
| 4 | 4172 | 4171 | 4172 | 1306 | 25 |
| 5 | 5211 | 5210 | 5211 | 1628 | 25 |
| 6 | 6250 | 6249 | 6250 | 1950 | 25 |

Cycles count from 1 and `mtime` from 0, so `mtime` is the cycle number minus 1.

The first one in the log, with the number of the line in front and the records cut short:

```
339:idle 23
340:pc=80000244 inst=00000000 next=80000044 ... trap=80000007:00000000
408:pc=800000d0 inst=30200073 next=80000244
409:idle 34
410:pc=80000244 inst=02d7d5b3 next=80000248
```

The division had run for 23 cycles when the interrupt came, and these are lost. After the `mret` in
cycle 1123 it takes 35 cycles again, 34 idle and the one that retires it, and not the 12 that were
left. It starts from the beginning.

## Why the loss is always 25

The prediction took the place of the interrupt as random: 78% of them on a division, with an
average loss of 17. It is not random. After each `mret` the program starts again from the beginning
of the `divu`, and the time to the next interrupt is always the same, so the next interrupt lands
in the same place.

The interrupts are 1039 cycles apart: the handler reads `mtime` 39 cycles after the interrupt and
adds `PERIOD`. From the first interrupt to the second:

| Cycles | What runs |
|---|---|
| 1055 | the interrupt |
| 1056 to 1123 | the handler, up to the `mret` |
| 1124 to 1158 | the `divu` from the beginning, 35 cycles |
| 1159 to 2093 | the loop, 935 cycles |
| 2094 | the second interrupt |

One iteration takes 45 cycles, 10 for the other instructions and 35 for the division. 935 is 20
iterations and 35 cycles, and 35 - 10 = **25** cycles into the next division.

The first interrupt loses 23 because the program reached it from its start and not from an `mret`.
