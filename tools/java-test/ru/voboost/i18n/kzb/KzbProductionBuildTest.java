package ru.voboost.i18n.kzb;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.junit.jupiter.api.Test;
class KzbProductionBuildTest {
 private static void number(ByteArrayOutputStream out,int n){out.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array());}
 private static void text(ByteArrayOutputStream out,String s){out.writeBytes(s.getBytes(StandardCharsets.UTF_8));out.write(0);}
 private static byte[] stock(boolean inline){
  List<String> names=List.of("/$strings","/Locales/english","/Locales/chinese");List<byte[]> data=new ArrayList<>();ByteArrayOutputStream pool=new ByteArrayOutputStream();number(pool,inline?0:4);if(!inline)for(String s:List.of("key","res-text:///English","key","res-text:///中文"))text(pool,s);data.add(pool.toByteArray());
  for(int i=0;i<2;i++){ByteArrayOutputStream table=new ByteArrayOutputStream();table.writeBytes(new byte[16]);number(table,1);if(inline){text(table,"key");text(table,i==0?"res-text:///English":"res-text:///中文");}else{number(table,i*2);number(table,i*2+1);}data.add(table.toByteArray());}
  ByteArrayOutputStream header=new ByteArrayOutputStream();header.writeBytes(new byte[]{75,90,66,70});number(header,inline?0x30003:3);number(header,5);header.writeBytes("stock".getBytes(StandardCharsets.UTF_8));number(header,3);for(String name:names)text(header,name);number(header,3);int offset=header.size()+72;for(int i=0;i<3;i++){number(header,i);number(header,0);number(header,offset);number(header,data.get(i).length);number(header,0);number(header,data.get(i).length);offset+=data.get(i).length;}for(byte[] bytes:data)header.writeBytes(bytes);return header.toByteArray();
 }
 private Path directory()throws Exception{return Files.createTempDirectory(Paths.get(System.getProperty("i18n.projectDirectory")).resolve("build"),"kzb-production-test-");}
 private void remove(Path root)throws Exception{try(var files=Files.walk(root)){for(Path file:files.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}}
 private JSONObject manifest(Path root,String profile){return new JSONObject().put("schemaVersion",1).put("sources",new JSONArray().put(new JSONObject().put("profile",profile).put("root",root.toString()).put("containerProbe","light.kzb").put("bundles",new JSONArray().put(new JSONObject().put("process","gauge").put("file","light.kzb")))));}
 @Test void actualSourceSelectsBothFormats(){assertEquals("KZBF-v3-inline",KzbBuild.selectFormat(stock(true),null));assertEquals("KZBF-v3-indexed",KzbBuild.selectFormat(stock(false),null));}
 @Test void privateOutputCannotPretendToBeStockConsumer(){assertThrows(IllegalArgumentException.class,()->KzbBuild.selectFormat(KzbLocales.encodeInline("voboost-ru-gauge",Map.of("k","v")),null));}
 @Test void differingContainerVersionsFail(){assertThrows(IllegalArgumentException.class,()->KzbBuild.selectFormat(stock(true),stock(false)));}
 @Test void profileOnlyNamesOutputAndRerunUsesDeclaredInventory()throws Exception{Path root=directory();try{Files.write(root.resolve("light.kzb"),stock(true));Path input=root.resolve("inputs.json"),out=root.resolve("out");Files.writeString(input,manifest(root,"a9").toString());KzbProductionBuild.build(input,out);Path ledger=out.resolve("qnx-resource-i18n-ru-a9-gauge.json");assertEquals("KZBF-v3-inline",new JSONObject(Files.readString(ledger)).getString("format"));assertEquals("unverified",new JSONObject(Files.readString(ledger)).getString("engineAdmission"));KzbProductionBuild.build(input,out);assertEquals(1,new JSONObject(Files.readString(out.resolve("qnx-resource-artifacts.json"))).getJSONArray("artifacts").length());Files.writeString(out.resolve("foreign"),"keep");assertThrows(IllegalArgumentException.class,()->KzbProductionBuild.build(input,out));assertEquals("keep",Files.readString(out.resolve("foreign")));}finally{remove(root);}}
 @Test void unknownFieldsAndTraversalRejected()throws Exception{Path root=directory();try{Files.write(root.resolve("light.kzb"),stock(true));JSONObject value=manifest(root,"test");value.getJSONArray("sources").getJSONObject(0).put("format","KZBF-v3-inline");Path input=root.resolve("inputs.json");Files.writeString(input,value.toString());assertThrows(IllegalArgumentException.class,()->KzbProductionBuild.build(input,root.resolve("out")));value.getJSONArray("sources").getJSONObject(0).remove("format");value.getJSONArray("sources").getJSONObject(0).put("containerProbe","../light.kzb");Files.writeString(input,value.toString());assertThrows(IllegalArgumentException.class,()->KzbProductionBuild.build(input,root.resolve("out")));}finally{remove(root);}}
 @Test void duplicatePairsRejected()throws Exception{Path root=directory();try{Files.write(root.resolve("light.kzb"),stock(true));JSONObject value=manifest(root,"test");JSONArray sources=value.getJSONArray("sources");sources.put(sources.getJSONObject(0));Path input=root.resolve("inputs.json");Files.writeString(input,value.toString());assertThrows(IllegalArgumentException.class,()->KzbProductionBuild.build(input,root.resolve("out")));}finally{remove(root);}}
}
