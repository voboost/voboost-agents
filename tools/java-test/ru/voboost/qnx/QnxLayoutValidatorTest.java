package ru.voboost.qnx;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;

class QnxLayoutValidatorTest {
    static final class Elf {
        final byte[] data=new byte[0x3000];
        final ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        final Map<String,Integer> sections=new LinkedHashMap<>();
        int nextName=1;
        Elf(boolean eh){
            b.put(new byte[]{0x7f,'E','L','F',2,1,1});b.putShort(16,(short)3);b.putShort(18,(short)183);b.putInt(20,1);b.putLong(32,64);b.putLong(40,0x2800);b.putShort(52,(short)64);b.putShort(54,(short)56);b.putShort(56,(short)(eh?5:4));b.putShort(58,(short)64);
            ph(0,1,5,0,0,0x1000,0x1000,0x1000);ph(1,1,6,0x1000,0x1000,0x1800,0x2000,0x1000);
            ph(2,0x6474e552,4,0x1000,0x1000,0x1000,0x1000,1);ph(3,0x6474e551,6,0,0,0,0,16);
            section(".text",1,6,0x300,0x300,0x80,0);section(".eh_frame",1,2,0x480,0x480,0x40,0);
            if(eh){section(".eh_frame_hdr",1,2,0x440,0x440,20,0);data[0x440]=1;data[0x441]=0x1b;data[0x442]=3;data[0x443]=0x3b;b.putInt(0x444,0x3c);b.putInt(0x448,1);b.putInt(0x44c,-0x140);b.putInt(0x450,0x50);b.putInt(0x480,12);b.putInt(0x484,0);b.putInt(0x490,12);b.putInt(0x494,20);ph(4,0x6474e550,4,0x440,0x440,20,20,4);}
            section(".rela.dyn",4,2,0x500,0x500,24,24);b.putLong(0x500,0x1100);b.putLong(0x508,1027);b.putLong(0x510,0x300);
            section(".data.rel.ro",1,3,0x1000,0x1000,0x80,0);section(".init_array",14,3,0x1100,0x1100,8,8);section(".dynamic",6,3,0x1200,0x1200,32,16);section(".got",1,3,0x1300,0x1300,8,8);section(".got.plt",1,3,0x1400,0x1400,8,8);section(".data",1,3,0x2000,0x2000,8,0);section(".bss",8,3,0x2100,0x2100,8,0);
            section(".shstrtab",3,0,0,0x2200,0,0);b.putLong(sh(".shstrtab")+32,nextName);b.putShort(60,(short)(sections.size()+1));b.putShort(62,(short)sections.size());
        }
        void ph(int index,int type,int flags,long offset,long address,long files,long memory,long alignment){int at=64+index*56;b.putInt(at,type);b.putInt(at+4,flags);b.putLong(at+8,offset);b.putLong(at+16,address);b.putLong(at+24,address);b.putLong(at+32,files);b.putLong(at+40,memory);b.putLong(at+48,alignment);}
        void section(String name,int type,long flags,long address,long offset,long size,long entry){int index=sections.size()+1;sections.put(name,index);int at=0x2800+index*64;byte[] bytes=name.getBytes(StandardCharsets.US_ASCII);b.putInt(at,nextName);System.arraycopy(bytes,0,data,0x2200+nextName,bytes.length);nextName+=bytes.length+1;b.putInt(at+4,type);b.putLong(at+8,flags);b.putLong(at+16,address);b.putLong(at+24,offset);b.putLong(at+32,size);b.putLong(at+48,8);b.putLong(at+56,entry);}
        int sh(String name){return 0x2800+sections.get(name)*64;}
        Elf bad32(int at,int value){b.putInt(at,value);return this;}Elf bad64(int at,long value){b.putLong(at,value);return this;}
    }
    @Test void runtimeWithoutImportsDoesNotNeedGotPlt(){
        Elf runtime=new Elf(false);runtime.bad64(runtime.sh(".init_array")+32,0).bad64(runtime.sh(".got.plt")+8,0);
        assertEquals(QnxLayoutValidator.Profile.RuntimeModule,QnxLayoutValidator.validate(runtime.data,false,QnxLayoutValidator.Profile.RuntimeModule).profile);
        runtime.b.putLong(0x1200,23);runtime.b.putLong(0x1208,0x500);
        assertThrows(IllegalArgumentException.class,()->QnxLayoutValidator.validate(runtime.data,false,QnxLayoutValidator.Profile.RuntimeModule));
    }
    @Test void explicitModuleProfileAcceptsZeroConstructorsAndRejectsStartup(){
        Elf module=new Elf(true);module.bad64(module.sh(".init_array")+32,0);
        assertEquals(QnxLayoutValidator.Profile.AgentModule,QnxLayoutValidator.validate(module.data,true,QnxLayoutValidator.Profile.AgentModule).profile);
        assertThrows(IllegalArgumentException.class,()->QnxLayoutValidator.validate(module.data,true));
        assertThrows(IllegalArgumentException.class,()->QnxLayoutValidator.validate(new Elf(true).data,true,QnxLayoutValidator.Profile.AgentModule));
    }
    @Test void moduleProfileRetainsMemoryAndEhProtections(){
        Elf module=new Elf(true);module.bad64(module.sh(".init_array")+32,0).bad32(64+4,7);
        assertThrows(IllegalArgumentException.class,()->QnxLayoutValidator.validate(module.data,true,QnxLayoutValidator.Profile.AgentModule));
        Elf legacy=new Elf(false);legacy.bad64(legacy.sh(".init_array")+32,0);
        assertThrows(IllegalArgumentException.class,()->QnxLayoutValidator.validate(legacy.data,true,QnxLayoutValidator.Profile.AgentModule));
    }
    @Test void moduleProfileRejectsDynamicConstructorOutsideNamedSection(){
        for(long tag:new long[]{12,25,27}){Elf module=new Elf(true);module.bad64(module.sh(".init_array")+32,0).bad64(0x1200,tag).bad64(0x1208,0x300);assertThrows(IllegalArgumentException.class,()->QnxLayoutValidator.validate(module.data,true,QnxLayoutValidator.Profile.AgentModule));}
    }
    private void reject(Elf elf)

{assertThrows(IllegalArgumentException.class,()->QnxLayoutValidator.validate(elf.data));}
    @Test void acceptsLegacyTwoLoadStartupWithoutOptionalEhHeader(){var result=QnxLayoutValidator.validate(new Elf(false).data);assertFalse(result.hasEhFrameHeader);assertEquals(0x1000,result.relroStart);assertEquals(0x2000,result.relroEnd);}
    @Test void acceptsReadOnlyGnuEhFrameInsideRx(){assertTrue(QnxLayoutValidator.validate(new Elf(true).data,true).hasEhFrameHeader);}
    @Test void requiredEhHeaderDoesNotAcceptLegacy(){assertThrows(IllegalArgumentException.class,()->QnxLayoutValidator.validate(new Elf(false).data,true));}
    @Test void rejectsWritableExecutableLoad(){reject(new Elf(true).bad32(64+4,7));}
    @Test void rejectsMissingOrThirdLoad(){reject(new Elf(true).bad32(64,0));reject(new Elf(true).bad32(64+3*56,1));}
    @Test void rejectsLoadOverlapOrCongruence(){reject(new Elf(true).bad64(64+56+16,0));reject(new Elf(true).bad64(64+56+8,0x1001));}
    @Test void rejectsInvalidLoadAlignment(){reject(new Elf(true).bad64(64+48,8193));}
    @Test void rejectsUnbackedLoadExtent(){reject(new Elf(true).bad64(64+32,0x4000));}
    @Test void rejectsTlsAndExecutableStack(){reject(new Elf(true).bad32(64+3*56,7));reject(new Elf(true).bad32(64+3*56+4,7));}
    @Test void rejectsRelroMissingWritableOrMisaligned(){reject(new Elf(true).bad32(64+2*56,0));reject(new Elf(true).bad32(64+2*56+4,6));reject(new Elf(true).bad64(64+2*56+16,0x1001));}
    @Test void rejectsRelroBackingMismatch(){reject(new Elf(true).bad64(64+2*56+8,0));reject(new Elf(true).bad64(64+2*56+32,0x800));}
    @Test void rejectsMutableDataInsideRelro(){Elf e=new Elf(true);reject(e.bad64(e.sh(".data")+16,0x1800).bad64(e.sh(".data")+24,0x1800));}
    @Test void rejectsProtectedGotOutsideRelro(){Elf e=new Elf(true);reject(e.bad64(e.sh(".got")+16,0x2000).bad64(e.sh(".got")+24,0x2000));}
    @Test void rejectsWrongConstructorCountOrTarget(){Elf e=new Elf(true);reject(e.bad64(e.sh(".init_array")+32,16));reject(new Elf(true).bad64(0x508,257));reject(new Elf(true).bad64(0x510,0x1100));}
    @Test void rejectsTextrelTagsAndFlags(){reject(new Elf(true).bad64(0x1200,22));reject(new Elf(true).bad64(0x1200,30).bad64(0x1208,4));}
    @Test void rejectsProgramHeaderBoundsAndUnsignedOverflow(){Elf e=new Elf(true);e.b.putShort(56,(short)33);reject(e);reject(new Elf(true).bad64(32,Long.MAX_VALUE));reject(new Elf(true).bad64(64+40,Long.MAX_VALUE));}
    @Test void rejectsSectionHeaderBounds(){reject(new Elf(true).bad64(40,0x2ff0));Elf e=new Elf(true);e.b.putShort(62,(short)127);reject(e);}
    @Test void rejectsSectionFileAndAddressBounds(){Elf e=new Elf(true);reject(e.bad64(e.sh(".text")+24,0x2fff));e=new Elf(true);reject(e.bad64(e.sh(".text")+16,Long.MAX_VALUE));}
    @Test void rejectsWritableExecutableSection(){Elf e=new Elf(true);reject(e.bad64(e.sh(".text")+8,7));}
    @Test void rejectsAllocatedUnknownOrDuplicateSection(){Elf e=new Elf(true);e.data[0x2200+e.b.getInt(e.sh(".text"))+1]='X';reject(e);e=new Elf(true);reject(e.bad32(e.sh(".eh_frame"),e.b.getInt(e.sh(".text"))));}
    @Test void rejectsUnterminatedAndNonAsciiSectionNames(){Elf e=new Elf(true);e.data[0x2200+e.nextName-1]='x';reject(e);e=new Elf(true);e.data[0x2201]=(byte)0xff;reject(e);}
    @Test void rejectsWritableOrExecutableEhProgramHeader(){reject(new Elf(true).bad32(64+4*56+4,6));reject(new Elf(true).bad32(64+4*56+4,5));}
    @Test void rejectsEhHeaderOutsideRxOrMismatchedSection(){reject(new Elf(true).bad64(64+4*56+16,0x1440));reject(new Elf(true).bad64(64+4*56+32,0x21));}
    @Test void rejectsEhHeaderWithoutProgramOrWithoutFrameData(){Elf e=new Elf(true);reject(e.bad32(64+4*56,0));e=new Elf(true);reject(e.bad64(e.sh(".eh_frame")+32,0));}
    @Test void rejectsEhHeaderBadVersionAndDuplicateProgram(){Elf e=new Elf(true);e.data[0x440]=2;reject(e);e=new Elf(true);e.b.putShort(56,(short)6);e.ph(5,0x6474e550,4,0x440,0x440,0x20,0x20,4);reject(e);}
    @Test void rejectsEhSectionWritableEvenInRx(){Elf e=new Elf(true);reject(e.bad64(e.sh(".eh_frame_hdr")+8,3));}    @Test void rejectsZeroOrUnsupportedEhEncodings(){for(int index:new int[]{1,2,3}){Elf e=new Elf(true);e.data[0x440+index]=0;reject(e);e=new Elf(true);e.data[0x440+index]=(byte)0xff;reject(e);}}
    @Test void rejectsEhPointerCountAndTableBounds(){reject(new Elf(true).bad32(0x444,0));reject(new Elf(true).bad32(0x448,0));reject(new Elf(true).bad32(0x448,2));reject(new Elf(true).bad32(0x448,-1));}
    @Test void rejectsEhSearchPcOrFdeOutsideMappedSections(){reject(new Elf(true).bad32(0x44c,0x2000));reject(new Elf(true).bad32(0x450,0));reject(new Elf(true).bad32(0x450,0x1000));}
    @Test void rejectsFakeNobitsEhSections(){Elf e=new Elf(true);reject(e.bad32(e.sh(".eh_frame_hdr")+4,8));e=new Elf(true);reject(e.bad32(e.sh(".eh_frame")+4,8));}
    @Test void rejectsEhFdeAndCieRecordBounds(){reject(new Elf(true).bad32(0x490,0x100));reject(new Elf(true).bad32(0x494,0));reject(new Elf(true).bad32(0x494,0x100));reject(new Elf(true).bad32(0x484,1));reject(new Elf(true).bad32(0x480,0x100));}

}
