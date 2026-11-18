package ru.voboost.qnx;

import java.io.InputStream;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Java-only port of the QNX implant layout suite. Runtime mutations reuse the pinned-NDK fixture when the toolchain is available. */
class QnxLoadLayoutTest {
    /** Same resolution rule as QnxLinkInterfacesTest: explicit property, then workspace sibling. */
    static final class LayoutTestInject{static java.nio.file.Path inject(){return QnxLinkInjectTestRoot.root();}}
    static void yes(boolean value,String label){if(!value)throw new AssertionError(label);}
    static final class Unsupported extends RuntimeException {Unsupported(String reason){super(reason);}}
    static final String DEFAULT_NDK=System.getProperty("user.home")+"/Library/Android/sdk/ndk/29.0.14206865";
    static Path fixtureDirectory(){
        String explicit=System.getProperty("ndk.home",System.getenv("ANDROID_NDK_HOME"));
        return Path.of(explicit!=null?explicit:DEFAULT_NDK).toAbsolutePath().normalize().resolve("toolchains/llvm/prebuilt");
    }
    /** Synthetic in-memory implant matching the un-mutated validator contract when no LLVM fixture toolchain exists. */
    static byte[] synthetic(){
        byte[] data=new byte[0x3000];ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{0x7f,'E','L','F',2,1,1});b.putShort(16,(short)3);b.putShort(18,(short)183);b.putInt(20,1);
        b.putLong(32,64);b.putLong(40,0x2800);b.putShort(52,(short)64);b.putShort(54,(short)56);b.putShort(56,(short)4);b.putShort(58,(short)64);
        ph(b,0,1,5,0,0,0x1000,0x1000,0x1000);ph(b,1,1,6,0x1000,0x1000,0x1800,0x2000,0x1000);
        ph(b,2,0x6474e552,4,0x1000,0x1000,0x1000,0x1000,1);ph(b,3,0x6474e551,6,0,0,0,0,16);
        int next=1;Map<String,Integer> index=new LinkedHashMap<>();
        for(Object[] row:new Object[][]{{".text",1,6L,0x300L,0x300L,0x80L,0L},{".rela.dyn",4,2L,0x500L,0x500L,24L,24L},{".data.rel.ro",1,3L,0x1000L,0x1000L,0x80L,0L},{".init_array",14,3L,0x1100L,0x1100L,8L,8L},{".dynamic",6,3L,0x1200L,0x1200L,32L,16L},{".got",1,3L,0x1300L,0x1300L,8L,8L},{".got.plt",1,3L,0x1400L,0x1400L,8L,8L},{".data",1,3L,0x2000L,0x2000L,8L,0L},{".bss",8,3L,0x2100L,0x2100L,8L,0L}}){
            String name=(String)row[0];int at=0x2800+(index.size()+1)*64;index.put(name,(index.size()+1)*64);
            byte[] bytes=name.getBytes(StandardCharsets.US_ASCII);b.putInt(at,next);System.arraycopy(bytes,0,data,0x2200+next,bytes.length);next+=bytes.length+1;
            b.putInt(at+4,(int)row[1]);b.putLong(at+8,(long)row[2]);b.putLong(at+16,(long)row[3]);b.putLong(at+24,(long)row[4]);b.putLong(at+32,(long)row[5]);b.putLong(at+48,8);b.putLong(at+56,(long)row[6]);
        }
        b.putLong(0x500,0x1100);b.putLong(0x508,1027);b.putLong(0x510,0x300);
        section(b,index,".shstrtab");int shstrtab=0x2800+index.size()*64;b.putLong(shstrtab+24,0x2200);b.putLong(shstrtab+32,next);b.putInt(shstrtab,0);b.putInt(shstrtab+4,3);
        b.putShort(60,(short)(index.size()+1));b.putShort(62,(short)index.size());
        return data;
    }
    static void section(ByteBuffer b,Map<String,Integer> index,String name){index.put(name,index.size()*64);}
    static void ph(ByteBuffer b,int slot,int type,int flags,long offset,long address,long files,long memory,long alignment){int at=64+slot*56;b.putInt(at,type);b.putInt(at+4,flags);b.putLong(at+8,offset);b.putLong(at+16,address);b.putLong(at+24,address);b.putLong(at+32,files);b.putLong(at+40,memory);b.putLong(at+48,alignment);}
    static byte[] fixtureData;
    static synchronized byte[] fixture()throws Exception{
        if(fixtureData==null){
            Path prebuilt=fixtureDirectory();boolean available=false;Path host=null;
            if(Files.isDirectory(prebuilt))try(Stream<Path> hosts=Files.list(prebuilt)){for(Path candidate:hosts.toList())if(Files.isRegularFile(candidate.resolve("bin/clang"))){host=candidate;available=true;}}
            if(!available)fixtureData=synthetic();
            else{
                Path inject=LayoutTestInject.inject(),base=inject.resolve("build/cluster-layout-test");Files.createDirectories(base);
                Path work=Files.createTempDirectory(base,"layout-");
                try{
                    Path bin=host.resolve("bin");
                    Files.writeString(work.resolve("stub.c"),"int imported(void){return 1;}");
                    Files.writeString(work.resolve("fixture.c"),"extern int imported(void); int mutable=3; int zero; int *const pointer=&mutable; __attribute__((constructor)) static void init(void){mutable=imported();} int call(void){return mutable+zero+*pointer;}");
                    for(String name:List.of("stub","fixture"))run(List.of(bin.resolve("clang").toString(),"--target=aarch64-none-elf","-fPIC","-ffreestanding","-c",work.resolve(name+".c").toString(),"-o",work.resolve(name+".o").toString()));
                    run(List.of(bin.resolve("ld.lld").toString(),"-shared","-soname","libfixture.so",work.resolve("stub.o").toString(),"-o",work.resolve("stub.so").toString()));
                    run(List.of(bin.resolve("ld.lld").toString(),"-shared","-z","now","--hash-style=gnu","--no-rosegment","-T",inject.resolve("cluster/service/implant.ld").toString(),work.resolve("fixture.o").toString(),work.resolve("stub.so").toString(),"-o",work.resolve("fixture.so").toString()));
                    fixtureData=Files.readAllBytes(work.resolve("fixture.so"));
                }finally{try(Stream<Path> paths=Files.walk(work)){for(Path file:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}}
            }
        }
        return fixtureData;
    }
    static void run(List<String> command)throws Exception{
        Process process=new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try(InputStream stream=process.getInputStream()){byte[] buffer=new byte[8192];while(stream.read(buffer)>=0){}}
        yes(process.waitFor()==0,"fixture command failed: "+command.get(0));
    }
    static byte[] mutated(BiConsumer<ByteBuffer,byte[]> mutation)throws Exception{
        byte[] data=fixture().clone();ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);mutation.accept(b,data);return data;
    }
    void rejected(BiConsumer<ByteBuffer,byte[]> mutation)throws Exception{
        try{QnxLayoutValidator.validate(mutated(mutation));}catch(IllegalArgumentException ex){yes(true,"rejected: "+ex.getMessage());return;}throw new AssertionError("accepted mutated fixture");
    }
    static void setHeader(ByteBuffer b,int kind,int field,long value){
        long table=b.getLong(32);int count=Short.toUnsignedInt(b.getShort(56));
        for(int i=0;i<count;i++){int at=(int)(table+i*56L);if(Integer.toUnsignedLong(b.getInt(at))==kind){if(field==0||field==4)b.putInt(at+field,(int)value);else b.putLong(at+field,value);return;}}
        throw new AssertionError("header missing");
    }
    /** Section header table file offset for a named allocated section of the current fixture. */
    static int sectionHeader(ByteBuffer b,String sectionName){
        long table=b.getLong(40);int count=Short.toUnsignedInt(b.getShort(60)),strings=Short.toUnsignedInt(b.getShort(62));
        int namesHeader=(int)(table+strings*64L);long namesOffset=b.getLong(namesHeader+24),namesLimit=namesOffset+b.getLong(namesHeader+32);
        if(namesLimit>b.array().length)throw new AssertionError("section names bounds");
        for(int i=1;i<count;i++){int header=(int)(table+i*64L);int nameOffset=b.getInt(header);int end=(int)namesOffset+nameOffset;while(b.get(end)!=0)end++;if(StandardCharsets.US_ASCII.decode(ByteBuffer.wrap(b.array(),(int)namesOffset+nameOffset,end-(int)namesOffset-nameOffset)).toString().equals(sectionName))return header;}
        return namesHeader;
    }
    @Test void realFixtureValidatesWithExactlyOneConstructor()throws Exception{
        String result=QnxLayoutValidator.validate(fixture()).toString();
        if(result.contains("AgentModule"))throw new AssertionError("default profile");
        yes(result.contains("constructor=1"),"one startup constructor: "+result);
    }
    @Test void wrongLoadFlagsRejected()throws Exception{rejected((b,d)->setHeader(b,1,4,7));}
    @Test void missingLoadRejected()throws Exception{rejected((b,d)->setHeader(b,1,0,0));}
    @Test void badLoadCongruenceRejected()throws Exception{rejected((b,d)->setHeader(b,1,16,1));}
    @Test void relroUnalignedRejected()throws Exception{rejected((b,d)->setHeader(b,0x6474e552,16,1));}
    @Test void relroNotFileBackedRejected()throws Exception{rejected((b,d)->setHeader(b,0x6474e552,32,1));}
    @Test void relroWrongFileMappingRejected()throws Exception{rejected((b,d)->setHeader(b,0x6474e552,8,0));}
    @Test void relroPastRwFileBackingRejected()throws Exception{rejected((b,d)->{
        long table=b.getLong(32);int count=Short.toUnsignedInt(b.getShort(56));
        for(int i=0;i<count;i++){int at=(int)(table+i*56L);if(b.getInt(at)==1&&b.getInt(at+4)==6)b.putLong(at+40,1);}
    });}
    @Test void mutableDataInRelroRejected()throws Exception{rejected((b,d)->{int data=sectionHeader(b,".data"),relro=sectionHeader(b,".data.rel.ro");b.putLong(data+16,b.getLong(relro+16));});}
    @Test void constructorRelocationRequired()throws Exception{rejected((b,d)->{
        int reloc=sectionHeader(b,".rela.dyn"),init=sectionHeader(b,".init_array");
        long relocOffset=b.getLong(reloc+24),relocSize=b.getLong(reloc+32),target=b.getLong(init+16);
        for(long at=relocOffset;at<relocOffset+relocSize;at+=24)if(b.getLong((int)at)==target)b.putLong((int)at+16,Long.MIN_VALUE);
    });}
    @Test void unknownAllocatedSectionRejected()throws Exception{rejected((b,d)->{
        int stringsHeader=sectionHeader(b,".shstrtab");long namesOffset=b.getLong(stringsHeader+24);
        int dataName=b.getInt(sectionHeader(b,".data"));int pos=(int)namesOffset+dataName;
        System.arraycopy(".evil".getBytes(StandardCharsets.US_ASCII),0,d,pos,5);
    });}
}
