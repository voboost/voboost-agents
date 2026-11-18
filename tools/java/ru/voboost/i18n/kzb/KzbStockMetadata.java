package ru.voboost.i18n.kzb;

import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

/** Offline metadata evidence only: candidate stock URLs never prove runtime dictionary selection. */
public final class KzbStockMetadata {
    private static final Pattern CJK=Pattern.compile("[\\p{IsHan}\\u3000-\\u303F\\uFF00-\\uFFEF]");
    private static int number(byte[] bytes,int at,ByteOrder order){if(at<0||at>bytes.length-4)throw new IllegalArgumentException("metadata integer span");int value=ByteBuffer.wrap(bytes,at,4).order(order).getInt();if(value<0)throw new IllegalArgumentException("metadata integer bound");return value;}
    private static String string(byte[] bytes,int at,int size){if(at<0||size<1||size>256||at>bytes.length-size)throw new IllegalArgumentException("project namespace span");try{String value=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes,at,size)).toString();if(!value.matches("[A-Za-z0-9_-]+"))throw new IllegalArgumentException("unsupported project namespace");return value;}catch(CharacterCodingException e){throw new IllegalArgumentException("project namespace UTF8",e);}}
    public static String namespace(byte[] bytes){
        if(bytes.length> KzbLocales.MAX_BYTES||bytes.length<12)throw new IllegalArgumentException("metadata size");
        if(bytes[0]=='K'&&bytes[1]=='Z'&&bytes[2]=='B'&&bytes[3]=='F'){
            int version=number(bytes,4,ByteOrder.LITTLE_ENDIAN);if(version!=3&&version!=0x30003)throw new IllegalArgumentException("KZBF version");return string(bytes,12,number(bytes,8,ByteOrder.LITTLE_ENDIAN));
        }
        if(bytes[0]!='.'||bytes[1]!='K'||bytes[2]!='Z'||bytes[3]!='B')throw new IllegalArgumentException("metadata magic");
        // Proven legacy loader sequence: three BE u32, four BE u16, BE u32,
        // skip4, BE GUID-size + GUID, BE root flag, aligned BE-u16 UTF8 name.
        if(number(bytes,4,ByteOrder.BIG_ENDIAN)!=bytes.length)throw new IllegalArgumentException("legacy declared extent");
        int directory=number(bytes,8,ByteOrder.BIG_ENDIAN),guidSize=number(bytes,32,ByteOrder.BIG_ENDIAN);if(guidSize>1024||directory>bytes.length||directory<38||guidSize>directory-36)throw new IllegalArgumentException("legacy metadata extent");
        int flagAt=36+guidSize,flag=number(bytes,flagAt,ByteOrder.BIG_ENDIAN);if(!Set.of(10,20,30,40,45,255).contains(flag))throw new IllegalArgumentException("unsupported legacy root flag");
        int lengthAt=flagAt+4;if(lengthAt>bytes.length-2)throw new IllegalArgumentException("legacy name length span");int size=Short.toUnsignedInt(ByteBuffer.wrap(bytes,lengthAt,2).order(ByteOrder.BIG_ENDIAN).getShort()),end=(lengthAt+2+size+3)&~3;if(end>directory)throw new IllegalArgumentException("legacy name crosses directory");return string(bytes,lengthAt+2,size);
    }
    public static JSONObject inspect(byte[] bytes){
        KzbLocales.Bundle bundle=KzbLocales.read(bytes);String namespace=namespace(bytes);JSONObject result=new JSONObject().put("schemaVersion",1).put("evidenceOnly",true).put("namespace",namespace).put("inputFormat",bundle.format()).put("runtimeVerified",false);JSONObject locales=new JSONObject();
        for(String locale:List.of("english","chinese")){Map<String,String> values=bundle.locales().get(locale);if(values==null)continue;JSONObject stats=new JSONObject();JSONArray contaminated=new JSONArray();int text=0,han=0;for(var entry:values.entrySet())if(entry.getValue().startsWith("res-text:///")){text++;if(Pattern.compile("[\\p{IsHan}]").matcher(entry.getValue()).find())han++;if(CJK.matcher(entry.getValue()).find())contaminated.put(new JSONObject().put("key",entry.getKey()).put("value",entry.getValue()));}stats.put("candidateFullUri","kzb://"+namespace+"/Locales/"+locale).put("keys",values.size()).put("textValues",text).put("cjkTextValues",contaminated.length()).put("hanTextValues",han).put("cjkEntries",contaminated).put("values",new JSONObject(values));locales.put(locale,stats);}
        return result.put("locales",locales);
    }
    public static void main(String[] args)throws Exception{byte[] input;if(args.length==3&&args[0].equals("--qnx-image")){try(QnxLocaleInput image=new QnxLocaleInput(Paths.get(args[1]))){input=image.read(args[2]);}}else if(args.length==1){if(Files.size(Paths.get(args[0]))>KzbLocales.MAX_BYTES)throw new IllegalArgumentException("metadata bound");input=Files.readAllBytes(Paths.get(args[0]));}else throw new IllegalArgumentException("bundle or --qnx-image image relative-bundle");System.out.println(KzbBuild.canonical(inspect(input)));}
}
