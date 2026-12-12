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
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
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
    private TextView status,modelLabel; private EditText input; private ScrollView scroll;
    private LinearLayout chat; private ProgressBar progress;
    private Button modelButton; private String pendingQuestion="";
    private static final int BG=0xff212121, PANEL=0xff2f2f2f, INK=0xffececec, MUTED=0xffb8b8b8, ACCENT=0xff10a37f, USER=0xff35445e;
    private Button importButton,sendButton,testButton,stopButton,clearButton;
    private History history;
    private String modelId(){return getPreferences(MODE_PRIVATE).getString("model_sha256","");}
    private File modelFile(){return modelFile(modelId());}
    private File modelFile(String id){if(!id.matches("[0-9a-f]{64}"))return new File(getFilesDir(),"no-model");return new File(getFilesDir(),"model-"+id+".gguf");}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable surface(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView label(String text,int size,int color){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(color);return t;}
    private Button control(String title,Runnable action,boolean primary){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(13);b.setTextColor(primary?Color.BLACK:INK);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(10),0,dp(10),0);b.setBackground(surface(primary?ACCENT:PANEL,14));b.setOnClickListener(v->action.run());return b;}
    private Button button(LinearLayout row,String title,Runnable action){Button b=control(title,action,false);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(3),dp(3),dp(3),dp(3));row.addView(b,p);return b;}
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private LinearLayout column(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);return r;}
    private String modelName(String id){String fallback=id.isEmpty()?"No model":("GGUF · "+id.substring(0,Math.min(12,id.length())));return getPreferences(MODE_PRIVATE).getString("name_"+id,fallback);}
    private String modelInfo(String id){File f=modelFile(id);return modelName(id)+(f.isFile()?String.format(Locale.ROOT," · %.0f MB",f.length()/1048576.0):" · file not installed");}
    private String importName(Uri uri){try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()){String n=c.getString(0);if(n!=null&&!n.isBlank())return n.length()>180?n.substring(0,180):n;}}catch(Exception ignored){}return "Imported GGUF";}
    private long importSize(Uri uri){try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))return c.getLong(0);}catch(Exception ignored){}return -1;}
    @Override public void onCreate(Bundle state){super.onCreate(state);history=new History(getApplicationContext());
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout root=column();root.setBackgroundColor(BG);root.setPadding(dp(10),dp(8),dp(10),dp(6));root.setFocusableInTouchMode(true);
        root.setOnApplyWindowInsetsListener((v,insets)->{Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(dp(10)+safe.left,dp(8)+safe.top,dp(10)+safe.right,dp(6)+safe.bottom);return WindowInsets.CONSUMED;});
        setContentView(root);root.requestApplyInsets();
        LinearLayout header=row();root.addView(header);
        Button historyButton=control("☰ History",this::showHistory,false);header.addView(historyButton,new LinearLayout.LayoutParams(-2,dp(48)));
        LinearLayout heading=column();heading.setGravity(Gravity.CENTER);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView title=label("MSA",22,INK);title.setTypeface(null,Typeface.BOLD);heading.addView(title);
        heading.addView(label("● OFFLINE",11,0xff58d7a7));
        modelButton=control("Models",this::showModels,false);header.addView(modelButton,new LinearLayout.LayoutParams(-2,dp(48)));
        modelLabel=label("",13,INK);modelLabel.setMaxLines(2);modelLabel.setEllipsize(TextUtils.TruncateAt.END);modelLabel.setPadding(dp(12),dp(10),dp(12),dp(10));modelLabel.setBackground(surface(PANEL,14));modelLabel.setOnClickListener(v->showModels());root.addView(modelLabel,new LinearLayout.LayoutParams(-1,-2));
        status=label("Local GGUF · "+(NativeEngine.AVAILABLE?"native library ready":"native library unavailable"),12,MUTED);status.setPadding(dp(6),dp(4),dp(6),dp(4));root.addView(status);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setProgressTintList(ColorStateList.valueOf(ACCENT));progress.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));progress.setMax(1000);progress.setVisibility(View.GONE);root.addView(progress,new LinearLayout.LayoutParams(-1,dp(4)));
        scroll=new ScrollView(this);scroll.setFillViewport(true);chat=column();chat.setPadding(dp(2),dp(8),dp(2),dp(6));scroll.addView(chat,new ScrollView.LayoutParams(-1,-2));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout tools=row();root.addView(tools);importButton=button(tools,"+ GGUF",this::pick);testButton=button(tools,"Test",()->answer(true));button(tools,"Log",this::showLog);button(tools,"REA",this::showPolicy);
        LinearLayout composer=row();composer.setBackground(surface(PANEL,24));composer.setPadding(dp(10),dp(3),dp(3),dp(3));root.addView(composer,new LinearLayout.LayoutParams(-1,-2));
        input=new EditText(this);input.setId(0x4d530001);input.setHint("Message MSA");input.setHintTextColor(MUTED);input.setTextColor(INK);input.setBackgroundColor(Color.TRANSPARENT);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMinLines(1);input.setMaxLines(4);input.setTextSize(16);input.setGravity(Gravity.TOP|Gravity.START);input.setPadding(dp(4),dp(10),dp(4),dp(10));composer.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        sendButton=control("Send",()->answer(false),true);composer.addView(sendButton,new LinearLayout.LayoutParams(-2,dp(48)));
        stopButton=control("Stop",this::cancel,false);composer.addView(stopButton,new LinearLayout.LayoutParams(-2,dp(48)));stopButton.setVisibility(View.GONE);stopButton.setEnabled(false);
        clearButton=control("Clear history",this::clear,false); // shown inside History only
        Diagnostics.record(this,Diagnostics.Event.BOOT,Build.VERSION.SDK_INT,NativeEngine.AVAILABLE?1:0,0);
        if(state==null)root.requestFocus();refresh();
    }
    private void bubble(String speaker,String message,boolean user){LinearLayout line=row();line.setGravity(user?Gravity.END:Gravity.START);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(7));chat.addView(line,lp);LinearLayout box=column();box.setBackground(surface(user?USER:PANEL,16));box.setPadding(dp(12),dp(10),dp(12),dp(10));LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);int width=getResources().getDisplayMetrics().widthPixels;line.addView(box,bp);TextView who=label(speaker,12,user?0xffcbd9f3:0xff58d7a7);who.setTypeface(null,Typeface.BOLD);box.addView(who);TextView body=label(message,16,INK);body.setMaxWidth(Math.max(dp(120),width-dp(88)));body.setTextIsSelectable(true);box.addView(body);}
    private void refresh(){if(closed)return;String id=modelId();boolean has=modelFile(id).isFile();modelLabel.setText(has?"Selected model: "+modelInfo(id):"No GGUF selected · tap Models or + GGUF");chat.removeAllViews();
        List<History.Turn> turns=id.isEmpty()?Collections.emptyList():history.recent(id,50);
        if(turns.isEmpty()&&pendingQuestion.isEmpty()){LinearLayout welcome=column();welcome.setGravity(Gravity.CENTER);welcome.setPadding(dp(16),dp(16),dp(16),dp(16));chat.addView(welcome,new LinearLayout.LayoutParams(-1,-2));TextView title=label("Welcome to MSA",23,INK);title.setTypeface(null,Typeface.BOLD);welcome.addView(title);TextView intro=label(has?"Your local model is selected. Test it, then start chatting.":"1. Tap Import GGUF.\n2. Select a complete .gguf file from Downloads.\n3. Tap Test, then send your first message.",14,MUTED);intro.setGravity(Gravity.CENTER);intro.setPadding(0,dp(12),0,dp(12));welcome.addView(intro);Button go=control(has?"Test selected model":"Import GGUF",has?()->answer(true):this::pick,true);welcome.addView(go,new LinearLayout.LayoutParams(-1,dp(48)));go.setEnabled(!BUSY.get());}
        for(History.Turn t:turns){bubble("You",t.question(),true);bubble("MSA",t.answer()+(t.limited()?"\n[Output limit reached]":""),false);}
        if(!pendingQuestion.isEmpty()){bubble("You",pendingQuestion,true);bubble("MSA","Generating…",false);}
        scroll.post(()->scroll.scrollTo(0,Math.max(0,chat.getBottom()-scroll.getHeight())));
    }
    private void showModels(){String id=modelId();boolean has=modelFile(id).isFile();String details=(has?"Selected: "+modelInfo(id)+"\n\nCopied to MSA private device storage. Test to verify compatibility.":"No model installed.\n\nDownload an instruction GGUF with your browser, then select it from Downloads using Import GGUF.")+"\n\nOne installed model in this version. Importing another replaces the model file only after a successful copy. Chat history remains saved.";
        AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle("Model Manager (GGUF)").setMessage(details).setNegativeButton("Close",null);
        if(!BUSY.get()){d.setPositiveButton(has?"Replace / Import":"Import GGUF",(a,b)->pick());if(has)d.setNeutralButton("Test",(a,b)->answer(true));}d.show();}
    private void showHistory(){List<History.ModelHistory> groups=history.groups();if(groups.isEmpty()){new AlertDialog.Builder(this).setTitle("Chat history").setMessage("No saved messages yet. Successful chats are stored on this device.").setPositiveButton("Close",null).show();return;}String[] labels=new String[groups.size()];for(int i=0;i<groups.size();i++){History.ModelHistory g=groups.get(i);labels[i]=modelName(g.model())+" · "+g.count()+" turns"+(g.model().equals(modelId())?" · current":"");}
        new AlertDialog.Builder(this).setTitle("History · by model").setItems(labels,(d,w)->showTranscript(groups.get(w).model())).setNegativeButton("Close",null).show();}
    private void showTranscript(String id){StringBuilder t=new StringBuilder("Latest 100 saved turns\n\n");for(History.Turn turn:history.recent(id,100))t.append("You: ").append(turn.question()).append("\n\nMSA: ").append(turn.answer()).append("\n\n");TextView body=label(t.toString(),15,INK);body.setTextIsSelectable(true);body.setPadding(dp(16),dp(12),dp(16),dp(12));ScrollView pane=new ScrollView(this);pane.addView(body);AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle(modelName(id)).setView(pane).setPositiveButton("Close",null);if(!BUSY.get())d.setNeutralButton("Clear…",(a,b)->clearHistory(id));d.show();}
    private void clearHistory(String id){if(BUSY.get())return;new AlertDialog.Builder(this).setTitle("Clear saved history?").setMessage("Delete the chat history for "+modelName(id)+"? The GGUF file is not deleted.").setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->{if(BUSY.get())return;history.clear(id);refresh();}).show();}
    private void reportImport(long bytes,long total){runOnUiThread(()->{if(closed||!ownsJob||stop.get())return;progress.setIndeterminate(total<=0);if(total>0)progress.setProgress((int)Math.min(1000,bytes*1000.0/total));status.setText(String.format(Locale.ROOT,"Importing · %.1f MB%s",bytes/1048576.0,total>0?String.format(Locale.ROOT," / %.1f MB",total/1048576.0):""));});}
    private void showPolicy(){try(InputStream in=getAssets().open("MSA_REA_POLICY.md")){new AlertDialog.Builder(this).setTitle("MSA source REA policy").setMessage(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)+"\n\nAndroid V0.1 is text-only; desktop tool actions are not available.").setPositiveButton("OK",null).show();}catch(Exception e){status.setText("Source policy unavailable");}}
    private void showLog(){String data=Diagnostics.read(this);new AlertDialog.Builder(this).setTitle("Local diagnostic log").setMessage(data).setNegativeButton("Close",null).setPositiveButton("Share",(d,w)->{Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,data);startActivity(Intent.createChooser(i,"Share diagnostics"));}).show();}
    private void pick(){if(BUSY.get()){status.setText("Runtime busy");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,77);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==77&&result==RESULT_OK&&data!=null&&data.getData()!=null){Uri uri=data.getData();new AlertDialog.Builder(this).setTitle("Import GGUF?").setMessage("Copies one local model into MSA private storage. Replaces the current model only after successful copy. Existing history remains.").setNegativeButton("Cancel",null).setPositiveButton("Import",(d,w)->importModel(uri)).show();}}
    private boolean claim(String phase){if(closed||!BUSY.compareAndSet(false,true)){status.setText("Runtime busy");return false;}ownsJob=true;stop.set(false);if(NativeEngine.AVAILABLE)NativeEngine.begin();status.setText(phase);for(Button b:new Button[]{importButton,sendButton,testButton,clearButton})b.setEnabled(false);sendButton.setVisibility(View.GONE);stopButton.setVisibility(View.VISIBLE);stopButton.setEnabled(true);progress.setIndeterminate(true);progress.setVisibility(View.VISIBLE);return true;}
    private void done(String result){ownsJob=false;BUSY.set(false);runOnUiThread(()->{if(!closed){status.setText(result);pendingQuestion="";progress.setVisibility(View.GONE);for(Button b:new Button[]{importButton,sendButton,testButton,clearButton})b.setEnabled(true);sendButton.setVisibility(View.VISIBLE);stopButton.setVisibility(View.GONE);stopButton.setEnabled(false);refresh();}else history.close();});}
    private void cancel(){if(ownsJob){stop.set(true);if(NativeEngine.AVAILABLE)NativeEngine.cancel();status.setText("Stopping…");Diagnostics.record(this,Diagnostics.Event.CANCEL,0,0,0);}}
    private void importModel(Uri uri){if(!claim("Importing model…"))return;WORKER.execute(()->{File tmp=new File(getFilesDir(),"model.part");long size=0;String result="Import failed";try{
        String name=importName(uri);long total=importSize(uri);if(total>RuntimePolicy.MAX_MODEL_BYTES||total>0&&total>getFilesDir().getUsableSpace())throw new IOException("MODEL_SIZE_OR_STORAGE");long last=0;reportImport(0,total);MessageDigest sha=MessageDigest.getInstance("SHA-256");try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(tmp,false)){if(in==null)throw new IOException();byte[] head=in.readNBytes(4);if(!RuntimePolicy.ggufMagic(head))throw new IOException();out.write(head);sha.update(head);size=4;byte[] buf=new byte[262144];int n;while((n=in.read(buf))!=-1){if(stop.get()||size+n>RuntimePolicy.MAX_MODEL_BYTES)throw new IOException();out.write(buf,0,n);sha.update(buf,0,n);size+=n;long now=android.os.SystemClock.elapsedRealtime();if(now-last>=350){reportImport(size,total);last=now;}}out.getFD().sync();}
        if(stop.get()||size<24)throw new IOException();StringBuilder hex=new StringBuilder(64);for(byte b:sha.digest())hex.append(String.format(Locale.ROOT,"%02x",b & 255));String digest=hex.toString();
        if(NativeEngine.AVAILABLE)NativeEngine.unload();loaded="";
        String oldId=modelId();File next=modelFile(digest);Files.move(tmp.toPath(),next.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        if(!getPreferences(MODE_PRIVATE).edit().putString("model_sha256",digest).putString("name_"+digest,name).commit()){if(!digest.equals(oldId))next.delete();throw new IOException();}if(!oldId.equals(digest)&&oldId.matches("[0-9a-f]{64}"))modelFile(oldId).delete();Diagnostics.record(this,Diagnostics.Event.IMPORT_OK,size,0,0);result="Model imported · "+digest.substring(0,12)+" · Test to verify";
        }catch(Exception e){Diagnostics.record(this,Diagnostics.Event.IMPORT_FAIL,size,0,0);result=stop.get()?"Import cancelled":"Import failed; check GGUF and free storage";}finally{tmp.delete();done(result);}});}
    private long availableRam(){ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(info);return info.availMem;}
    private void answer(boolean probe){String q=probe?"Reply with exactly OK, without punctuation.":input.getText().toString().strip();String id=modelId();if(q.isEmpty()||RuntimePolicy.utf8(q).length>RuntimePolicy.MAX_INPUT_BYTES){status.setText("Empty or oversized input");return;}if(id.isEmpty()||!modelFile().isFile()||!NativeEngine.AVAILABLE){status.setText(!NativeEngine.AVAILABLE?"Native engine unavailable · open Log":"No model selected · tap + GGUF to import");return;}if(!claim(probe?"Testing model…":"Generating…"))return;if(!probe){pendingQuestion=q;refresh();}WORKER.execute(()->{String result="Inference failed";long start=android.os.SystemClock.elapsedRealtime();boolean loadedThisRun=false;try{
        if(stop.get())throw new IllegalStateException();if(!loaded.equals(id)){if(!RuntimePolicy.modelFits(modelFile().length(),availableRam()))throw new IllegalStateException("RAM_ADMISSION");long t=android.os.SystemClock.elapsedRealtime();NativeEngine.load(RuntimePolicy.utf8(modelFile().getAbsolutePath()),4,RuntimePolicy.CONTEXT);loaded=id;loadedThisRun=true;Diagnostics.record(this,Diagnostics.Event.LOAD_OK,android.os.SystemClock.elapsedRealtime()-t,modelFile().length(),RuntimePolicy.CONTEXT);}
        ArrayList<byte[]> m=new ArrayList<>();m.add(RuntimePolicy.utf8(RuntimePolicy.SYSTEM));if(!probe){List<History.Turn> turns=history.recent(id,4);int bytes=RuntimePolicy.utf8(q).length+m.get(0).length;ArrayList<History.Turn> selected=new ArrayList<>();for(int i=turns.size()-1;i>=0;i--){History.Turn turn=turns.get(i);int n=RuntimePolicy.utf8(turn.question()).length+RuntimePolicy.utf8(turn.answer()).length;if(turn.limited()||bytes+n>18000||RuntimePolicy.utf8(turn.answer()).length>12000||RuntimePolicy.utf8(turn.question()).length>12000)break;selected.add(0,turn);bytes+=n;}for(History.Turn t:selected){m.add(RuntimePolicy.utf8(t.question()));m.add(RuntimePolicy.utf8(t.answer()));}}
        m.add(RuntimePolicy.utf8(q));if(stop.get())throw new IllegalStateException();RuntimePolicy.ContextResult recovery=RuntimePolicy.recoverContext(m.toArray(new byte[0][]),stop::get, messages->NativeEngine.generate(messages,probe?16:RuntimePolicy.OUTPUT,probe));RuntimePolicy.Result r=recovery.result();if(recovery.droppedTurns()>0)Diagnostics.record(this,Diagnostics.Event.CONTEXT_RECOVERY,recovery.droppedTurns(),r.inputTokens(),r.generated());if(stop.get())throw new IllegalStateException();
        if(probe){boolean pass=RuntimePolicy.probePassed(r);Diagnostics.record(this,pass?Diagnostics.Event.PROBE_PASS:Diagnostics.Event.PROBE_FAIL,r.inputTokens(),r.generated(),android.os.SystemClock.elapsedRealtime()-start);result=pass?"TEST PASS: exact OK (one probe only)":"TEST FAIL: model did not return exact OK";}else{history.append(id,q,r);Diagnostics.record(this,Diagnostics.Event.GENERATE_OK,r.inputTokens(),r.generated(),android.os.SystemClock.elapsedRealtime()-start);result=r.limited()?"Output limited · context retained":"Complete · factual accuracy unverified";if(recovery.droppedTurns()>0)result+=" · older context omitted; history saved";runOnUiThread(()->{if(!closed&&input.getText().toString().strip().equals(q))input.setText("");});}
        }catch(Exception e){if("QUALITY_REJECT".equals(e.getMessage()))Diagnostics.record(this,Diagnostics.Event.QUALITY_REJECT,0,0,0);if(!"CONTEXT_LIMIT".equals(e.getMessage())){loaded="";NativeEngine.unload();}Diagnostics.record(this,probe?Diagnostics.Event.PROBE_FAIL:Diagnostics.Event.GENERATE_FAIL,android.os.SystemClock.elapsedRealtime()-start,loadedThisRun?1:0,stop.get()?1:0);result=stop.get()?"Generation stopped · draft preserved":"Inference failed: "+("CONTEXT_LIMIT".equals(e.getMessage())?"context full; use a shorter prompt (history remains saved)":"QUALITY_REJECT".equals(e.getMessage())?"fragmented or repetitive output rejected; try a compatible GGUF":"RAM, model or output compatibility; see log");}finally{done(result);}});}
    private void clear(){if(!modelId().isEmpty())clearHistory(modelId());}
    @Override protected void onDestroy(){closed=true;if(ownsJob){stop.set(true);if(NativeEngine.AVAILABLE)NativeEngine.cancel();}else history.close();super.onDestroy();}
}
