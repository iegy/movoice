package net.iegy.movoice;
import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.media.MediaPlayer;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class MainActivity extends Activity {
    static native String generate(byte[] model,byte[] text,byte[] ref,byte[] transcript,byte[] style,byte[] out,int steps,float speed);
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private EditText input, transcript, style;
    private TextView status, qualityLabel, speedLabel;
    private Button modelBtn,refBtn,clearBtn,runBtn,playBtn,saveBtn;
    private SeekBar quality,speed;
    private CheckBox consent;
    private File model,reference,output;
    private MediaPlayer player;
    private boolean busy=false,loaded=false;
    private LinearLayout root;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private byte[] b(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private TextView label(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);root.addView(v);return v;}
    private EditText edit(String hint,int lines){EditText v=new EditText(this);v.setHint(hint);v.setMinLines(lines);v.setTextSize(16);v.setTextColor(Color.WHITE);v.setHintTextColor(0xff9ab8ad);v.setGravity(android.view.Gravity.TOP|android.view.Gravity.START);v.setPadding(dp(12),dp(12),dp(12),dp(12));v.setBackgroundColor(0xff20352f);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(6),0,dp(12));root.addView(v,p);return v;}
    private Button button(String s,View.OnClickListener l){Button v=new Button(this);v.setText(s);v.setAllCaps(false);v.setOnClickListener(l);root.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;}
    private SeekBar seek(int max,int p){SeekBar s=new SeekBar(this);s.setMax(max);s.setProgress(p);root.addView(s);return s;}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        model=new File(getFilesDir(),"voicetut.gguf");reference=new File(getFilesDir(),"reference.wav");output=new File(getFilesDir(),"output.wav");
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(0xff102522);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(36),dp(20),dp(32));sc.addView(root);setContentView(sc);
        label("MoVoice Studio",30,0xff72e2b4).setTypeface(null,Typeface.BOLD);
        label("استوديو صوت مصري • Offline AI • نسخة تجريبية",15,0xffb3d4c7);
        status=label("",15,Color.WHITE);
        modelBtn=button("استيراد موديل VoiceTut GGUF",v->pick(1,"*/*"));
        input=edit("اكتب النص المصري أو العربي والإنجليزي هنا",5);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1500)});
        qualityLabel=label("Quality / خطوات التوليد: 16",15,Color.WHITE);
        quality=seek(48,8);quality.setOnSeekBarChangeListener(listener(()->qualityLabel.setText("Quality / خطوات التوليد: "+(8+quality.getProgress()))));
        speedLabel=label("Speed / السرعة: 1.0",15,Color.WHITE);
        speed=seek(10,5);speed.setOnSeekBarChangeListener(listener(()->speedLabel.setText("Speed / السرعة: "+((5+speed.getProgress())/10f))));
        label("تصميم الصوت أو استنساخ صوت مصرح به",18,0xff72e2b4);
        style=edit("Voice design (e.g. female, moderate pitch)",1);
        refBtn=button("استيراد عينة WAV (اختياري)",v->pick(2,"audio/*"));
        clearBtn=button("حذف العينة",v->{reference.delete();transcript.setText("");consent.setChecked(false);refresh();});
        transcript=edit("اكتب الكلام الموجود في العينة بدقة",2);
        consent=new CheckBox(this);consent.setText("أملك الحق والإذن في استخدام هذا الصوت");consent.setTextColor(Color.WHITE);root.addView(consent);
        runBtn=button("توليد الصوت محليًا",v->run());
        playBtn=button("استماع",v->play());
        saveBtn=button("تصدير WAV",v->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("audio/wav");i.putExtra(Intent.EXTRA_TITLE,"MoVoice.wav");startActivityForResult(i,3);});
        label("Mohammed Hussein | iegy.net\ninfo@iegy.net\nEngine: audio.cpp • Model: VoiceTut-TTS / OmniVoice",13,0xff9ab8ad);
        try{System.loadLibrary("movoice");loaded=true;}catch(UnsatisfiedLinkError e){status.setText("المحرك غير متاح: "+e.getMessage());}
        refresh();
    }
    private SeekBar.OnSeekBarChangeListener listener(Runnable r){return new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){r.run();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}};}
    private void refresh(){status.setText((loaded?"محرك محلي متاح":"تعذر تحميل المحرك")+"\n"+(model.isFile()?"الموديل موجود":"استورد الموديل أولًا")+" • "+(reference.isFile()?"عينة صوت موجودة":"بدون عينة"));modelBtn.setEnabled(!busy);refBtn.setEnabled(!busy);clearBtn.setEnabled(!busy&&reference.isFile());runBtn.setEnabled(!busy&&loaded&&model.isFile());playBtn.setEnabled(!busy&&output.isFile());saveBtn.setEnabled(!busy&&output.isFile());}
    private void pick(int code,String mime){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType(mime);i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,code);}
    private void stop(){if(player!=null){player.release();player=null;}}
    private void play(){try{stop();player=new MediaPlayer();player.setDataSource(output.getAbsolutePath());player.prepare();player.start();}catch(Exception e){status.setText(e.toString());}}
    private void work(String msg,Runnable task){busy=true;refresh();status.setText(msg);executor.execute(()->{try{task.run();runOnUiThread(()->{busy=false;refresh();status.append("\nتمت العملية");});}catch(Exception e){runOnUiThread(()->{busy=false;refresh();status.append("\n"+e.getMessage());});}});}
    private void run(){String t=input.getText().toString().trim(),tr=transcript.getText().toString().trim(),st=style.getText().toString().trim();boolean clone=reference.isFile();if(t.isEmpty()){status.setText("اكتب نصًا");return;}if(clone&&(!consent.isChecked()||tr.isEmpty())){status.setText("أضف تفريغ العينة وأكد الإذن");return;}int steps=8+quality.getProgress();float rate=(5+speed.getProgress())/10f;stop();work("جارٍ التوليد على الجهاز…",()->{File tmp=new File(getFilesDir(),"out.tmp");try{String err=generate(b(model.getAbsolutePath()),b(t),b(clone?reference.getAbsolutePath():""),b(tr),b(st),b(tmp.getAbsolutePath()),steps,rate);if(err!=null)throw new RuntimeException(err);if(!tmp.renameTo(output))throw new RuntimeException("تعذر حفظ الصوت");}finally{tmp.delete();}});}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null||busy)return;Uri uri=data.getData();
        if(req==1||req==2){File dest=req==1?model:reference;work("جارٍ الاستيراد إلى الجهاز…",()->{File tmp=new File(getFilesDir(),dest.getName()+".part");try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){if(in==null)throw new IOException("تعذر فتح الملف");byte[] buf=new byte[1024*1024];long total=0;int n;long limit=req==1?4L*1024*1024*1024:32L*1024*1024;while((n=in.read(buf))!=-1){total+=n;if(total>limit)throw new IOException("الملف أكبر من الحد");out.write(buf,0,n);}out.flush();}catch(IOException e){tmp.delete();throw new RuntimeException(e);}try(RandomAccessFile f=new RandomAccessFile(tmp,"r")){if(f.length()<4||f.readInt()!=(req==1?0x47475546:0x52494646))throw new IOException("نوع الملف غير صحيح");if(!tmp.renameTo(dest))throw new IOException("تعذر حفظ الملف");}catch(IOException e){tmp.delete();throw new RuntimeException(e);}});}
        else if(req==3){work("جارٍ التصدير…",()->{try(InputStream in=new FileInputStream(output);OutputStream out=getContentResolver().openOutputStream(uri,"w")){if(out==null)throw new IOException("تعذر فتح الملف");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}catch(IOException e){throw new RuntimeException(e);}});}
    }
    @Override protected void onDestroy(){stop();executor.shutdown();super.onDestroy();}
}
