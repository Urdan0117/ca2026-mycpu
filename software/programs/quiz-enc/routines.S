// SPDX-License-Identifier: MIT
// quiz-enc: write the instruction builders of Problem A of the quiz here, in RV32I
// assembly. The contracts are in quiz-enc.h; the checks in main.c say what each
// routine must return, and `make -C <task> quiz` prints what it costs.
//
// Rules: base RV32I only (no M, no CSR, no ecall: scripts/quiz-check.py reads this
// object file); the arguments are in a0, a1, ... and the word comes back in a0; s0 to
// s11 and sp must come back as they were; a routine may call another one of this file.
// Every routine below returns zero, so every check fails until you replace it.

    .text

    .globl quiz_mk_i
    .type quiz_mk_i, @function
quiz_mk_i:                      # a0 = opcode, a1 = funct3, a2 = rd, a3 = rs1, a4 = imm (12 bits)
//   I  w[31:20] = imm[11:0]                                  w[19:15] = rs1
//      w[14:12] = funct3     w[11:7] = rd     w[6:0] = opcode
    slli  a1, a1, 12
    slli  a2, a2, 7
    slli  a3, a3, 15
    slli  a4, a4, 20
    or    a0, a0, a1
    or    a0, a0, a2
    or    a0, a0, a3
    or    a0, a0, a4
    ret
    .size quiz_mk_i, .-quiz_mk_i

    .globl quiz_mk_s
    .type quiz_mk_s, @function
quiz_mk_s:                      # a0 = funct3, a1 = rs1, a2 = rs2, a3 = imm (-2048 to 2047)
//   S  w[31:25] = imm[11:5]  w[11:7] = imm[4:0]              w[24:20] = rs2,
//   w[19:15] = rs1
//      w[14:12] = funct3     w[6:0] = 0x23 (store)
    add   a5, x0, 0x23
    slli  a0, a0, 12
    slli  a1, a1, 15
    slli  a2, a2, 20

    # w[11:7] = imm[4:0]
    andi  t0, a3, 0x1F
    slli  t0, t0, 7
    # w[31:25] = imm[11:5]
    srli  t1, a3, 5
    andi  t1, t1, 0x7F
    slli  t1, t1, 25

    or    a5, a5, a0
    or    a5, a5, a1
    or    a5, a5, a2
    or    a5, a5, t0
    or    a5, a5, t1
    mv    a0, a5
    ret
    .size quiz_mk_s, .-quiz_mk_s

    .globl quiz_mk_b
    .type quiz_mk_b, @function
quiz_mk_b:                      # a0 = funct3, a1 = rs1, a2 = rs2, a3 = off (even, -4096 to 4094)
//   B  w[31] = off[12]  w[30:25] = off[10:5]  w[11:8] = off[4:1]  w[7] =
//   off[11]
//      w[24:20] = rs2  w[19:15] = rs1  w[14:12] = funct3  w[6:0] = 0x63
//      (branch) off[0] is not stored (it is 0): the offset is in bytes, even,
//      from the branch
    add   a5, x0, 0x63
    slli  a0, a0, 12            # w[14:12] = funct3
    slli  a1, a1, 15            # w[19:15] = rs1
    slli  a2, a2, 20            # w[24:20] = rs2

    # w[11:8] = off[4:1]
    srli  t0, a3, 1
    andi  t0, t0, 0xF
    slli  t0, t0, 8

    # w[7] = off[11]
    srli  t1, a3, 11
    andi  t1, t1, 0x1
    slli  t1, t1, 7

    # w[30:25] = off[10:5]
    srli  t2, a3, 5
    andi  t2, t2, 0x3F
    slli  t2, t2, 25

    # w[31] = off[12]
    srli  t3, a3, 12
    andi  t3, t3, 0x1
    slli  t3, t3, 31

    or    a5, a5, a0
    or    a5, a5, a1
    or    a5, a5, a2
    or    a5, a5, t0
    or    a5, a5, t1
    or    a5, a5, t2
    or    a5, a5, t3
    mv    a0, a5
    ret
    .size quiz_mk_b, .-quiz_mk_b

    .globl quiz_mk_j
    .type quiz_mk_j, @function
quiz_mk_j:                      # a0 = rd, a1 = off (even, -1048576 to 1048574)
//   J  w[31] = off[20]  w[30:21] = off[10:1]  w[20] = off[11]  w[19:12] =
//   off[19:12]
//      w[11:7] = rd  w[6:0] = 0x6F (jal); off[0] is not stored
    add   a5, x0, 0x6F
    slli  a0, a0, 7             # w[11:7] = rd

    # w[19:12] = off[19:12]
    srli  t0, a1, 12
    andi  t0, t0, 0xFF
    slli  t0, t0, 12

    # w[20] = off[11]
    srli  t1, a1, 11
    andi  t1, t1, 0x1
    slli  t1, t1, 20

    # w[30:21] = off[10:1]
    srli  t2, a1, 1
    andi  t2, t2, 0x3FF
    slli  t2, t2, 21

    # w[31] = off[20]
    srli  t3, a1, 20
    andi  t3, t3, 0x1
    slli  t3, t3, 31

    or    a5, a5, a0
    or    a5, a5, t0
    or    a5, a5, t1
    or    a5, a5, t2
    or    a5, a5, t3
    mv    a0, a5
    ret
    .size quiz_mk_j, .-quiz_mk_j

    .globl quiz_mk_u
    .type quiz_mk_u, @function
quiz_mk_u:                      # a0 = opcode (lui 0x37, auipc 0x17), a1 = rd, a2 = imm20
    slli  a1, a1, 7
    slli  a2, a2, 12
    or    a0, a0, a1
    or    a0, a0, a2
    ret
    .size quiz_mk_u, .-quiz_mk_u
