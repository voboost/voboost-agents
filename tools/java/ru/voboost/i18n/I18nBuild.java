package ru.voboost.i18n;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;
import org.w3c.dom.Element;

/** Build-only entry point; no Python, OEM APKs, source hashes or extra dependencies. */
public final class I18nBuild {
    static final String NAME = "resource-i18n-ru-setting-a9";
    private I18nBuild() {}
    public static void main(String[] arguments) throws Exception {
        I18nResources.require(arguments.length > 0,"command-required");
        Map<String,List<String>> args = new LinkedHashMap<>();
        for (int i = 1; i < arguments.length; i += 2) {
            I18nResources.require(i+1 < arguments.length && arguments[i].startsWith("--"),"argument-pair-required");
            args.computeIfAbsent(arguments[i].substring(2), key -> new ArrayList<>()).add(arguments[i+1]);
        }
        switch (arguments[0]) {
            case "build": buildAll(paths(args,"source"),path(args,"output"),path(args,"aapt2"),path(args,"android-jar")); break;
            case "generate": I18nResources.generate(paths(args,"base"),paths(args,"english"),paths(args,"russian"),one(args,"package"),one(args,"overlay-package"),path(args,"output"),
                args.containsKey("select") ? new TreeSet<>(args.get("select")) : null,args.containsKey("completion-inventory") ? I18nResources.readJson(path(args,"completion-inventory")) : null); break;
            case "inventory": I18nInventory.build(paths(args,"base"),paths(args,"english"),paths(args,"source-english"),paths(args,"source-russian"),I18nResources.readJson(path(args,"policy")),paths(args,"corrected-english"),path(args,"output")); break;
            case "structural-policy": I18nResources.writeJson(path(args,"output"),I18nInventory.structuralPolicy(I18nResources.readJson(path(args,"policy")),paths(args,"base"),paths(args,"english"),paths(args,"source-russian"))); break;
            case "normalize-ledger": normalizeLedger(path(args,"source"),path(args,"strings"),path(args,"output")); break;
            case "english-readback": englishReadback(path(args,"source")); break;
            case "compare": compare(path(args,"left"),path(args,"right")); break;
            case "compare-apk": compareApk(path(args,"left"),path(args,"right")); break;
            case "proposal-patch": {
                JSONObject ledger=I18nResources.readJson(path(args,"normalized"));
                JSONArray patch=new JSONArray().put(new JSONObject().put("op","remove").put("path","/targetApkSha256"))
                    .put(new JSONObject().put("op","add").put("path","/compatibility").put("value",ledger.getJSONObject("compatibility")));
                Files.writeString(path(args,"output"),I18nResources.canonicalJson(patch)+"\n");break;
            }
            default: throw new IllegalArgumentException("unknown-command");
        }
    }
    private static String one(Map<String,List<String>> args,String key) { List<String> value=args.get(key); I18nResources.require(value!=null&&value.size()==1,"one-argument-required:"+key); return value.get(0); }
    private static Path path(Map<String,List<String>> args,String key) { return Paths.get(one(args,key)); }
    private static List<Path> paths(Map<String,List<String>> args,String key) { List<Path> out=new ArrayList<>(); for(String value:args.getOrDefault(key,List.of()))out.add(Paths.get(value));return out; }

