/* Before-only interposition: GNU nontrivial return storage is in x8.
 * The original returns directly to its original caller, preserving all object
 * construction/destruction semantics. No CTupMemTemplate scalar ABI shim. */
.text
.p2align 2
.global vbc_pw_getter_tail
.hidden vbc_pw_getter_tail
.type vbc_pw_getter_tail,%function
vbc_pw_getter_tail:
 stp x29,x30,[sp,#-96]!
 mov x29,sp
 stp x0,x1,[sp,#16]
 stp x2,x3,[sp,#32]
 stp x4,x5,[sp,#48]
 stp x6,x7,[sp,#64]
 str x8,[sp,#80]
 bl vbc_pw_getter_before
 adrp x16,vbc_pw_getter_original
 ldr x16,[x16,:lo12:vbc_pw_getter_original]
 ldr x8,[sp,#80]
 ldp x6,x7,[sp,#64]
 ldp x4,x5,[sp,#48]
 ldp x2,x3,[sp,#32]
 ldp x0,x1,[sp,#16]
 ldp x29,x30,[sp],#96
 br x16
.size vbc_pw_getter_tail,.-vbc_pw_getter_tail
