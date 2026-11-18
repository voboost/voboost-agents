package ru.voboost.i18n.kzb;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class KzbInlinePackTest {
    private byte[] sample(){return KzbLocales.encodeInline("voboost-ru-gauge",Map.of("Ключ","res-text:///Значение","style","kzb://gauge_normal/Styles/Russian"));}
    private int records(byte[] bytes,List<String> names){ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);int at=12+b.getInt(8),count=b.getInt(at);at+=4;for(int i=0;i<count;i++){int end=at;while(bytes[end]!=0)end++;names.add(new String(bytes,at,end-at,StandardCharsets.UTF_8));at=end+1;}assertEquals(count,b.getInt(at));return at+4;}
    @Test void actualA11FormatAndContentRoundtrip(){byte[] bytes=sample();assertEquals(0x30003,ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(4));assertEquals("KZBF-v3-inline",KzbLocales.read(bytes).format());assertEquals("res-text:///Значение",KzbLocales.read(bytes).locales().get("voboost-ru-gauge").get("Ключ"));}
    @Test void onlyStructuralMetadataAndOnePrivateDictionary(){byte[] bytes=sample();List<String> names=new ArrayList<>();int start=records(bytes,names);assertEquals(List.of("/$message_types","/$metaclass_dictionary","/$plugins","/$property_dictionary","/$property_types","/$strings","/Locales/voboost-ru-gauge"),names);ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);for(int i=0;i<7;i++){int record=start+24*i,offset=b.getInt(record+8),size=b.getInt(record+12);assertEquals(i,b.getInt(record));assertEquals(i==6?0:-1,b.getInt(record+4));assertEquals(0,b.getInt(record+16));assertEquals(size,b.getInt(record+20));if(i==1){assertEquals(1,b.getInt(offset));assertEquals("Kanzi.ResourceDictionary\0",new String(bytes,offset+4,size-4,StandardCharsets.UTF_8));}else if(i<6){assertEquals(4,size);assertEquals(0,b.getInt(offset));}}}
    @Test void indexedPackHasSameMandatoryMetadata(){byte[] bytes=KzbLocales.encode("voboost-ru-gauge",Map.of("key","value"));List<String> names=new ArrayList<>();int start=records(bytes,names);assertEquals(7,names.size());ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);assertEquals(3,b.getInt(4));assertEquals(-1,b.getInt(start+4));assertEquals(0,b.getInt(start+6*24+4));assertEquals("value",KzbLocales.read(bytes).locales().get("voboost-ru-gauge").get("key"));}
    @Test void raw3CannotAliasInlinePayload(){byte[] bytes=sample();ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(4,3);assertThrows(IllegalArgumentException.class,()->KzbLocales.read(bytes));}
    @Test void everyTruncationRejects(){byte[] bytes=sample();for(int n=0;n<bytes.length;n++){byte[] part=Arrays.copyOf(bytes,n);assertThrows(IllegalArgumentException.class,()->KzbLocales.read(part));}}
    @Test void oversizedKeyRejected(){assertThrows(IllegalArgumentException.class,()->KzbLocales.encodeInline("voboost-ru-gauge",Map.of("x".repeat(4097),"value")));}
    @Test void nulValueRejected(){assertThrows(IllegalArgumentException.class,()->KzbLocales.encodeInline("voboost-ru-gauge",Map.of("key","a\0b")));}
    @Test void pairCountBoundRejected(){Map<String,String> values=new LinkedHashMap<>();for(int i=0;i<8193;i++)values.put("k"+i,"v");assertThrows(IllegalArgumentException.class,()->KzbLocales.encodeInline("voboost-ru-gauge",values));}
    @Test void stockSlotsNotWritable(){for(String locale:List.of("english","chinese","russian"))assertThrows(IllegalArgumentException.class,()->KzbLocales.encodeInline(locale,Map.of("k","v")));}
}
