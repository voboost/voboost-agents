package ru.voboost.qnx;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import org.junit.jupiter.api.*;

/** Host native/Java parity on original synthetic fonts, never OEM distribution. Java port of src/main/cpp/runtime-cluster/tests/test_font.py and test_product_runtime.py. */
class NativeHostGatesTest {
    static Path root(){return Path.of(System.getProperty("i18n.projectDirectory",".")).toAbsolutePath().normalize();}
    static Path sources(){return root().resolve("src/main/cpp/agents/font/cyrillic/src");}
    static Path fixtures(){return root().resolve("src/test/resources/font/cyrillic");}

    static Path work;static Path driver;static String javac,javaBin;
    /* C driver generated on the fly, exactly like Python generated FontParity.java. Modes preserve the ctypes call semantics:
       structural mirrors vbc_font_structural(source,len,output,len if capacity absent else capacity) and rewrites the input
       from the in-memory buffer so Java can assert no input mutation; exact fixes output capacity at VBC_FONT_OUTPUT_BYTES;
       sha256 prints the 64-hex digest; nullcovers passes a NULL source with length 0 like the Python None case. */
    static final String DRIVER=
        "#include \"font.h\"\n#include <stdio.h>\n#include <stdlib.h>\n#include <string.h>\n"
        +"static unsigned char *readfile(const char *path,size_t *length){FILE *f=fopen(path,\"rb\");if(!f)exit(2);fseek(f,0,SEEK_END);long n=ftell(f);fseek(f,0,SEEK_SET);unsigned char *p=malloc(n?n:1);if(fread(p,1,n,f)!=(size_t)n)exit(2);fclose(f);*length=(size_t)n;return p;}\n"
        +"static void writefile(const char *path,const unsigned char *p,size_t n){FILE *f=fopen(path,\"wb\");fwrite(p,1,n,f);fclose(f);}\n"
        +"static void writeout(const char *path,const unsigned char *out,size_t len,int count,const unsigned char *source){if(count)writefile(path,out,len);else writefile(path,source,len);}\n"
        +"int main(int argc,char **argv){\n"
        +" if(argc>=4&&!strcmp(argv[1],\"sha256\")){size_t n;unsigned char *p=readfile(argv[2],&n);char out[65];vbc_font_sha256(p,n,out);puts(out);return 0;}\n"
        +" if(argc>=4&&!strcmp(argv[1],\"structural\")){size_t n;unsigned char *p=readfile(argv[2],&n);size_t capacity=argc>=5?(size_t)strtoull(argv[4],0,10):n;unsigned char *out=calloc(n+16,1);unsigned count=vbc_font_structural(p,n,out,capacity);printf(\"%u\\n\",count);writeout(argv[3],out,n,count,p);writefile(argv[2],p,n);return 0;}\n"
        +" if(argc>=4&&!strcmp(argv[1],\"exact\")){size_t n;unsigned char *p=readfile(argv[2],&n);unsigned char *out=calloc(VBC_FONT_OUTPUT_BYTES,1);size_t count=vbc_font_exact(p,n,out,VBC_FONT_OUTPUT_BYTES);printf(\"%zu\\n\",count);writefile(argv[3],out,count);writefile(argv[2],p,n);return 0;}\n"
        +" if(argc>=4&&!strcmp(argv[1],\"nullcovers\")){size_t n;unsigned char *p=readfile(argv[2],&n);unsigned char *out=calloc(VBC_FONT_OUTPUT_BYTES,1);printf(\"%zu %u\\n\",vbc_font_exact(p,n,out,VBC_FONT_OUTPUT_BYTES),vbc_font_structural(0,0,out,VBC_FONT_OUTPUT_BYTES));return 0;}\n"
        +" return 3;}\n";

