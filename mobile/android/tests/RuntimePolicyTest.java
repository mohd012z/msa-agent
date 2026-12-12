package com.ifxhelper.msa;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;

public class RuntimePolicyTest {
    static int passed=0;
    static void check(String name,boolean ok){if(!ok)throw new AssertionError(name);passed++;System.out.println("PASS "+name);}
    static byte[] packet(int in,int gen,int end,byte[] s){return ByteBuffer.allocate(12+s.length).putInt(in).putInt(gen).putInt(end).put(s).array();}
    static boolean rejects(byte[] b){try{RuntimePolicy.decode(b);return false;}catch(IllegalArgumentException|CharacterCodingException e){return true;}}
    public static void main(String[] args)throws Exception{
        var ok=RuntimePolicy.decode(packet(40,1,0,RuntimePolicy.utf8("OK")));
        check("exact probe",RuntimePolicy.probePassed(ok));
        check("probe limited",!RuntimePolicy.probePassed(RuntimePolicy.decode(packet(40,16,1,RuntimePolicy.utf8("OK")))));
        check("probe rejects other language output",!RuntimePolicy.probePassed(RuntimePolicy.decode(packet(40,12,0,RuntimePolicy.utf8("百度指数:K R")))));
        check("Malay and emoji preserved",RuntimePolicy.decode(packet(100,8,0,RuntimePolicy.utf8("Selamat pagi 🙂"))).text().equals("Selamat pagi 🙂"));
        check("invalid UTF8 rejected",rejects(packet(40,2,0,new byte[]{(byte)0xc3,0x28})));
        check("empty output rejected",rejects(packet(40,2,0,RuntimePolicy.utf8("..."))));
        check("output limit retained",RuntimePolicy.decode(packet(40,384,1,RuntimePolicy.utf8("Jawapan separa"))).limited());
        check("invalid token count",rejects(packet(4095,5,0,RuntimePolicy.utf8("OK"))));
        check("invalid completion state",rejects(packet(40,2,7,RuntimePolicy.utf8("OK"))));
        check("short packet",rejects(new byte[]{1,2,3}));
        check("GGUF magic",RuntimePolicy.ggufMagic(RuntimePolicy.utf8("GGUF"))&&!RuntimePolicy.ggufMagic(RuntimePolicy.utf8("NOPE")));
        check("memory admission",RuntimePolicy.modelFits(1L<<30,3L<<30)&&!RuntimePolicy.modelFits(3L<<30,3L<<30)&&!RuntimePolicy.modelFits(0,3L<<30));
        System.out.println(passed+"/"+passed+" host policy checks passed");
    }
}
