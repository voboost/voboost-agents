package ru.voboost.qnx;

import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import org.json.*;
import ru.voboost.i18n.I18nResources;

/** Cross-builds existing Runtime2/Agent3 font artifacts, never executes QNX. */
public final class QnxRuntimeBuild {
    private QnxRuntimeBuild(){}
    public record Options(Path agents,Path sdk,Path sourceSdk,Path ndk,Path output){}
    public static Options options(String[] args){
        Map<String,String> values=new HashMap<>();
        for(int i=0;i<args.length;i++){
            String key=args[i];need(Set.of("--agents","--sdk","--source-sdk","--ndk","--output").contains(key)&&i+1<args.length,"Unknown/incomplete runtime build argument");
            need(values.putIfAbsent(key,args[++i])==null,"Duplicate runtime build argument");
        }
        need(values.keySet().equals(Set.of("--agents","--sdk","--source-sdk","--ndk","--output")),"Runtime build requires agents/sdk/source-sdk/ndk/output");
        return new Options(path(values.get("--agents")),path(values.get("--sdk")),path(values.get("--source-sdk")),path(values.get("--ndk")),path(values.get("--output")));
    }
    static Path path(String value){return Path.of(value).toAbsolutePath().normalize();}
    static void need(boolean condition,String message){if(!condition)throw new IllegalArgumentException(message);}
    static void validateDescriptor(JSONObject descriptor){
        Map<String,Object> expected=Map.of("id","font-cyrillic","domain","cluster","platform","qnx","processes",List.of("gauge"),"entryAbi","voboost-agent3-v1","entry","vbc_native_agent_v3","file","libagent-font-cyrillic.so");
        need(descriptor.toMap().equals(expected),"Unsupported native font descriptor");
    }
    static final Set<String> LEGACY_HEADERS=Set.of("voboost_cluster_v2.h","voboost_cluster_agent_v3.h","voboost_font_loader_v1.h");
    static final Set<String> SOURCE_HEADERS=Set.of("voboost_locale_host_v1.h","voboost_locale_object_host_v1.h","voboost_pw_live_host_v1.h","voboost_pw_storage_host_v1.h","voboost_gnu_exception_host_v1.h");
    static void validateSdk(Path agents,Path sdk,Path sourceSdk)throws Exception{
        JSONObject lock=new JSONObject(Files.readString(agents.resolve("src/main/cpp/runtime-cluster/sdk-v3.lock.json")));
        need(lock.getInt("host_abi")==2&&lock.getInt("runtime_abi")==2&&lock.getInt("agent_abi")==3,"Runtime SDK ABI");
        Map<String,byte[]> actual=new TreeMap<>(),source=new TreeMap<>();
        for(String name:QnxProductBuild.SDK_HEADERS)actual.put(name,Files.readAllBytes(sdk.resolve("include").resolve(name)));
        for(String name:SOURCE_HEADERS)source.put(name,Files.readAllBytes(sourceSdk.resolve("include").resolve(name)));
        validateSdkHeaderBytes(lock,actual,source);
    }
    static void validateSdkHeaderBytes(JSONObject lock,Map<String,byte[]> actual,Map<String,byte[]> source)throws Exception{
        JSONObject legacy=lock.getJSONObject("headers"),contracts=lock.getJSONObject("source_headers");
        need(legacy.keySet().equals(LEGACY_HEADERS)&&contracts.keySet().equals(SOURCE_HEADERS)&&actual.keySet().equals(Set.copyOf(QnxProductBuild.SDK_HEADERS))&&source.keySet().equals(SOURCE_HEADERS),"Runtime SDK header inventory");
        // Preserve only the pre-existing three source pins; new APIs never use digests.
        for(String name:new TreeSet<>(LEGACY_HEADERS))need(QnxLinkInterfaces.digest(actual.get(name)).equals(legacy.getString(name)),"SDK source header identity mismatch: "+name);
        for(String name:new TreeSet<>(SOURCE_HEADERS)){
            JSONObject contract=contracts.getJSONObject(name);need(contract.keySet().equals(Set.of("abi"))&&contract.getInt("abi")==1,"SDK source ABI contract: "+name);
            need(Arrays.equals(actual.get(name),source.get(name)),"SDK source bytes mismatch: "+name);
            validateSourceHeader(name,actual.get(name));
        }
    }
    static void validateSourceHeader(String name,byte[] bytes){
        String source=new String(bytes,java.nio.charset.StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/","").replaceAll("(?m)//.*$","");
        String compact=source.replaceAll("\\s+","");
        if(name.equals("voboost_locale_host_v1.h")){
            need(java.util.regex.Pattern.compile("(?m)^\\s*#\\s*define\\s+VBC_LOCALE_HOST_ABI_V1\\s+1[uU]?\\s*$").matcher(source).find(),"SDK source ABI macro: "+name);
            need(compact.contains("typedefenum{VBC_LOCALE_GAUGE=1,VBC_LOCALE_POINT=2,VBC_LOCALE_LIGHT=3,VBC_LOCALE_IGNOFF=4}VbcLocaleOwnerV1;"),"SDK owner codes: "+name);
            need(compact.contains("typedefenum{VBC_LOCALE_OK=0,VBC_LOCALE_UNSUPPORTED=1,VBC_LOCALE_WAITING_UI=2,VBC_LOCALE_READBACK_FAILED=3,VBC_LOCALE_WAITING_IDENTITY=4}VbcLocaleResultV1;"),"SDK result codes: "+name);
            need(compact.contains("enum{VBC_LOCALE_CAN_OBSERVE=1u};"),"SDK observation capability: "+name);
            need(compact.contains("#defineVBC_LOCALE_NAME_BYTES32u")&&compact.contains("typedefstruct{uint32_tsize,owner,capabilities;uint64_tscreen_identity;charlocale[VBC_LOCALE_NAME_BYTES];}VbcLocaleObservationV1;"),"SDK observation layout: "+name);
            need(compact.contains("typedefstruct{uint32_tabi,size;VbcLocaleResultV1(*observe)(VbcLocaleOwnerV1owner,VbcLocaleObservationV1*out);VbcLocaleResultV1(*prepare)(VbcLocaleOwnerV1owner);}VbcLocaleHostV1;")&&compact.contains("typedefconstVbcLocaleHostV1*(*VbcLocaleHostEntryV1)(void);"),"SDK host method layout: "+name);
        }else if(name.equals("voboost_pw_live_host_v1.h")) {
            sourceMacro(source,"VBC_PW_LIVE_HOST_ABI","1u");sourceMacro(source,"VBC_PW_LIVE_HOST_PATH","\"voboost.pw.live.v1\"");sourceMacro(source,"VBC_PW_LIVE_HOST_SYMBOL","\"snapshot\"");
            need(compact.contains("typedefstruct{uint32_tsize,abi;uint64_tconfig_revision,endpoint_identity,lifecycle_generation,document_generation,observation_sequence;uint32_tenabled,desired_disabled,actual,remaining_ms;}VbcPwLiveHostV1;")&&compact.contains("typedefint(*VbcPwLiveSnapshotV1)(VbcPwLiveHostV1*);"),"SDK PW live record/signature");
        }else if(name.equals("voboost_pw_storage_host_v1.h")) {
            sourceMacro(source,"VBC_PW_STORAGE_HOST_ABI","1u");sourceMacro(source,"VBC_PW_STORAGE_HOST_PATH","\"voboost.pw.storage.v1\"");
            need(compact.contains("typedefstruct{uint32_tkind,bytes,offset;}VbcPwStorageFieldV1;")&&compact.contains("typedefstruct{uint32_tsize,abi;int(*query)(constchar*type,constchar*path,VbcPwStorageFieldV1*out);}VbcPwStorageHostV1;")&&compact.contains("typedefconstVbcPwStorageHostV1*(*VbcPwStorageFactoryV1)(void);"),"SDK PW storage layout/signature");
        }else if(name.equals("voboost_gnu_exception_host_v1.h")) {
            sourceMacro(source,"VBC_GNU_EXCEPTION_HOST_PATH","\"voboost.gnu.exceptions.v1\"");sourceMacro(source,"VBC_GNU_EXCEPTION_HOST_SYMBOL","\"resume\"");
        }else{
            need(name.equals("voboost_locale_object_host_v1.h"),"Unknown SDK source contract");
            need(java.util.regex.Pattern.compile("(?m)^\\s*#\\s*define\\s+VBC_LOCALE_OBJECT_HOST_ABI_V1\\s+1[uU]?\\s*$").matcher(source).find(),"SDK source ABI macro: "+name);
            need(compact.contains("typedefenum{VBC_LOCALE_SCREEN_OBJECT=1,VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT=2}VbcLocaleObjectKindV1;"),"SDK object kind contract: "+name);
            need(compact.contains("typedefstruct{uint32_tabi,size;void*(*property_object)(VbcLocaleObjectKindV1,void*pinned_object);constvoid*(*property_descriptor)(VbcLocaleObjectKindV1);int(*prepare_current)(void);uint32_t(*current_owner)(void);int(*ui_ready)(void);}VbcLocaleObjectHostV1;")&&compact.contains("typedefconstVbcLocaleObjectHostV1*(*VbcLocaleObjectHostEntryV1)(void);"),"SDK object method layout: "+name);
        }
    }

    private static void sourceMacro(String source,String macro,String value) {
        need(java.util.regex.Pattern.compile("(?m)^\s*#\s*define\s+"+java.util.regex.Pattern.quote(macro)+"\s+"+java.util.regex.Pattern.quote(value)+"\s*$").matcher(source).find(),"SDK source macro: "+macro);
    }

    public static List<String> compileCommand(Path llvm,Options options,Path source,Path object){
        List<String> command=new ArrayList<>(List.of(llvm.resolve("clang").toString(),"-target","aarch64-unknown-qnx7.0.0","-ffreestanding","-fPIC","-fno-stack-protector","-fno-builtin","-O2","-Wall","-Wextra","-Werror","-I",options.sdk().resolve("include").toString(),"-I",options.agents().resolve("src/main/cpp/runtime-cluster/include").toString()));
        command.addAll(source.toString().endsWith(".c")?List.of("-std=c11"):List.of("-std=c++17","-fno-exceptions","-fno-rtti"));
        command.addAll(List.of("-c",source.toString(),"-o",object.toString()));return command;
    }
    public static List<String> linkCommand(Path llvm,String name,List<Path> objects,Path layout,Path output){
        List<String> command=new ArrayList<>(List.of(llvm.resolve("ld.lld").toString(),"-shared","-nostdlib","-z","now","-Bsymbolic","--no-undefined","--strip-all","-T",layout.toString(),"-soname",name));
        for(Path object:objects)command.add(object.toString());command.addAll(List.of("-o",output.toString()));return command;
    }
    public static JSONObject build(Options options,QnxLinkInterfaces.Commands runner)throws Exception{
        Path agents=options.agents(),out=options.output();
        need(out.startsWith(agents.resolve("build"))&&!out.equals(agents.resolve("build")),"Runtime output outside owned build");
        for(Path parent=out;parent!=null&&parent.startsWith(agents.resolve("build"));parent=parent.getParent())need(!Files.isSymbolicLink(parent),"Runtime output symlink");
        validateDescriptor(new JSONObject(Files.readString(agents.resolve("src/main/cpp/agents/font/cyrillic/agent.json"))));validateSdk(agents,options.sdk(),options.sourceSdk());
        Path llvm=QnxProductBuild.llvm(options.ndk());Files.createDirectories(out);
        LinkedHashMap<String,List<Path>> modules=new LinkedHashMap<>();modules.put("libvoboost-runtime-cluster.so",List.of(agents.resolve("src/main/cpp/runtime-cluster/src/product.cpp")));
        List<Path> font=new ArrayList<>();try(Stream<Path> paths=Files.list(agents.resolve("src/main/cpp/agents/font/cyrillic/src"))){paths.filter(p->p.getFileName().toString().endsWith(".c")).sorted().forEach(font::add);}font.add(agents.resolve("src/main/cpp/agents/font/cyrillic/src/agent.cpp"));modules.put("libagent-font-cyrillic.so",font);
        Path layout=options.sourceSdk().getParent().resolve("service/implant.ld");
        byte[] layoutBytes=Files.readAllBytes(layout);
        JSONObject digests=new JSONObject();Path receipt=out.resolve("bundle.json");Files.deleteIfExists(receipt);
        for(Map.Entry<String,List<Path>> module:modules.entrySet()){
            List<Path> objects=new ArrayList<>();Path artifact=out.resolve(module.getKey());Files.deleteIfExists(artifact);
            try{
                for(Path source:module.getValue()){
                    String stem=source.getFileName().toString().replaceFirst("\\.[^.]+$","");Path object=out.resolve(module.getKey()+"-"+stem+".o");objects.add(object);
                    runner.run(compileCommand(llvm,options,source,object),Map.of());
                }
                runner.run(linkCommand(llvm,module.getKey(),objects,layout,artifact),Map.of());
                need(Files.isRegularFile(artifact)&&Files.size(artifact)>0,"Runtime build artifact missing");
                need(Arrays.equals(layoutBytes,Files.readAllBytes(layout)),"Runtime linker layout changed during build");
                QnxLayoutValidator.validate(Files.readAllBytes(artifact),false,QnxLayoutValidator.Profile.RuntimeModule);
                digests.put(module.getKey(),QnxLinkInterfaces.digest(Files.readAllBytes(artifact)));
            }catch(Exception error){Files.deleteIfExists(artifact);throw error;}
            finally{for(Path object:objects)Files.deleteIfExists(object);}
        }
        JSONObject document=new JSONObject().put("runtime_abi",2).put("agent_abi",3).put("qnx_executed",false).put("sha256",digests);
        I18nResources.writeJson(receipt,document);return document;
    }
    public static void main(String[] args)throws Exception{
        Options options=options(args);JSONObject receipt=build(options,new QnxProductBuild.Runner(options.agents()));
        System.out.println(I18nResources.canonicalJson(new JSONObject().put("output",options.output().toString()).put("sha256",receipt.getJSONObject("sha256")).put("qnx_executed",false)));
    }
}
