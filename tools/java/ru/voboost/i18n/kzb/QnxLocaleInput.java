package ru.voboost.i18n.kzb;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;

/** Read-only bounded QNX6 input adapter; never extracts or rewrites a filesystem. */
public final class QnxLocaleInput implements AutoCloseable {
    private final RandomAccessFile file;
    private final int block,base,bits;
    private final Node inodes,longnames;
    private record Node(long size,int[] pointers,int levels) {}
    private static long u32(byte[] value,int at){return Integer.toUnsignedLong(ByteBuffer.wrap(value,at,4).order(ByteOrder.LITTLE_ENDIAN).getInt());}
    private static long u64(byte[] value,int at){long n=ByteBuffer.wrap(value,at,8).order(ByteOrder.LITTLE_ENDIAN).getLong();if(n<0)throw new IllegalArgumentException("unsigned size bound");return n;}
    private byte[] raw(long at,int size)throws IOException{if(at<0||size<0||at>file.length()-size)throw new IOException("image span");byte[] out=new byte[size];file.seek(at);file.readFully(out);return out;}
    private static Node root(byte[] sb,int at){int[] p=new int[16];for(int i=0;i<16;i++)p[i]=(int)u32(sb,at+8+i*4);return new Node(u64(sb,at),p,Byte.toUnsignedInt(sb[at+72]));}
    public QnxLocaleInput(Path image)throws IOException{
        file=new RandomAccessFile(image.toFile(),"r");byte[] sb=raw(8192,512);if(u32(sb,0)!=0x68191122L)throw new IOException("QNX6 magic");block=(int)u32(sb,48);if(block<512||block>65536||Integer.bitCount(block)!=1)throw new IOException("block size");base=8192/block+4096/block;bits=Integer.numberOfTrailingZeros(block/4);
        long second=(u32(sb,60)+base)*block;if(second<=file.length()-512){byte[] other=raw(second,512);if(u32(other,0)==0x68191122L&&u64(other,8)>u64(sb,8))sb=other;}
        inodes=root(sb,72);longnames=root(sb,232);
    }
    private long map(Node node,long index)throws IOException{if(node.levels>4)throw new IOException("tree depth");int shift=bits*node.levels;if(shift>=63)throw new IOException("tree shift");long top=index>>>shift;if(top>=16)throw new IOException("tree index");long pointer=Integer.toUnsignedLong(node.pointers[(int)top]);if(pointer==0xffffffffL)return -1;long absolute=pointer+base;for(int level=node.levels;level>0;level--){shift-=bits;int slot=(int)((index>>>shift)&((1<<bits)-1));pointer=u32(raw(absolute*block,block),slot*4);if(pointer==0xffffffffL)return -1;absolute=pointer+base;}return absolute;}
    private byte[] read(Node node,long start,int size)throws IOException{if(start<0||size<0||start>node.size-size)throw new IOException("node span");byte[] out=new byte[size];int at=0;while(at<size){long where=start+at,index=where/block;int skip=(int)(where%block),take=Math.min(block-skip,size-at);long physical=map(node,index);if(physical!=-1)System.arraycopy(raw(physical*block+skip,take),0,out,at,take);at+=take;}return out;}
    private Node inode(long number)throws IOException{if(number<1)throw new IOException("inode number");byte[] raw=read(inodes,(number-1)*128,128);int[] p=new int[16];for(int i=0;i<16;i++)p[i]=(int)u32(raw,36+i*4);return new Node(u64(raw,0),p,Byte.toUnsignedInt(raw[100]));}
    private static String text(byte[] bytes,int at,int length)throws IOException{try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes,at,length)).toString();}catch(Exception e){throw new IOException("directory UTF8",e);}}
    public byte[] read(String path)throws IOException{if(path.startsWith("/")||path.contains("..")||path.length()>1024)throw new IOException("relative input path");Node node=inode(1);for(String part:path.split("/",-1)){if(part.isEmpty()||part.equals("."))throw new IOException("empty path component");if(node.size>16*1024*1024||node.size%32!=0)throw new IOException("directory bound");byte[] dir=read(node,0,(int)node.size);long found=0;for(int at=0;at<dir.length;at+=32){long ino=u32(dir,at);if(ino==0)continue;int length=Byte.toUnsignedInt(dir[at+4]);String name;if(length==255){long index=u32(dir,at+8);byte[] entry=read(longnames,index*block,512);int n=Short.toUnsignedInt(ByteBuffer.wrap(entry,0,2).order(ByteOrder.LITTLE_ENDIAN).getShort());if(n>510)throw new IOException("long name bound");int checksum=0;for(int j=2;j<2+n;j++)checksum=(checksum>>>1)+Byte.toUnsignedInt(entry[j])^((checksum&1)!=0?0x80000000:0);if(Integer.toUnsignedLong(checksum)!=u32(dir,at+12))throw new IOException("long name checksum");name=text(entry,2,n);}else{if(length>27)throw new IOException("short name bound");name=text(dir,at+5,length);}if(name.equals(part)){if(found!=0)throw new IOException("duplicate directory entry");found=ino;}}if(found==0)throw new FileNotFoundException(path);node=inode(found);}if(node.size>KzbLocales.MAX_BYTES)throw new IOException("locale input bound");return read(node,0,(int)node.size);}
    public void close()throws IOException{file.close();}
}
