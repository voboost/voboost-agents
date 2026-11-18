package ru.voboost.i18n;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/** Offline audit of OUR unlinked AArch64 gateway object, never an OEM
 * compatibility test. Requires exact argument restoration before tail branch. */
public final class I18nGatewayAudit {
    private I18nGatewayAudit() {}
    private static final long[] WORDS={0xd10343ffL,0xa90007e0L,0xa9010fe2L,0xa90217e4L,0xa9031fe6L,0xa9047be8L,0xad0287e0L,0xad038fe2L,0xad0497e4L,0xad059fe6L,0,0x94000000L,0xaa0003f0L,0xad4287e0L,0xad438fe2L,0xad4497e4L,0xad459fe6L,0xa94007e0L,0xa9410fe2L,0xa94217e4L,0xa9431fe6L,0xa9447be8L,0x910343ffL,0xb4000050L,0xd61f0200L,0x14000000L};
    public static int verify(String listing) {
        List<Long> words=new ArrayList<>();
        Matcher matcher=Pattern.compile("(?m)^\\s*[0-9a-f]+:\\s+([0-9a-f]{8})\\s").matcher(listing);
        while(matcher.find())words.add(Long.parseUnsignedLong(matcher.group(1),16));
        if(words.size()!=10*WORDS.length)throw new IllegalArgumentException("gateway-count-or-instruction-count");
        for(int gate=0;gate<10;gate++)for(int instruction=0;instruction<WORDS.length;instruction++) {
            long expected=instruction==10?0x52800000L+((long)(gate+1)<<5):WORDS[instruction];
            if(words.get(gate*WORDS.length+instruction)!=expected)throw new IllegalArgumentException("gateway-ABI-instruction:"+gate+":"+instruction);
        }
        if(!listing.contains("R_AARCH64_CALL26\tvbc_i18n_gateway_target"))throw new IllegalArgumentException("gateway-helper-relocation");
        return 10;
    }
    public static void main(String[] args)throws Exception {
        if(args.length!=1)throw new IllegalArgumentException("actual-objdump-listing required");
        String listing=Files.readString(Path.of(args[0]));
        int count=verify(listing);
        // Deliberate raw-instruction corruption: restore x9 instead of sret x8.
        boolean caught=false;
        try {verify(listing.replaceFirst("a9447be8","a9447be9"));}catch(IllegalArgumentException expected){caught=true;}
        if(!caught)throw new IllegalStateException("sret-negative-not-detected");
        caught=false;
        try {verify(listing.replaceFirst("ad4287e0","ad4287e1"));}catch(IllegalArgumentException expected){caught=true;}
        if(!caught)throw new IllegalStateException("SIMD-negative-not-detected");
        System.out.println("PASS offline-own-gateway-ABI count="+count+" negative-sret=PASS negative-SIMD=PASS");
    }
}
