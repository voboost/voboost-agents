package ru.voboost.qnx;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import ru.voboost.i18n.I18nResources;

/** Audited link metadata. Generated interfaces are link-only; never execute or ship them. */
public final class QnxLinkInterfaces {
    static final List<String> ORIGINAL_ROLES=List.of("libc","socket","ssl","crypto");
    static final List<String> ROLES=List.of("libc","socket","ssl","crypto","gnu");
    /** Types > Code currently applies link-message behavior directly to QNX strings, as Java ports do. */
    public static final Map<String,String[]> PINS=Map.of("libc",new String[]{"libc.so.4","e359175048e592d729e8688c0ba69dbbb089addf45740e7d88ed45b08a392f53"},"socket",new String[]{"libsocket.so.3","f1b620419eba1339b91b9f20cf579d1fd441d6f95b7843e8454384b6f71dfb54"},"ssl",new String[]{"libssl1_1.so.2.1","69f8c9bdc85a0ab814a425502c69a9b9ef9e3e3c370a875d21e59dd11d3aebbb"},"crypto",new String[]{"libcrypto1_1.so.2.1","ca3354fc16488f389b1a0f606632af65b99f4ac7fbbcb06e8440400b486870dd"});
    /** Soname plus SHA-256 of each SHA-pinned original library. */
    public static final Map<String,String[]> SONAMES_PINS=PINS;
    static final List<String> ARTIFACTS=List.of("voboost-cluster-daemon","libvoboost-cluster-inject.so");
    static final Map<String,String> SONAMES=Map.of("libc","libc.so.4","socket","libsocket.so.3","ssl","libssl1_1.so.2.1","crypto","libcrypto1_1.so.2.1","gnu","libstdc++.so.6");
    static final Pattern NAME=Pattern.compile("[A-Za-z_][A-Za-z_0-9]*");
    public interface Commands { String run(List<String> command,Map<String,String> environment)throws Exception; }
    public record Inspection(JSONObject symbols,List<String> needed,String soname,boolean copyRelocations) {}
    private QnxLinkInterfaces(){}
    static void need(boolean value,String message){if(!value)throw new IllegalArgumentException(message);}
    public static String digest(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    static boolean equal(Object a,Object b){return I18nResources.canonicalJson(a).equals(I18nResources.canonicalJson(b));}
    public static JSONObject load(Path file)throws Exception{
        JSONObject data=I18nResources.readJson(file);
        need(data.keySet().equals(Set.of("schemaVersion","libraries","artifacts","dynamicLookups"))&&data.getInt("schemaVersion")==1,"Invalid QNX link inventory schema");
        JSONObject libs=data.getJSONObject("libraries");need(libs.keySet().equals(Set.copyOf(ROLES))&&data.getJSONObject("artifacts").keySet().equals(Set.copyOf(ARTIFACTS)),"Incomplete QNX link inventory");
        for(String role:ROLES){
            JSONObject lib=libs.getJSONObject(role);need(lib.keySet().equals(role.equals("gnu")?Set.of("soname","provenance","symbols"):Set.of("soname","sha256","symbols")),"QNX library field set: "+role);
            if(role.equals("gnu")){need(SONAMES.get(role).equals(lib.getString("soname"))&&lib.getString("provenance").equals("actual-a9-a11-gnu-defined-symbol-interface"),"GNU symbol provenance");}
            else need(PINS.get(role)[0].equals(lib.getString("soname"))&&PINS.get(role)[1].equals(lib.getString("sha256")),"QNX original identity mismatch: "+role);
            JSONObject symbols=lib.getJSONObject("symbols");need(!symbols.isEmpty(),"Empty QNX library symbols");
            for(String name:symbols.keySet()){
                JSONObject s=symbols.getJSONObject(name);Set<String> keys=new HashSet<>(s.keySet());keys.remove("defaultVersion");
                need(NAME.matcher(name).matches()&&keys.equals(Set.of("type","binding","visibility","size","defined")),"Invalid QNX symbol metadata");
                Object size=s.get("size");need(size instanceof Integer||size instanceof Long,"Invalid QNX symbol size");
                need(Set.of("FUNC","OBJECT").contains(s.getString("type"))&&Set.of("GLOBAL","WEAK").contains(s.getString("binding"))&&"DEFAULT".equals(s.getString("visibility"))&&Boolean.TRUE.equals(s.get("defined"))&&s.getLong("size")>=0&&s.getLong("size")<=1048576&&(!"OBJECT".equals(s.getString("type"))||s.getLong("size")>0),"Unsupported QNX symbol: "+name);
                if(s.has("defaultVersion"))need(s.getString("defaultVersion").matches("[A-Za-z_0-9.]+"),"Invalid QNX symbol version");
            }
        }return data;
    }
    public static Inspection parseInspection(String symbolsText,String dynamicText){
        JSONObject symbols=new JSONObject();
        for(String line:symbolsText.split("\\R")){
            String[] f=line.trim().split("\\s+");if(f.length!=8||!f[0].matches("\\d+:"))continue;
            if(!Set.of("GLOBAL","WEAK").contains(f[4]))continue;
            String name=f[7],version=null;boolean defined=!"UND".equals(f[6]);
            if(defined&&name.contains("@@")){int at=name.indexOf("@@");version=name.substring(at+2);name=name.substring(0,at);}
            if(!NAME.matcher(name).matches()){need(defined,"Unsupported versioned or non-C dynamic symbol: "+name);continue;}
            long size;try{size=Long.parseLong(f[2]);}catch(NumberFormatException bad){throw new IllegalArgumentException("Invalid dynamic symbol size",bad);}
            JSONObject item=new JSONObject().put("type",f[3]).put("binding",f[4]).put("visibility",f[5]).put("size",size).put("defined",defined);
            if(version!=null)item.put("defaultVersion",version);symbols.put(name,item);
        }
        List<String> needed=new ArrayList<>();Matcher m=Pattern.compile("\\(NEEDED\\).*\\[([^]]+)\\]").matcher(dynamicText);while(m.find())needed.add(m.group(1));
        List<String> names=new ArrayList<>();m=Pattern.compile("\\(SONAME\\).*\\[([^]]+)\\]").matcher(dynamicText);while(m.find())names.add(m.group(1));
        return new Inspection(symbols,needed,names.size()==1?names.get(0):null,symbolsText.contains("R_AARCH64_COPY"));
    }
    static Inspection inspect(Path llvm,Path file,Commands commands,JSONObject auditedLibrary)throws Exception{
        String text=commands.run(List.of(llvm.resolve("llvm-readelf").toString(),"--dyn-syms","--dyn-relocations","--wide",file.toString()),Map.of());
        String dynamic=commands.run(List.of(llvm.resolve("llvm-readelf").toString(),"--dynamic","--wide",file.toString()),Map.of());
        Inspection result=parseInspection(text,dynamic);
        if(result.symbols().isEmpty()){
            need(auditedLibrary!=null&&digest(Files.readAllBytes(file)).equals(auditedLibrary.getString("sha256")),"No complete dynamic symbol table: "+file);
            return new Inspection(sectionlessExports(Files.readAllBytes(file)),result.needed(),result.soname(),result.copyRelocations());
        }return result;
    }
    /** Sectionless OEM libc fallback; bounds-checked ELF/GNU hash, never used for products. */
    static JSONObject sectionlessExports(byte[] data){
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);need(data.length>=64&&b.getInt(0)==0x464c457f&&data[4]==2&&data[5]==1&&Short.toUnsignedInt(b.getShort(18))==183,"Expected original AArch64 little-endian ELF");
        long ph=b.getLong(32);int size=Short.toUnsignedInt(b.getShort(54)),count=Short.toUnsignedInt(b.getShort(56));need(size==56&&count<=128,"ELF program header bounds");bounds(ph,(long)count*size,data.length);
        List<long[]> loads=new ArrayList<>();long dynamic=-1,dynamicSize=0;
        for(int i=0;i<count;i++){int at=(int)(ph+i*56L);long off=b.getLong(at+8),address=b.getLong(at+16),length=b.getLong(at+32);bounds(off,length,data.length);int kind=b.getInt(at);if(kind==1)loads.add(new long[]{off,address,length});if(kind==2){need(dynamic<0,"Duplicate dynamic segment");dynamic=off;dynamicSize=length;}}
        need(dynamic>=0&&dynamicSize%16==0,"ELF dynamic bounds");Map<Long,Long> tags=new HashMap<>();
        for(long at=dynamic;at<dynamic+dynamicSize;at+=16){long tag=b.getLong((int)at);if(tag==0)break;tags.put(tag,b.getLong((int)at+8));}
        need(tags.containsKey(5L)&&tags.containsKey(6L)&&tags.getOrDefault(11L,0L)==24&&tags.containsKey(0x6ffffef5L),"Sectionless dynamic symbol tags");
        long strings=address(loads,tags.get(5L)),symbols=address(loads,tags.get(6L)),hash=address(loads,tags.get(0x6ffffef5L));bounds(hash,16,data.length);
        long buckets=Integer.toUnsignedLong(b.getInt((int)hash)),first=Integer.toUnsignedLong(b.getInt((int)hash+4)),bloom=Integer.toUnsignedLong(b.getInt((int)hash+8));
        need(buckets>0&&buckets<=1048576&&bloom<=1048576,"GNU hash dimensions");long bucket=hash+16+8*bloom;bounds(bucket,4*buckets,data.length);long chain=bucket+4*buckets,upper=0;
        for(int i=0;i<buckets;i++)upper=Math.max(upper,Integer.toUnsignedLong(b.getInt((int)(bucket+4L*i))));need(upper>=first,"Original export hash empty");
        while(true){long at=chain+4*(upper-first);bounds(at,4,data.length);long word=Integer.toUnsignedLong(b.getInt((int)at));upper++;if((word&1)!=0)break;}
        bounds(symbols,upper*24,data.length);JSONObject out=new JSONObject();
        for(long i=first;i<upper;i++){int at=(int)(symbols+i*24);long name=Integer.toUnsignedLong(b.getInt(at));int info=Byte.toUnsignedInt(data[at+4]),other=Byte.toUnsignedInt(data[at+5]),section=Short.toUnsignedInt(b.getShort(at+6));String s=zero(data,strings+name);
            int binding=info>>>4,kind=info&15;if(section==0||!Set.of(1,2).contains(binding)||!NAME.matcher(s).matches()||!Set.of(1,2,10).contains(kind))continue;
            out.put(s,new JSONObject().put("type",kind==1?"OBJECT":kind==2?"FUNC":"IFUNC").put("binding",binding==2?"WEAK":"GLOBAL").put("visibility",List.of("DEFAULT","INTERNAL","HIDDEN","PROTECTED").get(other&3)).put("size",b.getLong(at+16)).put("defined",true));
        }return out;
    }
    static void bounds(long at,long length,int total){need(at>=0&&length>=0&&at<=total&&length<=total-at,"ELF file bounds");}
    static long address(List<long[]> loads,long value){for(long[] p:loads)if(value>=p[1]&&value-p[1]<p[2])return p[0]+value-p[1];throw new IllegalArgumentException("ELF dynamic address outside file-backed LOAD");}
    static String zero(byte[] data,long at){bounds(at,1,data.length);int end=(int)at;while(end<data.length&&data[end]!=0){need(data[end]>=0,"Non-ASCII dynamic symbol");end++;}need(end<data.length,"Unterminated dynamic symbol");return new String(data,(int)at,end-(int)at,StandardCharsets.US_ASCII);}
    static JSONObject imports(Inspection actual){JSONObject out=new JSONObject();for(String name:new TreeSet<>(actual.symbols().keySet())){JSONObject s=actual.symbols().getJSONObject(name);if(!s.getBoolean("defined")&&!"WEAK".equals(s.getString("binding")))out.put(name,s);}return out;}
    static JSONObject dynamicLookups(Path root)throws Exception{
        String text=Files.readString(root.resolve("cluster/native/src/tls.rs"));
        JSONObject lookups=new JSONObject();
        for(String role:List.of("ssl","crypto")){Set<String> names=new TreeSet<>();Matcher m=Pattern.compile("symbol\\("+role+", \"([A-Za-z_0-9]+)\"\\)").matcher(text);while(m.find())names.add(m.group(1));lookups.put(role,new JSONArray(names));}
        return lookups;
    }
    public static void verifyOriginals(Path llvm,Map<String,Path> paths,JSONObject data,Commands commands)throws Exception{
        for(String role:ORIGINAL_ROLES){JSONObject lib=data.getJSONObject("libraries").getJSONObject(role);Path file=paths.get(role);need(digest(Files.readAllBytes(file)).equals(lib.getString("sha256")),"Original link input hash mismatch: "+role);Inspection actual=inspect(llvm,file,commands,lib);need(lib.getString("soname").equals(actual.soname()),"Original SONAME mismatch: "+role);JSONObject expected=lib.getJSONObject("symbols");for(String name:expected.keySet())need(actual.symbols().has(name)&&equal(actual.symbols().get(name),expected.get(name)),"Original symbol interface mismatch: "+role+":"+name);}
    }
    public static List<Path> generate(Path llvm,Path work,JSONObject data,Commands commands)throws Exception{
        List<Path> libraries=new ArrayList<>();
        for(String role:ROLES){JSONObject lib=data.getJSONObject("libraries").getJSONObject(role),symbols=lib.getJSONObject("symbols");StringBuilder text=new StringBuilder();int index=0;
            for(String name:new TreeSet<>(symbols.keySet())){JSONObject s=symbols.getJSONObject(name);String weak="WEAK".equals(s.getString("binding"))?"__attribute__((weak)) ":"",id="vbc_symbol_"+index++;
                if("OBJECT".equals(s.getString("type")))text.append(weak).append("unsigned char ").append(id).append('[').append(s.getLong("size")).append("] __asm__(\"").append(name).append("\");\n");
                else text.append(weak).append("void ").append(id).append("(void) __asm__(\"").append(name).append("\"); ").append(weak).append("void ").append(id).append("(void) {}\n");
            }
            Path source=work.resolve(role+"-interface.c"),object=work.resolve(role+"-interface.o"),out=work.resolve(role+"-interface.so");Files.writeString(source,text);
            commands.run(List.of(llvm.resolve("clang").toString(),"--target=aarch64-none-elf","-fPIC","-ffreestanding","-fno-builtin","-c",source.toString(),"-o",object.toString()),Map.of());
            commands.run(List.of(llvm.resolve("ld.lld").toString(),"-shared","--hash-style=gnu","-soname",lib.getString("soname"),object.toString(),"-o",out.toString()),Map.of());if(!role.equals("ssl")&&!role.equals("gnu"))libraries.add(out);
        }return libraries;
    }
    public static void verifyProducts(Path llvm,Path out,JSONObject data,Path root,Commands commands)throws Exception{
        String tls=Files.readString(root.resolve("cluster/native/src/tls.rs"));JSONObject lookups=new JSONObject();
        Map<String,Set<String>> alternatives=new HashMap<>();Matcher alt=Pattern.compile("symbol\\((ssl|crypto), \"([A-Za-z_0-9]+)\"\\)\\s*\\.or_else\\(\\|_\\| symbol\\(\\1, \"([A-Za-z_0-9]+)\"\\)\\)").matcher(tls);
        while(alt.find()){alternatives.computeIfAbsent(alt.group(1)+":"+alt.group(2),x->new HashSet<>()).add(alt.group(3));alternatives.computeIfAbsent(alt.group(1)+":"+alt.group(3),x->new HashSet<>()).add(alt.group(2));}
        for(String role:List.of("ssl","crypto")){Set<String> names=new TreeSet<>();Matcher m=Pattern.compile("symbol\\("+role+", \"([A-Za-z_0-9]+)\"\\)").matcher(tls);while(m.find())names.add(m.group(1));lookups.put(role,new JSONArray(names));JSONObject available=data.getJSONObject("libraries").getJSONObject(role).getJSONObject("symbols");for(String name:names)need(available.has(name)||alternatives.getOrDefault(role+":"+name,Set.of()).stream().anyMatch(available::has),"Unknown original dynamic lookup: "+role+":"+name);}
        need(equal(lookups,data.getJSONObject("dynamicLookups")),"QNX dynamic lookup inventory changed; original-library review required");
        for(String name:ARTIFACTS){Inspection actual=inspect(llvm,out.resolve(name),commands,null);need(!actual.copyRelocations(),"QNX COPY relocation forbidden: "+name);
            for(String symbol:actual.symbols().keySet()){JSONObject s=actual.symbols().getJSONObject(symbol);need(s.getBoolean("defined")||!"WEAK".equals(s.getString("binding")),"New weak QNX import requires explicit interface review: "+name);}
            JSONObject expected=data.getJSONObject("artifacts").getJSONObject(name);need(equal(imports(actual),expected.getJSONObject("imports"))&&equal(new JSONArray(actual.needed()),expected.getJSONArray("needed")),"QNX import interface changed: "+name);
            for(String symbol:expected.getJSONObject("imports").keySet()){String provider=null;for(Object needed:expected.getJSONArray("needed"))for(String role:ROLES){JSONObject lib=data.getJSONObject("libraries").getJSONObject(role);if(needed.equals(lib.getString("soname"))&&lib.getJSONObject("symbols").has(symbol)&&provider==null)provider=role;}
                need(provider!=null&&provider.equals(expected.getJSONObject("providers").getString(symbol)),"Ambiguous or incompatible QNX symbol provider: "+symbol);
                String type=data.getJSONObject("libraries").getJSONObject(provider).getJSONObject("symbols").getJSONObject(symbol).getString("type");need(type.equals(expected.getJSONObject("imports").getJSONObject(symbol).getString("type"))||type.equals("IFUNC"),"Ambiguous or incompatible QNX symbol provider: "+symbol);
            }
        }
    }
}
