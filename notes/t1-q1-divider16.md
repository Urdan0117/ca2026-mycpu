# T1 Q1 prediction for a second divider: UART_DIVIDER = 16

Derived from the measurement at divider 8 (`notes/t1-q1-measure.md`, `cycles` = `instret` =
41658), committed and pushed before any run at divider 16.

## Prediction

| | divider 8 (measured) | divider 16 (predicted) |
|---|---|---|
| `cycles` = `instret`? | yes | **yes** |
| extra polling iterations k | 750 | **about 2900** (model 2829, corrected about 2920) |
| `cycles`, `instret` | 41658 | **about 56500** (between 56200 and 56900) |

`cycles` still equals `instret`: whatever the divider, `uart_putc` reads `STATUS` first and writes
`TXDATA` only when `TX_READY` is 1, so the UART never makes the core wait. All the waiting
becomes iterations of the polling loop (7 instructions, 7 cycles each).

## Derivation

### 1. A rough estimate: the same characters wait

At divider 8, 106 characters wait. The time to send a character grows from 10 x 8 = 80 to
10 x 16 = 160 cycles. If the same characters wait:

```
extra cycles about 5250 + 106 x (160 - 80) = 13730
cycles = instret about 36408 + 13730 = 50138
```

This is a **lower bound**: once a character takes 160 cycles, characters whose gap lies between 80
and 160 cycles (some number conversions) start to wait too, so more than 106 characters wait.

### 2. A model built from the measurement

To count those characters, a model of the FIFO is built from the retire log of divider 8:

1. **CPU work per character**: each line of the retire log is one cycle (CPI = 1), so the line of
   the i-th write to `TXDATA` is its cycle. Removing the extra polling iterations of each
   character (7 cycles each) gives the cycle of each write without any waiting, that is, the
   work of the CPU itself, which does not depend on the divider.
2. **UART**: the transmitter sends one character at a time in 10 x divider cycles and starts the
   next when it is done; with the 8-place FIFO, at most 9 characters are held.
3. **Polling**: the first instruction of the loop, `lw`, reads `STATUS`, and the write to
   `TXDATA` comes 7 cycles later. When 9 characters are held, the loop runs again (+7 cycles)
   until there is room.
4. The 232 characters are simulated in order, and the extra iterations are counted.

**The model checked against divider 8**:

| | model | measured |
|---|---|---|
| extra iterations | 726 | 750 |
| `cycles` | 41491 | 41658 |

The model counts about 3% less, probably because the real UART timing (when the start bit
begins, when `TX_READY` changes) is a cycle or two later than the model's, which costs every
waiting character a little more.

**Applied to divider 16**: the model gives **2829** extra iterations, `cycles` = `instret` =
**56212**. Corrected by the error at divider 8 (x 750 / 726), about 2920 iterations, 36408 +
2920 x 7, about **56850**.

### 3. The predicted value

**`cycles` = `instret`, about 56500**, expected between the model's 56212 and the corrected
56850.

That is about 6000 more than the rough 50138, for the reason of point 1: at divider 16 a
character takes 160 cycles, almost exactly the average work per character of the UART build
(36408 / 232, about 157 cycles). Apart from the slowest conversions of 64-bit numbers, **almost
the whole program waits for the UART**, and the UART sets its speed.
