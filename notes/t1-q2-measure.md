# T1 Q2 measurement: quicksort on a smaller RAM

The prediction is `notes/t1-q2.md`, pushed before this run. `T1.Q2.RAM_BYTES` = 2097152 (2 MiB).

```bash
make verilator RAM_BYTES=2097152
make sim RAM_BYTES=2097152 ELF=../build/sw/mycpu/rv32i/quicksort.elf SIM_ARGS=+retire-log=q2.log
```

## Result

```
sim: halted: cause=5 (bad-address) pc=0x80000194 cycles=820 instret=819
make: *** [../sim/task.mk:184: sim] Error 69
```

| | predicted | measured |
|---|---|---|
| outcome | faults | **faults**: `sim: halted`, no program output |
| halt cause | 5, bad address | **5, bad address** |
| last record | `pc=80000194`, `sw s1,20(sp)` | **`pc=80000194`**, `inst=00912a23` |
| address | `0x803ffff4` | **`0x803ffff4`** |
| harness exit code | 69 | **69** (the 2 that the shell reports is the exit code of `make`) |
| `instret` | 819 | **819** |
| `cycles` | 819 | **820** |

## Explanation from the retire log

The last lines of `q2.log`:

```
pc=80000190 inst=fe010113 next=80000194 rd=2 val=803fffe0 mem=- ... halt=0
pc=80000194 inst=00912a23 next=80000194 rd=0 val=00000000 mem=- ... halt=5
idle 1
end cycles=820 instret=819 halt=5
```

- **The last record** is `sw s1,20(sp)` at `0x80000194`, the second instruction of `main`. It
  halts, so it changes nothing: `next` stays at its own PC and `mem` is `-`.
- **The address** is not in its record, because a halting store makes no access. The record
  before it, `addi sp,sp,-32`, writes `sp` = `0x803fffe0`, so the store uses `0x803fffe0` + 20 =
  `0x803ffff4`.
- **Where it comes from**: `crt0.S` sets `sp` to `__stack_top`, and `link.ld` defines
  `__stack_top = ORIGIN(RAM) + LENGTH(RAM)` with `LENGTH = 4M`, so `sp` starts at `0x80400000`.
  The model's RAM ends at `0x801fffff`, and nothing is mapped above it.
- **The path to exit code 69**:
  1. `DataBus` matches the address against no window, answers at once with `error` and shows
     the request to no device.
  2. `MemoryAccess` turns the answer with `error` into `fault`.
  3. The memory stage of `haltCause` in `CPU` turns `fault` into `BadAddress` (5).
  4. The store retires with `halt` = 5 and the register `halted` becomes 1.
  5. The harness sees `halted` and ends with 64 + 5 = 69.
- **The one extra cycle** is the `idle 1` line. `halted` is a register: it is set by the
  halting instruction and reads 1 only in the next cycle, which retires nothing. The harness
  stops on `halted`, so it counts that cycle too. A program that ends through `EXIT` has no
  such cycle, which is why Q1 has `cycles` = `instret`. The prediction left this cycle out.

## The smallest change outside the RTL

The software assumes a RAM of 4 MiB. Telling `link.ld` the real size moves the stack into the
RAM:

```diff
-    RAM (rwx) : ORIGIN = 0x80000000, LENGTH = 4M
+    RAM (rwx) : ORIGIN = 0x80000000, LENGTH = 2M
```

`__stack_top` follows `LENGTH` and becomes `0x80200000`. The program ends at `_end` =
`0x80002550`, so it still fits below the 64 KiB kept for the stack.

```bash
make -C software quicksort BUILD=../build/ram2m      # nm: 80200000 B __stack_top
make sim RAM_BYTES=2097152 ELF=../build/ram2m/sw/mycpu/rv32i/quicksort.elf
```

```
n=200 min=-8376441 max=8366059
sorted=1 checksum=0xbbb77bac
cycles=31237 instret=31237
```

It runs, with the same output and the same counts as on the default RAM (31237 in the table of
the README): only the place of the stack changes, not what the program does. The change was
made to show this and then undone (`git checkout software/runtime/link.ld`), because every task
and test shares `link.ld` and assumes 4 MiB.
