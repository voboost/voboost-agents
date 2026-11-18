package ru.voboost.qnx;

import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import ru.voboost.i18n.I18nResources;

/** Explicit local inventory refresh from pinned originals and freshly built products. */
public final class QnxLinkAudit {
    private QnxLinkAudit(){}
    public record Options(Path inject,Path llvm,Path products,Path evidence,Path output){}
    public static Options options(String[] args){
        Map<String,String> values=new HashMap<>();
        for(int i=0;i<args.length;i++){String key=args[i];QnxLinkInterfaces.need(Set.of("--inject","--llvm","--products","--evidence","--output").contains(key)&&i+1<args.length,"Unknown or incomplete audit argument: "+key);QnxLinkInterfaces.need(values.putIfAbsent(key,args[++i])==null,"Duplicate audit argument: "+key);}
        QnxLinkInterfaces.need(values.keySet().equals(Set.of("--inject","--llvm","--products","--evidence","--output")),"Audit requires inject/llvm/products/evidence/output");
        return new Options(path(values.get("--inject")),path(values.get("--llvm")),path(values.get("--products")),path(values.get("--evidence")),path(values.get("--output")));
    }
    static Path path(String text){return Path.of(text).toAbsolutePath().normalize();}
    public record Candidate(JSONObject data,JSONObject currentInventory){}
    /**
     * Regenerates the link inventory from SHA-pinned originals and freshly built products,
     * then re-verifies the candidate exactly like the ordinary build would. The gnu role
     * (libstdc++.so.6) has no SHA-pinned local byte source; its audited record is carried
     * forward verbatim, so a libstdc++ import outside that record still fails.
     */
    public static Candidate audit(Path inject,Path llvm,Path products,Path evidence,QnxLinkInterfaces.Commands commands)throws Exception{
        QnxLinkInterfaces.need(Files.isRegularFile(evidence),"Audit evidence file required");
        JSONObject inputs=new JSONObject(Files.readString(evidence)).getJSONObject("inputs");
        Map<String,Path> paths=new LinkedHashMap<>();
        Map<String,QnxLinkInterfaces.Inspection> originals=new LinkedHashMap<>();
        for(String role:QnxLinkInterfaces.ORIGINAL_ROLES){
            QnxLinkInterfaces.need(inputs.has(role)&&inputs.getJSONObject(role).has("path"),"Original library path retained in evidence: "+role);
            Path file=path(inputs.getJSONObject(role).getString("path"));paths.put(role,file);
            QnxLinkInterfaces.need(QnxLinkInterfaces.digest(Files.readAllBytes(file)).equals(QnxLinkInterfaces.PINS.get(role)[1]),"Original SHA mismatch: "+role);
            JSONObject pinned=new JSONObject().put("soname",QnxLinkInterfaces.PINS.get(role)[0]).put("sha256",QnxLinkInterfaces.PINS.get(role)[1]);
            originals.put(role,QnxLinkInterfaces.inspect(llvm,file,commands,pinned));
            QnxLinkInterfaces.need(QnxLinkInterfaces.PINS.get(role)[0].equals(originals.get(role).soname()),"Original SONAME mismatch: "+role);
        }
        Map<String,QnxLinkInterfaces.Inspection> artifacts=new LinkedHashMap<>();
        for(String name:QnxLinkInterfaces.ARTIFACTS)artifacts.put(name,QnxLinkInterfaces.inspect(llvm,products.resolve(name),commands,null));
        JSONObject current=QnxLinkInterfaces.load(inject.resolve("cluster/tools/qnx-link-interface.json"));
        JSONObject gnu=current.getJSONObject("libraries").optJSONObject("gnu");
        JSONObject lookups=QnxLinkInterfaces.dynamicLookups(inject);
        Map<String,SortedSet<String>> names=admittedSymbols(current,lookups,originals);
        Map<String,JSONObject> providersByArtifact=new LinkedHashMap<>();
        for(String artifact:QnxLinkInterfaces.ARTIFACTS){
            QnxLinkInterfaces.Inspection product=artifacts.get(artifact);JSONObject imports=QnxLinkInterfaces.imports(product);JSONObject providers=new JSONObject();
            for(String symbol:imports.keySet()){
                String provider=originalProvider(originals,gnu,product.needed(),symbol);
                QnxLinkInterfaces.need(provider!=null,"Ambiguous or unknown original provider: "+symbol);
                providers.put(symbol,provider);names.get(provider).add(symbol);
            }
            providersByArtifact.put(artifact,providers);
        }
        JSONObject libraries=new JSONObject();
        for(String role:QnxLinkInterfaces.ORIGINAL_ROLES){JSONObject symbols=new JSONObject();for(String name:names.get(role))symbols.put(name,originals.get(role).symbols().getJSONObject(name));libraries.put(role,new JSONObject().put("soname",QnxLinkInterfaces.PINS.get(role)[0]).put("sha256",QnxLinkInterfaces.PINS.get(role)[1]).put("symbols",symbols));}
        if(gnu!=null){JSONObject symbols=new JSONObject();for(String name:gnu.getJSONObject("symbols").keySet())symbols.put(name,gnu.getJSONObject("symbols").getJSONObject(name));for(String name:names.get("gnu"))symbols.put(name,gnu.getJSONObject("symbols").getJSONObject(name));libraries.put("gnu",new JSONObject().put("soname",gnu.getString("soname")).put("provenance",gnu.getString("provenance")).put("symbols",symbols));}
        JSONObject refreshed=new JSONObject().put("schemaVersion",1).put("libraries",libraries).put("artifacts",new JSONObject()).put("dynamicLookups",lookups);
        for(String artifact:QnxLinkInterfaces.ARTIFACTS)refreshed.getJSONObject("artifacts").put(artifact,new JSONObject().put("imports",QnxLinkInterfaces.imports(artifacts.get(artifact))).put("needed",new JSONArray(artifacts.get(artifact).needed())).put("providers",providersByArtifact.get(artifact)));
        QnxLinkInterfaces.verifyOriginals(llvm,paths,refreshed,commands);
        QnxLinkInterfaces.verifyProducts(llvm,products,refreshed,inject,commands);
        return new Candidate(refreshed,current);
    }
    static Map<String,SortedSet<String>> admittedSymbols(JSONObject current,JSONObject lookups,Map<String,QnxLinkInterfaces.Inspection> originals){
        Map<String,SortedSet<String>> names=new LinkedHashMap<>();
        for(String role:QnxLinkInterfaces.ROLES){
            // The audited library interface is also consumed by independently linked Agent3 modules.
            SortedSet<String> admitted=new TreeSet<>(current.getJSONObject("libraries").getJSONObject(role).getJSONObject("symbols").keySet());JSONArray dynamic=lookups.optJSONArray(role);
            if(dynamic!=null)for(Object name:dynamic){JSONObject entry=originals.get(role).symbols().optJSONObject((String)name);if(entry!=null&&entry.getBoolean("defined"))admitted.add((String)name);}
            names.put(role,admitted);
        }return names;
    }
    static String originalProvider(Map<String,QnxLinkInterfaces.Inspection> originals,JSONObject gnu,List<String> needed,String symbol){
        String provider=null;
        for(String soname:needed)for(String role:QnxLinkInterfaces.ORIGINAL_ROLES){QnxLinkInterfaces.Inspection original=originals.get(role);if(soname.equals(original.soname())){JSONObject entry=original.symbols().optJSONObject(symbol);if(entry!=null&&entry.getBoolean("defined")&&provider==null)provider=role;}}
        if(provider!=null)return provider;
        if(gnu!=null&&needed.contains(gnu.getString("soname"))&&gnu.getJSONObject("symbols").has(symbol))return "gnu";
        return null;
    }
    /** Default process runner; bounded capture like the product build. */
    public static String run(List<String> command,Map<String,String> environment)throws Exception{
        ProcessBuilder builder=new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT);
        builder.environment().putAll(environment);
        Process process=builder.start();ByteArrayOutputStream capture=new ByteArrayOutputStream();
        try(InputStream stream=process.getInputStream()){byte[] buffer=new byte[8192];for(int n;(n=stream.read(buffer))>=0;){QnxLinkInterfaces.need(capture.size()+n<=16*1024*1024,"Audit command output outside bound");capture.write(buffer,0,n);}}
        int exit=process.waitFor();QnxLinkInterfaces.need(exit==0,"Audit command failed: "+command.get(0)+" exit="+exit);return capture.toString(StandardCharsets.UTF_8);
    }
    public static void main(String[] args)throws Exception{
        Options options=options(args);
        Candidate candidate=audit(options.inject(),options.llvm(),options.products(),options.evidence(),QnxLinkAudit::run);
        QnxLinkInterfaces.need(!Files.exists(options.output()),"Refusing to overwrite an existing inventory; replace the checked-in file after review");
        Files.writeString(options.output(),candidate.data().toString(2)+"\n",StandardCharsets.UTF_8);
        System.out.println(I18nResources.canonicalJson(new JSONObject().put("written",options.output().toString()).put("diffRequiredAgainst",options.inject().resolve("cluster/tools/qnx-link-interface.json").toString())));
    }
}
