package ru.voboost.qnx;

import java.nio.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.Test;

/** Pure parser/planning gates; real compiler invocation is verified separately. */
public class QnxProductBuildTest {
    static void yes(boolean v,String label){if(!v)throw new AssertionError(label);}
    interface Checked{void run()throws Exception;}
    static void rejected(Checked code,String text)throws Exception{try{code.run();}catch(IllegalArgumentException ex){yes(ex.getMessage().contains(text),ex.getMessage());return;}throw new AssertionError("accepted "+text);}
    Path root(){String explicit=System.getProperty("qnx.injectDirectory");if(explicit!=null)return Path.of(explicit);Path project=Path.of(System.getProperty("i18n.projectDirectory",System.getProperty("user.dir"))).toAbsolutePath();Path sibling=project.getParent().resolve("voboost-inject");return Files.isDirectory(sibling)?sibling:project.resolve("voboost-inject");}
    @Test public void requiresOneExplicitBuildMode()throws Exception{
        rejected(()->QnxProductBuild.options(new String[]{"--inject","/a"},Map.of()),"Exactly one");
        rejected(()->QnxProductBuild.options(new String[]{"--inject","/a","--sdk-only","--product"},Map.of()),"Exactly one");
    }
    @Test public void requiresCompleteOriginalLibrarySet()throws Exception{
        rejected(()->QnxProductBuild.options(new String[]{"--inject","/a","--sdk-only","--qnx-libc","/b"},Map.of()),"All four");
    }
    @Test public void refusesUnknownAndDuplicateArguments()throws Exception{
        rejected(()->QnxProductBuild.options(new String[]{"--sdk-only","--inject","/a","--unsafe","yes"},Map.of()),"Unknown");
        rejected(()->QnxProductBuild.options(new String[]{"--sdk-only","--inject","/a","--inject","/b"},Map.of()),"Duplicate");
    }
    @Test public void sdkModeDoesNotRequireNdk()throws Exception{
        QnxProductBuild.Options o=QnxProductBuild.options(new String[]{"--sdk-only","--inject","/a"},Map.of());yes(o.sdkOnly()&&o.ndk()==null,"sdk independent");
    }
    @Test public void readelfParserPreservesImportBindingAndOrder(){
        String symbols="  1: 00000000 0 FUNC GLOBAL DEFAULT UND accept\n  2: 00000000 4 OBJECT WEAK DEFAULT UND weak_data\n 3: 00000010 7 FUNC GLOBAL DEFAULT 5 exported@@VERSION_1\n";
        QnxLinkInterfaces.Inspection v=QnxLinkInterfaces.parseInspection(symbols,"(NEEDED) Shared library: [libsocket.so.3]\n(NEEDED) Shared library: [libc.so.4]\n(SONAME) Library soname: [test.so]\n");
        yes(v.needed().equals(List.of("libsocket.so.3","libc.so.4")),"ordered dependencies");yes("test.so".equals(v.soname()),"soname");yes(QnxLinkInterfaces.imports(v).keySet().equals(Set.of("accept")),"weak omitted only from strong import view");yes("VERSION_1".equals(v.symbols().getJSONObject("exported").getString("defaultVersion")),"version");
    }
    @Test public void unknownVersionedImportRejected()throws Exception{
        rejected(()->QnxLinkInterfaces.parseInspection("1: 00000000 0 FUNC GLOBAL DEFAULT UND accept@VERSION_1", ""),"Unsupported versioned");
    }
    @Test public void copyRelocationsRemainVisible(){
        yes(QnxLinkInterfaces.parseInspection("R_AARCH64_COPY","").copyRelocations(),"copy relocation gate");
    }
    @Test public void actualAuditedInventoryValidated()throws Exception{
        JSONObject v=QnxLinkInterfaces.load(root().resolve("cluster/tools/qnx-link-interface.json"));yes(v.getJSONObject("libraries").keySet().equals(Set.of("libc","socket","ssl","crypto","gnu")),"four originals plus metadata GNU");yes(v.getJSONObject("artifacts").keySet().equals(Set.of("voboost-cluster-daemon","libvoboost-cluster-inject.so")),"products");
    }
    @Test public void unknownStrongImportStillRejectedAfterAuditedBaselineUpdate()throws Exception{
        JSONObject data=QnxLinkInterfaces.load(root().resolve("cluster/tools/qnx-link-interface.json"));
        QnxLinkInterfaces.Commands inspection=(command,env)->{
            if(command.contains("--dynamic")){StringBuilder dynamic=new StringBuilder();for(Object needed:data.getJSONObject("artifacts").getJSONObject("voboost-cluster-daemon").getJSONArray("needed"))dynamic.append("(NEEDED) Shared library: [").append(needed).append("]\n");return dynamic.toString();}
            StringBuilder symbols=new StringBuilder();int index=1;
            JSONObject imports=data.getJSONObject("artifacts").getJSONObject("voboost-cluster-daemon").getJSONObject("imports");
            for(String name:new TreeSet<>(imports.keySet())){JSONObject row=imports.getJSONObject(name);symbols.append(index++).append(": 00000000 ").append(row.getLong("size")).append(" ").append(row.getString("type")).append(" ").append(row.getString("binding")).append(" ").append(row.getString("visibility")).append(" UND ").append(name).append('\n');}
            return symbols.append(index).append(": 00000000 0 FUNC GLOBAL DEFAULT UND unreviewed_oem_import\n").toString();
        };
        rejected(()->QnxLinkInterfaces.verifyProducts(Path.of("/unused"),Path.of("/unused"),data,root(),inspection),"QNX import interface changed: voboost-cluster-daemon");
    }
    @Test public void malformedSectionlessElfIsBounded()throws Exception{
        rejected(()->QnxLinkInterfaces.sectionlessExports(new byte[64]),"Expected original");
        byte[] bytes=new byte[64];ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);b.putInt(0,0x464c457f);bytes[4]=2;bytes[5]=1;b.putShort(18,(short)183);b.putLong(32,Long.MAX_VALUE);b.putShort(54,(short)56);b.putShort(56,(short)2);
        rejected(()->QnxLinkInterfaces.sectionlessExports(bytes),"ELF file bounds");
    }
    @Test public void fileBoundsRejectOverflowAndNegative()throws Exception{
        rejected(()->QnxLinkInterfaces.bounds(Long.MAX_VALUE,1,100),"ELF file bounds");rejected(()->QnxLinkInterfaces.bounds(1,-1,100),"ELF file bounds");rejected(()->QnxLinkInterfaces.bounds(99,2,100),"ELF file bounds");QnxLinkInterfaces.bounds(100,0,100);
    }
    @Test public void baselineLinkRecipeRetainsHardeningAndNoGateway(){
        yes(QnxProductBuild.linkFlags().containsAll(List.of("--no-undefined","--gc-sections","--no-rosegment","now")),"hardening");yes(!QnxProductBuild.linkFlags().contains("--allow-shlib-undefined"),"no unresolved gateway bypass");
    }
    @Test public void sdkHeadersMatchActualSources()throws Exception{
        Path parent=root().getParent().resolve(".work162/qnx-java-product/tests");Files.createDirectories(parent);Path temp=Files.createTempDirectory(parent,"sdk-");
        try{Path sdk=QnxProductBuild.exportSdk(root(),temp);JSONObject manifest=new JSONObject(Files.readString(sdk.resolve("manifest.json")));yes(manifest.getInt("host_abi")==2&&manifest.getInt("runtime_abi")==2&&manifest.getInt("agent_abi")==3,"SDK ABI");yes(manifest.getJSONObject("headers").length()==5,"five SDK headers");yes(manifest.getJSONObject("source_headers").keySet().equals(Set.copyOf(QnxProductBuild.PW_SOURCE_HEADERS)),"three PW source contracts");for(String name:QnxProductBuild.PW_SOURCE_HEADERS){yes(!manifest.getJSONObject("headers").has(name),"no new header digest "+name);yes(manifest.getJSONObject("source_headers").getJSONObject(name).keySet().equals(Set.of("abi","bytes")),"byte/ABI source witness only");}for(String name:QnxProductBuild.SDK_HEADERS)yes(Arrays.equals(Files.readAllBytes(root().resolve("cluster/sdk/include").resolve(name)),Files.readAllBytes(sdk.resolve("include").resolve(name))),"exact header "+name);}
        finally{try(var paths=Files.walk(temp)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    }
    void mutatedInventory(java.util.function.Consumer<JSONObject> mutation,String expected)throws Exception{
        JSONObject source=new JSONObject(Files.readString(root().resolve("cluster/tools/qnx-link-interface.json")));mutation.accept(source);Path parent=root().getParent().resolve(".work162/qnx-java-product/tests");Files.createDirectories(parent);Path file=Files.createTempFile(parent,"metadata-",".json");try{Files.writeString(file,source.toString());rejected(()->QnxLinkInterfaces.load(file),expected);}finally{Files.delete(file);}
    }
    @Test public void mutatedSonameAndSchemaRejected()throws Exception{
        mutatedInventory(v->v.getJSONObject("libraries").getJSONObject("libc").put("soname","libc.so.5"),"identity");
        mutatedInventory(v->v.put("schemaVersion",2),"schema");
    }
    @Test public void mutatedSymbolAbiRejected()throws Exception{
        mutatedInventory(v->v.getJSONObject("libraries").getJSONObject("libc").getJSONObject("symbols").getJSONObject("_syspage_ptr").put("size",0),"Unsupported QNX symbol");
        mutatedInventory(v->v.getJSONObject("libraries").getJSONObject("libc").getJSONObject("symbols").getJSONObject("abort").put("visibility","HIDDEN"),"Unsupported QNX symbol");
        mutatedInventory(v->v.getJSONObject("libraries").getJSONObject("libc").getJSONObject("symbols").getJSONObject("abort").put("defined",false),"Unsupported QNX symbol");
    }
    void failedRebuildInvalidatesReceipt(String failingTool)throws Exception{
        Path parent=root().getParent().resolve(".work162/qnx-java-product/tests");Files.createDirectories(parent);Path temp=Files.createTempDirectory(parent,"failed-rebuild-");
        try{
            Path out=temp.resolve("product"),ndk=temp.resolve("ndk"),bin=ndk.resolve("toolchains/llvm/prebuilt/test-host/bin");Files.createDirectories(out);Files.createDirectories(bin);
            Files.writeString(ndk.resolve("source.properties"),"Pkg.Revision = 29.0.14206865\n");
            for(String name:List.of("clang","clang++","ld.lld","llvm-strip","llvm-readelf")){Path tool=bin.resolve(name);Files.writeString(tool,"unused test tool");yes(tool.toFile().setExecutable(true),"test tool executable");}
            Path receipt=out.resolve("build-evidence.json"),foreign=out.resolve("other-task.keep");Files.writeString(receipt,"{\"productComplete\":true}");Files.writeString(foreign,"foreign output");Path historic=out.resolve(".native-build");Files.createDirectory(historic);Files.writeString(historic.resolve("foreign.o"),"retained historical output");
            Map<String,String> environment=new HashMap<>();Path publicRoot=temp.resolve("public.pem");Files.writeString(publicRoot,"public root fixture");for(String role:QnxProductBuild.TRUST)environment.put("VOBOOST_"+role+"_PUBLIC_KEY_PEM",publicRoot.toString());
            int[] reached={0};QnxLinkInterfaces.Commands fault=(command,env)->{reached[0]++;if(Path.of(command.get(0)).getFileName().toString().equals(failingTool))throw new IllegalArgumentException("injected "+failingTool+" failure");return "";};
            rejected(()->QnxProductBuild.build(new QnxProductBuild.Options(root(),ndk,out,false,Map.of()),environment,fault),"injected "+failingTool+" failure");
            yes(reached[0]>0,"fault reached real build stages");yes(!Files.exists(receipt),"stale success receipt invalidated");yes(Files.readString(foreign).equals("foreign output"),"foreign output preserved");yes(Files.readString(historic.resolve("foreign.o")).equals("retained historical output"),"historic work preserved");
            try(var children=Files.list(out)){yes(children.noneMatch(p->p.getFileName().toString().startsWith(".native-build-")),"owned current work cleaned on failure");}
        }finally{try(var paths=Files.walk(temp)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    }
    @Test public void failedCompilerCannotRetainPriorSuccessReceipt()throws Exception{failedRebuildInvalidatesReceipt("clang");}
    @Test public void failedLinkCannotRetainPriorSuccessReceipt()throws Exception{failedRebuildInvalidatesReceipt("ld.lld");}
    public static void main(String[] args)throws Exception{
        QnxProductBuildTest t=new QnxProductBuildTest();int n=0;for(var method:QnxProductBuildTest.class.getDeclaredMethods())if(method.isAnnotationPresent(Test.class)){try{method.invoke(t);}catch(java.lang.reflect.InvocationTargetException e){throw new AssertionError(method.getName(),e.getCause());}System.out.println("PASS "+method.getName());n++;}System.out.println("PASS "+n+" Java QNX product tests");
    }    @Test public void gnuProviderDoesNotChangeFourOriginalCliInputs()throws Exception{
        QnxProductBuild.Options v=QnxProductBuild.options(new String[]{"--sdk-only","--inject","/a","--qnx-libc","/a/c","--qnx-socket","/a/s","--qnx-ssl","/a/l","--qnx-crypto","/a/r"},Map.of());yes(v.originals().keySet().equals(Set.of("libc","socket","ssl","crypto")),"four original inputs retained");
        rejected(()->QnxProductBuild.options(new String[]{"--sdk-only","--inject","/a","--qnx-gnu","/x"},Map.of()),"Unknown");
    }
    @Test public void exceptionLayoutPreservesRelroAndRequiresRealAnchors()throws Exception{
        String original=Files.readString(root().resolve("cluster/service/implant.ld"));String eh=QnxProductBuild.ehLayout(original);
        yes(eh.contains("eh PT_GNU_EH_FRAME FLAGS(4)")&&eh.contains(".eh_frame_hdr")&&eh.contains("KEEP(*(.eh_frame))")&&eh.contains(".gcc_except_table.*"),"exception metadata retained");
        yes(eh.contains("relro PT_GNU_RELRO FLAGS(4)")&&eh.contains(".init_array"),"existing startup hardening retained");
        rejected(()->QnxProductBuild.ehLayout("unknown layout"),"anchors changed");
    }
    @Test public void readOnlyObjectProbeEnablesExceptionContainmentWithoutMutatingBaseline(){
        List<String> baseline=new ArrayList<>(QnxProductBuild.COMMON);baseline.addAll(QnxProductBuild.CPP);
        List<String> flags=QnxProductBuild.objectProbeFlags(baseline);
        yes(flags.contains("-fexceptions")&&!flags.contains("-fno-exceptions"),"helper catch containment enabled");
        yes(flags.containsAll(List.of("-fno-rtti","-fno-threadsafe-statics","-ffreestanding","-fPIC")),"baseline hardening retained");
        yes(baseline.contains("-fno-exceptions")&&!baseline.contains("-fexceptions"),"other baseline objects unchanged");
    }
    @Test public void unwindSuppressionIsExplicitAndSeparateFromImplantFlags(){
        Map<String,String> remaps=Map.of("/source","/src");
        List<String> implant=QnxProductBuild.rustFlags(remaps,true),daemon=QnxProductBuild.rustFlags(remaps,false);
        yes(!implant.contains("force-unwind-tables=no"),"implant target unwind default retained");
        yes(daemon.contains("force-unwind-tables=no")&&daemon.containsAll(implant),"daemon-only override retains PIC and remaps");
        yes(QnxProductBuild.objectProbeFlags(QnxProductBuild.CPP).contains("-fexceptions"),"C++ containment unchanged");
    }
    @Test public void sourceDriftReportsChangedAddedAndRemovedPaths(){
        JSONObject before=new JSONObject().put("same","1").put("removed","2").put("changed","3");JSONObject after=new JSONObject().put("same","1").put("added","4").put("changed","5");
        yes(QnxProductBuild.changedSources(before,after).equals(List.of("added","changed","removed")),"exact sorted source drift");yes(QnxProductBuild.changedSources(before,new JSONObject(before.toString())).isEmpty(),"same snapshot");
    }

}