    @BeforeAll static void compileNativeDriverAndJavaParity() throws Exception{
        Path base=root().resolve("build/cluster/tests");Files.createDirectories(base);
        work=Files.createTempDirectory(base,"native-host-gate-");
        Path jdk=Path.of(System.getenv().getOrDefault("JAVA_HOME","/Library/Java/JavaVirtualMachines/openjdk-17.jdk/Contents/Home")).resolve("bin");
        javac=jdk.resolve("javac").toString();javaBin=jdk.resolve("java").toString();
        driver=work.resolve("font-driver");
        Path generated=work.resolve("driver.c");Files.writeString(generated,DRIVER);
        run(new String[]{"cc","-std=c11","-Wall","-Wextra","-Werror","-I",sources().toString(),sources().resolve("font.c").toString(),sources().resolve("sha256.c").toString(),generated.toString(),"-o",driver.toString()});
        Path parity=work.resolve("FontParity.java");
        Files.writeString(parity,"package ru.voboost.agents.font.cyrillic;\nimport java.nio.file.*;\npublic class FontParity {\n public static void main(String[] args) throws Exception {\n  byte[] input=Files.readAllBytes(Paths.get(args[0]));\n  FontCyrillicTrueTypeAdvanceFix.Result holder=FontParityAccess.patch(input);\n  Files.write(Paths.get(args[1]),FontParityAccess.bytes(holder));\n  System.out.println(FontParityAccess.patched(holder));\n }\n}\nclass FontParityAccess {\n static FontCyrillicTrueTypeAdvanceFix.Result patch(byte[] source){return FontCyrillicTrueTypeAdvanceFix.patch(source);}\n static byte[] bytes(FontCyrillicTrueTypeAdvanceFix.Result result){return result.bytes;}\n static int patched(FontCyrillicTrueTypeAdvanceFix.Result result){return result.glyphsPatched;}\n}\n");
        run(new String[]{javac,"-d",work.toString(),parity.toString(),root().resolve("src/main/java/ru/voboost/agents/font/cyrillic/FontCyrillicTrueTypeAdvanceFix.java").toString()});
    }
    @AfterAll static void cleanup()throws Exception{if(work!=null)remove(work);}
    static void run(String[] command)throws Exception{
        ProcessBuilder builder=new ProcessBuilder(command);builder.redirectErrorStream(true);
        Process process=builder.start();String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        assertEquals(0,process.waitFor(),"command failed: "+String.join(" ",command)+"\n"+output);
    }
    record Result(int count,byte[] output){}
    static Result structural(byte[] source,Integer capacity)throws Exception{
        Path input=Files.createTempFile(work,"in-",".bin"),output=Files.createTempFile(work,"out-",".bin");
        Files.write(input,source);Files.write(output,new byte[0]);
        List<String> command=new ArrayList<>(List.of(driver.toString(),"structural",input.toString(),output.toString()));
        if(capacity!=null)command.add(String.valueOf(capacity));
        ProcessBuilder builder=new ProcessBuilder(command);builder.redirectErrorStream(true);
        Process process=builder.start();String stdout=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        assertEquals(0,process.waitFor(),stdout);
        int count=Integer.parseInt(stdout.trim());
        assertArrayEquals(source,Files.readAllBytes(input),"native mutated the source buffer");
        byte[] written=Files.readAllBytes(output);
        return new Result(count,count>0?Arrays.copyOf(written,source.length):source);
    }
    static byte[] fixture(String name)throws Exception{return Files.readAllBytes(fixtures().resolve(name));}

