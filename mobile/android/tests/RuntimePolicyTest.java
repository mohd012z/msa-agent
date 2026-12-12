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
        String[] broken={"Q: 10月 3月 5月 5.\n(\n5.02 - 1 2. 6 月. 墙. 语言. D\n.\n.\n.\n.\n==CZ708:100\n:","**/百度指数:K R\n`\n`\n`","**\nC\n云 题目 1.0 分an...sh\n```\n3.\n`\n`.\n`.\n8006. 1.\n`80. 1.\n`\n`.\n8009.\n```"};
        for(int i=0;i<broken.length;i++)check("fragmented screenshot pattern "+(i+1),rejects(packet(40,35,0,RuntimePolicy.utf8(broken[i]))));
        check("normal Chinese",!rejects(packet(40,10,0,RuntimePolicy.utf8("你好！我可以帮助你编写程序。\n请问需要什么帮助？"))));
        check("normal code",!rejects(packet(40,10,0,RuntimePolicy.utf8("```java\nclass Test {\n public static void main(String[] args) {\n System.out.println(\"OK\");\n }\n}\n```"))));
        check("normal diagram",!rejects(packet(40,10,0,RuntimePolicy.utf8("A → B\n↓\nC → D"))));
        check("number answer",!rejects(packet(40,1,0,RuntimePolicy.utf8("42"))));
        check("repeated prose rejected",rejects(packet(40,40,0,RuntimePolicy.utf8("Ini jawapan berulang.\n".repeat(5)))));
        check("repeated words rejected",rejects(packet(40,40,0,RuntimePolicy.utf8("yes ".repeat(26)))));
        check("control rejected",rejects(packet(40,2,0,new byte[]{65,0,66})));
        check("zero output count rejected",rejects(packet(40,0,0,RuntimePolicy.utf8("OK"))));
        check("valid short punctuation in code",!rejects(packet(40,12,0,RuntimePolicy.utf8("```js\nlet x = [\n  1,\n  2,\n];\n```"))));
        byte[][] messages={RuntimePolicy.utf8("system"),RuntimePolicy.utf8("old question"),RuntimePolicy.utf8("old answer"),RuntimePolicy.utf8("recent question"),RuntimePolicy.utf8("recent answer"),RuntimePolicy.utf8("follow-up")};
        int[] calls={0};
        var recovery=RuntimePolicy.recoverContext(messages, ()->false, m->{
            calls[0]++;
            if(m.length>4)throw new IllegalStateException("CONTEXT_LIMIT");
            return packet(40,1,0,RuntimePolicy.utf8("OK"));
        });
        check("overflow retries once and retains latest pair",calls[0]==2&&recovery.droppedTurns()==1&&recovery.result().text().equals("OK"));
        check("original messages preserved",messages.length==6&&new String(messages[1],java.nio.charset.StandardCharsets.UTF_8).equals("old question"));
        calls[0]=0;
        var minimal=RuntimePolicy.recoverContext(messages,()->false,m->{calls[0]++;if(m.length>2)throw new IllegalStateException("CONTEXT_LIMIT");if(!java.util.Arrays.equals(m[0],messages[0])||!java.util.Arrays.equals(m[1],messages[5]))throw new AssertionError("system or user changed");return packet(40,1,0,RuntimePolicy.utf8("OK"));});
        check("system and current input retained verbatim",calls[0]==3&&minimal.droppedTurns()==2);
        calls[0]=0;
        try{RuntimePolicy.recoverContext(messages,()->false,m->{calls[0]++;throw new IllegalStateException("CONTEXT_LIMIT");});throw new AssertionError("expected overflow");}catch(IllegalStateException e){check("minimal prompt overflow stops",e.getMessage().equals("CONTEXT_LIMIT")&&calls[0]==3);}
        calls[0]=0;
        try{RuntimePolicy.recoverContext(messages,()->false,m->{calls[0]++;throw new IllegalStateException("INFERENCE_FAILED");});throw new AssertionError("expected failure");}catch(IllegalStateException e){check("unrelated failure never retries",e.getMessage().equals("INFERENCE_FAILED")&&calls[0]==1);}
        calls[0]=0;
        try{RuntimePolicy.recoverContext(messages,()->calls[0]>0,m->{calls[0]++;throw new IllegalStateException("CONTEXT_LIMIT");});throw new AssertionError("expected cancellation");}catch(java.util.concurrent.CancellationException e){check("cancel prevents recovery retry",calls[0]==1);}
        calls[0]=0;
        try{RuntimePolicy.recoverContext(new byte[][]{messages[0],messages[1],messages[5]},()->false,m->{calls[0]++;return packet(40,1,0,RuntimePolicy.utf8("OK"));});throw new AssertionError("expected bad shape");}catch(IllegalArgumentException e){check("reject incomplete turn",calls[0]==0);}
        calls[0]=0;
        try{RuntimePolicy.recoverContext(messages,()->false,m->{calls[0]++;return packet(40,0,0,RuntimePolicy.utf8("OK"));});throw new AssertionError("expected invalid packet");}catch(IllegalArgumentException e){check("invalid output not retried",calls[0]==1);}
        System.out.println(passed+"/"+passed+" host policy checks passed");
    }
}
