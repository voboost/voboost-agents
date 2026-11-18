/* Transparent GNU runtime tail forwarding. The target comes solely from the
 * common service's structurally verified/pinned original owner. Preserve every
 * argument/result/LR and allow the ORIGINAL GNU unwinder to resume unchanged. */
.text
.p2align 2
.global _Unwind_Resume
.hidden _Unwind_Resume
.hidden VBC_PW_UNWIND_TARGET
.type _Unwind_Resume,%function
_Unwind_Resume:
 .cfi_startproc
 adrp x16,VBC_PW_UNWIND_TARGET
 add x16,x16,:lo12:VBC_PW_UNWIND_TARGET
 ldar x16,[x16]
 cbz x16,1f
 br x16
1:
 /* Unreachable after admitted prepare. Never manufacture a successful
  * rollback/unwind in case the private runtime contract is violated. */
 brk #0
 .cfi_endproc
.size _Unwind_Resume,.-_Unwind_Resume
