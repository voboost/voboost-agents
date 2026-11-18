package ru.voboost.i18n.kzb;

import java.nio.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Emits small raw-format evidence alongside the bounded decoder's inventory; no OEM copies. */
public final class KzbInspect {
    public static JSONObject inspect(byte[] bytes){
        KzbLocales.Bundle decoded=KzbLocales.read(bytes);JSONObject result=new JSONObject().put("bytes",bytes.length).put("format",decoded.format()).put("headerHex",HexFormat.of().formatHex(Arrays.copyOf(bytes,Math.min(bytes.length,64))));
        JSONObject counts=new JSONObject();for(var entry:decoded.locales().entrySet())counts.put(entry.getKey(),entry.getValue().size());result.put("locales",counts);
        if(bytes[0]=='K'){
            ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);int at=12+b.getInt(8),count=b.getInt(at);at+=4;List<String> names=new ArrayList<>();for(int i=0;i<count;i++){int end=at;while(bytes[end]!=0)end++;names.add(new String(bytes,at,end-at,java.nio.charset.StandardCharsets.UTF_8));at=end+1;}at+=4;JSONArray resources=new JSONArray();
            for(int i=0;i<count;i++)if(names.get(i).equals("/$strings")||names.get(i).startsWith("/Locales/")){int record=at+i*24,off=b.getInt(record+8),size=b.getInt(record+12);resources.put(new JSONObject().put("name",names.get(i)).put("recordOffset",record).put("flags",b.getInt(record+4)).put("offset",off).put("size",size).put("compression",b.getInt(record+16)).put("unpackedSize",b.getInt(record+20)).put("prefixHex",HexFormat.of().formatHex(Arrays.copyOfRange(bytes,off,off+Math.min(64,size)))));}
            result.put("rawVersion",b.getInt(4)).put("resources",resources);
        }
        return result;
    }
    public static void main(String[] args)throws Exception{byte[] input;if(args.length==3&&args[0].equals("--qnx-image")){try(QnxLocaleInput image=new QnxLocaleInput(Paths.get(args[1]))){input=image.read(args[2]);}}else if(args.length==1){if(Files.size(Paths.get(args[0]))>KzbLocales.MAX_BYTES)throw new IllegalArgumentException("input bound");input=Files.readAllBytes(Paths.get(args[0]));}else throw new IllegalArgumentException("bundle or --qnx-image image relative-bundle");System.out.println(KzbBuild.canonical(inspect(input)));}
}
