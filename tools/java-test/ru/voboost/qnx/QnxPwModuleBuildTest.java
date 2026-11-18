package ru.voboost.qnx;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.Test;
import ru.voboost.i18n.I18nNativeModuleBuild;
class QnxPwModuleBuildTest {
    private Path agents(){return Path.of(System.getProperty("i18n.projectDirectory"));}
    @Test void finiteActualRecipeCompilesSevenVisualSourcesAndOneResumeAssemblyOnly(){
        List<Path> objects=new ArrayList<>();
        var commands=I18nNativeModuleBuild.commands(true,Path.of("/agents"),Path.of("/inject"),Path.of("/llvm"),Path.of("/sdk"),Path.of("/gnu"),Path.of("/libc"),Path.of("/work/eh.ld"),Path.of("/agents/build/pw"),objects);
        assertEquals(9,commands.size());assertEquals(8,objects.size());
        List<String> cpp=commands.subList(0,7).stream().map(c->Path.of(c.get(c.indexOf("-c")+1)).getFileName().toString()).toList();
        assertEquals(List.of("backend.cpp","layout.cpp","ui_probe.cpp","ui_probe_oem.cpp","mask.cpp","agent.cpp","exception_forward.cpp"),cpp);
        assertEquals("exception_forward_aarch64.S",Path.of(commands.get(7).get(commands.get(7).indexOf("-c")+1)).getFileName().toString());
        for(var command:commands.subList(0,7))assertTrue(command.containsAll(List.of("-DVOBOOST_QNX_BARE_LINK","-fexceptions","-fcxx-exceptions","-fno-rtti","-fPIC")));
        var link=commands.get(8);assertTrue(link.containsAll(List.of("--no-undefined","--strip-all","--eh-frame-hdr","--version-script","/work/pw-agent-exports.map",QnxPwModuleBuild.ARTIFACT)));
        assertFalse(commands.toString().contains("oem_hooks.cpp"));assertFalse(commands.toString().contains("lifecycle.cpp"));assertFalse(commands.toString().contains("readback.cpp"));assertFalse(commands.toString().contains("allow-shlib-undefined"));
    }
    private JSONObject symbol(){return new JSONObject().put("type","FUNC").put("binding","GLOBAL").put("defined",true).put("visibility","DEFAULT").put("size",8);}
    @Test void finalDynamicExportsMustBeOnlyOriginalAgent3Entry(){
        JSONObject valid=new JSONObject().put("vbc_native_agent_v3",symbol());
        QnxPwModuleBuild.validateExports(new QnxLinkInterfaces.Inspection(valid,List.of(),QnxPwModuleBuild.ARTIFACT,false));
        assertThrows(IllegalArgumentException.class,()->QnxPwModuleBuild.validateExports(new QnxLinkInterfaces.Inspection(new JSONObject(valid.toString()).put("oem_hook",symbol()),List.of(),QnxPwModuleBuild.ARTIFACT,false)));
        assertThrows(IllegalArgumentException.class,()->QnxPwModuleBuild.validateExports(new QnxLinkInterfaces.Inspection(new JSONObject().put("vbc_native_agent_v3",symbol().put("type","OBJECT")),List.of(),QnxPwModuleBuild.ARTIFACT,false)));
    }
    @Test void newSourceDriftIsExactBytesWithoutDigestOrArrayReferenceEquality(){
        Map<String,byte[]> before=Map.of("sdk/new.h",new byte[]{1,2});
        assertEquals(List.of(),QnxProductBuild.changedByteSources(before,Map.of("sdk/new.h",new byte[]{1,2})));
        assertEquals(List.of("sdk/new.h"),QnxProductBuild.changedByteSources(before,Map.of("sdk/new.h",new byte[]{1,3})));
        assertEquals(Set.of("bytes"),QnxProductBuild.byteWitness(before).getJSONObject("sdk/new.h").keySet());
    }
    @Test void sourceInventoryExcludesOfflineImplementationAndNoDescriptorIsRequired()throws Exception {
        Path inject=agents().getParent().resolve("voboost-inject");
        var options=new QnxNativeModuleBuild.Options(agents(),inject,inject.resolve("cluster/sdk"),Path.of("/ndk"),agents().resolve("build/pw-test"));
        var source=QnxPwModuleBuild.sources(options);
        assertTrue(source.containsKey("src/main/cpp/agents/vehicle/drive/pedestrianwarning/src/ui_probe.cpp"));assertTrue(source.containsKey("sdk/voboost_pw_live_host_v1.h"));
        for(String excluded:List.of("lifecycle","readback","readback_forward","readback_lifecycle","oem_hooks"))assertFalse(source.containsKey("src/main/cpp/agents/vehicle/drive/pedestrianwarning/src/"+excluded+".cpp"));
        assertFalse(source.keySet().stream().anyMatch(x->x.endsWith("agent.json")));
    }
    @Test void outputOutsideOwnedBuildCannotTouchInputsOrArtifacts(){
        var options=new QnxNativeModuleBuild.Options(agents(),Path.of("/inject"),Path.of("/sdk"),Path.of("/ndk"),agents().getParent());
        assertThrows(IllegalArgumentException.class,()->QnxPwModuleBuild.build(options));
    }
}
