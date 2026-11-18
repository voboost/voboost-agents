package ru.voboost.i18n.kzb;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Offline completion only. No device access, stock writes, or runtime compatibility fingerprint. */
public final class KzbBuild {
    private static final Pattern HAN=Pattern.compile("[\\p{IsHan}\\u3000-\\u303F\\uFF00-\\uFFEF]");
    private static final Pattern FORMAT=Pattern.compile("%%|%(?:[1-9][0-9]*\\$)?[-+ #0]*(?:[0-9]+)?(?:\\.[0-9]+)?[sdiufFeEgGxXoc]|%[1-9][0-9]*");
    public record Completed(Map<String,String> values,JSONObject ledger) {}
    private static boolean text(String value){return value.startsWith("res-text:///")&&!value.substring(12).trim().matches("-?[0-9.]+");}
    private static List<String> formats(String value){List<String> out=new ArrayList<>();Matcher matcher=FORMAT.matcher(value);while(matcher.find())if(!matcher.group().equals("%%"))out.add(matcher.group());Collections.sort(out);return out;}
    public static Completed complete(KzbLocales.Bundle bundle,String process,Map<String,String> translations){
        if(!Set.of("gauge","point","light").contains(process))throw new IllegalArgumentException("target process");
        Map<String,String> english=bundle.locales().get("english"),russian=bundle.locales().get("russian");
        if(english==null||english.isEmpty())throw new IllegalArgumentException("English baseline required");
        if(russian==null)russian=Map.of();Map<String,String> out=new LinkedHashMap<>();JSONArray resources=new JSONArray();int fallback=0,translated=0,retained=0,han=0;
        for(var entry:english.entrySet()){
            String key=entry.getKey(),en=entry.getValue(),ru=russian.get(key),value=ru;String source="ru";
            if(text(en)&&(ru==null||ru.isEmpty()||HAN.matcher(ru).find())&&translations.containsKey(key)&&!translations.get(key).isBlank()) {value="res-text:///"+translations.get(key);source="translation";translated++;}
            else if(ru==null||ru.isEmpty()||(text(en)&&HAN.matcher(ru).find())){if(ru!=null&&HAN.matcher(ru).find())han++;value=en;source="en";fallback++;}
            else retained++;
            if(text(en)&&(!value.startsWith("res-text:///")||!formats(en).equals(formats(value))))throw new IllegalArgumentException("format differs: "+key);
            out.put(key,value);resources.put(new JSONObject().put("key",key).put("type","string").put("source",source).put("format",new JSONArray(formats(value))));
        }
        // Preserve native RU-only resource keys; they may hold locale-specific style values.
        for(var entry:russian.entrySet())if(!out.containsKey(entry.getKey())){out.put(entry.getKey(),entry.getValue());resources.put(new JSONObject().put("key",entry.getKey()).put("type","string").put("source","ru").put("format",new JSONArray(formats(entry.getValue()))));retained++;}
        JSONObject ledger=new JSONObject().put("schemaVersion",1).put("owner","i18n-ru").put("targetProcess",process).put("format","KZBF-v3-indexed").put("locale","voboost-ru-"+process).put("compatibilitySchema",1).put("resources",resources).put("expectedReadback",new JSONObject(out)).put("engineAdmission","unverified").put("englishKeys",english.size()).put("retainedRussian",retained).put("englishFallback",fallback).put("translated",translated).put("hanFallback",han).put("stockRussianCoversEnglish",russian.keySet().containsAll(english.keySet()));
        return new Completed(Collections.unmodifiableMap(out),ledger);
    }
    public static void verifyCompletion(KzbLocales.Bundle stock,Completed completed,byte[] pack){
        Map<String,String> actual=KzbLocales.read(pack).locales().get(completed.ledger().getString("locale"));
        if(actual==null||!actual.equals(completed.values()))throw new IllegalArgumentException("pack values differ");
        Map<String,String> english=stock.locales().get("english"),russian=stock.locales().getOrDefault("russian",Map.of());Set<String> keys=new HashSet<>(english.keySet());keys.addAll(russian.keySet());if(!actual.keySet().equals(keys))throw new IllegalArgumentException("English or Russian key lost");
        JSONArray resources=completed.ledger().getJSONArray("resources");Set<String> checked=new HashSet<>();for(int i=0;i<resources.length();i++){JSONObject row=resources.getJSONObject(i);String key=row.getString("key"),source=row.getString("source");if(!checked.add(key)||!actual.containsKey(key))throw new IllegalArgumentException("ledger keys differ");if(source.equals("ru")&&!Objects.equals(actual.get(key),russian.get(key)))throw new IllegalArgumentException("valid Russian value changed");if(source.equals("en")&&!Objects.equals(actual.get(key),english.get(key)))throw new IllegalArgumentException("English fallback changed");if(!Set.of("ru","en","translation").contains(source))throw new IllegalArgumentException("source differs");}if(!checked.equals(keys))throw new IllegalArgumentException("ledger coverage differs");
    }
    private static String quote(String value){StringBuilder out=new StringBuilder("\"");for(int i=0;i<value.length();i++){char c=value.charAt(i);switch(c){case '"':out.append("\\\"");break;case '\\':out.append("\\\\");break;case '\b':out.append("\\b");break;case '\f':out.append("\\f");break;case '\n':out.append("\\n");break;case '\r':out.append("\\r");break;case '\t':out.append("\\t");break;default:if(c<32)out.append(String.format(java.util.Locale.ROOT,"\\u%04x",(int)c));else out.append(c);}}return out.append('"').toString();}
    public static String canonical(Object value){
        if(value instanceof JSONObject object){List<String> keys=new ArrayList<>(object.keySet());keys.sort((left,right)->Arrays.compare(left.codePoints().toArray(),right.codePoints().toArray()));List<String> fields=new ArrayList<>();for(String key:keys)fields.add(quote(key)+":"+canonical(object.get(key)));return "{"+String.join(",",fields)+"}";}
        if(value instanceof JSONArray array){List<String> items=new ArrayList<>();for(int i=0;i<array.length();i++)items.add(canonical(array.get(i)));return "["+String.join(",",items)+"]";}
        if(value instanceof String text)return quote(text);
        return JSONObject.valueToString(value);
    }
    public static void generate(Path input,String process,Path project,Path output)throws Exception{
        if(Files.size(input)>KzbLocales.MAX_BYTES)throw new IllegalArgumentException("input bound");
        generate(Files.readAllBytes(input),process,project,output);
    }
    public static void generate(byte[] input,String process,Path project,Path output)throws Exception{generate(input,process,project,output,"stock");}
    public static void generate(byte[] input,String process,Path project,Path output,String profile)throws Exception{generate(input,process,project,output,profile,(byte[])null);}
    public static String selectFormat(byte[] input,byte[] containerSource){
        KzbLocales.Bundle original=KzbLocales.read(input),observed=containerSource==null?original:KzbLocales.read(containerSource);
        if(!Set.of("KZBF-v3-indexed","KZBF-v3-inline").contains(observed.format())||!observed.locales().containsKey("english")||!observed.locales().containsKey("chinese"))throw new IllegalArgumentException("actual stock KZBF consumer source required");
        KzbStockMetadata.namespace(containerSource==null?input:containerSource);
        if(!original.format().equals("KZB-inline")&&!original.format().equals(observed.format()))throw new IllegalArgumentException("source container formats differ");return observed.format();
    }
    public static void generate(byte[] input,String process,Path project,Path output,String profile,byte[] containerSource)throws Exception{generateSelected(input,process,project,output,profile,selectFormat(input,containerSource));}
    private static void generateSelected(byte[] input,String process,Path project,Path output,String profile,String format)throws Exception{
        if(!Set.of("KZBF-v3-indexed","KZBF-v3-inline").contains(format))throw new IllegalArgumentException("resource pack format");
        if(profile.length()>32||!profile.matches("[a-z0-9]+(?:-[a-z0-9]+)*"))throw new IllegalArgumentException("lexical profile");
        Map<String,String> translations=new LinkedHashMap<>();if(project!=null){if(Files.size(project)>1024*1024)throw new IllegalArgumentException("translation project bound");JSONObject entries=new JSONObject(Files.readString(project)).getJSONObject("entries");for(String key:entries.keySet()){JSONObject entry=entries.getJSONObject(key);translations.put(key,entry.optString("translation",""));}}
        KzbLocales.Bundle stock=KzbLocales.read(input);Completed result=complete(stock,process,translations);byte[] pack=format.equals("KZBF-v3-inline")?KzbLocales.encodeInline("voboost-ru-"+process,result.values()):KzbLocales.encode("voboost-ru-"+process,result.values());result.ledger().put("format",format);verifyCompletion(stock,result,pack);
        Path projectRoot=Paths.get(System.getProperty("i18n.projectDirectory",".")).toAbsolutePath().normalize(),allowed=projectRoot.resolve("build");output=output.toAbsolutePath().normalize();if(!output.startsWith(allowed)||Files.exists(output))throw new IllegalArgumentException("new output must be inside agents/build");
        for(Path parent=output;parent!=null&&parent.startsWith(allowed);parent=parent.getParent())if(Files.isSymbolicLink(parent))throw new IllegalArgumentException("output symlink");
        String ledger=canonical(result.ledger())+"\n";if(pack.length>16*1024*1024||ledger.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>1024*1024)throw new IllegalArgumentException("delivery size bound");
        Files.createDirectories(output);Files.write(output.resolve("qnx-resource-i18n-ru-"+profile+"-"+process+".kzb"),pack,StandardOpenOption.CREATE_NEW);Files.writeString(output.resolve("qnx-resource-i18n-ru-"+profile+"-"+process+".json"),ledger,StandardOpenOption.CREATE_NEW);
        System.out.println(result.ledger().toString(2));
    }
    public static void main(String[] args)throws Exception{
        String profile="stock";Path containerSource=null;String containerPath=null;while(args.length>=2&&(args[0].equals("--profile")||args[0].equals("--container-source")||args[0].equals("--container-path"))){if(args[0].equals("--profile"))profile=args[1];else if(args[0].equals("--container-path"))containerPath=args[1];else containerSource=Paths.get(args[1]);args=Arrays.copyOfRange(args,2,args.length);}
        if((args.length==5||args.length==6)&&args[0].equals("--qnx-image")){if(containerSource!=null)throw new IllegalArgumentException("image consumer probe must use same image");try(QnxLocaleInput image=new QnxLocaleInput(Paths.get(args[1]))){generate(image.read(args[2]),args[3],args.length==6?Paths.get(args[5]):null,Paths.get(args[4]),profile,containerPath==null?null:image.read(containerPath));}return;}
        if(args.length<3||args.length>4||containerPath!=null)throw new IllegalArgumentException("[--profile id] [--container-source stock.kzb] input.kzb process output [translation-project.json]");Path input=Paths.get(args[0]);if(Files.size(input)>KzbLocales.MAX_BYTES)throw new IllegalArgumentException("input bound");if(containerSource!=null&&(!Files.isSameFile(input.toAbsolutePath().getParent(),containerSource.toAbsolutePath().getParent())||Files.size(containerSource)>KzbLocales.MAX_BYTES))throw new IllegalArgumentException("consumer probe must use same stock input directory");generate(Files.readAllBytes(input),args[1],args.length==4?Paths.get(args[3]):null,Paths.get(args[2]),profile,containerSource==null?null:Files.readAllBytes(containerSource));
    }
}
