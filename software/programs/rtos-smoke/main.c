#include <mmio.h>
#include <phone.h>
#include <stdint.h>
#include <stdio.h>
#include "FreeRTOS.h"
#include "task.h"

/* FreeRTOS 的 trap 入口，寫在 portASM.S */
extern void freertos_risc_v_trap_handler(void);

/* 印一個字：寫進 SimCtrl 的 PUTC 暫存器 */
static void print_char(char c)
{
    mmio_write32(SIMCTRL_BASE + SIMCTRL_PUTC, c);
}

/* 空轉一陣子，不然會印太多字；volatile 讓編譯器不能刪掉迴圈 */
static void waste_time(void)
{
    for (volatile int i = 0; i < 1000; i++)
        ;
}

/* 任務 A：永遠不 return，也不主動讓出 CPU */
static void task_a(void *arg)
{
    (void) arg;                            /* 沒用到參數，避免警告 */
    PHONE_IN[PHONE_IN_DATA] = 0x40000041u; /* 放一個按鍵事件進佇列 */
    for (;;) {
        print_char('A');
        waste_time();
    }
}

/* 任務 B：照 A 的樣子，改成印 B */
static void task_b(void *arg)
{
    (void) arg;
    for (;;) {
        print_char('B');
        waste_time();
    }
}

/* PLIC 的暫存器：基底 + 位移，數字在 5-soc/README.md 的表 */
#define PLIC_BASE 0x0C000000u
#define PLIC_PRIORITY(n) (PLIC_BASE + 4u * (n))
#define PLIC_ENABLE (PLIC_BASE + 0x2000u)
#define PLIC_DIRECT (PLIC_BASE + 0x1FF000u)
#define PLIC_CLAIM (PLIC_BASE + 0x200004u)
#define SRC_PHONE_INPUT 3u

static volatile int key_seen = 0; /* 收到過按鍵嗎？0 = 沒有，1 = 有 */

/* 外部中斷發生時，FreeRTOS 會呼叫這裡 */
void freertos_risc_v_application_interrupt_handler(uint32_t mcause)
{
    uint32_t src;

    (void) mcause;
    while ((src = mmio_read32(PLIC_CLAIM)) != 0) {  // claim 讀到 0代表沒事
        if (src == SRC_PHONE_INPUT) {               // 是按鍵
            key_seen = 1;
            uint32_t event =
                PHONE_IN[PHONE_IN_DATA]; /* 讀走一個事件，佇列就少一個 */
            printf("\nclaim %lu\nkey %c\n", (unsigned long) src, (char) event);
        }
        mmio_write32(PLIC_CLAIM, src);  // 告訴 PLIC：src 這個來源處理完了
    }
}

/* 每個 tick，FreeRTOS 會呼叫這裡一次 */
void vApplicationTickHook(void)
{
    static int ticks = 0; /* static：函式結束後，數字還會留著 */

    ticks++;
    if (ticks == 50)  // 數到50 個 tick結束
        mmio_write32(SIMCTRL_BASE + SIMCTRL_EXIT, key_seen ? 0 : 1);
}

/* 堆疊用超過時，FreeRTOS 會呼叫這裡：用代碼 10 結束 */
void vApplicationStackOverflowHook(TaskHandle_t task, char *name)
{
    (void) task;
    (void) name;
    mmio_write32(SIMCTRL_BASE + SIMCTRL_EXIT, 10);
    for (;;)
        ;
}

/* 程式出錯（例外）時，FreeRTOS 會呼叫這裡 */
void freertos_risc_v_application_exception_handler(uint32_t mcause)
{
    uint32_t mepc, mtval;

    /* csrr：把 CSR 的值讀到變數 */
    __asm__ volatile("csrr %0, mepc" : "=r"(mepc)); /* 出錯的指令在哪 */
    __asm__ volatile("csrr %0, mtval"
                     : "=r"(mtval)); /* 補充資訊，例如出錯的位址 */

    printf("\nexception: mcause=%lu mepc=0x%08lx mtval=0x%08lx\n",
           (unsigned long) mcause, (unsigned long) mepc, (unsigned long) mtval);

    mmio_write32(SIMCTRL_BASE + SIMCTRL_EXIT, 13); /* 用代碼 13 結束模擬 */
    for (;;)
        ; /* 不能 return，否則錯誤會被跳過 */
}



int main(void)
{
    // 發生 trap 時要跳去freertos_risc_v_trap_handler
    __asm__ volatile("csrw mtvec, %0" : : "r"(freertos_risc_v_trap_handler));

    PHONE_IN[PHONE_IN_IRQ_EN] = 1; /* Phone：有按鍵就拉線 */
    mmio_write32(PLIC_PRIORITY(SRC_PHONE_INPUT),
                 1);                    /* 大於 threshold 才會被選 */
    mmio_write32(PLIC_ENABLE, 1u << 3); /* 打開來源 3 的那個 bit */
    mmio_write32(PLIC_DIRECT, 0);       /* 關掉繞過 PLIC 的直接線 */

    /* 參數：函式, 名字, 堆疊(words), 傳入的參數, 優先權, 代號 */
    BaseType_t ok_a = xTaskCreate(task_a, "A", 256, NULL, 1, NULL); /* 優先權 */
    BaseType_t ok_b =
        xTaskCreate(task_b, "B", 256, NULL, 1, NULL); /* 函式、堆疊、優先權 */
    if (ok_a != pdPASS || ok_b != pdPASS)
        return 11; /* heap 不夠，任務沒建成 */

    vTaskStartScheduler(); /* 啟動排程器 */
    return 12;             /* 正常不會走到這裡 */
}
