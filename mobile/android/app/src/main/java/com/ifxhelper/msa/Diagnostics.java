package com.ifxhelper.msa;
import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

/** Fixed numeric fields only: no prompts, answer text, paths or exception messages. */
final class Diagnostics {
    enum Event { BOOT, IMPORT_OK, IMPORT_FAIL, LOAD_OK, LOAD_FAIL, GENERATE_OK, GENERATE_FAIL, QUALITY_REJECT, CONTEXT_RECOVERY, PROBE_PASS, PROBE_FAIL, CANCEL }
    private static final int LIMIT=32768;
    static synchronized void record(Context c,Event e,long a,long b,long d) {
        try {
            File f=new File(c.getFilesDir(),"diagnostic.log");
            byte[] row=(System.currentTimeMillis()+" "+e.name()+" "+a+" "+b+" "+d+"\n").getBytes(StandardCharsets.US_ASCII);
            try(FileOutputStream out=new FileOutputStream(f, f.length()+row.length<=LIMIT)) { out.write(row); }
        } catch (Exception ignored) { /* Diagnostics must not block inference. */ }
    }
    static synchronized String read(Context c) { try { File f=new File(c.getFilesDir(),"diagnostic.log");if(!f.isFile()||f.length()>LIMIT)return "No log";try(FileInputStream in=new FileInputStream(f)){byte[] bytes=in.readNBytes(LIMIT+1);return bytes.length<=LIMIT?new String(bytes,StandardCharsets.US_ASCII):"No log";} } catch(Exception e){return "Log unavailable";} }
}
