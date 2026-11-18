package ru.voboost.i18n.kzb;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/** Bounded offline locale reader. It never edits an OEM bundle. */
public final class KzbLocales {
    public static final int MAX_BYTES=64*1024*1024, MAX_RESOURCES=65536, MAX_STRINGS=262144, MAX_PAIRS=65536;
    public record Bundle(String format, Map<String,Map<String,String>> locales) {}
    private final byte[] data;
    private KzbLocales(byte[] bytes) { if(bytes.length>MAX_BYTES) throw bad("bundle size"); data=bytes; }
    private static IllegalArgumentException bad(String message){return new IllegalArgumentException(message);}
    private void span(int at,long length){if(at<0||length<0||at+(long)length>data.length)throw bad("truncated span");}
    private int u32(int at,boolean little){span(at,4); long n=Integer.toUnsignedLong(ByteBuffer.wrap(data,at,4).order(little?ByteOrder.LITTLE_ENDIAN:ByteOrder.BIG_ENDIAN).getInt());if(n>Integer.MAX_VALUE)throw bad("integer bound");return (int)n;}
    private int u16(int at,boolean little){span(at,2);return Short.toUnsignedInt(ByteBuffer.wrap(data,at,2).order(little?ByteOrder.LITTLE_ENDIAN:ByteOrder.BIG_ENDIAN).getShort());}
    private String text(int at,int length){span(at,length);if(length>1048576)throw bad("string bound");try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data,at,length)).toString();}catch(CharacterCodingException e){throw bad("invalid UTF8");}}
    private int end(int at,int limit){span(at,0);int max=(int)Math.min(Math.min((long)limit,data.length),at+1048577L);for(int i=at;i<max;i++)if(data[i]==0)return i;throw bad("unterminated string");}
    private void zeros(int at,int count){span(at,count);for(int i=at;i<at+count;i++)if(data[i]!=0)throw bad("unsupported locale header");}
    private static int align(int at){return (at+3)&~3;}
    private static void pair(Map<String,String> out,String key,String value){if(key.isEmpty()||out.putIfAbsent(key,value)!=null)throw bad("duplicate or empty locale key");}
    private Map<String,String> table(int off,int size,boolean indexed,List<String> pool){
        span(off,size);zeros(off,indexed?16:20);int count=u32(off+(indexed?16:20),true),at=off+(indexed?20:24);
        if(count>MAX_PAIRS)throw bad("pair count");Map<String,String> out=new LinkedHashMap<>();
        if(indexed&&size!=20+8L*count)throw bad("indexed exact span");
        for(int i=0;i<count;i++){
            if(indexed){int key=u32(at,true),value=u32(at+4,true);at+=8;if(key>=pool.size()||value>=pool.size())throw bad("pool index");pair(out,pool.get(key),pool.get(value));}
            else{int length=u16(at,true);String key=text(at+2,length);at=off+align(at-off+2+length);length=u16(at,true);String value=text(at+2,length);at=off+align(at-off+2+length);pair(out,key,value);if(at>off+size)throw bad("inline table span");}
        }
        if(at!=off+size)throw bad("locale trailing bytes");return Collections.unmodifiableMap(out);
    }
    public static Bundle read(byte[] bytes){KzbLocales reader=new KzbLocales(bytes);reader.span(0,4);if(bytes[0]=='K'&&bytes[1]=='Z'&&bytes[2]=='B'&&bytes[3]=='F')return reader.indexed();if(bytes[0]=='.'&&bytes[1]=='K'&&bytes[2]=='Z'&&bytes[3]=='B')return reader.inline();throw bad("unsupported container");}
    private Map<String,String> nulTable(int off,int size){
        span(off,size);zeros(off,16);int count=u32(off+16,true),at=off+20;if(count>MAX_PAIRS)throw bad("pair count");Map<String,String> out=new LinkedHashMap<>();for(int i=0;i<count;i++){int e=end(at,off+size);String key=text(at,e-at);at=e+1;e=end(at,off+size);String value=text(at,e-at);at=e+1;pair(out,key,value);}if(at!=off+size)throw bad("NUL locale trailing bytes");return Collections.unmodifiableMap(out);
    }
    private Bundle indexed(){
        int version=u32(4,true);if(version!=3&&version!=0x30003)throw bad("unsupported KZBF version");
        int header=u32(8,true);if(header>1048576)throw bad("name bound");span(12,header);int at=12+header,count=u32(at,true);at+=4;
        if(count>MAX_RESOURCES)throw bad("resource count");List<String> names=new ArrayList<>();Set<String> unique=new HashSet<>();
        for(int i=0;i<count;i++){int e=end(at,data.length);String name=text(at,e-at);if(name.isEmpty()||!unique.add(name))throw bad("duplicate resource");names.add(name);at=e+1;}
        if(u32(at,true)!=count)throw bad("record count");at+=4;span(at,24L*count);int directoryEnd=at+24*count;
        Map<String,int[]> spans=new LinkedHashMap<>();
        for(int i=0;i<count;i++){int p=at+24*i;if(u32(p,true)!=i)throw bad("record index");String name=names.get(i);if(!name.equals("/$strings")&&!name.startsWith("/Locales/"))continue;int off=u32(p+8,true),size=u32(p+12,true);if(u32(p+16,true)!=0||size!=u32(p+20,true)||off<directoryEnd)throw bad("compressed or invalid locale");span(off,size);for(int[] other:spans.values())if(off<(long)other[0]+other[1]&&other[0]<(long)off+size)throw bad("overlapping resources");spans.put(name,new int[]{off,size});}
        int[] poolSpan=spans.get("/$strings");if(poolSpan==null)throw bad("missing string pool");int poolEnd=poolSpan[0]+poolSpan[1];at=poolSpan[0];int strings=u32(at,true);at+=4;if(strings>MAX_STRINGS)throw bad("string count");List<String> pool=new ArrayList<>();for(int i=0;i<strings;i++){int e=end(at,poolEnd);pool.add(text(at,e-at));at=e+1;}if(at!=poolEnd)throw bad("pool trailing bytes");
        Map<String,Map<String,String>> tables=new LinkedHashMap<>();for(var entry:spans.entrySet())if(entry.getKey().startsWith("/Locales/")){String name=entry.getKey().substring(9);if(name.isEmpty())throw bad("empty locale");int[] value=entry.getValue();tables.put(name,version==3?table(value[0],value[1],true,pool):nulTable(value[0],value[1]));}if(tables.isEmpty())throw bad("missing locales");return new Bundle(version==3?"KZBF-v3-indexed":"KZBF-v3-inline",Collections.unmodifiableMap(tables));
    }
    private Bundle inline(){
        byte[] marker={0,7,'L','o','c','a','l','e','s',0};int found=-1;outer:for(int at=0;at<=data.length-marker.length;at++){for(int j=0;j<marker.length;j++)if(data[at+j]!=marker[j])continue outer;found=at;break;}if(found<0)throw bad("Locales directory missing");
        int start=align(found+9),at=-1;for(int p=start;p<start+64&&p+16<=data.length;p+=4)if(u32(p+8,false)==0x852){int off=u32(p,false),size=u32(p+4,false);if(off+(long)size+4<=data.length){at=p;break;}}if(at<0)throw bad("locale directory absent");
        Map<String,Map<String,String>> tables=new LinkedHashMap<>();int count=0;while(at+16<=data.length&&u32(at+8,false)==0x852){if(++count>256)throw bad("locale count");int off=u32(at,false),size=u32(at+4,false),length=u16(at+16,false);String name=text(at+18,length);if(name.isEmpty()||tables.containsKey(name))throw bad("duplicate locale");tables.put(name,table(off,Math.addExact(size,4),false,List.of()));at=align(at+18+length);}return new Bundle("KZB-inline",Collections.unmodifiableMap(tables));
    }
    private static void le(ByteArrayOutputStream out,int value){out.write(value);out.write(value>>>8);out.write(value>>>16);out.write(value>>>24);}
    private static void utf(ByteArrayOutputStream out,String value){if(value.indexOf(0)>=0)throw bad("NUL string");byte[] bytes=value.getBytes(StandardCharsets.UTF_8);if(bytes.length>1048576)throw bad("string bound");out.writeBytes(bytes);out.write(0);}
    /** Experimental localization-only KZBF. Host roundtrip proves structure, not engine admission. */
    public static byte[] encode(String locale,Map<String,String> values){
        if(!locale.matches("voboost-ru-[a-z0-9-]{1,48}")||values.isEmpty()||values.size()>MAX_PAIRS)throw bad("private locale or pair count");
        Map<String,Integer> indexes=new LinkedHashMap<>();for(var entry:values.entrySet()){if(entry.getKey().isEmpty())throw bad("empty key");indexes.computeIfAbsent(entry.getKey(),key->indexes.size());indexes.computeIfAbsent(entry.getValue(),key->indexes.size());}if(indexes.size()>MAX_STRINGS)throw bad("string count");
        ByteArrayOutputStream pool=new ByteArrayOutputStream();le(pool,indexes.size());for(String text:indexes.keySet())utf(pool,text);
        ByteArrayOutputStream table=new ByteArrayOutputStream();table.writeBytes(new byte[16]);le(table,values.size());for(var entry:values.entrySet()){le(table,indexes.get(entry.getKey()));le(table,indexes.get(entry.getValue()));}
        return envelope(3,locale,pool.toByteArray(),table.toByteArray(),values);
    }

    /** Actual A11 constructor-compatible strings-only shape; engine admission remains separate. */
    public static byte[] encodeInline(String locale,Map<String,String> values){
        if(!locale.matches("voboost-ru-[a-z0-9-]{1,48}")||values.isEmpty()||values.size()>8192)throw bad("private inline locale or pair count");
        ByteArrayOutputStream table=new ByteArrayOutputStream();table.writeBytes(new byte[16]);le(table,values.size());for(var entry:values.entrySet()){if(entry.getKey().isEmpty()||entry.getKey().getBytes(StandardCharsets.UTF_8).length>4096)throw bad("inline key bound");utf(table,entry.getKey());utf(table,entry.getValue());}if(table.size()>1024*1024)throw bad("inline total string bound");
        return envelope(0x30003,locale,new byte[4],table.toByteArray(),values);
    }
    private static byte[] envelope(int version,String locale,byte[] pool,byte[] table,Map<String,String> values){
        ByteArrayOutputStream metaclass=new ByteArrayOutputStream();le(metaclass,1);utf(metaclass,"Kanzi.ResourceDictionary");
        String[] names={"/$message_types","/$metaclass_dictionary","/$plugins","/$property_dictionary","/$property_types","/$strings","/Locales/"+locale};
        byte[][] payloads={new byte[4],metaclass.toByteArray(),new byte[4],new byte[4],new byte[4],pool,table};
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.writeBytes(new byte[]{'K','Z','B','F'});le(out,version);byte[] name="voboost-localization".getBytes(StandardCharsets.UTF_8);le(out,name.length);out.writeBytes(name);le(out,names.length);for(String resource:names)utf(out,resource);le(out,names.length);
        int[] offsets=new int[names.length];int offset=align(out.size()+24*names.length);for(int i=0;i<names.length;i++){offsets[i]=offset;offset=align(offset+payloads[i].length);}for(int i=0;i<names.length;i++){le(out,i);le(out,i==names.length-1?0:-1);le(out,offsets[i]);le(out,payloads[i].length);le(out,0);le(out,payloads[i].length);}for(int i=0;i<names.length;i++){while(out.size()<offsets[i])out.write(0);out.writeBytes(payloads[i]);}
        byte[] bytes=out.toByteArray();if(bytes.length>MAX_BYTES||!read(bytes).locales().get(locale).equals(values))throw bad("generated dictionary readback differs");return bytes;
    }

}
