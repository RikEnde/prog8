; Prog8 definitions for floating point handling on the BBC Micro and the Acorn Electron.
; The calculations are done by the BASIC II ROM. It has no official entry points for that, so this needs exactly
; that version: other versions of BASIC have their routines elsewhere. The program checks this when it starts.
;
; BASIC calls its working registers FloatA (here FAC1) and FloatB (here FAC2). They are 8 bytes each:
;       FAC1 $2e sign, $2f exponent overflow, $30 exponent, $31-$34 mantissa (MSB first), $35 rounding byte
;       FAC2 $3b sign, $3c exponent overflow, $3d exponent, $3e-$41 mantissa (MSB first), $42 rounding byte
; $4b/$4c points to the operand in memory. The other zeropage that BASIC uses for this is also below $50.
; An error, such as a division by zero, ends the program with BASIC's own error message. "Bad program" can follow
; that, because the program is where BASIC expects its own.

%option enable_floats, no_symbol_prefixing, ignore_unused
%import shared_floats_functions

floats {

const uword FAC_ADDR = $30          ; the compiler reads the result of QINT from FAC_ADDR+1 to FAC_ADDR+4

extsub $a4dc = MOVFA() clobbers(A)                          ; copy fac2 to fac1
extsub $a21e = MOVAF() clobbers(A)                          ; copy fac1 to fac2
extsub $a21e = MOVEF() clobbers(A)                          ; copy fac1 to fac2
extsub $a2ed = FREADSA(byte value @A) clobbers(A,X,Y)       ; 8 bit signed A -> float in fac1
extsub $a505 = FADDT() clobbers(A,X,Y)                      ; fac1 += fac2
extsub $ad7e = NEGOP() clobbers(A)                          ; fac1 = -fac1
extsub $a7b7 = SQR() clobbers(A,X,Y)                        ; fac1 = SQR(fac1)
extsub $a801 = LOG() clobbers(A,X,Y)                        ; fac1 = LN(fac1)
extsub $aa94 = EXP() clobbers(A,X,Y)                        ; fac1 = EXP(fac1)
extsub $a990 = COS() clobbers(A,X,Y)                        ; fac1 = COS(fac1)
extsub $a99b = SIN() clobbers(A,X,Y)                        ; fac1 = SIN(fac1)
extsub $a6c1 = TAN() clobbers(A,X,Y)                        ; fac1 = TAN(fac1)
extsub $a90a = ATN() clobbers(A,X,Y)                        ; fac1 = ATN(fac1)

asmsub MOVFM(uword mflpt @AY) clobbers(A,Y) {
    ; -- load the float at A/Y into fac1
    %asm {{
        sta  $4b
        sty  $4c
        ldy  #0             ; exponent 0 is zero, but the ROM looks at all 5 bytes and prog8 can make a -0
        lda  ($4b),y
        beq  +
        jmp  $a3b5
+       jmp  $a686          ; fac1 = 0
    }}
}

asmsub CONUPK(uword mflpt @AY) clobbers(A,Y) {
    ; -- load the float at A/Y into fac2
    %asm {{
        sta  $4b
        sty  $4c
        ldy  #0             ; exponent 0 is zero, see MOVFM
        lda  ($4b),y
        beq  +
        jmp  $a34e
+       ldy  #7
-       sta  $003b,y
        dey
        bpl  -
        rts
    }}
}

asmsub MOVMF(uword mflpt @XY) clobbers(A,Y) {
    ; -- store fac1 at X/Y
    %asm {{
        stx  $4b
        sty  $4c
        jmp  $a38d
    }}
}

asmsub FADD(uword mflpt @AY) clobbers(A,X,Y) {
    ; -- fac1 += float at A/Y
    %asm {{
        jsr  CONUPK
        jmp  FADDT
    }}
}

asmsub FSUB(uword mflpt @AY) clobbers(A,X,Y) {
    ; -- fac1 = float at A/Y - fac1
    %asm {{
        jsr  CONUPK
        jmp  FSUBT
    }}
}

asmsub FMULT(uword mflpt @AY) clobbers(A,X,Y) {
    ; -- fac1 *= float at A/Y
    %asm {{
        jsr  CONUPK
        jmp  FMULTT
    }}
}

asmsub FDIV(uword mflpt @AY) clobbers(A,X,Y) {
    ; -- fac1 = float at A/Y / fac1
    %asm {{
        jsr  CONUPK
        jmp  FDIVT
    }}
}

asmsub FSUBT() clobbers(A,X,Y) {
    ; -- fac1 = fac2 - fac1
    %asm {{
        jsr  NEGOP
        jmp  FADDT
    }}
}

asmsub FMULTT() clobbers(A,X,Y) {
    ; -- fac1 *= fac2
    %asm {{
        lda  $31            ; the ROM's own check for zero is in the part that loads fac2 from memory
        beq  _zero
        lda  $3e
        beq  _zero
        jsr  $a613          ; multiply
        jmp  $a659          ; normalize and round
_zero   jmp  $a686          ; fac1 = 0
    }}
}

asmsub FDIVT() clobbers(A,X,Y) {
    ; -- fac1 = fac2 / fac1
    %asm {{
        ldx  #7             ; the ROM divides fac1 by fac2, so swap them
-       lda  $2e,x
        ldy  $3b,x
        sta  $3b,x
        sty  $2e,x
        dex
        bpl  -
        lda  $3e
        beq  _div_by_zero
        lda  $31
        beq  +
        jmp  $a6f1
+       rts
_div_by_zero
        jmp  $a6bb          ; BASIC's error message
    }}
}

asmsub FPWRT() clobbers(A,X,Y) {
    ; -- fac1 = fac2 ** fac1.  This is BASIC's code for ^, except that it gets the base from its own stack.
    %asm {{
        lda  $30
        pha
        ldx  #7
-       lda  $2e,x          ; keep the exponent while the base goes to memory
        pha
        lda  $3b,x
        sta  $2e,x
        dex
        bpl  -
        ldx  #<_base
        ldy  #>_base
        jsr  MOVMF
        ldx  #0
-       pla
        sta  $2e,x
        inx
        cpx  #8
        bne  -
        pla
        cmp  #$87
        bcs  _large         ; the exponent is 64 or more
        jsr  $a486          ; split into an integer in $4a and a fraction in fac1
        bne  _fraction
        jsr  _load_base
        lda  $4a
        jmp  $ab12          ; repeated multiplication
_fraction
        jsr  $a381          ; store the fraction in BASIC's 3rd temporary float
        jsr  _load_base
        lda  $4a
        jsr  $ab12
_times_exp_ln
        jsr  $a37d          ; store the integer power in the 2nd temporary float
        jsr  _load_base
        jsr  LOG
        jsr  $aad1          ; multiply by the 3rd temporary float
        jsr  EXP
        jsr  $a7ed          ; point to the 2nd temporary float
        jmp  $a656          ; multiply by it
_large  jsr  $a381
        jsr  $a699          ; fac1 = 1
        jmp  _times_exp_ln
_load_base
        lda  #<_base
        ldy  #>_base
        jmp  MOVFM

        .section BSS
_base   .byte  ?,?,?,?,?
        .send BSS
        ; !notreached!
    }}
}

asmsub FCOMP(uword mflpt @AY) clobbers(X,Y) -> ubyte @A {
    ; -- A = compare fac1 to the float at A/Y, 0=equal 1=fac1 is greater, 255=fac1 is less than
    %asm {{
        jsr  CONUPK
        lda  $2e
        eor  $3b
        bmi  _fac1_sign     ; different signs
        ldx  #0
-       lda  $30,x          ; exponent and mantissa
        cmp  $3d,x
        bne  _different
        inx
        cpx  #5
        bne  -
        lda  #0
        rts
_different
        ror  a              ; carry set = fac1 is further from zero
        eor  $2e
        eor  #$80
        jmp  +
_fac1_sign
        lda  $2e
+       bmi  +
        lda  #1
        rts
+       lda  #255
        rts
    }}
}

asmsub SIGN() -> ubyte @A {
    ; -- SIGN(fac1) to A, $ff, $0, $1 for negative, zero, positive
    %asm {{
        lda  $31
        beq  +
        lda  $2e
        bmi  _negative
        lda  #1
+       rts
_negative
        lda  #$ff
        rts
    }}
}

asmsub ABS() {
    ; -- fac1 = ABS(fac1)
    %asm {{
        lsr  $2e
        rts
    }}
}

asmsub QINT() clobbers(A,X,Y) {
    ; -- fac1 -> 4-byte signed integer in $31-$34, MSB first. Rounds down, also when negative (as on the C64).
    %asm {{
        lda  $2e
        pha
        jsr  $a3fe          ; rounds towards zero, the fraction is left in fac2
        pla
        bpl  +
        lda  $3e
        ora  $3f
        ora  $40
        ora  $41
        beq  +
        jmp  $a4c7          ; subtract 1
+       rts
    }}
}

asmsub INT() clobbers(A,X,Y) {
    ; -- fac1 = fac1 rounded down to an integer
    %asm {{
        lda  $30
        cmp  #$a0
        bcs  +              ; too large to have a fraction
        jsr  QINT
        jsr  $a3e7          ; copy to BASIC's integer accumulator
        jmp  $a2be          ; and convert that to a float
+       rts
    }}
}

asmsub GIVUAYFAY(uword value @AY) clobbers(A,X,Y) {
    ; -- unsigned word in A/Y -> float in fac1
    %asm {{
        ldx  #0
_convert
        sta  $2a            ; BASIC's 32 bit integer accumulator, LSB first
        sty  $2b
        stx  $2c
        stx  $2d
        jmp  $a2be
    }}
}

asmsub GIVAYFAY(word value @AY) clobbers(A,X,Y) {
    ; -- signed word in A/Y -> float in fac1
    %asm {{
        ldx  #0
        cpy  #$80
        bcc  +
        dex
+       jmp  GIVUAYFAY._convert
    }}
}

asmsub GIVAYF(ubyte lo @Y, ubyte hi @A) clobbers(A,X,Y) {
    ; -- signed word in Y/A (note different lsb/msb order) -> float in fac1
    %asm {{
        tax
        tya
        pha
        txa
        tay
        pla
        jmp  GIVAYFAY
    }}
}

asmsub FREADUY(ubyte value @Y) clobbers(A,X,Y) {
    ; -- 8 bit unsigned Y -> float in fac1
    %asm {{
        tya
        ldy  #0
        jmp  GIVUAYFAY
    }}
}

asmsub GETADR() clobbers(X) -> ubyte @Y, ubyte @A {
    ; -- fac1 -> unsigned word in Y/A
    %asm {{
        jsr  QINT
        ldy  $34
        lda  $33
        rts
    }}
}

asmsub GETADRAY() clobbers(X) -> uword @AY {
    ; -- fac1 -> unsigned word in A/Y
    %asm {{
        jsr  QINT
        lda  $34
        ldy  $33
        rts
    }}
}

asmsub AYINT2() clobbers(X) -> word @AY {
    ; -- fac1 -> signed word in A/Y
    %asm {{
        jmp  GETADRAY
    }}
}

asmsub FADDH() clobbers(A,X,Y) {
    ; -- fac1 += 0.5
    %asm {{
        lda  #<_half
        ldy  #>_half
        jmp  FADD
_half   .byte  $80, 0, 0, 0, 0
        ; !notreached!
    }}
}

asmsub MUL10() clobbers(A,X,Y) {
    ; -- fac1 *= 10
    %asm {{
        lda  #<_ten
        ldy  #>_ten
        jmp  FMULT
_ten    .byte  $84, $20, 0, 0, 0
        ; !notreached!
    }}
}

asmsub FOUT() clobbers(X) -> uword @AY {
    ; -- fac1 -> string in BASIC's string buffer, address returned in AY. Destroys fac1.
    %asm {{
        lda  #0
        sta  $15            ; decimal, not hexadecimal
        sta  $37            ; general format
        lda  #9             ; digits
        ldy  #$ff           ; it's a float
        jsr  $9efb
        ldx  $36            ; length
        lda  #0
        sta  $0600,x
        ldy  #$06
        rts
    }}
}

asmsub RND() clobbers(A,X,Y) {
    ; -- fac1 = next random number from 0 to 1 if fac1 is positive, otherwise use fac1 as the new seed
    %asm {{
        lda  $2e
        bmi  _seed
        lda  $30
        beq  _seed
        jmp  $af69
_seed   ldx  #3
-       lda  $31,x
        sta  $0d,x          ; BASIC's 33 bit seed is in $0d-$11
        dex
        bpl  -
        lda  $30
        eor  $10
        sta  $10
        lda  #1             ; never all zero, because it would stay zero
        sta  $11
        rts
    }}
}

asmsub rnd() clobbers(A,X,Y) -> float @FAC1 {
    ; -- random number from 0 to 1
    %asm {{
        jmp  $af69
    }}
}

%asminclude "library:c64/floats.asm"
%asminclude "library:c64/floats_funcs.asm"

}

