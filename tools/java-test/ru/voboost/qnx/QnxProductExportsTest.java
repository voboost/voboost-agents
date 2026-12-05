package ru.voboost.qnx;

import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.Test;

class QnxProductExportsTest {
    static void yes(boolean value,String message){if(!value)throw new AssertionError(message);}
    static QnxLinkInterfaces.Inspection inspection(Set<String> names){
        JSONObject symbols=new JSONObject();
        for(String name:names)symbols.put(name,new JSONObject().put("defined",true).put("type","FUNC").put("binding","GLOBAL").put("visibility","DEFAULT").put("size",4));
        return new QnxLinkInterfaces.Inspection(symbols,List.of(),"libvoboost-cluster-inject.so",false);
    }
    static void rejected(QnxLinkInterfaces.Inspection inspection){
        try{QnxProductExports.validate(inspection);}catch(IllegalArgumentException expected){return;}
        throw new AssertionError("Invalid implant ABI accepted");
    }
    @Test void exactSdkAndMangledOemAbiSurvives(){
        QnxProductExports.validate(inspection(QnxProductExports.names()));
        yes(QnxProductExports.OEM.size()==5&&QnxProductExports.SDK.size()==9,"reviewed ABI");
        yes(!QnxProductExports.versionScript().contains("vbc_*"),"no broad daemon entry wildcard");
    }
    @Test void rejectsServerEntryRustInternalsAndMissingOemSymbols(){
        for(String extra:List.of("vbc_native_main","_RNvNtCs_example_service3run")){
            Set<String> names=new TreeSet<>(QnxProductExports.names());names.add(extra);rejected(inspection(names));
        }
        for(String removed:QnxProductExports.names()){
            Set<String> names=new TreeSet<>(QnxProductExports.names());names.remove(removed);rejected(inspection(names));
        }
    }
    @Test void rejectsAbiTypeBindingAndVisibilityDrift(){
        for(String[] mutation:new String[][]{{"type","OBJECT"},{"binding","WEAK"},{"visibility","HIDDEN"}}){
            var actual=inspection(QnxProductExports.names());actual.symbols().getJSONObject("FT_New_Memory_Face").put(mutation[0],mutation[1]);rejected(actual);
        }
    }
    @Test void linkedFixtureDropsServerRootsAndRetainsEveryAbiEntry()throws Exception{
        Path inject=QnxLinkInjectTestRoot.root();
        Path ndk=Path.of(System.getenv().getOrDefault("ANDROID_NDK_HOME",System.getProperty("user.home")+"/Library/Android/sdk/ndk/29.0.14206865"));
        Path llvm=QnxProductBuild.llvm(ndk),base=inject.resolve("build/cluster-export-test");Files.createDirectories(base);
        try(QnxProductBuild.OwnedWork work=new QnxProductBuild.OwnedWork(base)){
            StringBuilder source=new StringBuilder();int index=0;
            for(String name:QnxProductExports.names())source.append("void entry_").append(index).append("(void) __asm__(\"").append(name).append("\"); void entry_").append(index++).append("(void) {}\n");
            source.append("int vbc_native_main(void){return 0x1234;} void _RNvNtCs_example_service3run(void){}\n");
            Path c=work.path.resolve("fixture.c"),object=work.path.resolve("fixture.o"),map=work.path.resolve("exports.map"),implant=work.path.resolve("fixture.so");
            Files.writeString(c,source);Files.writeString(map,QnxProductExports.versionScript());
            var commands=new QnxProductBuild.Runner(inject);
            commands.run(List.of(llvm.resolve("clang").toString(),"--target=aarch64-none-elf","-fPIC","-ffreestanding","-ffunction-sections","-c",c.toString(),"-o",object.toString()),Map.of());
            commands.run(List.of(llvm.resolve("ld.lld").toString(),"-shared","--gc-sections","--version-script="+map,object.toString(),"-o",implant.toString()),Map.of());
            QnxProductExports.verify(llvm,implant,commands);
            String allSymbols=commands.run(List.of(llvm.resolve("llvm-readelf").toString(),"--symbols","--wide",implant.toString()),Map.of());
            yes(!allSymbols.contains("vbc_native_main")&&!allSymbols.contains("_RNvNtCs_example_service3run"),"unexported server sections collected");
        }
    }
}
