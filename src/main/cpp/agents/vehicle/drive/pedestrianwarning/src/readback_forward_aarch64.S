/* A11 GNU indirect object return: keep the original caller's x8 buffer. We
 * neither create/copy/destroy its CTupMemTemplate nor intercept its cleanup.
 * Standard CFA rules let an OEM exception pass directly to the original caller;
 * the completion observer runs only following a normal return. */
.text
.p2align 2
.global vbc_pw_readback_a11_forward
.hidden vbc_pw_readback_a11_forward
.type vbc_pw_readback_a11_forward,%function
vbc_pw_readback_a11_forward:
 .cfi_startproc
 stp x29,x30,[sp,#-128]!
 .cfi_def_cfa_offset 128
 .cfi_offset 29,-128
 .cfi_offset 30,-120
 mov x29,sp
 stp x0,x1,[sp,#16]
 str x8,[sp,#32]
 stp x2,x3,[sp,#48]
 stp x4,x5,[sp,#64]
 stp x6,x7,[sp,#80]
 bl vbc_pw_readback_a11_enter
 ldp x0,x1,[sp,#16]
 ldr x8,[sp,#32]
 ldp x2,x3,[sp,#48]
 ldp x4,x5,[sp,#64]
 ldp x6,x7,[sp,#80]
 adrp x16,vbc_pw_readback_original
 ldr x16,[x16,:lo12:vbc_pw_readback_original]
 blr x16
 /* Preserve all integer result/scratch registers including the original x8.
  * This signature has no FP/HFA result; admission denies such a signature. */
 stp x0,x1,[sp,#48]
 stp x2,x3,[sp,#64]
 stp x4,x5,[sp,#80]
 stp x6,x7,[sp,#96]
 str x8,[sp,#112]
 ldp x0,x1,[sp,#16]
 ldr x2,[sp,#32]
 bl vbc_pw_readback_a11_complete
 ldp x0,x1,[sp,#48]
 ldp x2,x3,[sp,#64]
 ldp x4,x5,[sp,#80]
 ldp x6,x7,[sp,#96]
 ldr x8,[sp,#112]
 ldp x29,x30,[sp],#128
 .cfi_def_cfa_offset 0
 .cfi_restore 29
 .cfi_restore 30
 ret
 .cfi_endproc
.size vbc_pw_readback_a11_forward,.-vbc_pw_readback_a11_forward