cbm {
    %option ignore_unused
    extsub $FFE3 = CHROUT(ubyte character @A)       ; OSASCI, for floats.print() in shared_floats_functions
}

p8_sys_startup {
    %option merge, ignore_unused

    asmsub  init_system_phase2()  {
        ; Replaces the routine in syslib: selects the BASIC ROM, because after *RUN from disc the DFS is still selected.
        ; It stays selected. MOS calls put it back, and when the program exits the MOS selects what it had before *RUN.
        %asm {{
            jsr  acorn.is_electron
            pha
            lda  #187           ; X = ROM number of BASIC
            ldx  #0
            ldy  #255
            jsr  acorn.OSBYTE
            pla
            bne  _electron
            stx  $f4            ; the MOS's copy goes first, its IRQ handler uses it
            stx  $fe30
            jmp  _check
_electron   lda  #12            ; first deselect the keyboard or BASIC, then select the ROM
            sta  $f4
            sta  $fe05
            stx  $f4
            stx  $fe05
_check      ldx  #5
-           lda  $8008,x        ; binary version number and title
            cmp  _basic2,x
            bne  _wrong
            dex
            bpl  -
            cld
            clc
            clv
            rts
_wrong      ldx  #0
-           lda  _message,x
            jsr  acorn.OSASCI
            inx
            cpx  #_message_end - _message
            bne  -
            lda  #1
            jmp  sys.exit
_basic2     .byte  1
            .text  "BASIC"
_message    .text  "BASIC II needed", 13
_message_end
            ; !notreached!
        }}
    }
}
