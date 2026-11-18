package ru.voboost.qnx;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import org.json.*;
import ru.voboost.i18n.I18nResources;

/** Java-only baseline QNX product builder. Does not execute QNX artifacts or add observer gateways. */
public final class QnxProductBuild {
    static final String RUST="1.98.0",TARGET="aarch64-unknown-nto-qnx700",NDK="29.0.14206865";
    static final List<String> TRUST=List.of("AGENT_CATALOG","RELEASE_CATALOG","NATIVE_EXECUTABLE","RESTORE");
    static final List<String> PW_SOURCE_HEADERS=List.of("voboost_pw_live_host_v1.h","voboost_pw_storage_host_v1.h","voboost_gnu_exception_host_v1.h");
    static final List<String> SDK_HEADERS=List.of("voboost_cluster_v2.h","voboost_cluster_agent_v3.h","voboost_font_loader_v1.h","voboost_locale_host_v1.h","voboost_locale_object_host_v1.h","voboost_pw_live_host_v1.h","voboost_pw_storage_host_v1.h","voboost_gnu_exception_host_v1.h");
    static final List<String> COMMON=List.of("--target=aarch64-none-elf","-fPIC","-ffreestanding","-fno-builtin","-fno-stack-protector","-O2","-Wall","-Wextra","-Werror");
    static final List<String> CPP=List.of("-std=c++20","-fno-exceptions","-fno-rtti","-fno-threadsafe-statics");
    private QnxProductBuild(){}
    public record Options(Path inject,Path ndk,Path output,boolean sdkOnly,Map<String,Path> originals){}
    static void need(boolean value,String message){QnxLinkInterfaces.need(value,message);}
    public static Options options(String[] args,Map<String,String> environment){
        Map<String,String> values=new HashMap<>();boolean sdk=false,product=false;
        for(int i=0;i<args.length;i++){
            String key=args[i];if(key.equals("--sdk-only")){need(!sdk,"duplicate sdk-only");sdk=true;continue;}if(key.equals("--product")){need(!product,"duplicate product");product=true;continue;}
            need(Set.of("--inject","--ndk","--output","--qnx-libc","--qnx-socket","--qnx-ssl","--qnx-crypto").contains(key)&&i+1<args.length,"Unknown or incomplete argument: "+key);
            need(values.putIfAbsent(key,args[++i])==null,"Duplicate argument: "+key);
        }
        need(sdk!=product,"Exactly one of --product or --sdk-only required");need(values.containsKey("--inject"),"--inject required");Path root=Path.of(values.get("--inject")).toAbsolutePath().normalize();
        String ndk=values.getOrDefault("--ndk",environment.get("ANDROID_NDK_HOME"));need(sdk||ndk!=null,"--ndk or ANDROID_NDK_HOME required");
        Map<String,Path> originals=new LinkedHashMap<>();for(String role:QnxLinkInterfaces.ORIGINAL_ROLES)if(values.containsKey("--qnx-"+role))originals.put(role,Path.of(values.get("--qnx-"+role)).toAbsolutePath().normalize());
        need(originals.isEmpty()||originals.size()==4,"All four original library paths required for local verification");
        return new Options(root,ndk==null?null:Path.of(ndk).toAbsolutePath().normalize(),Path.of(values.getOrDefault("--output",root.resolve("build/cluster").toString())).toAbsolutePath().normalize(),sdk,Collections.unmodifiableMap(originals));
    }
    public static void main(String[] args)throws Exception{
        Options options=options(args,System.getenv());
        if(options.sdkOnly()){Path sdk=exportSdk(options.inject(),options.output());System.out.println(I18nResources.canonicalJson(new JSONObject().put("native_sdk",sdk.toString()).put("qnx_executed",false)));return;}
        build(options,System.getenv(),new Runner(options.inject()));
    }
    static final class Runner implements QnxLinkInterfaces.Commands {
        private final Path cwd;
        Runner(Path cwd){this.cwd=cwd;}
        public String run(List<String> command,Map<String,String> environment)throws Exception{
            System.out.println("QNX build: "+String.join(" ",command));
            ProcessBuilder builder=new ProcessBuilder(command).directory(cwd.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT);
            builder.environment().putAll(environment);if(environment.containsKey("CARGO_ENCODED_RUSTFLAGS"))builder.environment().remove("RUSTFLAGS");
            Process process=builder.start();ByteArrayOutputStream capture=new ByteArrayOutputStream();
            try(InputStream stream=process.getInputStream()){byte[] buffer=new byte[8192];for(int n;(n=stream.read(buffer))>=0;){need(capture.size()+n<=16*1024*1024,"Build command output outside bound");capture.write(buffer,0,n);System.out.write(buffer,0,n);}}
            int exit=process.waitFor();need(exit==0,"QNX build command failed: "+command.get(0)+" exit="+exit);return capture.toString(StandardCharsets.UTF_8);
        }
    }
    static Path llvm(Path ndk)throws Exception{
        need(Files.readString(ndk.resolve("source.properties")).contains("Pkg.Revision = "+NDK),"Pinned NDK "+NDK+" required");
        List<Path> candidates=new ArrayList<>();try(Stream<Path> hosts=Files.list(ndk.resolve("toolchains/llvm/prebuilt"))){hosts.map(p->p.resolve("bin/clang")).filter(Files::isRegularFile).forEach(candidates::add);}
        need(candidates.size()==1,"Exactly one host LLVM toolchain required");Path llvm=candidates.get(0).getParent();for(String tool:List.of("clang","clang++","ld.lld","llvm-strip","llvm-readelf"))need(Files.isExecutable(llvm.resolve(tool)),"Missing LLVM executable: "+tool);return llvm;
    }
    public static JSONObject sourceSnapshot(Path root)throws Exception{
        SortedMap<String,Path> paths=new TreeMap<>();
        for(String name:List.of("Cargo.toml","Cargo.lock","shared/src/native_executable_signature.rs","cluster/tools/qnx-link-interface.json"))paths.put(name,root.resolve(name));
        Set<String> suffixes=Set.of("rs","toml","h","c","cpp","S","sh","py","ld");
        for(String directory:List.of("cluster/native","common/contracts","cluster/service","cluster/sdk/include","cluster/tools","build_support"))try(Stream<Path> stream=Files.walk(root.resolve(directory))){stream.filter(Files::isRegularFile).filter(p->{String n=p.getFileName().toString();int at=n.lastIndexOf('.');return at>=0&&suffixes.contains(n.substring(at+1));}).forEach(p->paths.put(root.relativize(p).toString().replace(File.separatorChar,'/'),p));}
        JSONObject snapshot=new JSONObject();for(Map.Entry<String,Path> row:paths.entrySet())if(!PW_SOURCE_HEADERS.stream().anyMatch(name->row.getKey().equals("cluster/sdk/include/"+name)))snapshot.put(row.getKey(),QnxLinkInterfaces.digest(Files.readAllBytes(row.getValue())));return snapshot;
    }
    public static Path exportSdk(Path root,Path out)throws Exception{
        Path sdk=out.resolve("sdk-v3"),include=sdk.resolve("include");Files.createDirectories(include);JSONObject headers=new JSONObject();
        JSONObject sourceHeaders=new JSONObject();
        for(String name:SDK_HEADERS){byte[] data=Files.readAllBytes(root.resolve("cluster/sdk/include").resolve(name));Files.write(include.resolve(name),data);if(PW_SOURCE_HEADERS.contains(name))sourceHeaders.put(name,new JSONObject().put("abi",1).put("bytes",data.length));else headers.put(name,QnxLinkInterfaces.digest(data));}
        I18nResources.writeJson(sdk.resolve("manifest.json"),new JSONObject().put("host_abi",2).put("runtime_abi",2).put("agent_abi",3).put("headers",headers).put("source_headers",sourceHeaders));return sdk;
    }
    static Map<String,byte[]> sourceHeaderBytes(Path include)throws Exception {
        Map<String,byte[]> bytes=new TreeMap<>();for(String name:PW_SOURCE_HEADERS)bytes.put(name,Files.readAllBytes(include.resolve(name)));return bytes;
    }
    static List<String> changedByteSources(Map<String,byte[]> before,Map<String,byte[]> after) {
        Set<String> names=new TreeSet<>(before.keySet());names.addAll(after.keySet());List<String> changed=new ArrayList<>();
        for(String name:names)if(!Arrays.equals(before.get(name),after.get(name)))changed.add(name);return changed;
    }
    static JSONObject byteWitness(Map<String,byte[]> values) {
        JSONObject rows=new JSONObject();values.forEach((name,bytes)->rows.put(name,new JSONObject().put("bytes",bytes.length)));return rows;
    }
    static List<String> command(Path executable,List<String> flags,Object... tail){List<String> result=new ArrayList<>();result.add(executable.toString());result.addAll(flags);for(Object value:tail)result.add(value.toString());return result;}
    static List<String> linkFlags(){return List.of("-m","aarch64elf","--hash-style=gnu","-z","now","--no-rosegment","--build-id=md5","--gc-sections","--no-undefined");}
    static void artifact(JSONObject artifacts,Path path)throws Exception{artifacts.put(path.getFileName().toString(),new JSONObject().put("size",Files.size(path)).put("sha256",QnxLinkInterfaces.digest(Files.readAllBytes(path))).put("unsigned",true));}
    static List<String> changedSources(JSONObject before,JSONObject after){
        Set<String> keys=new TreeSet<>(before.keySet());keys.addAll(after.keySet());
        List<String> changes=new ArrayList<>();for(String key:keys)if(!Objects.equals(before.opt(key),after.opt(key)))changes.add(key);return changes;
    }
    static List<String> objectProbeFlags(List<String> baseline){
        List<String> flags=new ArrayList<>(baseline);flags.remove("-fno-exceptions");flags.add("-fexceptions");return flags;
    }
    static String ehLayout(String source){
        need(source.contains(" note PT_NOTE FLAGS(4);")&&source.contains(" .eh_frame : { *(.eh_frame) } :text"),"QNX EH layout anchors changed");
        return source.replace(" note PT_NOTE FLAGS(4);"," note PT_NOTE FLAGS(4);\n eh PT_GNU_EH_FRAME FLAGS(4);")
            .replace("*(.rodata .rodata.*)","*(.rodata .rodata.* .gcc_except_table .gcc_except_table.*)")
            .replace(" .eh_frame : { *(.eh_frame) } :text"," .eh_frame_hdr : { *(.eh_frame_hdr) } :text :eh\n .eh_frame : { KEEP(*(.eh_frame)) } :text");
    }
    static List<String> rustFlags(Map<String,String> remaps,boolean unwindTables){
        List<String> flags=new ArrayList<>(List.of("-C","relocation-model=pic"));
        remaps.forEach((source,target)->flags.add("--remap-path-prefix="+source+"="+target));
        if(!unwindTables)flags.addAll(List.of("-C","force-unwind-tables=no"));return flags;
    }
    public static JSONObject build(Options options,Map<String,String> environment,QnxLinkInterfaces.Commands commands)throws Exception{
        return build(options,environment,commands,false);
    }
    static JSONObject build(Options options,Map<String,String> environment,QnxLinkInterfaces.Commands commands,boolean daemonUnwindTables)throws Exception{
        Path out=options.output();Files.createDirectories(out);need(!Files.isSymbolicLink(out)&&Files.isDirectory(out),"Owned QNX output directory required");
        Files.deleteIfExists(out.resolve("build-evidence.json"));
        try(OwnedWork work=new OwnedWork(out)){return buildWithin(options,environment,commands,work.path,daemonUnwindTables);}
        catch(Exception | Error failure){try{Files.deleteIfExists(out.resolve("build-evidence.json"));}catch(IOException cleanup){failure.addSuppressed(cleanup);}throw failure;}
    }
    static final class OwnedWork implements AutoCloseable {
        final Path path;
        OwnedWork(Path output)throws IOException{path=Files.createTempDirectory(output,".native-build-");}
        public void close()throws IOException{try(Stream<Path> paths=Files.walk(path)){for(Path file:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}}
    }
    private static JSONObject buildWithin(Options options,Map<String,String> environment,QnxLinkInterfaces.Commands commands,Path work,boolean daemonUnwindTables)throws Exception{
        Path root=options.inject(),out=options.output(),llvm=llvm(options.ndk());need(Files.isDirectory(root.resolve("cluster/native")),"Inject source root required");
        JSONObject trust=new JSONObject();for(String role:TRUST){String path=environment.get("VOBOOST_"+role+"_PUBLIC_KEY_PEM");need(path!=null&&Files.isRegularFile(Path.of(path)),"Explicit product role root required: VOBOOST_"+role+"_PUBLIC_KEY_PEM");trust.put(role,new JSONObject().put("path",path).put("sha256",QnxLinkInterfaces.digest(Files.readAllBytes(Path.of(path)))));}
        JSONObject before=sourceSnapshot(root);Map<String,byte[]> sourceHeadersBefore=sourceHeaderBytes(root.resolve("cluster/sdk/include"));
        Path inventoryPath=root.resolve("cluster/tools/qnx-link-interface.json");JSONObject data=QnxLinkInterfaces.load(inventoryPath);
        if(!options.originals().isEmpty())QnxLinkInterfaces.verifyOriginals(llvm,options.originals(),data,commands);
        JSONObject inputs=new JSONObject();for(String role:QnxLinkInterfaces.ROLES){JSONObject library=data.getJSONObject("libraries").getJSONObject(role),value=new JSONObject().put("soname",library.getString("soname"));if(role.equals("gnu"))value.put("provenance",library.getString("provenance"));else value.put("sha256",library.getString("sha256"));if(options.originals().containsKey(role))value.put("path",options.originals().get(role).toRealPath().toString());inputs.put(role,value);}
        List<Path> libraries=QnxLinkInterfaces.generate(llvm,work,data,commands);
        String sysroot=commands.run(List.of("rustc","+"+RUST,"--print","sysroot"),Map.of()).strip();need(Path.of(sysroot).isAbsolute(),"Pinned Rust compiler sysroot resolution failed");
        Path cargo=Path.of(environment.getOrDefault("CARGO_HOME",Path.of(System.getProperty("user.home"),".cargo").toString())).toAbsolutePath().normalize();
        LinkedHashMap<String,String> remaps=new LinkedHashMap<>();remaps.put(root.toString(),"/src/voboost-inject");remaps.put(cargo.toString(),"/rust/cargo");remaps.put(sysroot,"/rust/toolchain");
        Map<String,String> cargoEnv=new HashMap<>(environment);cargoEnv.remove("RUSTFLAGS");cargoEnv.put("RUSTC_BOOTSTRAP","1");cargoEnv.put("CARGO_TARGET_DIR",root.resolve("target").toString());
        cargoEnv.put("CARGO_ENCODED_RUSTFLAGS",String.join("\u001f",rustFlags(remaps,true)));
        List<String> rustCommand=List.of("cargo","+"+RUST,"build","--release","--offline","--locked","-p","voboost-cluster-native","--target",TARGET,"-Zbuild-std=core,alloc","-Zbuild-std-features=compiler-builtins-mem");
        commands.run(rustCommand,cargoEnv);
        Path archive=root.resolve("target/"+TARGET+"/release/libvoboost_cluster_native.a");need(Files.isRegularFile(archive),"Native Cargo archive missing");
        Path start=work.resolve("start.o"),preload=work.resolve("preload.o"),systemLocale=work.resolve("system-locale.o"),localeObserver=work.resolve("locale-observer.o");
        commands.run(command(llvm.resolve("clang"),COMMON,"-c",root.resolve("cluster/service/start.S"),"-o",start),Map.of());
        List<String> cppFlags=new ArrayList<>(COMMON);cppFlags.addAll(CPP);cppFlags.addAll(List.of("-I",root.resolve("cluster/sdk/include").toString()));
        // Approved baseline only. No translation bridge/gateway object stage is linked here.
        for(Path[] pair:List.of(new Path[]{root.resolve("cluster/service/preload.cpp"),preload},new Path[]{root.resolve("cluster/service/system_locale_state.cpp"),systemLocale},new Path[]{root.resolve("cluster/service/locale_observer.cpp"),localeObserver}))commands.run(command(llvm.resolve("clang++"),cppFlags,"-c",pair[0],"-o",pair[1]),Map.of());
        Path objectProbe=work.resolve("locale-object-probe.o");
        List<String> probeFlags=objectProbeFlags(cppFlags);
        commands.run(command(llvm.resolve("clang++"),probeFlags,"-c",root.resolve("cluster/service/locale_object_probe.cpp"),"-o",objectProbe),Map.of());
        Path uiDispatch=work.resolve("ui-dispatch.o");
        commands.run(command(llvm.resolve("clang++"),probeFlags,"-c",
                root.resolve("cluster/service/ui_dispatch.cpp"),"-o",uiDispatch),Map.of());
        Path layout=work.resolve("implant-eh.ld");Files.writeString(layout,ehLayout(Files.readString(root.resolve("cluster/service/implant.ld"))));
        Path exports=work.resolve("implant-exports.map");Files.writeString(exports,QnxProductExports.versionScript());
        Path main=work.resolve("voboost-cluster-daemon.o"),daemon=out.resolve("voboost-cluster-daemon"),implant=out.resolve("libvoboost-cluster-inject.so");
        commands.run(command(llvm.resolve("clang"),COMMON,"-c",root.resolve("cluster/service/main.c"),"-o",main),Map.of());
        List<String> implantCommand=command(llvm.resolve("ld.lld"),linkFlags(),"--eh-frame-hdr","--version-script="+exports,"-T",layout,"-shared","-Bsymbolic","-soname",implant.getFileName(),preload,localeObserver,systemLocale,objectProbe,uiDispatch,archive);for(Path lib:libraries)implantCommand.add(lib.toString());implantCommand.add(work.resolve("gnu-interface.so").toString());implantCommand.addAll(List.of("-o",implant.toString()));commands.run(implantCommand,Map.of());commands.run(List.of(llvm.resolve("llvm-strip").toString(),"--strip-unneeded",implant.toString()),Map.of());
        // Keep the implant Rust archive and C++ exception paths at the target unwind default.
        // Only the standalone aborting daemon uses the second archive build in the shared target.
        if(!daemonUnwindTables){cargoEnv.put("CARGO_ENCODED_RUSTFLAGS",String.join("\u001f",rustFlags(remaps,false)));commands.run(rustCommand,cargoEnv);}
        List<String> daemonCommand=command(llvm.resolve("ld.lld"),linkFlags(),"-pie","-e","_start","--dynamic-linker=/usr/lib/ldqnx-64.so.2",start,main,archive);for(Path lib:libraries)daemonCommand.add(lib.toString());daemonCommand.addAll(List.of("-o",daemon.toString()));commands.run(daemonCommand,Map.of());commands.run(List.of(llvm.resolve("llvm-strip").toString(),"--strip-unneeded",daemon.toString()),Map.of());
        QnxLayoutValidator.validate(Files.readAllBytes(implant),true);QnxProductExports.verify(llvm,implant,commands);QnxLinkInterfaces.verifyProducts(llvm,out,data,root,commands);
        Path startup=out.resolve("voboost-cluster-startup.sh");Files.copy(root.resolve("cluster/service/startup.sh"),startup,StandardCopyOption.REPLACE_EXISTING);
        JSONObject artifacts=new JSONObject();for(Path path:List.of(daemon,implant,startup))artifact(artifacts,path);
        Path sdk=exportSdk(root,out);List<String> forbidden=new ArrayList<>(remaps.keySet());forbidden.addAll(List.of("/Users/","/private/var/folders/","/tmp/voboost-","voboost-native-role-keys-"));
        for(String name:artifacts.keySet()){String binary=new String(Files.readAllBytes(out.resolve(name)),StandardCharsets.ISO_8859_1);for(String path:forbidden)need(!binary.contains(path),"Native product embeds host path material: "+name);}
        List<String> changed=changedSources(before,sourceSnapshot(root));need(changed.isEmpty(),"Native source changed during artifact build: "+changed);
        need(changedByteSources(sourceHeadersBefore,sourceHeaderBytes(root.resolve("cluster/sdk/include"))).isEmpty(),"SDK source header bytes changed during artifact build");
        JSONObject evidence=new JSONObject().put("sourceHeaders",byteWitness(sourceHeadersBefore)).put("schemaVersion",1).put("productComplete",true).put("missingImplementations",new JSONArray()).put("unverified",new JSONArray(List.of("native-startup-tls-ui","native-removal-final-absence")))
            .put("nativeRemoval","reload-required-retains-resident-files").put("qnxExecuted",false).put("sdpUsed",false).put("rust",RUST).put("rustBootstrap",true).put("target",TARGET)
            .put("linkRecipe","guest29-gnu-now-no-rosegment-daemon-qnx-stack-note-implant-two-load-relro-64k-gnu-eh-readonly-object-probe").put("pathRemaps",new JSONObject(remaps)).put("hostPathCheck",true).put("inputs",inputs).put("trustRoots",trust).put("sources",before).put("artifacts",artifacts).put("sdk",sdk.toString())
            .put("linkInterface",new JSONObject().put("sha256",QnxLinkInterfaces.digest(Files.readAllBytes(inventoryPath))).put("mode",options.originals().isEmpty()?"audited-metadata":"verified-originals").put("runtimeExecuted",false)).put("daemonUnwindTables",daemonUnwindTables).put("implantUnwindTables",true).put("implantExports",new JSONArray(QnxProductExports.names())).put("builder","java-baseline");
        I18nResources.writeJson(out.resolve("build-evidence.json"),evidence);System.out.println(I18nResources.canonicalJson(new JSONObject().put("output",out.toString()).put("productComplete",true).put("missingImplementations",new JSONArray()).put("artifacts",artifacts)));return evidence;
    }
}
