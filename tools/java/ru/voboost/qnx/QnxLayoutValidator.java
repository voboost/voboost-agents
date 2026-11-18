package ru.voboost.qnx;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Structural loader contract for generic AArch64 QNX startup shared implants. */
public final class QnxLayoutValidator {
    private static final long LOAD=1, TLS=7, GNU_EH_FRAME=0x6474e550L, GNU_STACK=0x6474e551L, GNU_RELRO=0x6474e552L;
    private static final Set<String> ALLOCATED=Set.of(".note.gnu.build-id",".dynsym",".gnu.hash",".hash",".dynstr",".rela.dyn",".rela.plt",".rodata",".eh_frame",".eh_frame_hdr",".text",".plt",".data.rel.ro",".init_array",".dynamic",".got",".got.plt",".relro_padding",".data",".bss");
    private QnxLayoutValidator() {}
    public enum Profile { StartupImplant, AgentModule, RuntimeModule }
    public static final class Result {
        public final long relroStart,relroEnd;
        public final boolean hasEhFrameHeader;
        public final Profile profile;
        Result(long start,long end,boolean eh,Profile kind){relroStart=start;relroEnd=end;hasEhFrameHeader=eh;profile=kind;}
        @Override public String toString(){return "LOAD=2 RX/RW RELRO=["+relroStart+","+relroEnd+") profile="+profile+" constructor="+(profile==Profile.StartupImplant?1:0)+" GNU_EH_FRAME="+hasEhFrameHeader;}
    }
    private record Program(long type,long flags,long offset,long address,long fileSize,long memorySize,long alignment) {}
    private record Section(long nameOffset,long type,long flags,long address,long offset,long size,long entrySize) {}
    public static Result validate(byte[] data){return validate(data,false);}
    public static Result validate(byte[] data,boolean requireEhFrameHeader){return validate(data,requireEhFrameHeader,Profile.StartupImplant);}
    public static Result validate(byte[] data,boolean requireEhFrameHeader,Profile profile){
        need(profile!=null,"explicit layout profile");
        need(data!=null&&data.length>=64,"ELF header bounds");ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        need(data[0]==0x7f&&data[1]=='E'&&data[2]=='L'&&data[3]=='F'&&data[4]==2&&data[5]==1,"ELF64 little endian");
        need(u16(b,16)==3&&u16(b,18)==183,"AArch64 shared object");
        long phoff=positive(b.getLong(32),"program header offset"),shoff=positive(b.getLong(40),"section header offset");
        int phsize=u16(b,54),phcount=u16(b,56),shsize=u16(b,58),shcount=u16(b,60),strings=u16(b,62);
        need(phsize==56&&phcount>=1&&phcount<=32&&span(phoff,phcount*56L,data.length),"program header bounds");
        need(shsize==64&&shcount>=1&&shcount<=128&&strings<shcount&&span(shoff,shcount*64L,data.length),"section header bounds");
        List<Program> headers=new ArrayList<>(),loads=new ArrayList<>(),relros=new ArrayList<>(),unwind=new ArrayList<>();
        for(int i=0;i<phcount;i++){
            int at=(int)(phoff+i*56L);
            Program p=new Program(u32(b,at),u32(b,at+4),positive(b.getLong(at+8),"program file offset"),positive(b.getLong(at+16),"program address"),positive(b.getLong(at+32),"program file size"),positive(b.getLong(at+40),"program memory size"),positive(b.getLong(at+48),"program alignment"));
            need(span(p.offset,p.fileSize,data.length),"program file extent");end(p.address,p.memorySize,"program address overflow");headers.add(p);
            if(p.type==LOAD)loads.add(p);if(p.type==GNU_RELRO)relros.add(p);if(p.type==GNU_EH_FRAME)unwind.add(p);
            need(p.type!=TLS,"unexpected TLS");need(p.type!=GNU_STACK||(p.flags&1)==0,"executable stack");
        }
        need(loads.size()==2&&loads.get(0).flags==5&&loads.get(1).flags==6,"exact RX/RW LOAD pair");
        Program rx=loads.get(0),rw=loads.get(1);
        for(Program p:loads){
            need(p.alignment>=4096&&p.alignment<=65536&&(p.alignment&(p.alignment-1))==0,"LOAD alignment");
            need(p.offset%p.alignment==p.address%p.alignment&&p.fileSize<=p.memorySize,"LOAD extent/congruence");
        }
        need(end(rx.address,rx.memorySize,"RX overflow")<=rw.address&&end(rx.offset,rx.fileSize,"RX file overflow")<=rw.offset,"LOAD overlap");
        need(relros.size()==1,"single RELRO");Program r=relros.get(0);long start=r.address,finish=end(start,r.memorySize,"RELRO address overflow");
        need(r.flags==4&&r.fileSize==r.memorySize&&r.offset%4096==0&&r.memorySize>0&&start%4096==0&&finish%4096==0&&rw.address<=start&&start<finish&&finish<=end(rw.address,rw.memorySize,"RW overflow"),"RELRO extent/alignment");
        need(r.offset==end(rw.offset,start-rw.address,"RELRO file overflow")&&finish<=end(rw.address,rw.fileSize,"RW file overflow"),"RELRO file mapping/backing");
        List<Section> sections=new ArrayList<>();
        for(int i=0;i<shcount;i++){
            int at=(int)(shoff+i*64L);Section section=new Section(u32(b,at),u32(b,at+4),b.getLong(at+8),positive(b.getLong(at+16),"section address"),positive(b.getLong(at+24),"section offset"),positive(b.getLong(at+32),"section size"),positive(b.getLong(at+56),"section entry size"));
            if(section.type!=8)need(span(section.offset,section.size,data.length),"section file bounds");end(section.address,section.size,"section address overflow");sections.add(section);
        }
        Section names=sections.get(strings);need(names.type==3&&span(names.offset,names.size,data.length),"section names bounds");
        Map<String,Section> named=new LinkedHashMap<>();
        for(Section section:sections){
            String name=name(data,names,section.nameOffset);
            if((section.flags&2)==0)continue;
            need(ALLOCATED.contains(name),"unknown allocated section "+name);need(named.putIfAbsent(name,section)==null,"duplicate allocated section");
            need((section.flags&5)!=5,"writable executable section");
            Program mapping=inside(section,rx)?rx:inside(section,rw)?rw:null;need(mapping!=null,"allocated section outside LOAD: "+name);
            if(section.type!=8)need(section.address-mapping.address==section.offset-mapping.offset&&section.address+section.size<=mapping.address+mapping.fileSize,"section file mapping: "+name);
            need((section.flags&4)==0||mapping.flags==5,"executable section outside RX");need((section.flags&1)==0||mapping.flags==6,"writable section outside RW");
        }
        for(String key:List.of(".data.rel.ro",".dynamic",".got.plt")){
            Section section=named.get(key);if(section==null&&key.equals(".got.plt")&&profile==Profile.RuntimeModule)continue;need(section!=null,"required section "+key);need(section.size>0&&start<=section.address&&section.address+section.size<=finish,"protected section "+key);
        }
        for(String key:List.of(".data",".bss")){Section section=named.get(key);if(section!=null)need(section.address>=finish&&section.address+section.size<=rw.address+rw.memorySize,"mutable section in RELRO");}
        for(String key:List.of(".init_array",".got")){Section section=named.get(key);if(section!=null)need(start<=section.address&&section.address+section.size<=finish,"protected optional section "+key);}
        Section init=named.get(".init_array");
        if(profile==Profile.StartupImplant){
            need(named.containsKey(".got")&&named.get(".got").size>0,"required section .got");
            need(init!=null&&init.size==8,"exact startup constructor slot");
        }else need(init==null||init.size==0,"agent module must have zero startup constructors");
        Section reloc=named.get(".rela.dyn");need(reloc!=null&&reloc.size%24==0&&span(reloc.offset,reloc.size,data.length),"RELA bounds");
        int constructors=0;
        for(long at=reloc.offset;at<reloc.offset+reloc.size;at+=24){
            if(init!=null&&init.size>0&&b.getLong((int)at)==init.address){constructors++;long target=b.getLong((int)at+16);need(b.getLong((int)at+8)==1027&&target>=rx.address&&target<rx.address+rx.memorySize,"relative startup constructor target");}
        }
        need(constructors==(profile==Profile.StartupImplant?1:0),"relative startup constructor count");
Section dynamic=named.get(".dynamic");need(dynamic.size%16==0&&span(dynamic.offset,dynamic.size,data.length),"dynamic bounds");
        for(long at=dynamic.offset;at<dynamic.offset+dynamic.size;at+=16){long tag=b.getLong((int)at),value=b.getLong((int)at+8);need(value==0||(tag!=2&&tag!=23)||named.containsKey(".got.plt"),"PLT relocations require protected GOT PLT");need(tag!=22&&!(tag==30&&(value&4)!=0),"TEXTREL forbidden");need(profile==Profile.StartupImplant||value==0||(tag!=12&&tag!=25&&tag!=27),"agent module dynamic startup constructor forbidden");}
        Section eh=named.get(".eh_frame_hdr");need(unwind.size()<=1,"single GNU_EH_FRAME");
        need(!requireEhFrameHeader||!unwind.isEmpty(),"required GNU_EH_FRAME");
        need((eh==null)==unwind.isEmpty(),"GNU_EH_FRAME section/header mismatch");
        if(eh!=null){
            Program p=unwind.get(0);Section frames=named.get(".eh_frame");
            need(p.flags==4&&p.fileSize==p.memorySize&&p.fileSize>=12,"read-only GNU_EH_FRAME extent");
            need(p.offset==eh.offset&&p.address==eh.address&&p.fileSize==eh.size&&(eh.flags&7)==2&&inside(eh,rx),"GNU_EH_FRAME section mapping");
            need(eh.type==1&&frames!=null&&frames.type==1&&frames.size>0&&inside(frames,rx)&&(frames.flags&7)==2,"read-only file-backed EH frame data");
            validateUnwindTable(data,b,eh,frames,rx);
        }
        return new Result(start,finish,eh!=null,profile);
    }
    /** Pinned LLD output encoding profile, not a general DWARF interpreter. */
    private static void validateUnwindTable(byte[] data,ByteBuffer b,Section eh,Section frames,Program rx){
        int at=(int)eh.offset;
        need((data[at]&255)==1,"EH frame header version");
        need((data[at+1]&255)==0x1b&&(data[at+2]&255)==0x03&&(data[at+3]&255)==0x3b,"unsupported EH frame header encodings");
        long pointer=signedRelative(eh.address+4,b.getInt(at+4));
        need(pointer==frames.address,"EH frame pointer differs from section");
        long count=u32(b,at+8);
        need(count>0&&count<=(eh.size-12)/8&&eh.size==12+count*8,"EH frame search table bounds");
        long previous=-1;
        for(long i=0;i<count;i++){
            int entry=(int)(eh.offset+12+i*8);
            long pc=signedRelative(eh.address,b.getInt(entry)),fde=signedRelative(eh.address,b.getInt(entry+4));
            need(pc>=rx.address&&pc<rx.address+rx.fileSize&&pc>=previous,"EH search PC order/RX bounds");previous=pc;
            need(fde>=frames.address&&fde<frames.address+frames.size&&(fde-frames.address)%4==0,"EH FDE pointer bounds");
            long file=frames.offset+fde-frames.address;
            need(span(file,8,frames.offset+frames.size),"EH FDE record bounds");
            long size=u32(b,(int)file),cieBack=u32(b,(int)file+4);
            need(size>=4&&size!=0xffffffffL&&span(file+4,size,frames.offset+frames.size),"EH FDE record extent");
            need(cieBack>0&&cieBack<=fde+4-frames.address,"EH CIE reference bounds");
            long cie=frames.offset+(fde+4-cieBack)-frames.address;
            need(span(cie,8,frames.offset+frames.size),"EH CIE record bounds");
            long cieSize=u32(b,(int)cie);
            need(cieSize>=4&&cieSize!=0xffffffffL&&span(cie+4,cieSize,frames.offset+frames.size)&&u32(b,(int)cie+4)==0,"EH CIE record identity");
        }
    }
    private static long signedRelative(long base,int delta){
        long value=delta;need(value>=0?base<=Long.MAX_VALUE-value:base>=-value,"EH relative address overflow");return base+value;
    }
    private static boolean inside(Section section,Program load){return section.address>=load.address&&section.address+section.size<=load.address+load.memorySize;}
    private static String name(byte[] data,Section table,long offset){
        need(offset<table.size,"section name offset");int begin=(int)(table.offset+offset),end=begin,limit=(int)(table.offset+table.size);
        while(end<limit&&data[end]!=0){need((data[end]&128)==0,"section name ASCII");end++;}need(end<limit,"unterminated section name");
        return new String(data,begin,end-begin,java.nio.charset.StandardCharsets.US_ASCII);
    }
    private static int u16(ByteBuffer b,int at){return Short.toUnsignedInt(b.getShort(at));}
    private static long u32(ByteBuffer b,int at){return Integer.toUnsignedLong(b.getInt(at));}
    private static long positive(long value,String label){need(value>=0,label);return value;}
    private static long end(long start,long size,String label){need(start>=0&&size>=0&&size<=Long.MAX_VALUE-start,label);return start+size;}
    private static boolean span(long start,long size,long limit){return start>=0&&size>=0&&start<=limit&&size<=limit-start;}
    private static void need(boolean condition,String reason){if(!condition)throw new IllegalArgumentException("QNX implant layout: "+reason);}
    public static void main(String[] args)throws Exception{
        boolean module=args.length==2&&"--agent-module".equals(args[0]);
        boolean required=module||(args.length==2&&"--require-eh-frame-header".equals(args[0]));
        need(args.length==1||required,"usage: [--require-eh-frame-header] implant.so");Path file=Path.of(args[args.length-1]);
        need(Files.size(file)<=64L*1024*1024,"ELF file bound");System.out.println("PASS "+file+" "+validate(Files.readAllBytes(file),required,module?Profile.AgentModule:Profile.StartupImplant));
    }
}
