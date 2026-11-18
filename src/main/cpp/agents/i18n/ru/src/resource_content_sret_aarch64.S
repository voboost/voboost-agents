.text
.p2align 2
.global vbc_resource_content_find_sret
.hidden vbc_resource_content_find_sret
.type vbc_resource_content_find_sret,%function
vbc_resource_content_find_sret:
.cfi_startproc
 stp x29,x30,[sp,#-16]!
.cfi_def_cfa_offset 16
.cfi_offset x29,-16
.cfi_offset x30,-8
 mov x29,sp
 mov x9,x0
 mov x0,x1
 mov x1,x2
 mov x8,x3
 blr x9
 ldp x29,x30,[sp],#16
.cfi_def_cfa_offset 0
.cfi_restore x29
.cfi_restore x30
 ret
.cfi_endproc
.size vbc_resource_content_find_sret,.-vbc_resource_content_find_sret
.section .note.GNU-stack,"",%progbits
