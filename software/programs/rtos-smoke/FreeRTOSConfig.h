#ifndef FREERTOS_CONFIG_H
#define FREERTOS_CONFIG_H

/* 時間：第 2 步的答案 */
#define configCPU_CLOCK_HZ 50400000
#define configTICK_RATE_HZ 1000
#define configMTIME_BASE_ADDRESS 0x0200BFF8
#define configMTIMECMP_BASE_ADDRESS 0x02004000
#define configTICK_TYPE_WIDTH_IN_BITS \
    TICK_TYPE_WIDTH_32_BITS /* tick 計數器用 32 位元 */

/* 排程：1 = 開，0 = 關 */
#define configUSE_PREEMPTION 1   /* 計時器中斷時，可以搶走 CPU 嗎 */
#define configUSE_TIME_SLICING 1 /* 同優先權的任務，每個 tick 輪流嗎 */
#define configMAX_PRIORITIES 6   /* 總共幾級 */

/* 記憶體 */
#define configMINIMAL_STACK_SIZE 256     /* idle task 的堆疊，單位 word */
#define configISR_STACK_SIZE_WORDS 512   /* 中斷專用的堆疊，規格指定 */
#define configTOTAL_HEAP_SIZE 32768      /* heap 總大小，單位 byte */
#define configCHECK_FOR_STACK_OVERFLOW 2 /* 規格指定，查需求總覽 §10 */

/* hook 是 FreeRTOS 會自動呼叫的函式，現在還沒寫，先關 */
#define configUSE_TICK_HOOK 1
#define configUSE_IDLE_HOOK 0

/* 條件不成立就關中斷並停住，方便抓錯 */
#define configASSERT(x)                          \
    do {                                         \
        if (!(x)) {                              \
            __asm__ volatile("csrc mstatus, 8"); \
            for (;;)                             \
                ;                                \
        }                                        \
    } while (0)

#endif
