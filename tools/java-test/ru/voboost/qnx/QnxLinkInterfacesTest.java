package ru.voboost.qnx;

import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.Test;
import ru.voboost.i18n.I18nResources;

/** Java-only port of the QNX link-interface suite CI previously ran under unittest. */
class QnxLinkInterfacesTest {
    static final String PRODUCT_HEADER="Symbol table '.dynsym' contains 1 entries:\n     1: 0000000000000000 0 FUNC GLOBAL DEFAULT 1 placeholder_export\n";
    static void yes(boolean value,String label){if(!value)throw new AssertionError(label);}
    interface Checked{void run()throws Exception;}
    static void rejected(Checked code,String text)throws Exception{try{code.run();}catch(IllegalArgumentException ex){yes(ex.getMessage().contains(text),"wrong rejection: "+ex.getMessage());return;}throw new AssertionError("accepted "+text);}
    static final String PINNED_NDK="/Users/vitaly/Library/Android/sdk/ndk/29.0.14206865";
    /** Inject project resolution: explicit system property first, then the workspace sibling default. */
    static Path inject(){return QnxLinkInjectTestRoot.root();}
    static Path inventory(){return inject().resolve("cluster/tools/qnx-link-interface.json");}
    static JSONObject duplicate(JSONObject value){return new JSONObject(value.toString());}
    static Path tempFile(Path parent,String prefix,String text)throws Exception{Path file=Files.createTempFile(parent,prefix,".json");Files.writeString(file,text);return file;}
    /** Commands double that only serves readelf invocations for the requested products. */
    static QnxLinkInterfaces.Commands inspectionOnly(JSONObject model){
        return (command,environment)->{
            String file=command.get(command.size()-1);
            JSONObject rows=model.optJSONObject("fileSymbols");
            if(rows!=null&&rows.has(file)){
                JSONObject row=rows.getJSONObject(file);
                return command.contains("--dynamic")?row.getString("dynamic"):row.getString("symbols");
            }
            throw new IllegalArgumentException("unexpected command "+command);
        };
    }
    static String dynamicText(List<String> needed,String... extra){StringBuilder text=new StringBuilder();for(String soname:needed)text.append("(NEEDED) Shared library: [").append(soname).append("]\n");for(String line:extra)text.append(line).append('\n');return text.toString();}
    static String symbolsText(JSONObject symbols,String extra){
        StringBuilder text=new StringBuilder("Symbol table '.dynsym' contains N entries:\n");int index=1;
        for(String name:new TreeSet<>(symbols.keySet())){JSONObject s=symbols.getJSONObject(name);text.append(String.format("%6d: %016x %d %s %s %s %s %s%n",index++,0L,s.getLong("size"),s.getString("type"),s.getString("binding"),s.getString("visibility"),s.getBoolean("defined")?"1":"UND",name));}
        return text.append(extra).toString();
    }
    @Test void inventoryMatchesPinnedOriginalIdentities()throws Exception{
        JSONObject data=QnxLinkInterfaces.load(inventory());
        for(String role:data.getJSONObject("libraries").keySet())yes(!data.getJSONObject("libraries").getJSONObject(role).getJSONObject("symbols").isEmpty(),"library "+role+" has symbols");
        yes(data.getJSONObject("artifacts").keySet().equals(new HashSet<>(QnxLinkInterfaces.ARTIFACTS)),"artifact set");
    }
    @Test void changedOriginalIdentityIsRejected()throws Exception{
        QnxLinkInterfaces.load(fixedInventory(Map.of()));
        Path mutated=fixedInventory(Map.of("libc","0000000000000000000000000000000000000000000000000000000000000000"));
        rejected(()->QnxLinkInterfaces.load(mutated),"identity");Files.deleteIfExists(mutated);
        JSONObject soname=new JSONObject(Files.readString(inventory()));soname.getJSONObject("libraries").getJSONObject("libc").put("soname","libc.so.5");
        Path wrongSoname=tempFile(inject().resolve("build/link-interface-tests"),"soname-",soname.toString());
        rejected(()->QnxLinkInterfaces.load(wrongSoname),"identity");Files.deleteIfExists(wrongSoname);
    }
    /** Writes a temporary inventory copy with named original sha256 values replaced; never touches the checked-in file. */
    static Path fixedInventory(Map<String,String> replacements)throws Exception{
        JSONObject data=new JSONObject(Files.readString(inventory()));
        for(Map.Entry<String,String> row:replacements.entrySet())data.getJSONObject("libraries").getJSONObject(row.getKey()).put("sha256",row.getValue());
        Path parent=inject().resolve("build/link-interface-tests");Files.createDirectories(parent);
        return tempFile(parent,"identity-",data.toString());
    }
    @Test void strongUndefinedPrefixIsNotLost(){
        String output="Symbol table '.dynsym' contains 3 entries:\n   Num: Value Size Type Bind Vis Ndx Name\n     1: 0000000000000000 0 FUNC GLOBAL DEFAULT UND open\n     2: 0000000000000000 0 FUNC WEAK DEFAULT UND optional\n";
        final int[] calls={0};
        QnxLinkInterfaces.Commands commands=(command,environment)->{calls[0]++;return calls[0]==1?output:"";};
        QnxLinkInterfaces.Inspection actual=QnxLinkInterfaces.parseInspection(output,"");
        yes(new ArrayList<>(QnxLinkInterfaces.imports(actual).keySet()).equals(List.of("open")),"only strong undefined imports survive");
    }
    @Test void currentTlsLookupListIsExact()throws Exception{
        yes(I18nResources.canonicalJson(QnxLinkInterfaces.dynamicLookups(inject())).equals(I18nResources.canonicalJson(QnxLinkInterfaces.load(inventory()).getJSONObject("dynamicLookups"))),"dynamic lookup inventory unchanged");
    }
    @Test void newWeakImportIsRejected()throws Exception{
        JSONObject model=QnxLinkInterfaces.load(inventory());
        String artifact=QnxLinkInterfaces.ARTIFACTS.get(0);
        JSONObject actual=duplicate(model.getJSONObject("artifacts").getJSONObject(artifact));
        actual.getJSONObject("imports").put("unknown_optional",new JSONObject().put("type","FUNC").put("binding","WEAK").put("visibility","DEFAULT").put("size",0).put("defined",false));
        JSONObject files=inspectionModelWithSymbols(model,artifact,new JSONObject().put("imports",actual.getJSONObject("imports")).put("needed",actual.getJSONArray("needed")));
        rejected(()->QnxLinkInterfaces.verifyProducts(Path.of("/llvm"),Path.of("/out"),model,inject(),inspectionOnly(files)),"New weak QNX import");
    }
    @Test void copyRelocationIsRejected()throws Exception{
        JSONObject files=new JSONObject();
        for(String name:QnxLinkInterfaces.ARTIFACTS){JSONObject row=new JSONObject().put("symbols",PRODUCT_HEADER+"R_AARCH64_COPY\n").put("dynamic","");files.put("/out/"+name,row);}
        rejected(()->QnxLinkInterfaces.verifyProducts(Path.of("/llvm"),Path.of("/out"),QnxLinkInterfaces.load(inventory()),inject(),inspectionOnly(new JSONObject().put("fileSymbols",files))),"COPY relocation");
    }
    @Test void importAndNeededRegressionsFail()throws Exception{
        JSONObject model=QnxLinkInterfaces.load(inventory());
        String artifact=QnxLinkInterfaces.ARTIFACTS.get(0);
        for(String field:List.of("imports","needed")){
            JSONObject actual=model.getJSONObject("artifacts").getJSONObject(artifact),mutated=duplicate(actual);
            if(field.equals("imports"))mutated.getJSONObject("imports").put("unknown_symbol",new JSONObject().put("type","FUNC").put("binding","GLOBAL").put("visibility","DEFAULT").put("size",0).put("defined",false));
            else{JSONArray needed=new JSONArray();for(Object neededSoname:actual.getJSONArray("needed"))needed.put(neededSoname);needed.put("unknown.so");mutated.put("needed",needed);}
            yes(new TreeSet<>(mutated.keySet()).equals(new TreeSet<>(model.getJSONObject("artifacts").getJSONObject(QnxLinkInterfaces.ARTIFACTS.get(0)).keySet())),"mutation only touches imports/needed");
            JSONObject files=inspectionModelWithSymbols(model,artifact,mutated);
            rejected(()->QnxLinkInterfaces.verifyProducts(Path.of("/llvm"),Path.of("/out"),model,inject(),inspectionOnly(files)),"import interface changed");
        }
    }
    static JSONObject inspectionModelWithSymbols(JSONObject model,String artifact,JSONObject mutatedArtifact){
        JSONObject files=new JSONObject();for(String name:QnxLinkInterfaces.ARTIFACTS){JSONObject source=name.equals(artifact)?mutatedArtifact:model.getJSONObject("artifacts").getJSONObject(name);files.put("/out/"+name,new JSONObject().put("symbols",symbolsText(source.getJSONObject("imports"),"")).put("dynamic",dynamicText(source.getJSONArray("needed").toList().stream().map(Object::toString).toList())));}
        return new JSONObject().put("fileSymbols",files);
    }
    @Test void sectionlessGnuHashFallbackKeepsBoundChecks()throws Exception{
        // Python CI exercised this path through real sectionless libc; here the guarded bounds stay covered.
        byte[] bytes=new byte[64];java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.putInt(0,0x464c457f);bytes[4]=2;bytes[5]=1;b.putShort(18,(short)183);b.putLong(32,Long.MAX_VALUE);b.putShort(54,(short)56);b.putShort(56,(short)2);
        rejected(()->QnxLinkInterfaces.sectionlessExports(bytes),"ELF file bounds");
        rejected(()->QnxLinkInterfaces.sectionlessExports(new byte[63]),"Expected original");
    }
    static QnxLinkInterfaces.Commands silentCommands(){return (command,environment)->"";}
    @Test void auditFailsClosedOnNonEvidenceJson()throws Exception{
        // The checked-in inventory carries no inputs.path map; ensure the refresh never bypasses evidence wiring.
        try{QnxLinkAudit.audit(inject(),Path.of("/llvm"),Path.of("/products"),inventory(),silentCommands());throw new AssertionError("audit accepted inventory as evidence");}
        catch(IllegalArgumentException|org.json.JSONException ex){yes(true,"audit fails closed: "+ex);}
    }
    @Test void pinnedCommandsValidatePathShape()throws Exception{
        yes(QnxLinkAudit.options(new String[]{"--inject","/i","--llvm","/l","--products","/p","--evidence","/e","--output","/o"}).evidence().equals(Path.of("/e")),"audit option parsing");
        rejected(()->QnxLinkAudit.options(new String[]{"--inject","/i","--llvm","/l"}),"Audit requires");
    }
    @Test void auditSupportsSparseDynamicLookupRolesAndGnuProviders()throws Exception{
        JSONObject model=QnxLinkInterfaces.load(inventory());Map<String,QnxLinkInterfaces.Inspection> originals=new LinkedHashMap<>();
        for(String role:QnxLinkInterfaces.ORIGINAL_ROLES)originals.put(role,new QnxLinkInterfaces.Inspection(model.getJSONObject("libraries").getJSONObject(role).getJSONObject("symbols"),List.of(),null,false));
        Map<String,SortedSet<String>> names=QnxLinkAudit.admittedSymbols(model,model.getJSONObject("dynamicLookups"),originals);
        yes(names.keySet().equals(new HashSet<>(QnxLinkInterfaces.ROLES)),"all import providers initialized");
        yes(names.get("libc").contains("pread"),"audited PW module import retained although absent from daemon/implant");
        yes(names.get("ssl").contains("SSL_new")&&names.get("crypto").contains("EVP_sha256"),"declared TLS lookups retained");
        yes(names.get("gnu").contains("__gxx_personality_v0"),"GNU exception provider imports retained");
        JSONObject available=new JSONObject(originals.get("ssl").symbols().toString());available.put("SSL_future_probe",new JSONObject(available.getJSONObject("SSL_new").toString()));
        originals.put("ssl",new QnxLinkInterfaces.Inspection(available,List.of(),null,false));
        JSONObject fresh=new JSONObject(model.getJSONObject("dynamicLookups").toString());fresh.getJSONArray("ssl").put("SSL_future_probe");
        yes(!model.getJSONObject("libraries").getJSONObject("ssl").getJSONObject("symbols").has("SSL_future_probe"),"fresh lookup absent from old inventory");
        yes(QnxLinkAudit.admittedSymbols(model,fresh,originals).get("ssl").contains("SSL_future_probe"),"fresh source lookup admitted from original provider");
    }
    @Test void auditProviderSelectionResolvesOriginalSonames()throws Exception{
        // exact Python logic: first needed original whose inspection defines the symbol, else the carried gnu record
        JSONObject model=QnxLinkInterfaces.load(inventory());
        Map<String,QnxLinkInterfaces.Inspection> originals=new LinkedHashMap<>();
        for(String role:QnxLinkInterfaces.ORIGINAL_ROLES)originals.put(role,QnxLinkInterfaces.parseInspection(symbolsText(model.getJSONObject("libraries").getJSONObject(role).getJSONObject("symbols"),""),dynamicText(List.of(QnxLinkInterfaces.PINS.get(role)[0]))+"(SONAME) Library soname: ["+QnxLinkInterfaces.PINS.get(role)[0]+"]\n"));
        String libcSample=model.getJSONObject("libraries").getJSONObject("libc").getJSONObject("symbols").keySet().iterator().next();
        yes("libc".equals(QnxLinkAudit.originalProvider(originals,model.getJSONObject("libraries").getJSONObject("gnu"),List.of("libc.so.4","libsocket.so.3"),libcSample)),"libc provider first");
        yes(QnxLinkAudit.originalProvider(originals,model.getJSONObject("libraries").getJSONObject("gnu"),List.of("libc.so.4"),"_ZSt9terminatev")==null,"gnu symbol needs gnu soname in DT_NEEDED");
        yes("gnu".equals(QnxLinkAudit.originalProvider(originals,model.getJSONObject("libraries").getJSONObject("gnu"),List.of("libstdc++.so.6"),"_ZSt9terminatev")),"gnu carried record provider");
        yes(QnxLinkAudit.originalProvider(originals,model.getJSONObject("libraries").getJSONObject("gnu"),List.of("libc.so.4"),"absolute_nonsense")==null,"unknown provider rejected");
    }
}