    @Test void testJavaNativeParityAndIndependentExpectedBytes()throws Exception{
        for(boolean semibold:List.of(true,false)){
            String style=semibold?"semibold":"regular";
            byte[] source=fixture(style+"-defective.ttf");
            Result structural=structural(source,null);
            assertEquals(semibold?63:64,structural.count);
            assertArrayEquals(fixture(style+"-corrected.ttf"),structural.output);
            Path input=work.resolve("input.ttf"),output=work.resolve("java.ttf");
            Files.write(input,source);
            ProcessBuilder builder=new ProcessBuilder(javaBin,"-cp",work.toString(),"ru.voboost.agents.font.cyrillic.FontParity",input.toString(),output.toString());
            Path stderr=work.resolve("java-parity.stderr");
            builder.redirectError(stderr.toFile());
            Process process=builder.start();
            String stdout=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            assertEquals(0,process.waitFor(),stdout+Files.readString(stderr));
            assertEquals(structural.count,Integer.parseInt(stdout.trim()));
            assertArrayEquals(structural.output,Files.readAllBytes(output));
            assertEquals(new Result(0,structural.output),structural(structural.output,null));
        }
    }
    @Test void testMalformedUnknownBoundsAndNoInputMutation()throws Exception{
        byte[] source=fixture("semibold-defective.ttf");
        for(byte[] damaged:List.of(new byte[0],new byte[12],Arrays.copyOf(source,11),Arrays.copyOf(source,100),fixture("malformed-sfnt.bin")))
            assertEquals(new Result(0,damaged),structural(damaged,null));
        assertEquals(new Result(0,source),structural(source,source.length-1));
        Path input=Files.createTempFile(work,"exact-",".bin");Files.write(input,source);
        ProcessBuilder builder=new ProcessBuilder(driver.toString(),"nullcovers",input.toString(),input.toString());
        builder.redirectErrorStream(true);Process process=builder.start();
        String stdout=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        assertEquals(0,process.waitFor(),stdout);
        assertEquals("0 0",stdout.trim(),"exact on corrupt length/capacity and structural on NULL source must both report zero");
        assertArrayEquals(source,Files.readAllBytes(input));
    }
    @Test void testSha256VectorsAndPaddingBoundaries()throws Exception{
        byte[] million=new byte[1_000_000];Arrays.fill(million,(byte)'a');
        for(byte[] source:List.of(new byte[0],"abc".getBytes(StandardCharsets.US_ASCII),allBytes(),repeat((byte)'a',55),repeat((byte)'a',56),repeat((byte)'a',63),repeat((byte)'a',64),repeat((byte)'a',65),million)){
            Path input=Files.createTempFile(work,"sha-",".bin");Files.write(input,source);
            ProcessBuilder builder=new ProcessBuilder(driver.toString(),"sha256",input.toString(),input.toString());
            builder.redirectErrorStream(true);Process process=builder.start();
            String stdout=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            assertEquals(0,process.waitFor(),stdout);
            assertEquals(hexdigest(source),stdout.trim());
        }
    }
    static byte[] allBytes(){byte[] bytes=new byte[256];for(int i=0;i<256;i++)bytes[i]=(byte)i;return bytes;}
    static byte[] repeat(byte value,int count){byte[] bytes=new byte[count];Arrays.fill(bytes,value);return bytes;}
    static String hexdigest(byte[] source)throws Exception{byte[] digest=MessageDigest.getInstance("SHA-256").digest(source);StringBuilder hex=new StringBuilder();for(byte b:digest)hex.append(String.format("%02x",b));return hex.toString();}
    @Test void testLoaderAdmissionRetainedBuffersAndHonestStop()throws Exception{
        Path executable=work.resolve("lifecycle");
        Path sdk=root().getParent().resolve("voboost-inject/cluster/sdk/include");
        run(new String[]{"c++","-std=c++17","-Wall","-Wextra","-Werror","-I",sdk.toString(),"-I",root().resolve("src/main/cpp/runtime-cluster/include").toString(),"-I",sources().toString(),root().resolve("src/main/cpp/runtime-cluster/tests/font_lifecycle.cpp").toString(),"-o",executable.toString()});
        run(new String[]{executable.toString()});
    }
    @Test void testRegistryLifecycleAndRestore()throws Exception{
        Path out=work.resolve("product-test");
        Path sdk=Path.of(System.getenv().getOrDefault("VOBOOST_CLUSTER_SDK_V3",root().getParent().resolve("voboost-inject/cluster/sdk").toString()));
        String cxx=System.getenv().getOrDefault("CXX","c++");
        List<String> command=new ArrayList<>(shlex(cxx));
        command.addAll(List.of("-std=c++17","-Wall","-Wextra","-Werror","-I",sdk.resolve("include").toString(),root().resolve("src/main/cpp/runtime-cluster/src/product.cpp").toString(),root().resolve("src/main/cpp/runtime-cluster/tests/product_fixture.cpp").toString(),"-o",out.toString()));
        run(command.toArray(new String[0]));
        run(new String[]{out.toString()});
        run(new String[]{out.toString(),"reload-required"});
    }
    /* Environment-gated compiler override, split exactly like Python shlex.split. */
    static List<String> shlex(String text){
        List<String> parts=new ArrayList<>();StringBuilder current=new StringBuilder();boolean quoted=false;char quote=0;
        for(char c:text.toCharArray()){
            if(quoted){if(c==quote)quoted=false;else current.append(c);}
            else if(c=='\''||c=='"'){quoted=true;quote=c;}
            else if(c==' '||c=='\t'){if(current.length()>0){parts.add(current.toString());current.setLength(0);}}
            else current.append(c);
        }
        if(current.length()>0)parts.add(current.toString());
        return parts;
    }
    static void remove(Path directory)throws Exception{try(var paths=Files.walk(directory)){for(Path file:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}}
}
