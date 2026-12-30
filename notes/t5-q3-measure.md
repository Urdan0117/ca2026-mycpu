# T5 Q3 實測

預測是 `notes/t5-q3.md`（commit a8417f5），在這次實測之前 push。
程式是 `software/programs/q3store/main.c`：同一個 `sw / addi / bnez` 迴圈，store 到 PUTC（`0x1000_1004`）和 RAM 的一個變數，各跑 100 圈和 200 圈，`mcycle`、`minstret` 與 hpm event 5、6、7 只包住迴圈。

## 1. 指令

```bash
make -C software q3store ARCH=rv32im_zicsr
make -C 5-soc sim ELF=../build/sw/mycpu/rv32im_zicsr/q3store.elf SIM_ARGS="+retire-log=$HOME/hw3-logs/q3store-retire.log +trace=$HOME/hw3-logs/q3store.fst"
```

反組譯（`build/sw/mycpu/rv32im_zicsr/q3store.dis`）確認迴圈就是這三條：

```
80000084:  00e5a023  sw    a4,0(a1)
80000088:  fff60613  addi  a2,a2,-1
8000008c:  fe061ce3  bnez  a2,80000084
```

## 2. 原始輸出

```
perf: q3 putc-N1 mcycle 803 minstret 302 event5 198 event6 99 event7 200
perf: q3 putc-N2 mcycle 1603 minstret 602 event5 398 event6 199 event7 400
perf: q3 ram-N1 mcycle 703 minstret 302 event5 198 event6 99 event7 100
perf: q3 ram-N2 mcycle 1403 minstret 602 event5 398 event6 199 event7 200
```

第一次執行時這四行的開頭是 `q3:`。之後改成 `perf:` 開頭，因為 `make test-programs` 比對 `expected.txt` 時會略過 `perf:` 行，這些和管線有關的數字就不會讓比對失敗（`perf` 程式也是這樣做）。改完重跑，四行數字完全相同。`expected.txt` 只有點和空行，`make test-programs` 中 `q3store` 通過。

PUTC 的兩次執行各印出 100 和 200 個 `.`，表示每個 store 都到了裝置。

## 3. 一圈的 cycle（N2 − N1 相減，再除以 100）

| | mcycle | minstret | event 5 | event 6 | event 7 |
|---|---|---|---|---|---|
| RAM 預測 | 7 | 3 | 2 | 1 | 1 |
| RAM 實測 | 7 | 3 | 2 | 1 | 1 |
| PUTC 預測 | 8 | 3 | 2 | 1 | 2 |
| PUTC 實測 | 8 | 3 | 2 | 1 | 2 |

每一格都和預測相同。PUTC 每次 store 比 RAM 多 1 個 cycle，全部在 event 7（D-side wait）。

retire log 也對得上：第 3 次 PUTC store 在 cycle 147 retire，第 4 次在 cycle 155，間隔 8。

## 4. 一次寫 PUTC 的 store，每個 cycle 的 VALID / READY（波形實測）

第一次執行存下的 `q3store.fst`，data master 探針（`io_obs_bus_*`），4630 ps 那一次 store（一個 cycle = 2 ps，相鄰兩次 store 隔 16 ps = 8 個 cycle）：

| 訊號 | k | k+1 | k+2 |
|---|---|---|---|
| AWVALID / AWREADY | 1 / 1 | 0 / 0 | 0 / 0 |
| WVALID / WREADY | 1 / 1 | 0 / 0 | 0 / 0 |
| BVALID / BREADY | 0 / 1 | 0 / 1 | 1 / 1 |
| retire | 否 | 否 | 是 |

- k：master 送出 AW 和 W，`MemPortSlave` 的一格 buffer 是空的，同一個 cycle 兩個都收下。
- k+1：buffer 把請求交給 SimCtrl（`req.valid` = 1），SimCtrl 同一個 cycle 就回答；匯流排上沒有東西在傳。
- k+2：`MemPortSlave` 的 B 暫存器 valid，master 收下，`sw` 在這個 cycle retire。

## 5. 和預測的差異與解釋

- **cycle 數沒有差異。** RAM 從 AW、W 被收下到 B valid 隔 1 個 cycle（RAM 用暫存器回應）；PUTC 隔 2 個，因為 `MemPortSlave` 先把 AW、W 收進 buffer，下一個 cycle 才交給裝置，再下一個 cycle 才有 B。crossbar 不加 cycle：decoder 和 arbiter 是組合邏輯，寫 RAM 時一樣經過它，仍然只隔 1 個 cycle。
- **k+1、k+2 的 AWREADY、WREADY 和預測不同。** 預測是 1，實測是 0。探針看的是 master 那一側、經過 decoder 之後的 READY：`Axi4LiteXbar.scala` 的 `io.master.aw.ready := aw_open && (Mux1H(aw_hit, ...) || aw_none)`，沒有請求時地址沒有打中任何 slave，`aw_hit` 全為 0，所以 READY 是 0，即使 `MemPortSlave` 的 buffer 已經空了。AXI 允許 READY 依賴 VALID（反過來不行），所以這是合法的。
- **N1 的數字不是 100 的整數倍，是迴圈頭尾造成的，不是初始化沒做乾淨。** 第 100 圈的 `bnez` 不跳，沒有 flush 也不用重新抓指令，所以 event 5 是 99 × 2 = 198、event 6 是 99 × 1 = 99。minstret 多 2、mcycle 多 3，是計數器放開和凍結的兩個 `csrw mcountinhibit` 之間、迴圈以外的指令與 cycle。這些零頭在 N1 和 N2 裡完全一樣，N2 − N1 就消掉了。
- **taken branch 在 T5 是 3 個 bubble**（T4 Forward 是 2 個）：2 個 flush bubble（event 5）加 1 個 I-side wait（event 6），因為跳轉後新地址要重新發 AR，RAM 下一個 cycle 才回 R。
