package ru.voboost.qnx;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import ru.voboost.i18n.kzb.QnxLocaleInput;

/** Bounded read-only extraction of the original OFF texture's own PNG; no firmware fingerprint or visual verdict. */
public final class QnxPwArtwork {
    private static final String STEM="light_低速行驶提示音关闭";
    private static final List<String> TEXTURES=List.of("/Textures/"+STEM,"/Textures/light/"+STEM,"/Textures/lightWhite/"+STEM);
    public record Raster(String textureUri,String imageUri,byte[] png) {}
    private record Resource(int offset,int size) {}
    private final byte[] bytes;
    private QnxPwArtwork(byte[] input){if(input.length>64*1024*1024)throw bad("bundle bound");bytes=input;}
    private static IllegalArgumentException bad(String reason){return new IllegalArgumentException(reason);}
    private void span(int at,long size){if(at<0||size<0||at+size>bytes.length)throw bad("truncated resource");}
    private int number(int at){span(at,4);long value=Integer.toUnsignedLong(ByteBuffer.wrap(bytes,at,4).order(ByteOrder.LITTLE_ENDIAN).getInt());if(value>Integer.MAX_VALUE)throw bad("integer bound");return(int)value;}
    private String text(int at,int end){span(at,end-(long)at);try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes,at,end-at)).toString();}catch(Exception e){throw bad("invalid UTF8");}}
    private int end(int at,int limit){for(int i=at;i<limit&&i<bytes.length&&i-at<=4096;i++)if(bytes[i]==0)return i;throw bad("string bound");}
    private void zero(int at,int size){span(at,size);for(int i=at;i<at+size;i++)if(bytes[i]!=0)throw bad("unsupported resource wrapper");}
    public static List<Raster> read(byte[] bundle){return new QnxPwArtwork(bundle).read();}
    private List<Raster> read(){
        span(0,12);if(bytes[0]!='K'||bytes[1]!='Z'||bytes[2]!='B'||bytes[3]!='F'||number(4)!=3&&number(4)!=0x30003)throw bad("KZBF v3 required");
        int nameSize=number(8);if(nameSize>128||!text(12,Math.addExact(12,nameSize)).equals("light_normal"))throw bad("light resource namespace required");
        int at=12+nameSize,count=number(at);at+=4;if(count<1||count>65536)throw bad("resource count");List<String> names=new ArrayList<>();var unique=new HashSet<String>();
        for(int i=0;i<count;i++){int e=end(at,bytes.length);String n=text(at,e);if(n.isEmpty()||!unique.add(n))throw bad("duplicate resource");names.add(n);at=e+1;}
        if(number(at)!=count)throw bad("record count");at+=4;span(at,24L*count);int dataStart=at+24*count;Map<String,Resource> selected=new LinkedHashMap<>();
        for(int i=0;i<count;i++){int record=at+24*i;if(number(record)!=i)throw bad("record identity");String name=names.get(i);
            if(!name.equals("/$strings")&&!TEXTURES.contains(name)&&TEXTURES.stream().noneMatch(t->name.equals("/Resource Files/Images/"+t.substring("/Textures/".length())+".png")))continue;
            int offset=number(record+8),size=number(record+12);if(offset<dataStart||number(record+16)!=0||size!=number(record+20))throw bad("unsupported compressed resource");span(offset,size);
            if(name.equals("/$strings")||TEXTURES.contains(name)||name.endsWith("/"+STEM+".png"))selected.put(name,new Resource(offset,size));
        }
        List<Resource> spans=new ArrayList<>();for(Resource r:selected.values()){for(Resource prior:spans)if(r.offset()<prior.offset()+(long)prior.size()&&prior.offset()<r.offset()+(long)r.size())throw bad("overlapping target resources");spans.add(r);}
        Resource strings=selected.get("/$strings");if(strings==null)throw bad("missing string pool");int stringsEnd=strings.offset()+strings.size();at=strings.offset();count=number(at);at+=4;if(count>262144)throw bad("pool count");List<String>pool=new ArrayList<>();
        for(int i=0;i<count;i++){int e=end(at,stringsEnd);pool.add(text(at,e));at=e+1;}if(at!=stringsEnd)throw bad("pool trailing bytes");
        List<Raster> result=new ArrayList<>();int ordinary=0;
        for(String path:TEXTURES){Resource texture=selected.get(path);if(texture==null)continue;if(texture.size()!=36)throw bad("texture extent");at=texture.offset();zero(at,12);
            if(number(at+12)!=1||number(at+16)!=1||number(at+20)!=0||number(at+24)!=2||number(at+28)!=1)throw bad("unsupported texture source");int index=number(at+32);if(index>=pool.size())throw bad("texture source index");
            String imageUri=pool.get(index),expected="kzb://light_normal/Resource Files/Images/"+path.substring("/Textures/".length())+".png";
            if(!imageUri.equals(expected))throw bad("OFF texture points to a different image");Resource image=selected.get(imageUri.substring("kzb://light_normal".length()));if(image==null||image.size()<53||image.size()>262144)throw bad("image source unavailable");
            zero(image.offset(),16);if(number(image.offset()+16)!=image.size()-20)throw bad("image exact extent");byte[]png=Arrays.copyOfRange(bytes,image.offset()+20,image.offset()+image.size());
            if(!Arrays.equals(Arrays.copyOf(png,8),new byte[]{(byte)137,80,78,71,13,10,26,10}))throw bad("PNG source required");
            if(!path.contains("lightWhite/"))ordinary++;result.add(new Raster("kzb://light_normal"+path,imageUri,png));
        }
        if(ordinary!=1)throw bad("one ordinary OFF texture required");return List.copyOf(result);
    }
    /** Lossless palette expansion for the RGB/RGBA-only capture decoder; not a new approved baseline. */
    public static byte[] canonicalPng(byte[] source)throws IOException {
        if(source.length<33||source.length>262144||!Arrays.equals(Arrays.copyOf(source,8),new byte[]{(byte)137,80,78,71,13,10,26,10}))throw new IOException("bounded original PNG required");
        int at=8,width=0,height=0;boolean header=false,data=false,ended=false,palette=false,closedData=false;
        while(at<source.length){
            if(source.length-at<12)throw new IOException("truncated PNG");long length=Integer.toUnsignedLong(ByteBuffer.wrap(source,at,4).getInt());if(length>262144||at+length+12>source.length)throw new IOException("PNG extent");int n=(int)length;
            String kind=new String(source,at+4,4,StandardCharsets.US_ASCII);if(!kind.matches("[A-Za-z]{4}"))throw new IOException("PNG chunk type");var crc=new java.util.zip.CRC32();crc.update(source,at+4,n+4);if(crc.getValue()!=Integer.toUnsignedLong(ByteBuffer.wrap(source,at+8+n,4).getInt()))throw new IOException("PNG CRC");
            if(!header&&!kind.equals("IHDR"))throw new IOException("PNG header ordering");
            if(kind.equals("IHDR")){if(header||n!=13)throw new IOException("PNG header");width=ByteBuffer.wrap(source,at+8,4).getInt();height=ByteBuffer.wrap(source,at+12,4).getInt();int color=source[at+17]&255;
                if(width<1||height<1||width>128||height>128||source[at+16]!=8||(color!=2&&color!=3&&color!=6)||source[at+18]!=0||source[at+19]!=0||source[at+20]!=0)throw new IOException("unsupported original PNG raster");header=true;
            }else if(kind.equals("PLTE")){if(palette||data||n<3||n>768||n%3!=0)throw new IOException("PNG palette");palette=true;
            }else if(kind.equals("IDAT")){if(closedData)throw new IOException("noncontiguous PNG data");data=true;
            }else if(kind.equals("IEND")){if(n!=0||!data||at+12!=source.length)throw new IOException("PNG ending");ended=true;
            }else{if((source[at+4]&32)==0)throw new IOException("unsupported critical PNG chunk");if(data)closedData=true;}
            at+=n+12;
        }
        if(!header||!data||!ended)throw new IOException("complete original PNG required");
        try(var input=new MemoryCacheImageInputStream(new java.io.ByteArrayInputStream(source))){var readers=ImageIO.getImageReaders(input);if(!readers.hasNext())throw new IOException("PNG decoder missing");var reader=readers.next();
            try{reader.setInput(input,true,true);if(reader.getWidth(0)!=width||reader.getHeight(0)!=height)throw new IOException("PNG dimensions");var original=reader.read(0);var rgba=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);rgba.setRGB(0,0,width,height,original.getRGB(0,0,width,height,null,0,width),0,width);var output=new ByteArrayOutputStream();try(var encoded=new MemoryCacheImageOutputStream(output)){if(!ImageIO.write(rgba,"png",encoded))throw new IOException("RGBA encoder missing");encoded.flush();}return output.toByteArray();}finally{reader.dispose();}
        }
    }
    /** Writes only new tiny PNG references, keeping the original QNX image unchanged. */
    public static void main(String[] args)throws IOException {
        if(args.length!=2)throw new IllegalArgumentException("original-system-image existing-output-directory");Path output=Path.of(args[1]).toRealPath();
        try(QnxLocaleInput image=new QnxLocaleInput(Path.of(args[0]))){for(Raster raster:read(image.read("usr/share/theme/0/light_normal.kzb"))){String file=raster.textureUri().contains("lightWhite/")?"pw-off-white.png":"pw-off.png";
            byte[] rgba=canonicalPng(raster.png());Files.write(output.resolve(file.replace(".png",".original.png")),raster.png(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            Files.write(output.resolve(file),rgba,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);System.out.println(raster.textureUri()+" -> "+raster.imageUri()+" -> "+output.resolve(file));}}
    }
}
