package app.qingzhuan;

import android.app.*;
import android.net.Uri;
import android.os.Bundle;
import android.graphics.*;
import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.WebView;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import android.media.MediaExtractor;
import java.io.*;
import java.util.zip.*;
import java.util.Arrays;

public final class Smoke extends Instrumentation {
 public void onCreate(Bundle args){super.onCreate(args);start();}
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static int count(byte[] data)throws Exception{
  int n=0;
  try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(data))){
   while(z.getNextEntry()!=null){check(z.read()!=-1);z.closeEntry();n++;}
  }
  return n;
 }
 // This provider only exists in the QA build. No user files, storage permissions
 // or external file managers are required for the end-to-end save test.
 public static final class Fixture extends ContentProvider {
  public boolean onCreate(){return true;}
  public String getType(Uri uri){return "image/png";}
  public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
   MatrixCursor rows=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME});
   rows.addRow(new Object[]{uri.getLastPathSegment()});return rows;
  }
  public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
  public int delete(Uri u,String s,String[] a){return 0;}
  public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
  public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
   String file=u.getLastPathSegment();
   if(!Arrays.asList("source.png","out.png").contains(file))throw new FileNotFoundException();
   return ParcelFileDescriptor.open(new File(getContext().getCacheDir(),file),ParcelFileDescriptor.parseMode(mode));
  }
 }
 interface Check {boolean test()throws Exception;}
 void await(Check condition,String why)throws Exception{
  long until=android.os.SystemClock.elapsedRealtime()+15000;
  while(android.os.SystemClock.elapsedRealtime()<until){
   AtomicBoolean ready=new AtomicBoolean();
   runOnMainSync(()->{
    try{ready.set(condition.test());}catch(Exception e){throw new RuntimeException(e);}
   });
   if(ready.get())return;
   Thread.sleep(60);
  }
  throw new AssertionError(why);
 }
 void roundTrip(MainActivity a,File input)throws Exception{
  File source=new File(a.getCacheDir(),"source.png"),dest=new File(a.getCacheDir(),"out.png");
  Uri root=Uri.parse("content://app.qingzhuan.qa.fixture/");
  Uri from=Uri.withAppendedPath(root,"source.png"),to=Uri.withAppendedPath(root,"out.png");
  LocalMerge task=a.merge;
  try(InputStream in=new FileInputStream(input);OutputStream out=new FileOutputStream(source)){task.copy(in,out);}
  AtomicBoolean picked=new AtomicBoolean(),saved=new AtomicBoolean();
  ActivityMonitor picker=new ActivityMonitor(){
   @Override public ActivityResult onStartActivity(Intent intent){
    if(Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())){
     picked.set(true);return new ActivityResult(Activity.RESULT_OK,new Intent().setData(from));
    }
    if(Intent.ACTION_CREATE_DOCUMENT.equals(intent.getAction())){
     saved.set(true);return new ActivityResult(Activity.RESULT_OK,new Intent().setData(to));
    }
    return null;
   }
  };
  addMonitor(picker);
  try{
   runOnMainSync(()->task.begin(5,0,0,1));
   await(()->task.reviewDialog!=null&&task.reviewDialog.isShowing(),"missing export preview");
   check(picked.get()&&task.details().contains("60 × 80"));
   check(!dest.exists());
   runOnMainSync(()->task.reviewDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
   await(()->!task.busy&&task.mode==-1,"save did not finish");
   check(saved.get()&&dest.isFile()&&task.pending==null);
   Bitmap out=BitmapFactory.decodeFile(dest.getPath());
   check(out!=null&&out.getWidth()==60&&out.getHeight()==80);out.recycle();
   check(a.getSharedPreferences("outputs",0).getString("items","").contains("out.png"));
   task.pending=File.createTempFile("merge-",".tmp",a.getCacheDir());
   try(FileOutputStream stream=new FileOutputStream(task.pending)){stream.write(1);}
   try{task.saveResult(Uri.withAppendedPath(root,"missing.png"));throw new AssertionError("save error ignored");}
   catch(FileNotFoundException expected){check(task.pending.length()==1);}
   task.clear();
  }finally{
   removeMonitor(picker);source.delete();dest.delete();
   a.getSharedPreferences("outputs",0).edit().clear().commit();
  }
 }
 void testWebView(MainActivity a)throws Exception{
  android.view.ViewGroup container=a.findViewById(android.R.id.content);
  WebView web=(WebView)((android.view.ViewGroup)container.getChildAt(0)).getChildAt(0);
  ArrayBlockingQueue<String> answer=new ArrayBlockingQueue<>(1);
  for(int i=0;i<60;i++){
   runOnMainSync(()->web.evaluateJavascript("(function(){if(typeof window.qzBack==='function' && document.querySelector('[data-do=photo]'))return 'full';return 'pending'})()",answer::offer));
   String result=answer.poll(2,TimeUnit.SECONDS);
   if("\"full\"".equals(result))return;
   Thread.sleep(100);
  }
  if(android.os.Build.VERSION.SDK_INT<30){
   runOnMainSync(()->web.evaluateJavascript("document.querySelectorAll('#compat a').length",answer::offer));
   if("4".equals(answer.poll(3,TimeUnit.SECONDS))){System.out.println("Legacy WebView fallback");return;}
  }
  throw new AssertionError("WebView did not render application: "+android.webkit.WebView.getCurrentWebViewPackage().versionName);
 }
 static void invalidInputs()throws Exception{
  for(String broken:new String[]{"\"a", "\"a\"z,b"}){
   try{Documents.table(broken,',');throw new AssertionError("Invalid CSV accepted");}
   catch(Documents.InputError expected){}
  }
  for(String broken:new String[]{"00:01.000 --> 00:00.500","00:62.000 --> 00:63.000"}){
   try{Documents.captions(broken+"\ntest",22);throw new AssertionError("Invalid time accepted");}
   catch(Documents.InputError expected){}
  }
  String csv="x,\"line1\nline2\",\"a\"\"b\",\r\n,,1,2";
  org.json.JSONArray table=Documents.table(csv,',');
  check(table.length()==2&&table.getJSONArray(0).length()==4);
  check(table.getJSONArray(0).getString(2).equals("a\"b"));
  check(Documents.table(Documents.csv(table,','),',').toString().equals(table.toString()));
  byte[] big=new byte[Documents.LIMIT+1];
  try{Documents.read(new ByteArrayInputStream(big));throw new AssertionError("Size limit ignored");}
  catch(Documents.InputError expected){}
 }
 public void onStart(){
  Bundle result=new Bundle();
  int status=Activity.RESULT_CANCELED;
  File dir=new File(getTargetContext().getCacheDir(),"smoke-"+System.nanoTime());
  try{
   check(dir.mkdir());
   Activity a=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
   testWebView((MainActivity)a);invalidInputs();
   LocalMerge m=new LocalMerge(a);
   for(int i=0;i<2;i++){
    File f=new File(dir,i+".png");
    Bitmap b=Bitmap.createBitmap(80,60,Bitmap.Config.ARGB_8888);b.eraseColor(i==0?Color.GREEN:Color.BLUE);
    try(FileOutputStream os=new FileOutputStream(f)){check(b.compress(Bitmap.CompressFormat.PNG,100,os));}
    m.files.add(Uri.fromFile(f));m.labels.add(f.getName());
   }
   roundTrip((MainActivity)a,new File(dir,"0.png"));
   ByteArrayOutputStream data=new ByteArrayOutputStream();
   for(int i=4;i<=6;i++){
    data.reset();m.convertImage(data,0,i);
    check(BitmapFactory.decodeByteArray(data.toByteArray(),0,data.size()).getWidth()==80);
   }
   m.edit=17;data.reset();m.convertImage(data,0,5);
   Bitmap rotated=BitmapFactory.decodeByteArray(data.toByteArray(),0,data.size());
   check(rotated.getWidth()==60&&rotated.getHeight()==80);
   check(Color.green(rotated.getPixel(1,1))==Color.red(rotated.getPixel(1,1)));
   rotated.recycle();m.edit=0;
   m.mode=7;data.reset();m.batchImages(data);check(count(data.toByteArray())==2);
   data.reset();m.stitch(data);check(BitmapFactory.decodeByteArray(data.toByteArray(),0,data.size()).getHeight()==1620);
   File pdf=new File(dir,"book.pdf");
   try(FileOutputStream os=new FileOutputStream(pdf)){m.images(os);}
   data.reset();MediaTools.pages(a.getContentResolver(),Uri.fromFile(pdf),data,480,m::report);check(count(data.toByteArray())==2);
   data.reset();m.archive(data);check(count(data.toByteArray())==2);
   m.files.clear();m.files.add(Uri.fromFile(pdf));m.files.add(Uri.fromFile(pdf));
   File merged=new File(dir,"merged.pdf");
   try(FileOutputStream out=new FileOutputStream(merged)){Documents.mergePdf(m,out);}
   data.reset();MediaTools.pages(a.getContentResolver(),Uri.fromFile(merged),data,480,m::report);check(count(data.toByteArray())==4);
   String sentence="你好 & <sample>";
   data.reset();Documents.docx(data,sentence);
   check(Documents.office(new ByteArrayInputStream(data.toByteArray())).trim().equals(sentence));
   data.reset();Documents.pdf(data,sentence,1,m::report);check(data.size()>100);
   check(Documents.table("a,\"b,c\"",',').getJSONArray(0).getString(1).equals("b,c"));
   check(Documents.table("\"\"",',').getJSONArray(0).getString(0).equals(""));
   String vtt="WEBVTT\n\n00:01.000 --> 00:02.500 align:start\n2026\n\n";
   String srt=Documents.captions(vtt,27);
   check(srt.contains("00:00:01,000 --> 00:00:02,500"));
   check(Documents.captions(Documents.captions(srt,22),23).trim().equals("2026"));
   m.files.clear();
   for(int i=0;i<2;i++){
    File f=new File(dir,i+".txt");
    try(FileOutputStream os=new FileOutputStream(f)){os.write(65+i);}
    m.files.add(Uri.fromFile(f));
   }
   data.reset();m.text(data);check("A\n\nB".equals(data.toString("UTF-8")));
   File video=new File(dir,"in.mp4");
   try(InputStream in=a.getAssets().open("fixture.mp4");FileOutputStream os=new FileOutputStream(video)){m.copy(in,os);}
   for(boolean audio:new boolean[]{true,false}){
    File f=new File(dir,audio?"a.m4a":"v.mp4");
    MediaTools.extract(a.getContentResolver(),Uri.fromFile(video),f,audio,m::report);
    MediaExtractor ex=new MediaExtractor();
    try{ex.setDataSource(f.getPath());check(ex.getTrackCount()==1);check(ex.getTrackFormat(0).getString("mime").startsWith(audio?"audio/":"video/"));ex.selectTrack(0);check(ex.getSampleTime()>=0);}finally{ex.release();}
   }
   m.files.clear();m.files.add(Uri.fromFile(video));m.files.add(Uri.fromFile(video));
   File wave=new File(dir,"clip.wav");Streams.wav(m,wave);check(wave.length()>40000);
   for(boolean keepVideo:new boolean[]{true,false}){
    File joined=new File(dir,keepVideo?"joined.mp4":"joined.m4a");
    Streams.join(m,joined,keepVideo);
    MediaExtractor probe=new MediaExtractor();
    try{
     probe.setDataSource(joined.getPath());check(probe.getTrackCount()==(keepVideo?2:1));
     check(probe.getTrackFormat(0).getLong("durationUs")>1750000L);
    }finally{probe.release();}
   }
   m.mode=4;m.option=1;m.extra=2;
   m.pending=File.createTempFile("merge-",".tmp",a.getCacheDir());
   try{
    try(FileOutputStream out=new FileOutputStream(m.pending)){out.write(1);}
    m.stage=LocalMerge.Stage.PROCESSING;
    Bundle interrupted=new Bundle();m.save(interrupted);
    check(!interrupted.containsKey("ready"));
    m.stage=LocalMerge.Stage.REVIEW;
    Bundle state=new Bundle();m.save(state);
    LocalMerge restored=new LocalMerge(a);restored.restore(state);
    check(restored.stage==LocalMerge.Stage.REVIEW&&restored.busy&&restored.pending.equals(m.pending)&&restored.mode==4&&restored.extra==2&&restored.files.size()==2);
    restored.clear();check(!m.pending.exists());
   }finally{m.clear();}
   m.cancelled=true;
   try{m.report(0,0);throw new AssertionError("cancel ignored");}catch(InterruptedIOException expected){}
   result.putString("tests","PASS images batch stitch pdf pages zip text audio video restore cancel docx csv pdfmerge wav concat provider-save save-error webview malformed-input");status=Activity.RESULT_OK;
  }catch(Throwable e){result.putString("failure",android.util.Log.getStackTraceString(e));}
  finally{File[] children=dir.listFiles();if(children!=null)for(File f:children)f.delete();dir.delete();finish(status,result);}
 }
}
