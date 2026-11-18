package ru.voboost.qnx;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Path;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.Test;
import ru.voboost.i18n.I18nNativeModuleBuild;
class QnxNativeModuleBuildTest {
    @Test void moduleRecipesStripOrdinarySymbolsAndKeepExceptionFrames(){
        for(boolean pedestrianWarning:List.of(false,true)){
            var commands=I18nNativeModuleBuild.commands(pedestrianWarning,Path.of("/agents"),Path.of("/inject"),Path.of("/llvm"),Path.of("/sdk"),Path.of("/gnu"),Path.of("/libc"),Path.of("/work/eh.ld"),Path.of("/agents/build/module"),new ArrayList<>());
            assertTrue(commands.get(commands.size()-1).containsAll(List.of("--strip-all","--eh-frame-hdr","--no-undefined")));
        }
    }
    @Test void actualModuleInventoryIncludesDirectResourceAndSretCode(){
        assertEquals(List.of("view_selector","loader_bridge","dictionary_reader","native_agent","stock_resources","resource_host","resource_content","exception_forward"),I18nNativeModuleBuild.CPP_SOURCES);
        assertEquals(List.of("resource_content_sret_aarch64","exception_forward_aarch64"),I18nNativeModuleBuild.ASM_SOURCES);
        assertTrue(I18nNativeModuleBuild.CPP_SOURCES.stream().noneMatch(x->x.contains("origin")));
    }
    @Test void structuredOptionsPreservePathsAndRejectUnknownOrMissing(){
        assertThrows(IllegalArgumentException.class,()->QnxNativeModuleBuild.options(new String[]{"--output"}));
        assertThrows(IllegalArgumentException.class,()->QnxNativeModuleBuild.options(new String[]{"--unsafe","x"}));
        var options=QnxNativeModuleBuild.options(new String[]{"--agents","/source agents","--inject","/source inject","--sdk","/sdk export","--ndk","/ndk29","--output","/source agents/build/module"});assertEquals("/sdk export",options.sdk().toString());
    }    @Test void importProofRejectsUnknownWeakAndWrongSymbolType(){
        JSONObject symbol=new JSONObject().put("type","FUNC").put("binding","GLOBAL").put("defined",false).put("visibility","DEFAULT").put("size",0);
        JSONObject metadata=new JSONObject().put("libraries",new JSONObject().put("libc",new JSONObject().put("soname","libc.so.4").put("symbols",new JSONObject().put("memcpy",new JSONObject().put("type","FUNC")))).put("gnu",new JSONObject().put("soname","libstdc++.so.6").put("symbols",new JSONObject())));
        var valid=new QnxLinkInterfaces.Inspection(new JSONObject().put("memcpy",symbol),List.of("libc.so.4"),"libagent-i18n-ru.so",false);
        assertTrue(QnxNativeModuleBuild.validateImports(valid,metadata).has("memcpy"));
        assertThrows(IllegalArgumentException.class,()->QnxNativeModuleBuild.validateImports(new QnxLinkInterfaces.Inspection(new JSONObject().put("unknown",symbol),valid.needed(),valid.soname(),false),metadata));
        assertThrows(IllegalArgumentException.class,()->QnxNativeModuleBuild.validateImports(new QnxLinkInterfaces.Inspection(new JSONObject().put("memcpy",new JSONObject(symbol.toString()).put("binding","WEAK")),valid.needed(),valid.soname(),false),metadata));
        metadata.getJSONObject("libraries").getJSONObject("libc").getJSONObject("symbols").getJSONObject("memcpy").put("type","OBJECT");assertThrows(IllegalArgumentException.class,()->QnxNativeModuleBuild.validateImports(valid,metadata));
    }
    @Test void multiTargetDescriptorRejectsScalarDuplicatesUnknownAndEmptyProcesses(){
        JSONObject value=new JSONObject().put("id","i18n-ru").put("domain","cluster").put("platform","qnx").put("entryAbi","voboost-agent3-v1").put("entry","vbc_native_agent_v3").put("file","libagent-i18n-ru.so").put("processes",new JSONArray(List.of("gauge","point","light")));
        assertEquals(List.of("gauge","point","light"),QnxNativeModuleBuild.validateDescriptor(value));
        for(List<String> invalid:List.of(List.<String>of(),List.of("gauge","gauge"),List.of("unknown")))assertThrows(IllegalArgumentException.class,()->QnxNativeModuleBuild.validateDescriptor(new JSONObject(value.toString()).put("processes",new JSONArray(invalid))));
        assertThrows(IllegalArgumentException.class,()->QnxNativeModuleBuild.validateDescriptor(new JSONObject(value.toString()).put("process","gauge")));
    }

}
