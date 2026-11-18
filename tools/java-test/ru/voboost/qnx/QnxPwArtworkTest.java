package ru.voboost.qnx;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class QnxPwArtworkTest {
    private static final String NAME="light_低速行驶提示音关闭",IMAGE="/Resource Files/Images/"+NAME+".png",TEXTURE="/Textures/"+NAME;
    private static void le(ByteArrayOutputStream out,int value){out.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array());}
    private static byte[] bundle(String imageRef,boolean wrongLength){
        byte[]png=new byte[]{(byte)137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,50,0,0,0,50,8,6,0,0,0,0,0,0,0};
        var image=new ByteArrayOutputStream();image.writeBytes(new byte[16]);le(image,png.length+(wrongLength?1:0));image.writeBytes(png);
        var pool=new ByteArrayOutputStream();le(pool,1);pool.writeBytes(imageRef.getBytes(StandardCharsets.UTF_8));pool.write(0);
        var texture=new ByteArrayOutputStream();texture.writeBytes(new byte[12]);for(int n:new int[]{1,1,0,2,1,0})le(texture,n);
        List<byte[]>values=List.of(pool.toByteArray(),image.toByteArray(),texture.toByteArray());var header=new ByteArrayOutputStream();header.writeBytes("KZBF".getBytes(StandardCharsets.US_ASCII));le(header,3);le(header,12);header.writeBytes("light_normal".getBytes(StandardCharsets.UTF_8));le(header,3);for(String name:List.of("/$strings",IMAGE,TEXTURE)){header.writeBytes(name.getBytes(StandardCharsets.UTF_8));header.write(0);}le(header,3);
        int offset=header.size()+72;for(int i=0;i<3;i++){le(header,i);le(header,-1);le(header,offset);le(header,values.get(i).length);le(header,0);le(header,values.get(i).length);offset+=values.get(i).length;}for(byte[]v:values)header.writeBytes(v);return header.toByteArray();
    }
    @Test void followsActualTexturePoolReferenceRatherThanGuessingNamedImage(){var r=QnxPwArtwork.read(bundle("kzb://light_normal"+IMAGE,false));assertEquals(1,r.size());assertEquals("kzb://light_normal"+TEXTURE,r.get(0).textureUri());assertEquals(33,r.get(0).png().length);}
    @Test void renamedResourceAndWrongWrapperCannotBeApproved(){assertThrows(IllegalArgumentException.class,()->QnxPwArtwork.read(bundle("kzb://light_normal/Resource Files/Images/other.png",false)));assertThrows(IllegalArgumentException.class,()->QnxPwArtwork.read(bundle("kzb://light_normal"+IMAGE,true)));}
    @Test void everyTruncationRejectsWithoutWritingOrCreatingBaseline(){byte[]b=bundle("kzb://light_normal"+IMAGE,false);for(int n=0;n<b.length;n++){byte[]shorter=java.util.Arrays.copyOf(b,n);assertThrows(IllegalArgumentException.class,()->QnxPwArtwork.read(shorter),"length="+n);}}
    @Test void paletteExpansionKeepsExactArgbPixelsAndRejectsCorruption()throws Exception {
        var palette=new java.awt.image.IndexColorModel(8,3,new byte[]{23,(byte)255,0},new byte[]{45,(byte)189,(byte)255},new byte[]{67,0,(byte)255},new byte[]{0,127,(byte)255});var input=new java.awt.image.BufferedImage(12,12,java.awt.image.BufferedImage.TYPE_BYTE_INDEXED,palette);for(int y=0;y<12;y++)for(int x=0;x<12;x++)input.getRaster().setSample(x,y,0,(x+y)%3);var bytes=new ByteArrayOutputStream();assertTrue(javax.imageio.ImageIO.write(input,"png",bytes));byte[] encoded=bytes.toByteArray();byte[] rgba=QnxPwArtwork.canonicalPng(encoded);assertEquals(6,rgba[25]);var result=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(rgba));
        for(int y=0;y<12;y++)for(int x=0;x<12;x++)assertEquals(input.getRGB(x,y),result.getRGB(x,y));byte[] corrupt=encoded.clone();corrupt[corrupt.length-1]^=1;assertThrows(java.io.IOException.class,()->QnxPwArtwork.canonicalPng(corrupt));assertThrows(java.io.IOException.class,()->QnxPwArtwork.canonicalPng(java.util.Arrays.copyOf(encoded,encoded.length-1)));
    }

}
