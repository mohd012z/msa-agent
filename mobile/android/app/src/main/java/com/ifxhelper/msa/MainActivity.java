package com.ifxhelper.msa;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Build;
import android.net.Uri;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.graphics.Insets;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY=new AtomicBoolean(false);
    private static String loaded=""; // worker-owned, verified model digest
    private final AtomicBoolean stop=new AtomicBoolean(false);
    private volatile boolean closed=false, ownsJob=false;
    private TextView status,chat; private EditText input; private ScrollView scroll;
    private Button importButton,sendButton,testButton,stopButton,clearButton;
    private History history;
    private String modelId(){return getPreferences(MODE_PRIVATE).getString("model_sha256","");}
    private File modelFile(){return modelFile(modelId());}
    private File modelFile(String id){if(!id.matches("[0-9a-f]{64}"))return new File(getFilesDir(),"no-model");return new File(getFilesDir(),"model-"+id+".gguf");}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private Button button(LinearLayout layout,String title,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);layout.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->action.run());return b;}
    @Override public void onCreate(Bundle state){super.onCreate(state);history=new History(getApplicationContext());
        // Android 15+ enforces edge-to-edge for modern target SDKs.
        // One inset owner: use the union (maximum), not the sum, of IME and system bars.
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12),dp(12),dp(12),dp(10));
        root.setFocusableInTouchMode(true);
        root.setOnApplyWindowInsetsListener((v,windowInsets)->{
            Insets safe=windowInsets.getInsets(WindowInsets.Type.systemBars() |
                WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(dp(12)+safe.left,dp(12)+safe.top,dp(12)+safe.right,dp(10)+safe.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        root.requestApplyInsets();
        TextView title=new TextView(this);title.setText("MSA · Offline");title.setTextSize(24);root.addView(title);
        status=new TextView(this);root.addView(status);status.setText("Local GGUF · "+(NativeEngine.AVAILABLE?"native library ready":"native library unavailable"));
        LinearLayout tools=new LinearLayout(this);root.addView(tools);importButton=button(tools,"+ GGUF",this::pick);testButton=button(tools,"Test",()->answer(true));button(tools,"Log",this::showLog);button(tools,"REA",this::showPolicy);
        scroll=new ScrollView(this);chat=new TextView(this);chat.setTextSize(16);chat.setTextIsSelectable(true);scroll.addView(chat);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        input=new EditText(this);input.setId(0x4d530001);input.setHint("Message MSA");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMinLines(1);input.setMaxLines(4);input.setTextSize(16);
        input.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        root.addView(input,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(this);root.addView(actions);sendButton=button(actions,"Send",()->answer(false));stopButton=button(actions,"Stop",this::cancel);clearButton=button(actions,"Clear",this::clear);stopButton.setEnabled(false);
        Diagnostics.record(this,Diagnostics.Event.BOOT,Build.VERSION.SDK_INT,NativeEngine.AVAILABLE?1:0,0);if(state==null)root.requestFocus();refresh();
    }
    private void refresh(){if(closed)return;String id=modelId();StringBuilder s=new StringBuilder();if(!id.isEmpty()){for(History.Turn t:history.recent(id,50))s.append("You: ").append(t.question()).append("\n\nMSA: ").append(t.answer()).append(t.limited()?"\n[Output limit reached]":"").append("\n\n");}if(s.length()==0)s.append(modelFile(id).isFile()?"Model selected. Tap Test or enter a message.":"Import a local instruction GGUF to start. Tap + GGUF.");chat.setText(s.toString());scroll.post(()->scroll.scrollTo(0,Math.max(0,chat.getBottom()-scroll.getHeight())));}
    private void showPolicy(){try(InputStream in=getAssets().open("MSA_REA_POLICY.md")){new AlertDialog.Builder(this).setTitle("MSA source REA policy").setMessage(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)+"\n\nAndroid V0.1 is text-only; desktop tool actions are not available.").setPositiveButton("OK",null).show();}catch(Exception e){status.setText("Source policy unavailable");}}
    private void showLog(){String data=Diagnostics.read(this);new AlertDialog.Builder(this).setTitle("Local diagnostic log").setMessage(data).setNegativeButton("Close",null).setPositiveButton("Share",(d,w)->{Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,data);startActivity(Intent.createChooser(i,"Share diagnostics"));}).show();}
    private void pick(){if(BUSY.get()){status.setText("Runtime busy");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,77);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==77&&result==RESULT_OK&&data!=null&&data.getData()!=null){Uri uri=data.getData();new AlertDialog.Builder(this).setTitle("Import GGUF?").setMessage("Copies one local model into MSA private storage. Replaces the current model only after successful copy. Existing history remains.").setNegativeButton("Cancel",null).setPositiveButton("Import",(d,w)->importModel(uri)).show();}}
    private boolean claim(String phase){if(closed||!BUSY.compareAndSet(false,true)){status.setText("Runtime busy");return false;}ownsJob=true;stop.set(false);if(NativeEngine.AVAILABLE)NativeEngine.begin();status.setText(phase);for(Button b:new Button[]{importButton,sendButton,testButton,clearButton})b.setEnabled(false);stopButton.setEnabled(true);return true;}
    private void done(String result){ownsJob=false;BUSY.set(false);runOnUiThread(()->{if(!closed){status.setText(result);for(Button b:new Button[]{importButton,sendButton,testButton,clearButton})b.setEnabled(true);stopButton.setEnabled(false);refresh();}else history.close();});}
    private void cancel(){if(ownsJob){stop.set(true);if(NativeEngine.AVAILABLE)NativeEngine.cancel();status.setText("Stopping…");Diagnostics.record(this,Diagnostics.Event.CANCEL,0,0,0);}}
    private void importModel(Uri uri){if(!claim("Importing model…"))return;WORKER.execute(()->{File tmp=new File(getFilesDir(),"model.part");long size=0;String result="Import failed";try{
        MessageDigest sha=MessageDigest.getInstance("SHA-256");try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(tmp,false)){if(in==null)throw new IOException();byte[] head=in.readNBytes(4);if(!RuntimePolicy.ggufMagic(head))throw new IOException();out.write(head);sha.update(head);size=4;byte[] buf=new byte[262144];int n;while((n=in.read(buf))!=-1){if(stop.get()||size+n>RuntimePolicy.MAX_MODEL_BYTES)throw new IOException();out.write(buf,0,n);sha.update(buf,0,n);size+=n;}out.getFD().sync();}
        if(stop.get()||size<24)throw new IOException();StringBuilder hex=new StringBuilder(64);for(byte b:sha.digest())hex.append(String.format(Locale.ROOT,"%02x",b & 255));String digest=hex.toString();
        if(NativeEngine.AVAILABLE)NativeEngine.unload();loaded="";
        String oldId=modelId();File next=modelFile(digest);Files.move(tmp.toPath(),next.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        if(!getPreferences(MODE_PRIVATE).edit().putString("model_sha256",digest).commit()){if(!digest.equals(oldId))next.delete();throw new IOException();}if(!oldId.equals(digest)&&oldId.matches("[0-9a-f]{64}"))modelFile(oldId).delete();Diagnostics.record(this,Diagnostics.Event.IMPORT_OK,size,0,0);result="Model imported · "+digest.substring(0,12)+" · Test to verify";
        }catch(Exception e){Diagnostics.record(this,Diagnostics.Event.IMPORT_FAIL,size,0,0);result=stop.get()?"Import cancelled":"Import failed; check GGUF and free storage";}finally{tmp.delete();done(result);}});}
    private long availableRam(){ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(info);return info.availMem;}
    private void answer(boolean probe){String q=probe?"Reply with exactly OK, without punctuation.":input.getText().toString().strip();String id=modelId();if(q.isEmpty()||RuntimePolicy.utf8(q).length>RuntimePolicy.MAX_INPUT_BYTES){status.setText("Empty or oversized input");return;}if(id.isEmpty()||!modelFile().isFile()||!NativeEngine.AVAILABLE){status.setText(!NativeEngine.AVAILABLE?"Native engine unavailable · open Log":"No model selected · tap + GGUF to import");return;}if(!claim(probe?"Testing model…":"Generating…"))return;WORKER.execute(()->{String result="Inference failed";long start=android.os.SystemClock.elapsedRealtime();boolean loadedThisRun=false;try{
        if(stop.get())throw new IllegalStateException();if(!loaded.equals(id)){if(!RuntimePolicy.modelFits(modelFile().length(),availableRam()))throw new IllegalStateException("RAM_ADMISSION");long t=android.os.SystemClock.elapsedRealtime();NativeEngine.load(RuntimePolicy.utf8(modelFile().getAbsolutePath()),4,RuntimePolicy.CONTEXT);loaded=id;loadedThisRun=true;Diagnostics.record(this,Diagnostics.Event.LOAD_OK,android.os.SystemClock.elapsedRealtime()-t,modelFile().length(),RuntimePolicy.CONTEXT);}
        ArrayList<byte[]> m=new ArrayList<>();m.add(RuntimePolicy.utf8(RuntimePolicy.SYSTEM));if(!probe){List<History.Turn> turns=history.recent(id,4);int bytes=RuntimePolicy.utf8(q).length+m.get(0).length;ArrayList<History.Turn> selected=new ArrayList<>();for(int i=turns.size()-1;i>=0;i--){History.Turn turn=turns.get(i);int n=RuntimePolicy.utf8(turn.question()).length+RuntimePolicy.utf8(turn.answer()).length;if(turn.limited()||bytes+n>18000||RuntimePolicy.utf8(turn.answer()).length>12000||RuntimePolicy.utf8(turn.question()).length>12000)break;selected.add(0,turn);bytes+=n;}for(History.Turn t:selected){m.add(RuntimePolicy.utf8(t.question()));m.add(RuntimePolicy.utf8(t.answer()));}}
        m.add(RuntimePolicy.utf8(q));if(stop.get())throw new IllegalStateException();RuntimePolicy.ContextResult recovery=RuntimePolicy.recoverContext(m.toArray(new byte[0][]),stop::get, messages->NativeEngine.generate(messages,probe?16:RuntimePolicy.OUTPUT,probe));RuntimePolicy.Result r=recovery.result();if(recovery.droppedTurns()>0)Diagnostics.record(this,Diagnostics.Event.CONTEXT_RECOVERY,recovery.droppedTurns(),r.inputTokens(),r.generated());if(stop.get())throw new IllegalStateException();
        if(probe){boolean pass=RuntimePolicy.probePassed(r);Diagnostics.record(this,pass?Diagnostics.Event.PROBE_PASS:Diagnostics.Event.PROBE_FAIL,r.inputTokens(),r.generated(),android.os.SystemClock.elapsedRealtime()-start);result=pass?"TEST PASS: exact OK (one probe only)":"TEST FAIL: model did not return exact OK";}else{history.append(id,q,r);Diagnostics.record(this,Diagnostics.Event.GENERATE_OK,r.inputTokens(),r.generated(),android.os.SystemClock.elapsedRealtime()-start);result=r.limited()?"Output limited · context retained":"Complete · factual accuracy unverified";if(recovery.droppedTurns()>0)result+=" · older context omitted; history saved";runOnUiThread(()->{if(!closed&&input.getText().toString().strip().equals(q))input.setText("");});}
        }catch(Exception e){if("QUALITY_REJECT".equals(e.getMessage()))Diagnostics.record(this,Diagnostics.Event.QUALITY_REJECT,0,0,0);if(!"CONTEXT_LIMIT".equals(e.getMessage())){loaded="";NativeEngine.unload();}Diagnostics.record(this,probe?Diagnostics.Event.PROBE_FAIL:Diagnostics.Event.GENERATE_FAIL,android.os.SystemClock.elapsedRealtime()-start,loadedThisRun?1:0,stop.get()?1:0);result=stop.get()?"Generation stopped · draft preserved":"Inference failed: "+("CONTEXT_LIMIT".equals(e.getMessage())?"context full; use a shorter prompt (history remains saved)":"QUALITY_REJECT".equals(e.getMessage())?"fragmented or repetitive output rejected; try a compatible GGUF":"RAM, model or output compatibility; see log");}finally{done(result);}});}
    private void clear(){if(BUSY.get())return;new AlertDialog.Builder(this).setTitle("Clear this model's history?").setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->{if(BUSY.get())return;history.clear(modelId());refresh();}).show();}
    @Override protected void onDestroy(){closed=true;if(ownsJob){stop.set(true);if(NativeEngine.AVAILABLE)NativeEngine.cancel();}else history.close();super.onDestroy();}
}