    public static void normalizeLedger(Path source,Path strings,Path output) throws Exception {
        JSONObject old=I18nResources.readJson(source);old.remove("targetApkSha256");
        old.put("compatibility",compatibility(I18nResources.inventory(List.of(strings)),old.getString("targetPackage")));
        I18nResources.writeJson(output,old);
    }
    /** One designated writer materializes the signed English readback map from actual reviewed English values; exclusive guard like English materialization. */
    public static void englishReadback(Path source) throws Exception {
        Path ledgerPath=source.resolve("completion-ledger.json"),englishPath=source.resolve("english.xml");
        JSONObject ledger=I18nResources.readJson(ledgerPath);
        I18nResources.require(!ledger.has("expectedEnglishReadback"),"english-readback-already-exists");
        JSONObject readback=ledger.getJSONObject("expectedReadback");
        I18nResources.require(readback.length()>0&&readback.length()<=64,"resource-readback-size");
        SortedMap<String,Element> english=I18nResources.inventory(List.of(englishPath));
        JSONObject map=new JSONObject();
        for(String name:readback.keySet()) {
            Element value=english.get("string/"+name);
            I18nResources.require(value!=null&&I18nResources.children(value).isEmpty(),"english-readback-source-missing:"+name);
            String text=value.getTextContent();
            I18nResources.require(!text.isEmpty()&&text.length()<=16384,"english-readback-value-invalid:"+name);
            map.put(name,text);
        }
        ledger.put("expectedEnglishReadback",map);
        I18nResources.writeJson(ledgerPath,ledger);
    }
    public static JSONObject compatibility(SortedMap<String,Element> values,String targetPackage) {
        JSONObject contract=new JSONObject().put("schemaVersion",1).put("targetPackage",targetPackage);
        JSONArray resources=new JSONArray();
        for(Map.Entry<String,Element> row:values.entrySet()) {
            Element value=row.getValue();
            boolean formatted=!"false".equals(value.getAttribute("formatted"));
            JSONObject item=new JSONObject().put("resource",row.getKey()).put("type",I18nResources.type(value));
            if(!formatted)item.put("formatted",false);
            if("string".equals(I18nResources.type(value)))item.put("format",new JSONArray(I18nResources.placeholders(value)));
            else {
                JSONArray items=new JSONArray();for(Element child:I18nResources.children(value)) {
                    boolean itemFormatted=formatted&&!"false".equals(child.getAttribute("formatted"));
                    JSONObject entry=new JSONObject().put("format",new JSONArray(itemFormatted?I18nResources.placeholders(child):List.of()));
                    if(!itemFormatted)entry.put("formatted",false);
                    if(child.hasAttribute("quantity"))entry.put("quantity",child.getAttribute("quantity"));items.put(entry);
                }
                item.put("items",items);
            }
            resources.put(item);
        }
        return contract.put("resources",resources);
    }
    /** Every owner is explicit; duplicate/unsafe profiles fail before a compiler or output mutation. */
    static List<String> profileNames(List<Path> sources) {
        I18nResources.require(!sources.isEmpty()&&sources.size()<=16,"resource-owner-count");
        Set<String> unique=new TreeSet<>();List<String> names=new ArrayList<>();
        for(Path source:sources) {
            String profile=source.getFileName().toString();
            I18nResources.require(profile.matches("[a-z0-9]+(?:-[a-z0-9]+)*")&&profile.length()<=64,"resource-owner-name");
            I18nResources.require(unique.add(profile),"resource-owner-duplicate");names.add("resource-i18n-ru-"+profile);
        }
        return names;
    }
    public static void buildAll(List<Path> sources,Path output,Path aapt2,Path androidJar)throws Exception {
        List<String> names=profileNames(sources);
        Files.createDirectories(output);
        Set<String> oldFiles=declaredOutputs(output);
        Path work=Files.createTempDirectory(output,"owners-");
        try {
            JSONArray artifacts=new JSONArray();
            for(int i=0;i<sources.size();i++) {
                String name=names.get(i);Path owner=work.resolve(name);
                build(sources.get(i),owner,aapt2,androidJar,name);
                artifacts.put(new JSONObject().put("apk",name+".apk").put("ledger",name+".json"));
            }
            // Publish the declaration only once every owner compiled successfully.
            for(String name:names)for(String suffix:List.of(".apk",".json"))
                Files.move(work.resolve(name).resolve(name+suffix),output.resolve(name+suffix),StandardCopyOption.REPLACE_EXISTING);
            Set<String> current=new HashSet<>();for(String name:names){current.add(name+".apk");current.add(name+".json");}
            for(String previous:oldFiles)if(!current.contains(previous))Files.delete(output.resolve(previous));
            I18nResources.writeJson(output.resolve("resource-artifacts.json"),new JSONObject().put("schemaVersion",1).put("owner","i18n-ru").put("artifacts",artifacts));
        }finally{deleteOwnedTree(work);}
    }
    static Set<String> declaredOutputs(Path output)throws Exception {
        I18nResources.require(!Files.isSymbolicLink(output),"resource-output-directory-symlink");
        Path index=output.resolve("resource-artifacts.json");Set<String> declared=new HashSet<>();
        if(Files.exists(index,LinkOption.NOFOLLOW_LINKS)) {
            I18nResources.require(Files.isRegularFile(index,LinkOption.NOFOLLOW_LINKS)&&Files.size(index)<=65536,"resource-output-index-bound");
            final JSONObject value;
            try(InputStream input=Files.newInputStream(index,LinkOption.NOFOLLOW_LINKS)) {
                byte[] bytes=input.readNBytes(65537);
                I18nResources.require(bytes.length>0&&bytes.length<=65536,"resource-output-index-bound");
                value=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            }
            I18nResources.require(value.keySet().equals(Set.of("schemaVersion","owner","artifacts"))&&value.optInt("schemaVersion")==1&&"i18n-ru".equals(value.optString("owner")),"resource-output-index-owner");
            JSONArray rows=value.getJSONArray("artifacts");I18nResources.require(rows.length()>0&&rows.length()<=16,"resource-output-index-count");
            for(Object raw:rows) {
                JSONObject row=(JSONObject)raw;String apk=row.getString("apk"),ledger=row.getString("ledger");
                I18nResources.require(row.keySet().equals(Set.of("apk","ledger"))&&apk.matches("resource-i18n-ru-[a-z0-9]+(?:-[a-z0-9]+)*\\.apk")&&ledger.equals(apk.substring(0,apk.length()-4)+".json")&&declared.add(apk)&&declared.add(ledger),"resource-output-index-pair");
            }
        }
        try(var files=Files.list(output)) {for(Path file:files.toList())
            I18nResources.require(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&(file.equals(index)||declared.contains(file.getFileName().toString())),"resource-output-foreign-file");}
        return declared;
    }
    public static void build(Path source,Path output,Path aapt2,Path androidJar) throws Exception {
        build(source,output,aapt2,androidJar,NAME);
    }
    private static void build(Path source,Path output,Path aapt2,Path androidJar,String artifactName) throws Exception {
        JSONObject ledger=I18nResources.readJson(source.resolve("completion-ledger.json"));
        I18nResources.require(ledger.optInt("schema",-1)==1&&"complete-ui-owner".equals(ledger.optString("scope")),"resource-completion-ledger-invalid");
        I18nResources.require(!ledger.has("targetApkSha256")&&ledger.has("compatibility"),"resource-compatibility-probes-required");
        SortedMap<String,Element> resources=I18nResources.inventory(List.of(source.resolve("strings.xml")));
        I18nResources.require(I18nResources.canonicalJson(ledger.getJSONObject("compatibility")).equals(I18nResources.canonicalJson(compatibility(resources,ledger.getString("targetPackage")))),"resource-compatibility-contract-mismatch");
        JSONObject readback=ledger.getJSONObject("expectedReadback");
        I18nResources.require(readback.length()>0&&readback.length()<=64,"resource-readback-size");
        for(String name:readback.keySet()) {
            Element value=resources.get("string/"+name);
            I18nResources.require(value!=null&&I18nResources.children(value).isEmpty()&&value.getTextContent().equals(readback.get(name)),"resource-readback-value-mismatch:"+name);
        }
        Set<String> declared=new TreeSet<>();for(Object row:ledger.getJSONArray("resources"))I18nResources.require(declared.add(((JSONObject)row).getString("resource")),"resource-completion-duplicate");
        I18nResources.require(declared.equals(resources.keySet())&&declared.size()==ledger.getInt("russianResources")+ledger.getInt("englishFallbackResources"),"resource-completion-count-mismatch");
        Element manifest=I18nResources.parse(source.resolve("AndroidManifest.xml")).getDocumentElement();
        I18nResources.require("manifest".equals(manifest.getTagName())&&ledger.getString("overlayPackage").equals(manifest.getAttribute("package")),"resource-manifest-package-mismatch");
        List<Element> overlays=new ArrayList<>(),applications=new ArrayList<>();
        for(Element child:I18nResources.children(manifest)) {
            if("overlay".equals(child.getTagName()))overlays.add(child);
            if("application".equals(child.getTagName()))applications.add(child);
        }
        I18nResources.require(overlays.size()==1,"resource-manifest-one-overlay-required");
        Element overlay=overlays.get(0);
        I18nResources.require(ledger.getString("targetPackage").equals(overlay.getAttributeNS(I18nResources.ANDROID,"targetPackage")),"resource-manifest-target-mismatch");
        I18nResources.require("false".equals(overlay.getAttributeNS(I18nResources.ANDROID,"isStatic")),"resource-manifest-must-be-mutable");
        I18nResources.require(applications.size()==1&&"false".equals(applications.get(0).getAttributeNS(I18nResources.ANDROID,"hasCode")),"resource-manifest-must-be-code-free");
        Path englishPath=source.resolve("english.xml");
        I18nResources.require(Files.isRegularFile(englishPath),"resource-English-input-required");
        I18nResources.admitResources(source.resolve("strings.xml"));
        I18nResources.admitResources(englishPath);
        SortedMap<String,Element> english=I18nResources.inventory(List.of(englishPath));
        I18nResources.require(english.keySet().equals(resources.keySet()),"resource-English-key-set-mismatch");
        for(String key:english.keySet())I18nResources.validate(english.get(key),resources.get(key),key);
        I18nResources.require(ledger.has("expectedEnglishReadback"),"english-readback-required");
        JSONObject englishReadback=ledger.getJSONObject("expectedEnglishReadback");
        I18nResources.require(englishReadback.length()>0&&englishReadback.length()<=64,"english-readback-size");
        for(String name:englishReadback.keySet()) {
            Element value=resources.get("string/"+name);
            I18nResources.require(value!=null&&I18nResources.children(value).isEmpty()&&english.containsKey("string/"+name),"english-readback-key-invalid:"+name);
            Object raw=englishReadback.get(name);
            I18nResources.require(raw instanceof String&&((String)raw).isEmpty()==false&&((String)raw).length()<=16384,"english-readback-value-invalid:"+name);
            I18nResources.require(((String)raw).equals(english.get("string/"+name).getTextContent()),"english-readback-value-mismatch:"+name);
        }
        // RU contributes only values-ru. Its English witness observes unchanged native text.
        JSONObject nativeInputs=I18nEnglishBuild.nativeInputs(source);
        JSONObject nativeEnglish=nativeInputs.getJSONObject("nativeEnglishReadback");
        I18nResources.require(nativeEnglish.length()>0&&nativeEnglish.length()<=64,"native-English-readback-size");
        Set<String> deltaKeys=new TreeSet<>();
        for(Object key:nativeInputs.getJSONArray("deltaKeys"))deltaKeys.add((String)key);
        for(String name:nativeEnglish.keySet()) {
            Object value=nativeEnglish.get(name);
            I18nResources.require(name.matches("[A-Za-z_][A-Za-z0-9_.]*")&&resources.containsKey("string/"+name)
                    && !deltaKeys.contains("string/"+name)&&value instanceof String&&!((String)value).isEmpty()
                    &&((String)value).length()<=16384&&!I18nEnglishDelta.hasHan((String)value),"native-English-readback-invalid:"+name);
        }
        I18nResources.require(nativeEnglish.keySet().stream().anyMatch(readback::has),"native-English-Chinese-witness-overlap-required");
        Files.createDirectories(output);Path work=Files.createTempDirectory(output,"compile-");
        try {
            Files.createDirectories(work.resolve("res/values-ru"));Files.copy(source.resolve("AndroidManifest.xml"),work.resolve("AndroidManifest.xml"));Files.copy(source.resolve("strings.xml"),work.resolve("res/values-ru/strings.xml"));
            Path apk=compile(work,aapt2,androidJar);Files.copy(apk,output.resolve(artifactName+".apk"),StandardCopyOption.REPLACE_EXISTING);
        }finally{deleteOwnedTree(work);}
        JSONObject paired=new JSONObject(ledger.toString()).put("expectedEnglishReadback",nativeEnglish);
        I18nResources.writeJson(output.resolve(artifactName+".json"),paired);
        I18nResources.writeJson(output.resolve("resource-artifacts.json"),new JSONObject().put("schemaVersion",1).put("owner","i18n-ru").put("artifacts",new JSONArray().put(new JSONObject().put("apk",artifactName+".apk").put("ledger",artifactName+".json"))));
    }
    static void writePairedLedger(Path source,Path output)throws Exception{
        I18nResources.writeJson(output,I18nResources.readJson(source));
    }
    public static Path compile(Path work,Path aapt2,Path androidJar) throws Exception {
        run(List.of(aapt2.toString(),"compile","--dir",work.resolve("res").toString(),"-o",work.resolve("resources.zip").toString()));
        Path apk=work.resolve("unsigned.apk");
        run(List.of(aapt2.toString(),"link","-o",apk.toString(),"--manifest",work.resolve("AndroidManifest.xml").toString(),"-I",androidJar.toString(),"-0","xml","--no-resource-removal","--auto-add-overlay",work.resolve("resources.zip").toString()));
        Path stored=work.resolve("manifest-stored.apk");storeManifest(apk,stored);Files.move(stored,apk,StandardCopyOption.REPLACE_EXISTING);return apk;
    }
    static void storeManifest(Path source,Path output) throws Exception {
        try(ZipFile zip=new ZipFile(source.toFile());ZipOutputStream out=new ZipOutputStream(Files.newOutputStream(output))) {
            for(Enumeration<? extends ZipEntry> entries=zip.entries();entries.hasMoreElements();) {
                ZipEntry item=entries.nextElement();byte[] data;try(InputStream in=zip.getInputStream(item)){data=in.readAllBytes();}
                ZipEntry replacement=new ZipEntry(item.getName());replacement.setTime(item.getTime());replacement.setComment(item.getComment());
                replacement.setMethod("AndroidManifest.xml".equals(item.getName())?ZipEntry.STORED:item.getMethod());
                if(replacement.getMethod()==ZipEntry.STORED){CRC32 crc=new CRC32();crc.update(data);replacement.setSize(data.length);replacement.setCompressedSize(data.length);replacement.setCrc(crc.getValue());}
                out.putNextEntry(replacement);out.write(data);out.closeEntry();
            }
        }
    }
    private static void run(List<String> command)throws Exception{Process process=new ProcessBuilder(command).inheritIO().start();I18nResources.require(process.waitFor()==0,"resource-compiler-failed:"+command.get(1));}
    public static void deleteOwnedTree(Path root)throws Exception{try(java.util.stream.Stream<Path> paths=Files.walk(root)){for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}}
    public static void compareApk(Path left,Path right)throws Exception{
        try (ZipFile a=new ZipFile(left.toFile());ZipFile b=new ZipFile(right.toFile())) {
            for(String name:List.of("AndroidManifest.xml","resources.arsc")) {
                byte[] x,y;
                try(InputStream in=a.getInputStream(a.getEntry(name))){x=in.readAllBytes();}
                try(InputStream in=b.getInputStream(b.getEntry(name))){y=in.readAllBytes();}
                I18nResources.require(Arrays.equals(x,y),"compiled-entry-parity-mismatch:"+name);
                System.out.println("Compiled entry byte parity PASS="+name+" bytes="+x.length);
            }
        }
    }
    public static void compare(Path left,Path right)throws Exception{
        SortedMap<String,Element> a=I18nResources.inventory(List.of(left)),b=I18nResources.inventory(List.of(right));
        I18nResources.require(a.keySet().equals(b.keySet()),"comparison-resource-set-mismatch");
        for(String key:a.keySet())I18nResources.require(I18nResources.xml(a.get(key)).equals(I18nResources.xml(b.get(key))),"comparison-resource-body-mismatch:"+key);
        System.out.println("Resource semantic parity PASS="+a.size());
    }
}
