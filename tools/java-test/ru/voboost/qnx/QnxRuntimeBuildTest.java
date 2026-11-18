package ru.voboost.qnx;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.Test;
class QnxRuntimeBuildTest {
    static Path agents(){return Path.of(System.getProperty("i18n.projectDirectory",".")).toAbsolutePath().normalize();}
    @Test
    void runtimeAndI18nBuildsUseTheSameSelectedNdk() throws Exception {
        String build = Files.readString(agents().resolve("build.gradle.kts"));
        String runtime = build.substring(build.indexOf("val buildNativeCluster ="),
                build.indexOf("val nativeHostGates ="));
        String i18n = build.substring(build.indexOf("val i18nLlvmBin ="),
                build.indexOf("val testI18nNativeSources ="));
        assertTrue(runtime.contains("\"--ndk\", androidNdkDirectory.get()"));
        assertTrue(i18n.contains("val ndk = androidNdkDirectory.get()"));
        assertFalse(runtime.contains("$sdkDir/ndk/"));
        assertFalse(i18n.contains("$sdkDir/ndk/"));
        assertTrue(Files.isRegularFile(Path.of(System.getProperty("voboost.ndkDirectory"))
                .resolve("source.properties")));
    }

    @Test void strictArgumentsRejectUnknownMissingAndDuplicate(){
        for(String[] bad:List.of(new String[]{"--sdk"},new String[]{"--bad","x"},new String[]{"--agents","x","--agents","y"}))assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.options(bad));
    }
    @Test void pathsRetainSpacesWithoutShellSplitting(){var o=QnxRuntimeBuild.options(new String[]{"--agents","/some root","--sdk","/sdk dir","--source-sdk","/other repository/canonical sdk","--ndk","/ndk dir","--output","/some root/build/native"});assertEquals("/sdk dir",o.sdk().toString());assertEquals("/other repository/canonical sdk",o.sourceSdk().toString());}
    @Test void exactDescriptorRejectsExtraOrChangedAbi()throws Exception{
        JSONObject descriptor=new JSONObject(Files.readString(agents().resolve("src/main/cpp/agents/font/cyrillic/agent.json")));QnxRuntimeBuild.validateDescriptor(descriptor);
        assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.validateDescriptor(new JSONObject(descriptor.toString()).put("entryAbi","unsafe")));
        assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.validateDescriptor(new JSONObject(descriptor.toString()).put("extra",true)));
        assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.validateDescriptor(new JSONObject(descriptor.toString()).put("process", "gauge")));
    }
    @Test void languageFlagsAndHardeningMatchExistingBuilder(){
        var o=new QnxRuntimeBuild.Options(agents(),Path.of("/sdk"),Path.of("/source-sdk"),Path.of("/ndk"),agents().resolve("build/test"));
        var c=QnxRuntimeBuild.compileCommand(Path.of("/llvm"),o,Path.of("font.c"),Path.of("font.o"));var cpp=QnxRuntimeBuild.compileCommand(Path.of("/llvm"),o,Path.of("agent.cpp"),Path.of("agent.o"));
        assertTrue(c.containsAll(List.of("-std=c11","-ffreestanding","-fPIC","-fno-stack-protector","-fno-builtin","-Werror")));assertFalse(c.contains("-fno-exceptions"));assertTrue(cpp.containsAll(List.of("-std=c++17","-fno-exceptions","-fno-rtti")));
        var link=QnxRuntimeBuild.linkCommand(Path.of("/llvm"),"module.so",List.of(Path.of("module.o")),Path.of("/sdk root/service/implant.ld"),Path.of("module.so"));assertTrue(link.containsAll(List.of("-shared","-nostdlib","now","-Bsymbolic","--no-undefined","--strip-all")));assertFalse(link.contains("--allow-shlib-undefined"));assertEquals("/sdk root/service/implant.ld",link.get(link.indexOf("-T")+1));
    }
    @Test void outputEscapeRejectedBeforeBuildInputs(){var o=new QnxRuntimeBuild.Options(agents(),Path.of("/sdk"),Path.of("/source-sdk"),Path.of("/ndk"),agents().getParent());assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.build(o,(command,env)->{fail("must not run");return "";}));}
    @Test void actualPinnedSdkHeadersAccepted()throws Exception{QnxRuntimeBuild.validateSdk(agents(),agents().getParent().resolve("voboost-inject/cluster/sdk"),agents().getParent().resolve("voboost-inject/cluster/sdk"));}    private QnxRuntimeBuild.Options actualOptions(Path output){return new QnxRuntimeBuild.Options(agents(),agents().getParent().resolve("voboost-inject/cluster/sdk"),agents().getParent().resolve("voboost-inject/cluster/sdk"),Path.of(System.getProperty("voboost.ndkDirectory")),output);}
    private void remove(Path directory)throws Exception{try(var paths=Files.walk(directory)){for(Path file:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}}
    @Test void fakeRunnerSuccessProducesBoundReceiptAndCleansObjects()throws Exception{
        Path parent=agents().resolve("build/runtime-builder-tests");Files.createDirectories(parent);Path output=Files.createTempDirectory(parent,"success-");
        try{
            List<List<String>> commands=new ArrayList<>();JSONObject receipt=QnxRuntimeBuild.build(actualOptions(output),(command,env)->{commands.add(command);var elf=new QnxLayoutValidatorTest.Elf(false);elf.bad64(elf.sh(".init_array")+32,0);Files.write(Path.of(command.get(command.indexOf("-o")+1)),elf.data);return "";});
            assertEquals(6,commands.size());assertEquals(2,receipt.getInt("runtime_abi"));assertEquals(3,receipt.getInt("agent_abi"));assertFalse(receipt.getBoolean("qnx_executed"));assertEquals(Set.of("libvoboost-runtime-cluster.so","libagent-font-cyrillic.so"),receipt.getJSONObject("sha256").keySet());
            try(var files=Files.list(output)){assertEquals(Set.of("bundle.json","libvoboost-runtime-cluster.so","libagent-font-cyrillic.so"),files.map(x->x.getFileName().toString()).collect(java.util.stream.Collectors.toSet()));}
            assertEquals(receipt.toMap(),new JSONObject(Files.readString(output.resolve("bundle.json"))).toMap());
        }finally{remove(output);}
    }
    @Test void malformedLinkedArtifactCannotPublishReceipt()throws Exception{
        Path parent=agents().resolve("build/runtime-builder-tests");Files.createDirectories(parent);Path output=Files.createTempDirectory(parent,"malformed-");
        try{assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.build(actualOptions(output),(command,env)->{Files.write(Path.of(command.get(command.indexOf("-o")+1)),new byte[]{1,2,3});return "";}));assertFalse(Files.exists(output.resolve("bundle.json")));assertFalse(Files.exists(output.resolve("libvoboost-runtime-cluster.so")));}finally{remove(output);}
    }
    @Test void compileFailureRemovesPartialObjectsArtifactAndOldReceipt()throws Exception{
        Path parent=agents().resolve("build/runtime-builder-tests");Files.createDirectories(parent);Path output=Files.createTempDirectory(parent,"failure-");
        try{
            Files.writeString(output.resolve("bundle.json"),"stale");Files.writeString(output.resolve("libvoboost-runtime-cluster.so"),"stale");
            assertThrows(IllegalStateException.class,()->QnxRuntimeBuild.build(actualOptions(output),(command,env)->{Files.writeString(Path.of(command.get(command.indexOf("-o")+1)),"partial");throw new IllegalStateException("injected compile failure");}));
            try(var files=Files.list(output)){assertEquals(0,files.count());}
        }finally{remove(output);}
    }
    private JSONObject sdkLock()throws Exception{return new JSONObject(Files.readString(agents().resolve("src/main/cpp/runtime-cluster/sdk-v3.lock.json")));}
    private Map<String,byte[]> actualHeaders()throws Exception{
        Map<String,byte[]> headers=new TreeMap<>();for(String name:QnxProductBuild.SDK_HEADERS)headers.put(name,Files.readAllBytes(agents().getParent().resolve("voboost-inject/cluster/sdk/include").resolve(name)));return headers;
    }
    private Map<String,byte[]> sourceHeaders(Map<String,byte[]> all){Map<String,byte[]> source=new TreeMap<>();for(String name:QnxRuntimeBuild.SOURCE_HEADERS)source.put(name,all.get(name));return source;}
    @Test void newHeadersUseExactSourceBytesAndOldThreePinsAndAbiRemainUnchanged()throws Exception{
        JSONObject lock=sdkLock();assertEquals(2,lock.getInt("host_abi"));assertEquals(2,lock.getInt("runtime_abi"));assertEquals(3,lock.getInt("agent_abi"));
        assertEquals(QnxRuntimeBuild.LEGACY_HEADERS,lock.getJSONObject("headers").keySet());assertEquals(QnxRuntimeBuild.SOURCE_HEADERS,lock.getJSONObject("source_headers").keySet());
        Map<String,byte[]> headers=actualHeaders(),source=sourceHeaders(headers);QnxRuntimeBuild.validateSdkHeaderBytes(lock,headers,source);
        for(String name:QnxRuntimeBuild.SOURCE_HEADERS){
            Map<String,byte[]> changed=new TreeMap<>(headers);byte[] bytes=changed.get(name).clone();bytes[0]^=1;changed.put(name,bytes);
            IllegalArgumentException error=assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.validateSdkHeaderBytes(lock,changed,source));assertTrue(error.getMessage().contains("source bytes mismatch: "+name));
        }
        Map<String,byte[]> missing=new TreeMap<>(source);missing.remove("voboost_locale_host_v1.h");assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.validateSdkHeaderBytes(lock,headers,missing));
    }
    @Test void structuralAbiRejectsMatchingButIncompatibleCanonicalAndExportedHeaders()throws Exception{
        for(String name:List.of("voboost_locale_host_v1.h","voboost_locale_object_host_v1.h"))for(String mutation:List.of("abi","fields")){
            Map<String,byte[]> headers=actualHeaders();String text=new String(headers.get(name),java.nio.charset.StandardCharsets.UTF_8);
            text=mutation.equals("abi")?text.replace("_ABI_V1 1u","_ABI_V1 2u"):text.replaceAll("uint32_t\\s+abi,\\s*size;","uint64_t abi,size;");headers.put(name,text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.validateSdkHeaderBytes(sdkLock(),headers,sourceHeaders(headers)));
        }
    }
    @Test void matchingSourceCannotChangeSemanticOwnerResultOrCapabilityCodes()throws Exception{
        String name="voboost_locale_host_v1.h";
        for(String[] mutation:List.of(new String[]{"VBC_LOCALE_GAUGE = 1","VBC_LOCALE_GAUGE = 2"},new String[]{"VBC_LOCALE_OK = 0","VBC_LOCALE_OK = 5"},new String[]{"VBC_LOCALE_WAITING_UI = 2","VBC_LOCALE_WAITING_UI = 3"},new String[]{"VBC_LOCALE_CAN_OBSERVE = 1u","VBC_LOCALE_CAN_OBSERVE = 2u"})){
            Map<String,byte[]> headers=actualHeaders();String original=new String(headers.get(name),java.nio.charset.StandardCharsets.UTF_8),changed=original.replace(mutation[0],mutation[1]);assertNotEquals(original,changed);headers.put(name,changed.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.validateSdkHeaderBytes(sdkLock(),headers,sourceHeaders(headers)));
        }
    }
    @Test void currentSourceCommentChangesNeedNoDigestLockUpdate()throws Exception{
        Map<String,byte[]> headers=actualHeaders();for(String name:QnxRuntimeBuild.SOURCE_HEADERS)headers.put(name,("/* current canonical source */\n"+new String(headers.get(name),java.nio.charset.StandardCharsets.UTF_8)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        QnxRuntimeBuild.validateSdkHeaderBytes(sdkLock(),headers,sourceHeaders(headers));
    }
    @Test void missingCanonicalSdkInputCannotFallbackToExportedBytes()throws Exception{
        assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.options(new String[]{"--agents","/a","--sdk","/exported","--ndk","/ndk","--output","/a/build/native"}));
        assertThrows(java.io.IOException.class,()->QnxRuntimeBuild.validateSdk(agents(),agents().getParent().resolve("voboost-inject/cluster/sdk"),agents().resolve("build/.missing-canonical-sdk-input")));
    }
    @Test void pwMatchingSourceCannotChangeAbiPathsSymbolsFieldsOrFunctionSignatures()throws Exception {
        Map<String,List<String[]>> changes=Map.of(
            "voboost_pw_live_host_v1.h",List.of(new String[]{"VBC_PW_LIVE_HOST_ABI 1u","VBC_PW_LIVE_HOST_ABI 2u"},new String[]{"voboost.pw.live.v1","voboost.pw.live.v2"},new String[]{"\"snapshot\"","\"other\""},new String[]{"uint32_t size,abi;","uint64_t size,abi;"},new String[]{"config_revision,endpoint_identity","endpoint_identity,config_revision"},new String[]{"(VbcPwLiveHostV1 *);","(const VbcPwLiveHostV1 *);"}),
            "voboost_pw_storage_host_v1.h",List.of(new String[]{"VBC_PW_STORAGE_HOST_ABI 1u","VBC_PW_STORAGE_HOST_ABI 2u"},new String[]{"voboost.pw.storage.v1","voboost.pw.storage.v2"},new String[]{"kind,bytes,offset","kind,offset,bytes"},new String[]{"const char *type","char *type"},new String[]{"const VbcPwStorageHostV1*","VbcPwStorageHostV1*"}),
            "voboost_gnu_exception_host_v1.h",List.of(new String[]{"voboost.gnu.exceptions.v1","voboost.gnu.exceptions.v2"},new String[]{"\"resume\"","\"other\""}));
        for(var header:changes.entrySet())for(String[] mutation:header.getValue()) {
            Map<String,byte[]> all=actualHeaders();String original=new String(all.get(header.getKey()),java.nio.charset.StandardCharsets.UTF_8),changed=original.replace(mutation[0],mutation[1]);assertNotEquals(original,changed,header.getKey()+" mutation must change source");all.put(header.getKey(),changed.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertThrows(IllegalArgumentException.class,()->QnxRuntimeBuild.validateSdkHeaderBytes(sdkLock(),all,sourceHeaders(all)),header.getKey());
        }
    }

}
