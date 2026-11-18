package ru.voboost.qnx;

import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import org.json.*;
import ru.voboost.i18n.I18nNativeModuleBuild;
import ru.voboost.i18n.I18nResources;

/** Production source build of the inert Agent3 locale module; no runtime admission. */
public final class QnxNativeModuleBuild {
    private QnxNativeModuleBuild(){}
    public record Options(Path agents,Path inject,Path sdk,Path ndk,Path output){}
    public static Options options(String[] args){
        Map<String,String> values=new HashMap<>();Set<String> keys=Set.of("--agents","--inject","--sdk","--ndk","--output");
        for(int i=0;i<args.length;i++){String key=args[i];need(keys.contains(key)&&i+1<args.length,"Unknown/incomplete native module argument");need(values.putIfAbsent(key,args[++i])==null,"Duplicate native module argument");}
        need(values.keySet().equals(keys),"Native module requires agents/inject/sdk/ndk/output");
        return new Options(path(values.get("--agents")),path(values.get("--inject")),path(values.get("--sdk")),path(values.get("--ndk")),path(values.get("--output")));
    }
    static Path path(String text){return Path.of(text).toAbsolutePath().normalize();}
    static void need(boolean value,String message){if(!value)throw new IllegalArgumentException(message);}
    static List<String> validateDescriptor(JSONObject value){
        need(value.keySet().equals(Set.of("id","domain","platform","processes","entryAbi","entry","file")),"Native locale descriptor fields");
        need(value.getString("id").equals("i18n-ru")&&value.getString("domain").equals("cluster")&&value.getString("platform").equals("qnx")&&value.getString("entryAbi").equals("voboost-agent3-v1")&&value.getString("entry").equals("vbc_native_agent_v3")&&value.getString("file").equals("libagent-i18n-ru.so"),"Native locale descriptor identity");
        JSONArray array=value.getJSONArray("processes");need(array.length()>=1&&array.length()<=3,"Native locale descriptor process count");
        List<String> processes=new ArrayList<>();for(int i=0;i<array.length();i++){Object item=array.get(i);need(item instanceof String&&Set.of("gauge","point","light").contains(item)&&!processes.contains(item),"Native locale descriptor process");processes.add((String)item);}return processes;
    }
    static JSONObject sources(Options options)throws Exception{
        JSONObject result=new JSONObject();
        result.put("src/main/cpp/agents/i18n/ru/agent.json",QnxLinkInterfaces.digest(Files.readAllBytes(options.agents().resolve("src/main/cpp/agents/i18n/ru/agent.json"))));
        try(Stream<Path> files=Files.walk(options.agents().resolve("src/main/cpp/agents/i18n/ru/src"))){for(Path file:files.filter(Files::isRegularFile).sorted().toList())result.put(options.agents().relativize(file).toString(),QnxLinkInterfaces.digest(Files.readAllBytes(file)));}
        for(String name:QnxProductBuild.SDK_HEADERS)if(!QnxProductBuild.PW_SOURCE_HEADERS.contains(name))result.put("sdk/"+name,QnxLinkInterfaces.digest(Files.readAllBytes(options.sdk().resolve("include").resolve(name))));
        for(String name:List.of("cluster/service/implant.ld","cluster/tools/qnx-link-interface.json"))result.put(name,QnxLinkInterfaces.digest(Files.readAllBytes(options.inject().resolve(name))));return result;
    }
    static JSONObject validateImports(QnxLinkInterfaces.Inspection actual,JSONObject metadata){
        Set<String> allowed=Set.of("libc.so.4","libstdc++.so.6");need(allowed.containsAll(actual.needed()),"Unexpected native module dependency");
        for(String symbol:actual.symbols().keySet()){JSONObject item=actual.symbols().getJSONObject(symbol);need(item.getBoolean("defined")||!"WEAK".equals(item.getString("binding")),"Unproved weak native module import: "+symbol);}
        JSONObject imports=QnxLinkInterfaces.imports(actual);
        for(String symbol:imports.keySet()){
            boolean provided=false;
            for(String role:List.of("libc","gnu")){
                JSONObject library=metadata.getJSONObject("libraries").getJSONObject(role),symbols=library.getJSONObject("symbols");
                if(actual.needed().contains(library.getString("soname"))&&symbols.has(symbol)&&symbols.getJSONObject(symbol).getString("type").equals(imports.getJSONObject(symbol).getString("type")))provided=true;
            }
            need(provided,"Unproved native module import: "+symbol);
        }
        return imports;
    }
    public static JSONObject build(Options options)throws Exception{
        Path out=options.output(),owned=options.agents().resolve("build"),artifact=out.resolve("libagent-i18n-ru.so"),receipt=out.resolve("i18n-native-build.json");
        need(out.startsWith(owned)&&!out.equals(owned),"Native module output outside owned build");
        for(Path parent=out;parent!=null&&parent.startsWith(owned);parent=parent.getParent())need(!Files.isSymbolicLink(parent),"Native module output symlink");
        Files.createDirectories(out);Files.deleteIfExists(receipt);Files.deleteIfExists(artifact);
        List<String> processes=validateDescriptor(new JSONObject(Files.readString(options.agents().resolve("src/main/cpp/agents/i18n/ru/agent.json"))));
        QnxRuntimeBuild.validateSdk(options.agents(),options.sdk(),options.inject().resolve("cluster/sdk"));Path llvm=QnxProductBuild.llvm(options.ndk());
        Map<String,byte[]> sourceHeadersBefore=QnxProductBuild.sourceHeaderBytes(options.sdk().resolve("include"));
        JSONObject before=sources(options),metadata=QnxLinkInterfaces.load(options.inject().resolve("cluster/tools/qnx-link-interface.json"));
        QnxProductBuild.Runner runner=new QnxProductBuild.Runner(options.agents());
        try(QnxProductBuild.OwnedWork work=new QnxProductBuild.OwnedWork(out)){
            QnxLinkInterfaces.generate(llvm,work.path,metadata,runner);
            Path layout=work.path.resolve("agent-eh.ld");Files.writeString(layout,QnxProductBuild.ehLayout(Files.readString(options.inject().resolve("cluster/service/implant.ld"))));
            I18nNativeModuleBuild.main(new String[]{options.agents().toString(),options.inject().toString(),llvm.toString(),options.sdk().resolve("include").toString(),work.path.resolve("gnu-interface.so").toString(),work.path.resolve("libc-interface.so").toString(),layout.toString(),out.toString()});
            QnxLayoutValidator.validate(Files.readAllBytes(artifact),true,QnxLayoutValidator.Profile.AgentModule);
            QnxLinkInterfaces.Inspection actual=QnxLinkInterfaces.inspect(llvm,artifact,runner,null);
            need("libagent-i18n-ru.so".equals(actual.soname())&&!actual.copyRelocations(),"Native module identity/COPY relocation");
            JSONObject imports=validateImports(actual,metadata);
            List<String> drift=QnxProductBuild.changedSources(before,sources(options));need(drift.isEmpty(),"Native module sources changed: "+drift);
            need(QnxProductBuild.changedByteSources(sourceHeadersBefore,QnxProductBuild.sourceHeaderBytes(options.sdk().resolve("include"))).isEmpty(),"Native module SDK source header bytes changed");
            JSONObject result=new JSONObject().put("sourceHeaders",QnxProductBuild.byteWitness(sourceHeadersBefore)).put("schemaVersion",1).put("processes",new JSONArray(processes)).put("artifact",artifact.getFileName().toString()).put("bytes",Files.size(artifact)).put("sha256",QnxLinkInterfaces.digest(Files.readAllBytes(artifact))).put("sources",before).put("cppSources",new JSONArray(I18nNativeModuleBuild.CPP_SOURCES)).put("assemblySources",new JSONArray(I18nNativeModuleBuild.ASM_SOURCES)).put("needed",new JSONArray(actual.needed())).put("imports",imports).put("runtimeEvidence","NOT_RUN").put("catalogAdmission",false);
            I18nResources.writeJson(receipt,result);return result;
        }catch(Exception|Error failure){Files.deleteIfExists(receipt);Files.deleteIfExists(artifact);throw failure;}
    }
    public static void main(String[] args)throws Exception{System.out.println(I18nResources.canonicalJson(build(options(args))));}
}
