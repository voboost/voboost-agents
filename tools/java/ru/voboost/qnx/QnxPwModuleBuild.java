package ru.voboost.qnx;

import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import ru.voboost.i18n.I18nNativeModuleBuild;
import ru.voboost.i18n.I18nResources;

/** Builds only an inert PW visual module; catalog admission/activation remains separate. */
public final class QnxPwModuleBuild {
    static final String ARTIFACT="libagent-vehicle-drive-pedestrian-warning.so",RECEIPT="pw-native-build.json";
    private QnxPwModuleBuild(){}
    static Map<String,byte[]> sources(QnxNativeModuleBuild.Options options)throws Exception {
        Path source=options.agents().resolve("src/main/cpp/agents/vehicle/drive/pedestrianwarning/src");Map<String,byte[]> result=new TreeMap<>();
        List<Path> files=new ArrayList<>();for(String name:I18nNativeModuleBuild.PW_CPP_SOURCES)files.add(source.resolve(name+".cpp"));
        for(String name:I18nNativeModuleBuild.PW_ASM_SOURCES)files.add(source.resolve(name+".S"));
        try(var headers=Files.list(source)){headers.filter(p->p.getFileName().toString().endsWith(".h")).sorted().forEach(files::add);}
        for(Path file:files)put(result,"src/main/cpp/agents/vehicle/drive/pedestrianwarning/src/"+file.getFileName(),file);
        for(String name:QnxProductBuild.SDK_HEADERS)put(result,"sdk/"+name,options.sdk().resolve("include").resolve(name));
        for(String name:QnxRuntimeBuild.SOURCE_HEADERS)put(result,"canonical-sdk/"+name,options.inject().resolve("cluster/sdk/include").resolve(name));
        for(String name:List.of("cluster/service/implant.ld","cluster/tools/qnx-link-interface.json"))put(result,name,options.inject().resolve(name));
        return result;
    }
    private static void put(Map<String,byte[]> values,String name,Path file)throws Exception {
        QnxNativeModuleBuild.need(values.size()<128&&Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS),"PW source input identity/count");
        try(InputStream input=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes=input.readNBytes(1024*1024+1);QnxNativeModuleBuild.need(bytes.length<=1024*1024,"PW source input byte bound");
            QnxNativeModuleBuild.need(values.putIfAbsent(name,bytes)==null,"Duplicate PW source input");
        }
    }
    static void validateExports(QnxLinkInterfaces.Inspection actual) {
        Set<String> defined=new TreeSet<>();
        for(String name:actual.symbols().keySet())if(actual.symbols().getJSONObject(name).getBoolean("defined"))defined.add(name);
        QnxNativeModuleBuild.need(defined.equals(Set.of("vbc_native_agent_v3")),"PW module must export only Agent3 entry");
        JSONObject entry=actual.symbols().getJSONObject("vbc_native_agent_v3");
        QnxNativeModuleBuild.need("FUNC".equals(entry.getString("type"))&&"GLOBAL".equals(entry.getString("binding"))&&"DEFAULT".equals(entry.getString("visibility")),"PW Agent3 export type/binding");
    }
    public static JSONObject build(QnxNativeModuleBuild.Options options)throws Exception {
        Path out=options.output(),owned=options.agents().resolve("build"),artifact=out.resolve(ARTIFACT),receipt=out.resolve(RECEIPT);
        QnxNativeModuleBuild.need(out.startsWith(owned)&&!out.equals(owned),"PW output outside owned build");
        for(Path parent=out;parent!=null&&parent.startsWith(owned);parent=parent.getParent())QnxNativeModuleBuild.need(!Files.isSymbolicLink(parent),"PW output symlink");
        Files.createDirectories(out);Files.deleteIfExists(receipt);Files.deleteIfExists(artifact);
        try {
            QnxRuntimeBuild.validateSdk(options.agents(),options.sdk(),options.inject().resolve("cluster/sdk"));
            Path llvm=QnxProductBuild.llvm(options.ndk());Map<String,byte[]> before=sources(options);
            JSONObject metadata=QnxLinkInterfaces.load(options.inject().resolve("cluster/tools/qnx-link-interface.json"));
            QnxProductBuild.Runner runner=new QnxProductBuild.Runner(options.agents());
            try(QnxProductBuild.OwnedWork work=new QnxProductBuild.OwnedWork(out)) {
                QnxLinkInterfaces.generate(llvm,work.path,metadata,runner);
                Path layout=work.path.resolve("pw-agent-eh.ld");Files.writeString(layout,QnxProductBuild.ehLayout(Files.readString(options.inject().resolve("cluster/service/implant.ld"))));
                Files.writeString(layout.resolveSibling("pw-agent-exports.map"),"{ global: vbc_native_agent_v3; local: *; };"+System.lineSeparator());
                I18nNativeModuleBuild.buildPw(new String[]{options.agents().toString(),options.inject().toString(),llvm.toString(),options.sdk().resolve("include").toString(),work.path.resolve("gnu-interface.so").toString(),work.path.resolve("libc-interface.so").toString(),layout.toString(),out.toString()});
                QnxLayoutValidator.validate(Files.readAllBytes(artifact),true,QnxLayoutValidator.Profile.AgentModule);
                QnxLinkInterfaces.Inspection actual=QnxLinkInterfaces.inspect(llvm,artifact,runner,null);
                QnxNativeModuleBuild.need(ARTIFACT.equals(actual.soname())&&!actual.copyRelocations(),"PW module SONAME/COPY relocation");
                JSONObject imports=QnxNativeModuleBuild.validateImports(actual,metadata);validateExports(actual);
                List<String> drift=QnxProductBuild.changedByteSources(before,sources(options));QnxNativeModuleBuild.need(drift.isEmpty(),"PW sources changed during build: "+drift);
                JSONObject result=new JSONObject().put("schemaVersion",1).put("owner","vehicle-drive-pedestrian-warning").put("process","light").put("entryAbi","voboost-agent3-v1").put("artifact",ARTIFACT).put("bytes",Files.size(artifact)).put("sources",QnxProductBuild.byteWitness(before))
                    .put("cppSources",new JSONArray(I18nNativeModuleBuild.PW_CPP_SOURCES)).put("assemblySources",new JSONArray(I18nNativeModuleBuild.PW_ASM_SOURCES)).put("needed",new JSONArray(actual.needed())).put("imports",imports).put("runtimeEvidence","NOT_RUN").put("catalogAdmission",false).put("activation","UNAPPLIED");
                I18nResources.writeJson(receipt,result);return result;
            }
        } catch(Exception|Error failure) {
            try{Files.deleteIfExists(receipt);Files.deleteIfExists(artifact);}catch(Exception cleanup){failure.addSuppressed(cleanup);}throw failure;
        }
    }
    public static void main(String[] args)throws Exception {System.out.println(I18nResources.canonicalJson(build(QnxNativeModuleBuild.options(args))));}
}
