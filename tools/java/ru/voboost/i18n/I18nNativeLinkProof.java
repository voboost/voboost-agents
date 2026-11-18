package ru.voboost.i18n;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Unpublished current-source link proof. Reuses the existing native linker
 * recipe and audited import interfaces; never signs, stages, or installs. */
public final class I18nNativeLinkProof {
    private I18nNativeLinkProof() {}
    public static void main(String[] args)throws Exception {
        if(args.length!=7)throw new IllegalArgumentException("agents inject llvm existing-native-work canonical-libc-link GNU-runtime output");
        Path agents=Path.of(args[0]).toAbsolutePath().normalize(),inject=Path.of(args[1]).toAbsolutePath().normalize(),llvm=Path.of(args[2]),work=Path.of(args[3]),libc=Path.of(args[4]),gnu=Path.of(args[5]),out=Path.of(args[6]).toAbsolutePath().normalize();
        if(!out.startsWith(agents.resolve("build"))||out.equals(agents.resolve("build")))throw new IllegalArgumentException("proof-output-outside-owned-build");
        Files.createDirectories(out);
        String script=Files.readString(inject.resolve("cluster/service/implant.ld"));
        if(!script.contains(" note PT_NOTE FLAGS(4);")||!script.contains(" .eh_frame : { *(.eh_frame) } :text"))throw new IllegalStateException("native-layout-proof-anchor-changed");
        script=script.replace(" note PT_NOTE FLAGS(4);"," note PT_NOTE FLAGS(4);\n eh PT_GNU_EH_FRAME FLAGS(4);")
            .replace("*(.rodata .rodata.*)","*(.rodata .rodata.* .gcc_except_table .gcc_except_table.*)")
            .replace(" .eh_frame : { *(.eh_frame) } :text"," .eh_frame_hdr : { *(.eh_frame_hdr) } :text :eh\n .eh_frame : { KEEP(*(.eh_frame)) } :text");
        Path proofScript=out.resolve("i18n-eh-proof.ld");Files.writeString(proofScript,script);
        List<List<String>> commands=new ArrayList<>();
        for(String source:new String[]{"preload","locale_observer","system_locale_state"}) {
            commands.add(Arrays.asList(llvm.resolve("clang++").toString(),"--target=aarch64-none-elf","-fPIC","-ffreestanding","-fno-builtin","-fno-stack-protector","-O2","-Wall","-Wextra","-Werror","-std=c++20","-fno-exceptions","-fno-rtti","-fno-threadsafe-statics","-I",inject.resolve("cluster/sdk/include").toString(),"-c",inject.resolve("cluster/service/"+source+".cpp").toString(),"-o",out.resolve(source+".o").toString()));
        }
        List<String> dispatcher=new ArrayList<>(commands.get(0));
        dispatcher.set(dispatcher.indexOf("-fno-exceptions"),"-fexceptions");
        dispatcher.set(dispatcher.indexOf("-c")+1,inject.resolve("cluster/service/ui_dispatch.cpp").toString());
        dispatcher.set(dispatcher.indexOf("-o")+1,out.resolve("ui_dispatch.o").toString());
        commands.add(dispatcher);
        List<String> link=new ArrayList<>(Arrays.asList(llvm.resolve("ld.lld").toString(),"-m","aarch64elf","--hash-style=gnu","-z","now","--no-rosegment","--gc-sections","--no-undefined","--eh-frame-hdr","-T",proofScript.toString(),"-shared","-Bsymbolic","-soname","libvoboost-i18n-link-proof.so"));
        for(String source:new String[]{"preload","locale_observer","system_locale_state"})link.add(out.resolve(source+".o").toString());
        link.add(out.resolve("ui_dispatch.o").toString());
        for(String source:I18nNativeBuild.HOST_SOURCES)link.add(agents.resolve("build/i18n-native-objects/"+source+".o").toString());
        link.add(inject.resolve("target/aarch64-unknown-nto-qnx700/release/libvoboost_cluster_native.a").toString());
        link.add(libc.toString());link.add(gnu.toString());
        for(String library:new String[]{"socket","ssl","crypto"})link.add(work.resolve(library+"-interface.so").toString());
        link.addAll(Arrays.asList("-o",out.resolve("libvoboost-i18n-link-proof.so").toString()));commands.add(link);
        StringBuilder receipt=new StringBuilder();
        for(List<String> command:commands) {
            receipt.append(String.join(" ",command)).append('\n');
            ProcessBuilder builder=new ProcessBuilder(command).redirectErrorStream(true);builder.environment().put("TMPDIR",agents.getParent().resolve(".work162").toString());
            Process process=builder.start();String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);int exit=process.waitFor();
            receipt.append(output).append("exit=").append(exit).append('\n');Files.writeString(out.resolve("native-link.log"),receipt);
            if(exit!=0)throw new IllegalStateException("actual-native-proof-command-failed:"+command.get(0)+"\n"+output);
        }
        System.out.println("PASS unpublished-link commands="+commands.size());
    }
}
