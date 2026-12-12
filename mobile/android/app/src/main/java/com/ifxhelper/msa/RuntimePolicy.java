package com.ifxhelper.msa;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.CharacterCodingException;

/** Bounded Android text-chat adapter. Does not authorize tools or claim factual verification. */
final class RuntimePolicy {
    static final int CONTEXT = 4096, OUTPUT = 384, MAX_INPUT_BYTES = 12000;
    static final long MAX_MODEL_BYTES = 5L * 1024 * 1024 * 1024;
    static final String SYSTEM = "You are MSA, a local text assistant. Answer in the user's language; use Malaysian Malay when appropriate. " +
        "Follow the user's current instructions and relevant prior turns. For technical diagnosis use REA: trace, root cause, plan, repair, verify, learn. " +
        "Separate facts, evidence, assumptions and unknowns. Never claim to have executed tools, read files or verified tests that are unavailable. " +
        "Use tables or a plain-text flow diagram when useful. No network or executable tools are available in this mode.";
    static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    static String strict(byte[] b, int offset) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b,offset,b.length-offset)).toString();
    }
    record Result(String text, int inputTokens, int generated, boolean limited) {}
    static Result decode(byte[] result) throws CharacterCodingException {
        if (result == null || result.length < 12 || result.length > 65548) throw new IllegalArgumentException("INVALID_RESULT");
        ByteBuffer b = ByteBuffer.wrap(result); int input=b.getInt(), output=b.getInt(), finish=b.getInt();
        if (input <= 0 || input >= CONTEXT || output <= 0 || output > OUTPUT || input+output >= CONTEXT || (finish != 0 && finish != 1)) throw new IllegalArgumentException("INVALID_COUNTERS");
        String s=strict(result,12).strip();
        if (s.isEmpty() || s.codePoints().noneMatch(Character::isLetterOrDigit)) throw new IllegalArgumentException("EMPTY_OUTPUT");
        if (s.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')) throw new IllegalArgumentException("INVALID_CONTROL");
        if (structurallyBroken(s)) throw new IllegalArgumentException("QUALITY_REJECT");
        return new Result(s,input,output,finish==1);
    }
    // Structural detection only: never reject a language solely for its script.
    // Reuses the fragment heuristic evaluated for LOLA; preserves normal code and diagrams.
    private static boolean structurallyBroken(String text) {
        var lines=text.lines().map(String::strip).filter(x->!x.isEmpty()).collect(java.util.stream.Collectors.toList());
        long fragments=lines.stream().filter(x->x.length()<=4 && !x.startsWith("```") && x.codePoints().allMatch(c->".·…`：:，,".indexOf(c)>=0 || Character.isWhitespace(c))).count();
        if(lines.size()>=3 && fragments>=2 && fragments*3>=lines.size())return true;
        var longLines=lines.stream().filter(x->x.length()>=12).collect(java.util.stream.Collectors.toList());
        var counts=new java.util.HashMap<String,Integer>();
        for(String line:longLines){int n=counts.merge(line.toLowerCase(java.util.Locale.ROOT),1,Integer::sum);if(n>=4 && n*2>=longLines.size())return true;}
        String[] words=text.toLowerCase(java.util.Locale.ROOT).split("\\s+");
        return words.length>=24 && new java.util.HashSet<>(java.util.Arrays.asList(words)).size()<=3;
    }
    // Mobile adaptation of desktop turn_overflow: only retry a typed context rejection.
    // Keep system and current user bytes unchanged. Remove complete oldest pairs from
    // temporary context, never from SQLite. The caller retains the same native deadline.
    interface Inference { byte[] generate(byte[][] messages); }
    record ContextResult(Result result, int droppedTurns) {}
    static ContextResult recoverContext(byte[][] messages, java.util.function.BooleanSupplier cancelled,
                                        Inference inference) throws CharacterCodingException {
        if(messages==null || messages.length<2 || messages.length>10 || messages.length%2!=0)
            throw new IllegalArgumentException("BAD_MESSAGES");
        byte[][] current=messages.clone();
        int dropped=0;
        while(true){
            if(cancelled.getAsBoolean())throw new java.util.concurrent.CancellationException();
            byte[] raw;
            try { raw=inference.generate(current); }
            catch(IllegalStateException e){
                if(cancelled.getAsBoolean())throw new java.util.concurrent.CancellationException();
                if(!"CONTEXT_LIMIT".equals(e.getMessage()) || current.length==2)throw e;
                byte[][] next=new byte[current.length-2][];
                next[0]=current[0];
                System.arraycopy(current,3,next,1,current.length-3);
                current=next;
                dropped++;
                continue;
            }
            if(cancelled.getAsBoolean())throw new java.util.concurrent.CancellationException();
            return new ContextResult(decode(raw),dropped);
        }
    }
    static boolean probePassed(Result r) { return r != null && !r.limited() && r.text().strip().equals("OK"); }
    static boolean ggufMagic(byte[] b) { return b != null && b.length>=4 && b[0]=='G' && b[1]=='G' && b[2]=='U' && b[3]=='F'; }
    static boolean modelFits(long bytes,long available) { return bytes>0 && bytes<=MAX_MODEL_BYTES && available>512L*1024*1024 && bytes<=available-512L*1024*1024; }
}
