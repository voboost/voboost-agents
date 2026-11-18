package ru.voboost.i18n.kzb;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.*;
import java.nio.charset.*;
import org.junit.jupiter.api.Test;

class KzbStockMetadataTest {
    private byte[] legacy(int guid,String name){int end=(36+guid+4+2+name.length()+3)&~3;byte[] bytes=new byte[end+16];ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);b.put(new byte[]{'.','K','Z','B'});b.putInt(4,bytes.length);b.putInt(8,end);b.putInt(32,guid);b.putInt(36+guid,40);b.putShort(40+guid,(short)name.length());System.arraycopy(name.getBytes(StandardCharsets.UTF_8),0,bytes,42+guid,name.length());return bytes;}
    @Test void legacyNameUsesDynamicGuidBoundary(){for(int n:new int[]{0,7,36})assertEquals("gauge_normal",KzbStockMetadata.namespace(legacy(n,"gauge_normal")));}
    @Test void wrongDeclaredExtentRejected(){byte[] bytes=legacy(36,"gauge");ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putInt(4,bytes.length+1);assertThrows(IllegalArgumentException.class,()->KzbStockMetadata.namespace(bytes));}
    @Test void guidOutsideHeaderRejected(){byte[] bytes=legacy(36,"gauge");ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putInt(32,1000);assertThrows(IllegalArgumentException.class,()->KzbStockMetadata.namespace(bytes));}
    @Test void nameCannotCrossDirectoryBoundary(){byte[] bytes=legacy(36,"gauge");ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putInt(8,78);assertThrows(IllegalArgumentException.class,()->KzbStockMetadata.namespace(bytes));}
    @Test void unknownRootFlagRejected(){byte[] bytes=legacy(36,"gauge");ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putInt(72,39);assertThrows(IllegalArgumentException.class,()->KzbStockMetadata.namespace(bytes));}
    @Test void legacyHeader12IsNotNamespace(){byte[] bytes=legacy(7,"point_normal");ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putInt(12,0x12345678);assertEquals("point_normal",KzbStockMetadata.namespace(bytes));}
    @Test void modernProjectNameIsLengthBounded(){byte[] bytes=new byte[18];ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);b.put(new byte[]{'K','Z','B','F'});b.putInt(4,3);b.putInt(8,6);System.arraycopy("normal".getBytes(StandardCharsets.UTF_8),0,bytes,12,6);assertEquals("normal",KzbStockMetadata.namespace(bytes));b.putInt(8,999);assertThrows(IllegalArgumentException.class,()->KzbStockMetadata.namespace(bytes));}
    @Test void urlControlOrTraversalNameRejected(){assertThrows(IllegalArgumentException.class,()->KzbStockMetadata.namespace(legacy(36,"a/b")));}
    @Test void everyTruncatedLegacyPrefixRejected(){byte[] bytes=legacy(36,"gauge");for(int n=0;n<bytes.length;n++){byte[] part=java.util.Arrays.copyOf(bytes,n);assertThrows(IllegalArgumentException.class,()->KzbStockMetadata.namespace(part));}}
}
