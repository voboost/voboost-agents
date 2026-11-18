package ru.voboost.i18n;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Builds the real, inert native module; never adds catalog targets or installs.
 * GNU/libc inputs are audited link metadata, never copied into the output. */
public final class I18nNativeModuleBuild {
    public static final List<String> CPP_SOURCES=List.of("view_selector","loader_bridge","dictionary_reader","native_agent","stock_resources","resource_host","resource_content","exception_forward");
    public static final List<String> ASM_SOURCES=List.of("resource_content_sret_aarch64","exception_forward_aarch64");
    public static final List<String> PW_CPP_SOURCES=List.of("backend","layout","ui_probe","ui_probe_oem","mask","agent","exception_forward");
    public static final List<String> PW_ASM_SOURCES=List.of("exception_forward_aarch64");
    private I18nNativeModuleBuild() {}
    public static void main(String[] args)throws Exception { build(args,false); }
    public static void buildPw(String[] args)throws Exception { build(args,true); }
    private static void build(String[] args,boolean pw)throws Exception {
        if(args.length!=8)throw new IllegalArgumentException("agents inject llvm sdk gnu-interface libc-interface eh-layout output");
        Path agents=Path.of(args[0]).toAbsolutePath().normalize(),inject=Path.of(args[1]),llvm=Path.of(args[2]),sdk=Path.of(args[3]),gnu=Path.of(args[4]),libc=Path.of(args[5]),layout=Path.of(args[6]),out=Path.of(args[7]).toAbsolutePath().normalize();
        if(!out.startsWith(agents.resolve("build"))||out.equals(agents.resolve("build")))throw new IllegalArgumentException("native-module-output-outside-owned-build");
        if(!Files.isRegularFile(layout)||!Files.isRegularFile(gnu)||!Files.isRegularFile(libc))throw new IllegalArgumentException("native-module-link-input-missing");
        Files.createDirectories(out);List<Path> objects=new ArrayList<>();
        List<List<String>> commands=commands(pw,agents,inject,llvm,sdk,gnu,libc,layout,out,objects);
        StringBuilder receipt=new StringBuilder();
        Throwable buildFailure=null;
        try {
            for(List<String> command:commands){
                ProcessBuilder builder=new ProcessBuilder(command).redirectErrorStream(true);builder.environment().put("TMPDIR",agents.getParent().resolve(".work162").toString());
                Process process=builder.start();String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);int status=process.waitFor();
                receipt.append("exit=").append(status).append(' ').append(String.join(" ",command)).append('\n').append(output);
                if(status!=0)throw new IllegalStateException("native-module-build-failed:"+command.get(0)+"\n"+output);
            }
        }catch(Exception|Error failure){buildFailure=failure;throw failure;}
        finally{try{finishBuild(out,pw,receipt.toString(),objects);}catch(IOException cleanup){if(buildFailure!=null)buildFailure.addSuppressed(cleanup);else throw cleanup;}}
        System.out.println("PASS inert-native-module commands="+commands.size()+"; no catalog admission");
    }
    /** Replace the owned log leaf atomically; never follow its old link, and always clean objects. */
    static void finishBuild(Path out,boolean pw,String receipt,List<Path> objects)throws IOException {
        Path temporary=null;IOException failure=null;
        try {
            temporary=Files.createTempFile(out,".native-module-log-",".tmp");
            Files.writeString(temporary,receipt,StandardOpenOption.WRITE,StandardOpenOption.TRUNCATE_EXISTING,LinkOption.NOFOLLOW_LINKS);
            Files.move(temporary,out.resolve(pw?"pw-native-module-build.log":"native-module-build.log"),StandardCopyOption.REPLACE_EXISTING);temporary=null;
        }catch(IOException error){failure=error;}
        for(Path object:objects)try{Files.deleteIfExists(object);}catch(IOException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
        if(temporary!=null)try{Files.deleteIfExists(temporary);}catch(IOException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
        if(failure!=null)throw failure;
    }

    public static List<List<String>> commands(boolean pw,Path agents,Path inject,Path llvm,Path sdk,Path gnu,Path libc,Path layout,Path out,List<Path> objects) {
        List<List<String>> commands=new ArrayList<>();
        Path sourceRoot=agents.resolve(pw?"src/main/cpp/agents/vehicle/drive/pedestrianwarning/src":"src/main/cpp/agents/i18n/ru/src");
        for(String source:pw?PW_CPP_SOURCES:CPP_SOURCES) {
            Path object=out.resolve(source+".o");objects.add(object);
            commands.add(Arrays.asList(llvm.resolve("clang++").toString(),"--target=aarch64-none-elf",pw?"-DVOBOOST_QNX_BARE_LINK":"-DVOBOOST_LOCALE_SCALAR_ONLY","-std=c++14","-O2","-fPIC","-ffreestanding","-fno-builtin","-fno-stack-protector","-fexceptions","-fcxx-exceptions","-fno-rtti","-fno-threadsafe-statics","-Wall","-Wextra","-Werror","-I",sdk.toString(),"-I",inject.resolve("cluster/sdk/include").toString(),"-I",sourceRoot.toString(),"-c",sourceRoot.resolve(source+".cpp").toString(),"-o",object.toString()));
        }
        for(String source:pw?PW_ASM_SOURCES:ASM_SOURCES){
            Path object=out.resolve(source+".o");objects.add(object);
            commands.add(Arrays.asList(llvm.resolve("clang").toString(),"--target=aarch64-none-elf","-fPIC","-c",sourceRoot.resolve(source+".S").toString(),"-o",object.toString()));
        }
        List<String> link=new ArrayList<>(Arrays.asList(llvm.resolve("ld.lld").toString(),"-m","aarch64elf","--hash-style=gnu","-z","now","--no-rosegment","--gc-sections","--no-undefined","--strip-all","--eh-frame-hdr","-T",layout.toString(),"-shared","-Bsymbolic","-soname",pw?"libagent-vehicle-drive-pedestrian-warning.so":"libagent-i18n-ru.so"));
        if(pw)link.addAll(List.of("--version-script",layout.resolveSibling("pw-agent-exports.map").toString()));
        for(Path object:objects)link.add(object.toString());
        link.add(gnu.toString());link.add(libc.toString());link.addAll(Arrays.asList("-o",out.resolve(pw?"libagent-vehicle-drive-pedestrian-warning.so":"libagent-i18n-ru.so").toString()));commands.add(link);
        return commands;
    }
}
