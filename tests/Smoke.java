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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import android.media.MediaExtractor;
import java.io.*;
import java.util.zip.*;
import java.util.Arrays;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

public final class Smoke extends Instrumentation {
 private boolean collect;
 public void onCreate(Bundle args){super.onCreate(args);collect=args!=null&&"true".equals(args.getString("collect"));start();}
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
  static final AtomicBoolean queriedOnMain=new AtomicBoolean();
  static final CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
  static final ArrayBlockingQueue<Integer> pipeByte=new ArrayBlockingQueue<>(1);
  public boolean onCreate(){return true;}
  public String getType(Uri uri){return "image/png";}
  public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
   if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())queriedOnMain.set(true);
   if("slow.png".equals(uri.getLastPathSegment())){
    started.countDown();
    try{release.await(6,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
   }
   MatrixCursor rows=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME});
   rows.addRow(new Object[]{uri.getLastPathSegment()});return rows;
  }
  public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
  public int delete(Uri u,String s,String[] a){return 0;}
  public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
  public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
   String file=u.getLastPathSegment();
   if("denied.png".equals(file))throw new SecurityException("Write grant withdrawn");
   if("append.png".equals(file)){
    // Provider ignores the requested truncate flag on a nonempty file.
    return ParcelFileDescriptor.open(new File(getContext().getCacheDir(),file),
     ParcelFileDescriptor.MODE_WRITE_ONLY|ParcelFileDescriptor.MODE_APPEND);
   }
   if("pipe.png".equals(file)){
    try{
     ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createPipe();
     new Thread(()->{
      try(InputStream stream=new ParcelFileDescriptor.AutoCloseInputStream(pipe[0])){
       int first=stream.read();pipeByte.offer(stream.read()==-1?first:-2);
      }catch(IOException e){pipeByte.offer(-3);}
     }).start();
     return pipe[1];
    }catch(IOException e){throw new FileNotFoundException(e.getMessage());}
   }
   if(!Arrays.asList("source.png","out.png").contains(file))throw new FileNotFoundException();
   return ParcelFileDescriptor.open(new File(getContext().getCacheDir(),file),ParcelFileDescriptor.parseMode(mode));
  }
 }
 interface Check {boolean test()throws Exception;}
 void await(Check condition,String why)throws Exception{
  long until=android.os.SystemClock.elapsedRealtime()+30000;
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
  File append=new File(a.getCacheDir(),"append.png");Files.write(append.toPath(),new byte[]{1});
  SharedPreferences store=a.getSharedPreferences("outputs",0);
  Uri root=Uri.parse("content://app.qingzhuan.qa.fixture/");
  Uri from=Uri.withAppendedPath(root,"source.png"),to=Uri.withAppendedPath(root,"out.png");
  LocalMerge task=a.merge;
  try(InputStream in=new FileInputStream(input);OutputStream out=new FileOutputStream(source)){task.copy(in,out);}
  AtomicBoolean picked=new AtomicBoolean(),saved=new AtomicBoolean();
  AtomicInteger choices=new AtomicInteger();
  ActivityMonitor picker=new ActivityMonitor(){
   @Override public ActivityResult onStartActivity(Intent intent){
    if(Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())){
     picked.set(true);return new ActivityResult(Activity.RESULT_OK,new Intent().setData(from));
    }
    if(Intent.ACTION_CREATE_DOCUMENT.equals(intent.getAction())){
     switch(choices.incrementAndGet()){
      case 1:return new ActivityResult(Activity.RESULT_CANCELED,null);
      case 2:return new ActivityResult(Activity.RESULT_OK,new Intent().setData(from));
      case 3:return new ActivityResult(Activity.RESULT_OK,new Intent().setData(Uri.withAppendedPath(root,"denied.png")));
      case 4:return new ActivityResult(Activity.RESULT_OK,new Intent().setData(Uri.withAppendedPath(root,"append.png")));
     }
     saved.set(true);return new ActivityResult(Activity.RESULT_OK,new Intent().setData(to));
    }
    return null;
   }
  };
  addMonitor(picker);
  try{
   runOnMainSync(()->task.begin(5,0,0,1));
   try{
    await(()->task.reviewDialog!=null&&task.reviewDialog.isShowing(),"missing export preview");
   }catch(AssertionError e){
    throw new AssertionError("Missing export preview. picker="+picked.get()+" stage="+task.stage+" destroyed="+a.isDestroyed()+" busy="+task.busy+" files="+task.files.size(),e);
   }
   check(picked.get()&&task.details().contains("60 × 80"));
   check(!dest.exists());
   File ready=task.pending;
   for(int n=1;n<=2;n++){
    AlertDialog first=task.reviewDialog;
    runOnMainSync(()->first.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
    await(()->task.reviewDialog!=null&&task.reviewDialog!=first&&task.reviewDialog.isShowing(),"cancel or source destination lost review");
    check(choices.get()==n&&!dest.exists()&&task.pending.equals(ready)&&task.hasResult());
   }
   check(Arrays.equals(Files.readAllBytes(input.toPath()),Files.readAllBytes(source.toPath())));
   for(String reason:new String[]{"授权","大小"}){
    AlertDialog dialog=task.retryDialog!=null?task.retryDialog:task.reviewDialog;
    runOnMainSync(()->dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
    await(()->task.stage==LocalMerge.Stage.RETRY&&task.retryDialog!=null&&task.retryDialog!=dialog&&task.retryDialog.isShowing(),"save error lost retry: "+reason);
    runOnMainSync(()->{
     android.widget.TextView message=task.retryDialog.findViewById(android.R.id.message);
     check(message!=null&&message.getText().toString().contains(reason));
    });
    check(!dest.exists()&&task.pending.equals(ready)&&task.hasResult()&&store.getString("items","[]").equals("[]"));
   }
   check(append.length()==ready.length()+1);
   runOnMainSync(()->task.retryDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
   await(()->!task.busy&&task.mode==-1,"save did not finish");
   check(choices.get()==5&&saved.get()&&dest.isFile()&&task.pending==null&&!Fixture.queriedOnMain.get());
   Bitmap out=BitmapFactory.decodeFile(dest.getPath());
   check(out!=null&&out.getWidth()==60&&out.getHeight()==80);out.recycle();
   check(store.getString("items","").contains("out.png")&&!ready.exists());
   runOnMainSync(()->task.outputs.forget(0));
   check("[]".equals(store.getString("items",""))&&dest.isFile());
   runOnMainSync(()->{
    task.outputs.add(to,"one.png","image/png",dest.length());
    task.outputs.add(to,"two.png","image/png",dest.length());
    task.outputs.forget(-1);
   });
   check("[]".equals(store.getString("items",""))&&dest.isFile());
   task.pending=File.createTempFile("merge-",".tmp",a.getCacheDir());
   try(FileOutputStream stream=new FileOutputStream(task.pending)){stream.write(1);}
   task.markReady();
   try{task.saveResult(Uri.withAppendedPath(root,"missing.png"));throw new AssertionError("save error ignored");}
   catch(FileNotFoundException expected){check(task.pending.length()==1);}
   task.saveResult(Uri.withAppendedPath(root,"pipe.png"));
   check(Integer.valueOf(1).equals(Fixture.pipeByte.poll(5,TimeUnit.SECONDS)));
   Files.write(task.pending.toPath(),new byte[]{1,2});
   try{task.saveResult(to);throw new AssertionError("modified cache accepted");}
   catch(LocalMerge.SizeMismatch expected){check(dest.isFile()&&dest.length()>2);}
   task.clear();
  }finally{
   removeMonitor(picker);source.delete();dest.delete();append.delete();
   a.getSharedPreferences("outputs",0).edit().clear().commit();
  }
 }
 void storageAndNames(MainActivity a,File image)throws Exception{
  long reserve=16L*1024*1024;
  new LocalMerge(a,()->reserve).report(0,0);
  try{new LocalMerge(a,()->reserve-1).report(0,0);throw new AssertionError("low cache space accepted");}
  catch(LocalMerge.StorageFull expected){}
  IOException full=new IOException(new android.system.ErrnoException("write",android.system.OsConstants.ENOSPC));
  check(LocalMerge.saveProblem(full).contains("空间不足"));
  AtomicLong space=new AtomicLong(reserve-1);
  LocalMerge low=new LocalMerge(a,space::get);
  low.mode=5;low.files.add(Uri.fromFile(image));
  runOnMainSync(()->low.work(null));
  await(()->low.stage==LocalMerge.Stage.FAILED&&low.retryDialog!=null&&low.retryDialog.isShowing(),"storage failure missing");
  check(low.pending==null);
  runOnMainSync(()->{
   android.widget.TextView error=low.retryDialog.findViewById(android.R.id.message);
   check(error.getText().toString().contains("空间不足"));
   space.set(reserve*2);
   low.retryDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
  });
  await(()->low.hasResult()&&low.reviewDialog!=null&&low.reviewDialog.isShowing(),"space recovery could not retry");
  File recovered=low.pending;
  runOnMainSync(()->low.reviewDialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
  await(()->low.stage==LocalMerge.Stage.IDLE&&!recovered.exists(),"recovered cache not cleared");
  LocalMerge sort=new LocalMerge(a);
  sort.mode=7;sort.stage=LocalMerge.Stage.ORDER;
  sort.files.add(Uri.parse("content://app.qingzhuan.qa.fixture/slow.png"));
  Bundle state=new Bundle();sort.save(state);
  LocalMerge restored=new LocalMerge(a);
  try{
   runOnMainSync(()->{restored.restore(state);restored.resumeTask();});
   check(Fixture.started.await(5,TimeUnit.SECONDS)&&!Fixture.queriedOnMain.get());
   runOnMainSync(()->restored.progress.cancel());
   await(()->restored.stage==LocalMerge.Stage.IDLE&&restored.files.isEmpty(),"slow metadata read did not cancel");
  }finally{Fixture.release.countDown();}
  LocalMerge resumed=new LocalMerge(a);
  sort.files.clear();
  sort.files.add(Uri.parse("content://app.qingzhuan.qa.fixture/out.png"));
  sort.files.add(Uri.parse("content://app.qingzhuan.qa.fixture/source.png"));
  Bundle ordered=new Bundle();sort.save(ordered);
  runOnMainSync(()->{resumed.restore(ordered);resumed.resumeTask();});
  await(()->resumed.orderDialog!=null&&resumed.orderDialog.isShowing(),"missing restored file order");
  check(resumed.labels.equals(Arrays.asList("out.png","source.png"))&&!Fixture.queriedOnMain.get());
  runOnMainSync(()->resumed.orderDialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
  await(()->resumed.stage==LocalMerge.Stage.IDLE&&resumed.files.isEmpty(),"order cancelled but not cleared");
 }
 void testWebView(MainActivity a)throws Exception{
  android.view.ViewGroup container=a.findViewById(android.R.id.content);
  WebView web=(WebView)((android.view.ViewGroup)container.getChildAt(0)).getChildAt(0);
  ArrayBlockingQueue<String> answer=new ArrayBlockingQueue<>(1);
  for(int i=0;i<60;i++){
   runOnMainSync(()->web.evaluateJavascript("(function(){if(typeof window.qzBack==='function' && document.querySelector('[data-do=photo]'))return 'full';return 'pending'})()",answer::offer));
   String result=answer.poll(2,TimeUnit.SECONDS);
   if("\"full\"".equals(result)){
    // A JS result only says the DOM exists. Wait for its visible frame before
    // exercising picker results, just as a user would wait for the controls.
    CountDownLatch drawn=new CountDownLatch(1);
    runOnMainSync(()->web.postVisualStateCallback(1,new WebView.VisualStateCallback(){
     public void onComplete(long id){
      web.postOnAnimation(()->web.postOnAnimation(drawn::countDown));
      web.invalidate();
     }
    }));
    if(!drawn.await(20,TimeUnit.SECONDS))throw new AssertionError("WebView did not draw the home screen");
    await(()->web.isShown()&&web.hasWindowFocus(),"WebView missing window focus");
    return;
   }
   Thread.sleep(100);
  }
  if(android.os.Build.VERSION.SDK_INT<30){
   runOnMainSync(()->web.evaluateJavascript("document.querySelectorAll('#compat a').length",answer::offer));
   if("4".equals(answer.poll(3,TimeUnit.SECONDS))){System.out.println("Legacy WebView fallback");return;}
  }
  throw new AssertionError("WebView did not render application: "+android.webkit.WebView.getCurrentWebViewPackage().versionName);
 }
 static void invalidInputs()throws Exception{
  for(String broken:new String[]{"\"a", "\"a\"z,b","a\"b,c"}){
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
 // Exercise the same dispatch used by LocalMerge.work and reopen each output.
 static final class Exports {
  final File dir;
  final LocalMerge m;
  final boolean[] exercised;
  int step;
  Exports(File dir,LocalMerge m){this.dir=dir;this.m=m;exercised=new boolean[m.exts.length];}
  File text(String name,String value)throws IOException{
   File f=new File(dir,name);Files.write(f.toPath(),value.getBytes(StandardCharsets.UTF_8));return f;
  }
  String read(File f)throws IOException{return new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);}
  File export(int mode,File... input)throws Exception{return exportWith(mode,0,0,0,input);}
  File exportWith(int mode,int option,int extra,int edit,File... input)throws Exception{
   m.mode=mode;m.option=option;m.extra=extra;m.edit=edit;
   m.files.clear();m.labels.clear();
   for(File f:input){m.files.add(Uri.fromFile(f));m.labels.add(f.getName());}
   File result=new File(dir,"result-"+(++step)+"."+m.exts[mode]);
   try{
    m.writeResult(result);m.pending=result;
    check(result.length()>0&&m.details().contains(result.length()+" 字节"));
    exercised[mode]=true;return result;
   }catch(Throwable e){throw new AssertionError("Failed native export "+mode,e);}
   finally{m.pending=null;}
  }
  void verifyImage(File file,int width,int height,String mime)throws Exception{
   BitmapFactory.Options info=new BitmapFactory.Options();info.inJustDecodeBounds=true;
   BitmapFactory.decodeFile(file.getPath(),info);
   if(info.outWidth!=width||info.outHeight!=height||!mime.equals(info.outMimeType))
    throw new AssertionError("Image "+info.outWidth+"x"+info.outHeight+" "+info.outMimeType+" expected "+width+"x"+height+" "+mime);
  }
  void pages(File pdf,int n)throws Exception{
   try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY);
       android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd)){
    check(renderer.getPageCount()==n);
   }
  }
  void images(File a,File b)throws Exception{
   for(int i=4;i<=6;i++){
    String mime=new String[]{"image/jpeg","image/png","image/webp"}[i-4];
    verifyImage(export(i,a),80,60,mime);
    File zip=export(i+3,a,b);
    try(ZipInputStream in=new ZipInputStream(new FileInputStream(zip))){
     for(int n=0;n<2;n++){
      check(in.getNextEntry().getName().endsWith("."+m.exts[i]));
      byte[] data=Documents.read(in);
      BitmapFactory.Options info=new BitmapFactory.Options();info.inJustDecodeBounds=true;
      BitmapFactory.decodeByteArray(data,0,data.length,info);
      check(info.outWidth==80&&info.outHeight==60&&mime.equals(info.outMimeType));
      in.closeEntry();
     }
     check(in.getNextEntry()==null);
    }
   }
   Bitmap rotated=BitmapFactory.decodeFile(exportWith(5,0,0,17,a).getPath());
   check(rotated.getWidth()==60&&rotated.getHeight()==80);
   check(Color.green(rotated.getPixel(1,1))==Color.red(rotated.getPixel(1,1)));
   rotated.recycle();
   verifyImage(export(3,a,b),1080,1620,"image/png");
   verifyImage(exportWith(3,1,1,0,a,b),1920,720,"image/png");
   // A phone picture just above the chosen long edge must not be halved.
   File large=new File(dir,"wide.png");
   Bitmap wide=Bitmap.createBitmap(2520,1260,Bitmap.Config.ARGB_8888);
   wide.eraseColor(Color.BLUE);
   try(FileOutputStream os=new FileOutputStream(large)){check(wide.compress(Bitmap.CompressFormat.PNG,100,os));}
   finally{wide.recycle();}
   verifyImage(exportWith(4,0,0,1,large),1024,2048,"image/jpeg");
   verifyImage(exportWith(5,0,1,0,large),1280,640,"image/png");
   verifyImage(exportWith(6,0,2,0,large),720,360,"image/webp");
   File portrait=export(4,large);
   android.media.ExifInterface exif=new android.media.ExifInterface(portrait.getPath());
   exif.setAttribute(android.media.ExifInterface.TAG_ORIENTATION,"6");exif.saveAttributes();
   verifyImage(exportWith(5,0,1,0,portrait),640,1280,"image/png");
   verifyImage(exportWith(5,0,2,1,portrait),720,360,"image/png");
   check(count(Files.readAllBytes(export(2,a,b).toPath()))==2);
   File book=export(1,a,b);pages(book,2);
   check(count(Files.readAllBytes(exportWith(10,0,2,0,book).toPath()))==2);
   pages(exportWith(13,2,0,0,book,book),4);
  }
  void documents()throws Exception{
   String sentence="你好 & <sample>";
   File plain=text("sample.txt",sentence);
   check(read(export(0,plain,text("second.txt","second"))).equals(sentence+"\n\nsecond"));
   File doc=export(17,plain);
   check(read(export(14,doc)).trim().equals(sentence));
   pages(export(15,doc),1);pages(export(16,plain),1);
   File ppt=new File(dir,"slides.pptx"),odt=new File(dir,"text.odt");
   try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(ppt))){
    for(int i:new int[]{10,2})Documents.xmlEntry(z,"ppt/slides/slide"+i+".xml","<a:p xmlns:a=\"urn:test\"><a:t>Slide "+i+"</a:t></a:p>");
   }
   try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(odt))){
    Documents.xmlEntry(z,"content.xml","<text:p xmlns:text=\"urn:test\">ODT<text:tab/>正文</text:p>");
   }
   check(read(export(14,ppt)).trim().equals("Slide 2\n\nSlide 10"));
   // Reordering slides changes the presentation list, not each slide's filename.
   try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(ppt))){
    for(int i:new int[]{2,6,10})Documents.xmlEntry(z,"ppt/slides/slide"+i+".xml","<a:p xmlns:a=\"urn:test\"><a:t>Slide "+i+"</a:t></a:p>");
    String rel="http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    Documents.xmlEntry(z,"ppt/presentation.xml","<p:presentation xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" xmlns:r=\""+rel+"\"><p:sldIdLst>"+
     "<p:sldId id=\"257\" r:id=\"rId3\"/><p:sldId id=\"256\" r:id=\"rId2\"/></p:sldIdLst></p:presentation>");
    Documents.xmlEntry(z,"ppt/_rels/presentation.xml.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"+
     "<Relationship Id=\"rId2\" Type=\""+rel+"/slide\" Target=\"slides/slide2.xml\"/>"+
     "<Relationship Id=\"rId3\" Type=\""+rel+"/slide\" Target=\"/ppt/slides/slide10.xml\"/></Relationships>");
   }
   String ordered=read(export(14,ppt)).trim();
   if(!ordered.equals("Slide 10\n\nSlide 2"))throw new AssertionError("Unexpected slide order: "+ordered);
   pages(export(15,ppt),1);
   try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(ppt))){
    Documents.xmlEntry(z,"ppt/presentation.xml","<p:presentation xmlns:p=\"urn:test\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><p:sldIdLst><p:sldId r:id=\"rId4\"/></p:sldIdLst></p:presentation>");
    Documents.xmlEntry(z,"ppt/slides/slide1.xml","<a:p xmlns:a=\"urn:test\"><a:t>Outside presentation</a:t></a:p>");
   }
   try(InputStream input=new FileInputStream(ppt)){
    Documents.office(input);throw new AssertionError("Missing slide accepted");
   }catch(Documents.InputError expected){check(expected.getMessage().contains("PPTX"));}
   check(read(export(14,odt)).trim().equals("ODT\t正文"));
   String csv="标题,\"b,c\",1\r\n第一行,\"line1\nline2\",42\r\n";
   File source=text("table.csv",csv),tsv=export(20,source);
   String expected=Documents.table(csv,',').toString();
   check(Documents.table(read(export(21,tsv)),',').toString().equals(expected));
   for(int i=0;i<=1;i++){
    File json=exportWith(18,i,0,0,i==0?source:tsv);
    check(new org.json.JSONArray(read(json)).toString().equals(expected));
    check(Documents.table(read(export(19,json)),',').toString().equals(expected));
   }
   File vtt=text("sample.vtt","WEBVTT\n\n00:01.000 --> 00:02.500 align:start\n2026\n\n");
   File srt=export(27,vtt);check(read(srt).contains("00:00:01,000 --> 00:00:02,500"));
   File again=export(22,srt);check(read(again).startsWith("WEBVTT\n\n00:00:01.000 --> 00:00:02.500"));
   check(read(export(23,again)).trim().equals("2026"));
  }
  void media(File video)throws Exception{
   for(boolean audio:new boolean[]{true,false}){
    File f=export(audio?11:12,video);
    MediaExtractor ex=new MediaExtractor();
    try{
     ex.setDataSource(f.getPath());check(ex.getTrackCount()==1);
     check(ex.getTrackFormat(0).getString("mime").startsWith(audio?"audio/":"video/"));
     ex.selectTrack(0);check(ex.getSampleTime()>=0);
    }finally{ex.release();}
   }
   File wave=export(24,video);check(wave.length()>40000);
   try(DataInputStream input=new DataInputStream(new FileInputStream(wave))){
    check(input.readInt()==0x52494646&&Integer.reverseBytes(input.readInt())==wave.length()-8&&input.readInt()==0x57415645);
   }
   for(boolean keepVideo:new boolean[]{true,false}){
    File joined=export(keepVideo?26:25,video,video);
    MediaExtractor probe=new MediaExtractor();
    try{
     probe.setDataSource(joined.getPath());check(probe.getTrackCount()==(keepVideo?2:1));
     for(int track=0;track<probe.getTrackCount();track++){
      long us=probe.getTrackFormat(track).getLong("durationUs");check(us>1750000L&&us<2350000L);
     }
    }finally{probe.release();}
   }
  }
  void complete(){for(int i=0;i<exercised.length;i++)if(!exercised[i])throw new AssertionError("Untested export "+i);}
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
   storageAndNames((MainActivity)a,new File(dir,"0.png"));
   roundTrip((MainActivity)a,new File(dir,"0.png"));
   Exports suite=new Exports(dir,m);
   suite.images(new File(dir,"0.png"),new File(dir,"1.png"));
   suite.documents();
   File video=new File(dir,"in.mp4");
   try(InputStream in=a.getAssets().open("fixture.mp4");FileOutputStream os=new FileOutputStream(video)){m.copy(in,os);}
   suite.media(video);
   File moving=new File(dir,"motion.mp4");
   try(InputStream in=a.getAssets().open("motion.mp4");FileOutputStream os=new FileOutputStream(moving)){m.copy(in,os);}
   File samples=null;
   if(collect){
    File[] locations=a.getExternalMediaDirs();
    if(locations.length==0||locations[0]==null)throw new IOException("No QA media location");
    samples=new File(locations[0],"media-tests");
    if(!samples.mkdir())throw new IOException("QA media folder exists or is not writable");
   }
   new MediaSmoke(suite,samples).run(video,moving);
   suite.complete();
   m.clear();
   for(int i=0;i<2;i++)m.files.add(Uri.fromFile(new File(dir,i+".png")));
   m.mode=4;m.option=1;m.extra=2;
   m.pending=File.createTempFile("merge-",".tmp",a.getCacheDir());
   try{
    try(FileOutputStream out=new FileOutputStream(m.pending)){out.write(1);}
    m.stage=LocalMerge.Stage.PROCESSING;
    Bundle interrupted=new Bundle();m.save(interrupted);
    check(!interrupted.containsKey("ready"));
    m.markReady();m.stage=LocalMerge.Stage.REVIEW;
    Bundle state=new Bundle();m.save(state);
    LocalMerge restored=new LocalMerge(a);restored.restore(state);
    check(restored.stage==LocalMerge.Stage.REVIEW&&restored.busy&&restored.pending.equals(m.pending)&&restored.mode==4&&restored.extra==2&&restored.files.size()==2);
    Files.write(m.pending.toPath(),new byte[]{2,3});
    LocalMerge stale=new LocalMerge(a);stale.restore(state);
    check(stale.pending==null&&!restored.hasResult());
    restored.clear();check(!m.pending.exists());
   }finally{m.clear();}
   m.cancelled=true;
   try{m.report(0,0);throw new AssertionError("cancel ignored");}catch(InterruptedIOException expected){}
   result.putString("tests","PASS 34-exports media-encode media-zip media-join media-trim media-verify save-back delete-records images batch stitch pdf pages zip text audio video restore cancel docx csv pdfmerge wav concat provider-save save-error webview malformed-input low-cache storage-retry cancel-metadata restore-order source-protection revoked-grant size-mismatch save-as pipe-output stale-cache");status=Activity.RESULT_OK;
  }catch(Throwable e){result.putString("failure",android.util.Log.getStackTraceString(e));}
  finally{File[] children=dir.listFiles();if(children!=null)for(File f:children)f.delete();dir.delete();finish(status,result);}
 }
}
