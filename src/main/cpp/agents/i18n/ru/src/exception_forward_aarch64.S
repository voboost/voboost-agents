/* Module-local forwarding to the common service's pinned ORIGINAL GNU owner.
 * No stack, argument, result or LR changes and no replacement unwind logic. */
.text
.p2align 2
.global _Unwind_Resume
.hidden _Unwind_Resume
.hidden VBC_I18N_MODULE_UNWIND_TARGET
.type _Unwind_Resume,%function
_Unwind_Resume:
 .cfi_startproc
 adrp x16,VBC_I18N_MODULE_UNWIND_TARGET
 add x16,x16,:lo12:VBC_I18N_MODULE_UNWIND_TARGET
 ldar x16,[x16]
 cbz x16,1f
 br x16
1:
 /* Contract violation only: no OEM call is admitted before prepare succeeds. */
 brk #0
 .cfi_endproc
.size _Unwind_Resume,.-_Unwind_Resume
