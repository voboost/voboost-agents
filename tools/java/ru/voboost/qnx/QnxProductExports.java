package ru.voboost.qnx;

import java.nio.file.*;
import java.util.*;

/** Exact implant ABI: SDK capabilities and OEM entry interposers, never Rust implementation names. */
final class QnxProductExports {
    static final Set<String> OEM=Set.of(
        "FT_New_Memory_Face",
        "_Z13engnCore_initP22_EngineInitInfo_StructP16_Kanzi_Cb_StructP16CEngnThemeActionNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEEE",
        "_Z17engnCore_onupdatev", "_ZN13CMcudataParse14parseGaugedataEPvS0_j",
        // kzuPrefabTemplateInstantiate: the stock Point theme-root build (Minimalist scene delivery).
        "_Z28kzuPrefabTemplateInstantiatePN5kanzi14PrefabTemplateEN5boost17basic_string_viewIcSt11char_traitsIcEEE");
    static final Set<String> SDK=Set.of(
        "vbc_host_resolve", "vbc_host_ui_frame", "vbc_font_loader_v1",
        "vbc_locale_host_v1", "vbc_locale_object_host_v1", "vbc_system_locale_host_v1",
        "vbc_resource_content_proof_v1", "vbc_pw_storage_host_v1", "vbc_pw_oem_host_v1");
    private QnxProductExports(){}
    static SortedSet<String> names(){SortedSet<String> names=new TreeSet<>(OEM);names.addAll(SDK);return names;}
    static String versionScript(){
        StringBuilder text=new StringBuilder("{\n global:\n");
        for(String name:names())text.append("  ").append(name).append(";\n");
        return text.append(" local: *;\n};\n").toString();
    }
    static void validate(QnxLinkInterfaces.Inspection inspection){
        Set<String> defined=new TreeSet<>();
        for(String name:inspection.symbols().keySet()){
            var symbol=inspection.symbols().getJSONObject(name);
            if(!symbol.getBoolean("defined"))continue;
            QnxLinkInterfaces.need("FUNC".equals(symbol.getString("type"))&&"GLOBAL".equals(symbol.getString("binding"))&&"DEFAULT".equals(symbol.getString("visibility")),"Unexpected implant export ABI: "+name);
            defined.add(name);
        }
        QnxLinkInterfaces.need(defined.equals(names()),"QNX implant exports changed: "+defined);
    }
    static void verify(Path llvm,Path implant,QnxLinkInterfaces.Commands commands)throws Exception{
        validate(QnxLinkInterfaces.inspect(llvm,implant,commands,null));
    }
}
