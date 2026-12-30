package app.qingzhuan;
import android.app.*;
import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.OpenableColumns;
import android.widget.*;
import java.util.*;
import java.util.function.LongSupplier;
import java.util.zip.*;
import java.io.*;
import java.nio.charset.*;

final class LocalMerge {
 final Activity host;
 final ArrayList<Uri> files=new ArrayList<>();
 final ArrayList<String> labels=new ArrayList<>();
 final String[] exts={"txt","pdf","zip","png","jpg","png","webp","zip","zip","zip","zip","m4a","mp4","pdf","txt","pdf","pdf","docx","json","csv","tsv","csv","vtt","txt","wav","m4a","mp4","srt","mp3","mp4","zip","zip","mp3","mp4"}, types={"text/plain","application/pdf","application/zip","image/png","image/jpeg","image/png","image/webp","application/zip","application/zip","application/zip","application/zip","audio/mp4","video/mp4","application/pdf","text/plain","application/pdf","application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/json","text/csv","text/tab-separated-values","text/csv","text/vtt","text/plain","audio/wav","audio/mp4","video/mp4","application/x-subrip","audio/mpeg","video/mp4","application/zip","application/zip","audio/mpeg","video/mp4"};
 int mode=-1,option,extra,edit;
 MediaOptions media;
 String mediaSummary;
 void configureMedia(MediaOptions request){
  media=request;
  exts[request.mode]=request.batch?"zip":request.extension();
  types[request.mode]=request.mime();
 }
 void clearActiveItem(){activeItem=0;}
 void mediaStatus(String msg){
  host.runOnUiThread(()->{
   if(!cancelled&&progress!=null&&progress.isShowing()&&stage==Stage.PROCESSING)progress.setMessage(msg);
  });
 }
 // Only one activity result can belong to the current task. Keep partial output
 // distinct from completed temporary files when Android recreates the activity.
 enum Stage { IDLE, PICKING, ORDER, PROCESSING, REVIEW, DESTINATION, SAVING, RETRY, FAILED }
 Stage stage=Stage.IDLE;
 private int activeItem;
 private long lastSpaceCheck;
 private long readyBytes;
 private final LongSupplier cacheSpace;
 private CancellationSignal nameRequest;
 private static final long CACHE_RESERVE=16L*1024*1024;
 static final class StorageFull extends IOException {}
 static final class SizeMismatch extends IOException {}

 void save(android.os.Bundle state){
  if(mode<0)return;
  state.putString("stage",stage.name());
  state.putIntArray("task",new int[]{mode,option,extra});
  state.putInt("edit",edit);
  if(media!=null&&mode==media.mode)state.putString("media",media.json);
  long size=0;
  for(Uri u:files)size+=u.toString().length();
  if(files.size()<=100&&size<=100000)state.putParcelableArrayList("picked",new ArrayList<>(files));
  else state.putBoolean("overflow",true);
  if(stage!=Stage.PROCESSING&&hasResult()){
   state.putString("ready",pending.getName());
   state.putLong("bytes",readyBytes);
   if(mediaSummary!=null)state.putString("mediaSummary",mediaSummary);
  }
 }
 void restore(android.os.Bundle state){
  int[] task=state.getIntArray("task");
  if(state.getBoolean("overflow")){note("上次选择的文件过多，无法恢复，请重新选择。");return;}
  if(task==null||task.length!=3)return;
  mode=task[0];option=task[1];extra=task[2];
  if(mode<0||mode>=exts.length){mode=-1;return;}
  stage=Stage.valueOf(state.getString("stage","IDLE"));
  edit=state.getInt("edit");
  if(MediaOptions.handles(mode)){
   try{configureMedia(new MediaOptions(mode,state.getString("media")));}
   catch(org.json.JSONException ex){clear();note("音视频参数已失效，请重新选择。");return;}
  }
  mediaSummary=state.getString("mediaSummary");
  ArrayList<Uri> picked=state.getParcelableArrayList("picked");
  if(picked!=null)files.addAll(picked);
  String name=state.getString("ready");
  if(name!=null&&name.matches("merge-[0-9]+[.]tmp")){
   File file=new File(host.getCacheDir(),name);
   long expected=state.getLong("bytes",0);
   if(expected>0&&file.isFile()&&file.length()==expected){pending=file;readyBytes=expected;busy=true;}
  }
 }
 void resumeTask(){
  if(host.isFinishing()||host.isDestroyed())return;
  switch(stage){
   case ORDER: if(!files.isEmpty())order();else clear();break;
   case REVIEW: case SAVING: case RETRY:
    if(pending!=null){
     if(stage==Stage.REVIEW)review();else retrySave();
    }else{clear();note("临时结果已失效，请重新选择文件。");}
    break;
   case PROCESSING: case FAILED:
    clear();note("处理已中断，请重新选择文件。");break;
   default:break; // PICKING and DESTINATION await Android's activity result.
  }
 }
 File pending;
 boolean busy;
 final Outputs outputs;
 volatile boolean cancelled;
 ProgressDialog progress;
 MediaPreview preview;
 AlertDialog orderDialog,reviewDialog,retryDialog;
 LocalMerge(Activity a){this(a,()->a.getCacheDir().getUsableSpace());}
 LocalMerge(Activity a,LongSupplier space){
  host=a;outputs=new Outputs(a);cacheSpace=space;
  File[] old=a.getCacheDir().listFiles((d,n)->(n.startsWith("merge-")||n.startsWith("media-"))&&n.endsWith(".tmp"));
  if(old!=null)for(File f:old)if(System.currentTimeMillis()-f.lastModified()>86400000L)f.delete();
 }
 void report(int n,int total)throws IOException{
  if(cancelled||host.isDestroyed())throw new InterruptedIOException();
  long now=android.os.SystemClock.elapsedRealtime();
  if(total>0||lastSpaceCheck==0||now-lastSpaceCheck>500){
   lastSpaceCheck=now;
   if(cacheSpace.getAsLong()<CACHE_RESERVE)throw new StorageFull();
  }
  if(total>0){
   if(mode!=10&&total==files.size())activeItem=n;
   host.runOnUiThread(()->{if(progress!=null&&progress.isShowing())progress.setMessage("正在处理 "+n+" / "+total);});
  }
 }
 void note(String s){Toast.makeText(host,s,Toast.LENGTH_LONG).show();}
 void begin(int m,int opt,int ex,int transform){begin(m,opt,ex,transform,null);}
 void begin(int m,int opt,int ex,int transform,String settings){
  if(busy||stage!=Stage.IDLE){note("当前任务还未结束");return;}
  if(m<0||m>=exts.length||ex<0||ex>2||(m==3&&opt>1)||opt<0||opt>2)return;
  if(transform<0||transform>=48)return;
  if(MediaOptions.handles(m)){
   try{configureMedia(new MediaOptions(m,settings));}
   catch(org.json.JSONException e){note("请检查输出格式、码率、时间区间与声道设置。");return;}
  }
  mode=m;option=opt;extra=ex;edit=transform;files.clear();labels.clear();
  pick();
 }
 boolean batchMode(){return mode>=7&&mode<=9||MediaOptions.batch(mode);}
 boolean requiresOrder(){return mode<4||mode==13||mode==25||mode==26||MediaOptions.join(mode)||batchMode();}
 void pick(){
  stage=Stage.PICKING;
  Intent it=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
   .setType(mode==10||mode==13?"application/pdf":mode==26||MediaOptions.video(mode)?"video/*":mode>=14?"*/*":mode>=11?"video/*":mode==0?"text/*":(mode==1||mode>=3)?"image/*":"*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,requiresOrder());
  if(MediaOptions.handles(mode)&&!MediaOptions.video(mode)||mode==24||mode==25)
   it.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"audio/*","video/*","application/ogg","application/x-flac","application/octet-stream"});
  try{host.startActivityForResult(it,81);}catch(Exception ex){note("系统文件选择器不可用");if(files.isEmpty())clear();else order();}
 }
 private String label(Uri u,String fallback,CancellationSignal signal){
  try(Cursor c=host.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null,signal)){
   if(c!=null&&c.moveToFirst()){
    int column=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
    String value=column<0?null:c.getString(column);
    if(value!=null&&!value.trim().isEmpty())return value.replace('/','_').replace((char)92,'_');
   }
  }catch(Exception ignored){}
  return fallback;
 }
 void result(int req,int code,Intent data){
  if(req!=81&&req!=82)return;
  if(mode<0){note("任务已中断，请重新选择文件");return;}
  if(req==81&&stage!=Stage.PICKING||req==82&&stage!=Stage.DESTINATION)return;
  if(req==81){
   if(code!=Activity.RESULT_OK&&files.isEmpty()){clear();return;}
   if(code==Activity.RESULT_OK&&data!=null){
    ClipData d=data.getClipData();
    for(int n=0;n<(d==null?1:d.getItemCount());n++){
     Uri u=d==null?data.getData():d.getItemAt(n).getUri();
     if(u!=null&&"content".equals(u.getScheme())&&!files.contains(u))files.add(u);
    }
   }
   if(!files.isEmpty()){if(requiresOrder())order();else work(null);}else clear();
  }else if(req==82){
   if(!hasResult()){
    clear();note("临时文件不可用，请重新处理并检查输出位置");return;
   }
   if(code!=Activity.RESULT_OK||data==null||data.getData()==null){review();return;}
   Uri dest=data.getData();
   if(!"content".equals(dest.getScheme())||files.contains(dest)){note("请选择新的输出文件");review();return;}
   work(dest);
  }
 }
 void order(){
  stage=Stage.ORDER;
  // Remote providers can block for seconds. Only the order dialog needs input
  // names, and an old response must never repopulate a cancelled task.
  if(labels.size()!=files.size()){
   ArrayList<Uri> selected=new ArrayList<>(files);
   ArrayList<String> names=new ArrayList<>(labels);
   CancellationSignal request=new CancellationSignal();nameRequest=request;
   ProgressDialog dialog=new ProgressDialog(host);
   dialog.setMessage("正在读取文件名…");dialog.setIndeterminate(true);
   dialog.setButton(DialogInterface.BUTTON_NEGATIVE,"取消",(d,i)->clear());
   dialog.setOnCancelListener(d->clear());progress=dialog;dialog.show();
   new Thread(()->{
    for(int i=names.size();i<selected.size();i++){
     if(request.isCanceled())return;
     names.add(label(selected.get(i),"file-"+(i+1),request));
    }
    host.runOnUiThread(()->{
     if(request!=nameRequest||host.isDestroyed()||host.isFinishing())return;
     nameRequest=null;dialog.dismiss();progress=null;
     labels.clear();labels.addAll(names);order();
    });
   },"Qingzhuan-names").start();
   return;
  }
  String[] lines=new String[labels.size()];
  for(int i=0;i<lines.length;i++)lines[i]=(i+1)+"   "+labels.get(i);
  boolean batch=batchMode();
  AlertDialog dlg=new AlertDialog.Builder(host).setTitle("处理顺序 · 点按文件可调整")
    .setItems(lines,(d,i)->new AlertDialog.Builder(host).setTitle(labels.get(i)).setItems(new String[]{"上移","下移","移除"},(a,x)->{
      int j=i+(x==0?-1:1);
      if(x==2){labels.remove(i);files.remove(i);}
      else if(j>=0&&j<files.size()){Collections.swap(files,i,j);Collections.swap(labels,i,j);}
      if(!files.isEmpty())order();else clear();
    }).setOnCancelListener(a->order()).show())
    .setPositiveButton(batch?"批量转换":"合并为 "+exts[mode].toUpperCase(Locale.ROOT),(d,i)->work(null))
    .setNegativeButton("取消",(d,v)->clear()).setOnCancelListener(d->clear()).setNeutralButton("继续添加",(d,i)->pick()).create();
  orderDialog=dlg;dlg.show();dlg.getButton(-1).setEnabled(files.size()>=(batch?1:2));
 }
 private void stopNames(){
  if(nameRequest!=null){nameRequest.cancel();nameRequest=null;}
 }
 void detach(){
  stopNames();
  if(preview!=null)preview.close();
  for(Dialog d:new Dialog[]{progress,orderDialog,reviewDialog,retryDialog})if(d!=null&&d.isShowing())d.dismiss();
 }
 void clear(){
  if(preview!=null)preview.close();
  stopNames();if(pending!=null)pending.delete();
  pending=null;readyBytes=0;busy=false;progress=null;orderDialog=null;reviewDialog=null;retryDialog=null;
  stage=Stage.IDLE;mode=-1;files.clear();labels.clear();media=null;mediaSummary=null;
 }
 boolean hasResult(){return readyBytes>0&&pending!=null&&pending.isFile()&&pending.length()==readyBytes;}
 void markReady(){readyBytes=pending.length();}
 void saveAs(){
  if(!hasResult()){clear();note("临时结果已失效，请重新选择文件。");return;}
  stage=Stage.DESTINATION;
  try{host.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
      .setType(types[mode]).putExtra(Intent.EXTRA_TITLE,(mode>=7?"轻转导出.":mode>=4?"轻转图片.":"轻转合并.")+exts[mode]),82);}
  catch(Exception e){retrySave();}
 }
 // One dispatch path for user exports and conversion regression tests.
 void writeResult(File output)throws Exception{
   report(0,0);
   mediaSummary=null;
   if(MediaOptions.handles(mode))mediaSummary=MediaExport.run(this,output);
   else if(mode==24)Streams.wav(this,output);
   else if(mode==25||mode==26)Streams.join(this,output,mode==26);
   else if(mode>=11&&mode<=12)MediaTools.extract(host.getContentResolver(),files.get(0),output,mode==11,this::report);
   else try(OutputStream out=new BufferedOutputStream(new FileOutputStream(output))){
    if(mode>=13)Documents.convert(this,out);
    else if(mode==10)MediaTools.pages(host.getContentResolver(),files.get(0),out,new int[]{2048,1280,720}[extra],this::report);
    else if(mode>=7)batchImages(out);
    else if(mode>=4)convertImage(out,0,mode);else if(mode==0)text(out);else if(mode==1)images(out);else if(mode==3)stitch(out);else archive(out);
   }
   if(!output.isFile()||output.length()==0)throw new Documents.InputError("没有生成可保存的内容，请检查源文件。");
 }
 void work(Uri dest){
  busy=true;cancelled=false;activeItem=0;lastSpaceCheck=0;
  stage=dest==null?Stage.PROCESSING:Stage.SAVING;
  ProgressDialog dialog=new ProgressDialog(host);dialog.setTitle("轻转");dialog.setMessage(dest==null?"正在本机处理…":"正在保存…");dialog.setIndeterminate(true);dialog.setCancelable(false);
  progress=dialog;
  if(dest==null)dialog.setButton(DialogInterface.BUTTON_NEGATIVE,"取消处理",(d,i)->{});
  dialog.show();
  if(dest==null)dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v->{
   cancelled=true;v.setEnabled(false);dialog.setMessage("正在取消…");
  });
  new Thread(()->{
   String error=null,name=null;
   try{
    if(dest==null){
     report(0,0);
     pending=File.createTempFile("merge-",".tmp",host.getCacheDir());
     writeResult(pending);
    }else{
     saveResult(dest);
     name=label(dest,"轻转导出."+exts[mode],null);
    }
   }catch(Exception|OutOfMemoryError e){error=dest==null?messageFor(e):saveProblem(e);}
   final String problem=error,savedName=name;
   host.runOnUiThread(()->{
    if(host.isDestroyed()||host.isFinishing()){
     if(dest==null)clear();
     return;
    }
    dialog.dismiss();
    progress=null;
    if(cancelled){clear();note("处理已取消");return;}
    if(problem!=null&&dest!=null){
     if(hasResult())retrySave(problem);
     else{clear();note("临时结果已失效，请检查输出位置后重新处理。");}
     return;
    }
    if(problem!=null){
     if(pending!=null)pending.delete();
     pending=null;readyBytes=0;stage=Stage.FAILED;
     retryDialog=new AlertDialog.Builder(host).setTitle("未能完成转换").setMessage(problem)
      .setNegativeButton("关闭",(d,v)->clear()).setOnCancelListener(d->clear())
      .setPositiveButton("重试",(d,v)->work(null)).show();
     return;
    }
    if(dest!=null){outputs.add(dest,savedName,types[mode],readyBytes);clear();note("已保存，可从本地导出记录打开或分享");return;}
    if(pending==null||pending.length()==0){clear();note("没有生成可保存的内容");return;}
    markReady();review();
   });
  }).start();
 }
 private static boolean noSpace(Throwable e){
  for(int i=0;e!=null&&i<8;i++,e=e.getCause()){
   if(e instanceof StorageFull)return true;
   if(e instanceof android.system.ErrnoException&&((android.system.ErrnoException)e).errno==android.system.OsConstants.ENOSPC)return true;
  }
  return false;
 }
 private String messageFor(Throwable e){
  String item=activeItem>0&&activeItem<=labels.size()?"第 "+activeItem+" 项 "+labels.get(activeItem-1)+"\n":"";
  if(noSpace(e))return "本机可用空间不足。请为临时文件和最终输出预留空间。";
  if(e instanceof OutOfMemoryError)return item+"可用内存不足，请减少文件数、降低分辨率或分批处理。";
  if(e instanceof SecurityException)return item+"文件访问授权已失效，请重新选择可读取的文件。";
  if(e instanceof CharacterCodingException)return item+"文本编码无法识别，请使用 UTF-8 文本。";
  if(e instanceof FileNotFoundException)return item+"无法读取文件，请检查文件是否已移动或云端文件是否已下载。";
  if(e instanceof Documents.InputError||e instanceof MediaExport.Problem)return item+e.getMessage();
  if(MediaOptions.handles(mode))return item+"未能转换所选音视频，请换用其他编码或检查文件是否完整。";
  if(mode==11||mode==12||mode>=24&&mode<=26)return item+"无法处理所选轨道，请检查编码、尺寸和采样率是否兼容。";
  if(mode==10||mode==13)return item+"请使用可读取、无需密码的本地 PDF。";
  if(mode>=14)return item+"请检查转换方向、源文件格式和编码。文本或正文 XML 合计最多 8 MiB。";
  return item+"处理失败，请检查格式、文件大小和可用空间。";
 }
 void saveResult(Uri dest)throws IOException{
  if(!hasResult())throw new SizeMismatch();
  if(files.contains(dest))throw new IOException("Input selected as output");
  try(InputStream in=new FileInputStream(pending);
      AssetFileDescriptor fd=host.getContentResolver().openAssetFileDescriptor(dest,"wt")){
   if(fd==null)throw new IOException("Stream unavailable");
   long length=fd.getDeclaredLength();
   if(length>=0&&length!=readyBytes)throw new SizeMismatch();
   try(OutputStream out=fd.createOutputStream()){
    long written=copy(in,out);
    out.flush();
    if(written!=readyBytes)throw new SizeMismatch();
    // Only whole-file descriptors have a comparable stat size. Pipes and
    // streaming providers may report -1. Propagate any close error as well.
    if(length==AssetFileDescriptor.UNKNOWN_LENGTH&&fd.getStartOffset()==0){
     long actual=fd.getParcelFileDescriptor().getStatSize();
     if(actual>=0&&actual!=readyBytes)throw new SizeMismatch();
    }
   }
  }
 }
 static String saveProblem(Throwable e){
  if(e instanceof SizeMismatch)return "写入的大小与核对结果不一致。";
  if(noSpace(e))return "保存位置空间不足。";
  if(e instanceof SecurityException)return "该位置的写入授权已失效。";
  if(e instanceof FileNotFoundException)return "保存位置不可用，请确认存储设备或云盘可以访问。";
  return "保存未完成。";
 }
 void retrySave(){retrySave("保存未完成。");}
 void retrySave(String reason){
  stage=Stage.RETRY;
  retryDialog=new AlertDialog.Builder(host).setTitle("未能确认保存").setMessage(reason+"请检查原位置是否有不完整的文件。可以另存到其他目录，无需重新转换。")
   .setNegativeButton("放弃",(d,v)->clear()).setPositiveButton("另存为",(d,v)->saveAs()).setOnCancelListener(d->clear()).show();
 }
 String details(){
  String text="源文件："+files.size()+" 份\n输出格式："+exts[mode].toUpperCase(Locale.ROOT)
    +"\n实际大小："+outputs.fileSize(pending.length())+"（"+pending.length()+" 字节）";
  if(mode==0)text+="\n文件间隔："+new String[]{"空一行","换行","直接相连"}[option]+"\n文字标记："+new String[]{"UTF-8 纯文本","带 BOM","插入文件名"}[extra];
  if(mode==1)text+="\n页面："+new String[]{"A4 纵向","A4 横向","按图比例"}[option]+"，共 "+files.size()+" 页\n页边距："+(18*extra)+" pt"+(extra>0?"（短页自动缩小）":"");
  if(mode==2)text+="\n压缩级别："+new int[]{6,1,9}[option]+"\n目录："+new String[]{"根目录","逐项分目录","统一子目录"}[extra];
  if(mode==3)text+="\n排列方向："+(option==0?"纵向":"横向")+"\n基准尺寸："+new int[]{1080,720,1440}[extra]+" px";
  if(mode>=3&&mode<=6){
   BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
   BitmapFactory.decodeFile(pending.getPath(),o);
   if(o.outWidth>0)text+="\n输出尺寸："+o.outWidth+" × "+o.outHeight+" px";
  }
  if(mode>=4&&mode<=9){
   text+="\n图像格式："+exts[mode>=7?mode-3:mode].toUpperCase(Locale.ROOT);
   if(mode!=5&&mode!=8)text+="\n编码质量："+new int[]{85,95,65}[option]+"%";
   text+="\n长边上限："+new int[]{2048,1280,720}[extra]+" px";
   if(edit%4!=0)text+="\n顺时针旋转："+(edit%4)*90+"°";
   text+=new String[]{"","\n水平镜像","\n垂直镜像"}[edit/4%3];
   text+=new String[]{"","\n灰度","\n鲜艳","\n负片"}[edit/12];
  }
  if(mode==10)text+="\n页面格式：PNG，长边 "+new int[]{2048,1280,720}[extra]+" px";
  if(mode==13)text+="\n页面长边："+new int[]{1600,2304,1024}[option]+" px\n已将 PDF 页面转成图片，不保留文字搜索和链接。";
  if(mode==14||mode==15)text+="\n已提取正文，未保留图片和原版式。";
  if(mode==15||mode==16)text+="\n重排字号："+new int[]{12,16,10}[option]+" pt";
  if(mediaSummary!=null)text+="\n"+mediaSummary;
  if(mode==24)text+="\n音频格式：16 位 PCM";
  if(mode==11||mode==25)text+="\n音频格式：AAC，保留原始编码";
  if(mode==12)text+="\n已移除音频轨道。";
  if(mode==26)text+="\n按所选顺序拼接，保留原始编码。";
  if(mode>=18&&mode<=23||mode==27)text+="\n文本编码：UTF-8";
  if(mode==18)text+="\n数据来源："+(option==1?"TSV":"CSV")+"，二维字符串数组";
  return text;
 }
 void review(){
  stage=Stage.REVIEW;
  AlertDialog.Builder builder=new AlertDialog.Builder(host).setTitle("核对导出详情").setMessage(details()+"\n\n请选择新的保存位置。取消会清除临时结果。")
   .setPositiveButton("选择保存位置",(d,v)->saveAs()).setNegativeButton("取消",(d,v)->clear())
   .setOnCancelListener(d->clear());
  boolean audio=types[mode].startsWith("audio/"),video=types[mode].startsWith("video/");
  if(audio||video)builder.setNeutralButton(audio?"试听":"预览",(d,v)->{
   if(!hasResult()){clear();note("临时结果已失效，请重新转换。");return;}
   preview=new MediaPreview(this,video);preview.show();
  });
  reviewDialog=builder.show();
 }
 InputStream open(Uri uri)throws IOException{
  InputStream in=host.getContentResolver().openInputStream(uri);
  if(in==null)throw new IOException();return in;
 }
 long copy(InputStream in,OutputStream out)throws IOException{
  long written=0;
  byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(cancelled)throw new InterruptedIOException();out.write(b,0,n);written+=n;if(stage!=Stage.SAVING&&written%(1024*1024)<n)report(0,0);}
  return written;
 }
 void text(OutputStream out)throws IOException{
  Writer w=new OutputStreamWriter(out,StandardCharsets.UTF_8);
  char[] b=new char[8192];
  for(int i=0;i<files.size();i++){
   report(i+1,files.size());if(extra==1&&i==0)w.write(0xfeff);
   if(i>0)w.write(option==1?"\n":option==2?"":"\n\n");
   if(extra==2)w.write(labels.get(i)+System.lineSeparator());
   try(Reader r=new InputStreamReader(open(files.get(i)),StandardCharsets.UTF_8.newDecoder())){
    int first=r.read();if(first!=-1&&first!=0xfeff)w.write(first);
    int n;while((n=r.read(b))!=-1){report(0,0);w.write(b,0,n);}
   }
  }
  w.flush();
 }
 void archive(OutputStream out)throws IOException{
  try(ZipOutputStream z=new ZipOutputStream(out)){
   z.setLevel(new int[]{6,1,9}[option]);
   int i=0;
   for(Uri u:files){
    report(i+1,files.size());
    String label=labels.get(i);
    String folder=extra==1?String.format(Locale.ROOT,"%03d/",i+1):extra==2?"files/":"";
    z.putNextEntry(new ZipEntry(folder+String.format(Locale.ROOT,"%03d_%s",i+1,label)));i++;
    try(InputStream in=open(u)){copy(in,z);}z.closeEntry();
   }
  }
 }
 Bitmap part(Uri u)throws IOException{return decode(u,2048);}
 Bitmap decode(Uri u,int cap)throws IOException{
  if(android.os.Build.VERSION.SDK_INT>=28){
   return ImageDecoder.decodeBitmap(ImageDecoder.createSource(host.getContentResolver(),u),(d,info,s)->{
    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
    int w=info.getSize().getWidth(),h=info.getSize().getHeight();
    int edge=Math.max(w,h);
    if(edge>cap){
     float factor=(float)cap/edge;
     d.setTargetSize(Math.max(1,Math.round(w*factor)),Math.max(1,Math.round(h*factor)));
    }
   });
  }
  BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
  try(InputStream in=open(u)){BitmapFactory.decodeStream(in,null,o);}
  int edge=Math.max(o.outWidth,o.outHeight);
  // On Android 8, subsample without undershooting and scale the remainder
  // during decoding. Both density values are just a ratio, not display DPI.
  o.inSampleSize=Integer.highestOneBit(Math.max(1,edge/cap));
  o.inJustDecodeBounds=false;
  if(edge>cap){o.inDensity=edge;o.inTargetDensity=cap*o.inSampleSize;o.inScaled=true;}
  Bitmap raw;
  try(InputStream in=open(u)){raw=BitmapFactory.decodeStream(in,null,o);}
  if(raw==null)throw new IOException();
  raw.setDensity(Bitmap.DENSITY_NONE);
  int orientation=1;
  try(InputStream in=open(u)){
   android.media.ExifInterface exif=new android.media.ExifInterface(in);
   orientation=exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1);
  }catch(IOException ignored){}
  Matrix matrix=new Matrix();
  switch(orientation){
   case 2:matrix.setScale(-1,1);break;
   case 3:matrix.setRotate(180);break;
   case 4:matrix.setScale(1,-1);break;
   case 5:matrix.setRotate(90);matrix.postScale(-1,1);break;
   case 6:matrix.setRotate(90);break;
   case 7:matrix.setRotate(90);matrix.postScale(1,-1);break;
   case 8:matrix.setRotate(-90);break;
   default:return raw;
  }
  Bitmap upright=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),matrix,true);
  if(raw!=upright)raw.recycle();
  return upright;
 }
 void batchImages(OutputStream out)throws IOException{
  try(ZipOutputStream zip=new ZipOutputStream(out)){
   zip.setLevel(0);
   for(int i=0;i<files.size();i++){
    report(i+1,files.size());
    zip.putNextEntry(new ZipEntry(String.format(Locale.ROOT,"image-%04d.%s",i+1,exts[mode-3])));
    convertImage(zip,i,mode-3);zip.closeEntry();
   }
  }
 }
 void convertImage(OutputStream out,int index,int mode)throws IOException{
  int limit=new int[]{2048,1280,720}[extra];
  Bitmap src=decode(files.get(index),limit);
  try{
   float factor=Math.min(1f,(float)limit/Math.max(src.getWidth(),src.getHeight()));
   int w=Math.max(1,Math.round(src.getWidth()*factor)),h=Math.max(1,Math.round(src.getHeight()*factor));
   int quarter=edit%4,flip=(edit/4)%3,tone=edit/12;
   Bitmap dst=Bitmap.createBitmap(quarter%2==0?w:h,quarter%2==0?h:w,Bitmap.Config.ARGB_8888);
   try{
    Canvas canvas=new Canvas(dst);
    if(mode==4)canvas.drawColor(Color.WHITE);
    canvas.translate(dst.getWidth()/2f,dst.getHeight()/2f);
    canvas.scale(flip==1?-1:1,flip==2?-1:1);
    canvas.rotate(quarter*90f);
    Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    if(tone!=0){
     ColorMatrix cm=new ColorMatrix();
     if(tone==3)cm.set(new float[]{-1,0,0,0,255,0,-1,0,0,255,0,0,-1,0,255,0,0,0,1,0});
     else cm.setSaturation(tone==1?0f:1.35f);
     paint.setColorFilter(new ColorMatrixColorFilter(cm));
    }
    canvas.drawBitmap(src,null,new RectF(-w/2f,-h/2f,w/2f,h/2f),paint);
    Bitmap.CompressFormat format=mode==4?Bitmap.CompressFormat.JPEG:mode==5?Bitmap.CompressFormat.PNG:
     android.os.Build.VERSION.SDK_INT>=30?Bitmap.CompressFormat.WEBP_LOSSY:Bitmap.CompressFormat.WEBP;
    if(!dst.compress(format,new int[]{85,95,65}[option],out))throw new IOException();
   }finally{dst.recycle();}
  }finally{src.recycle();}
 }
 void stitch(OutputStream out)throws IOException{
  boolean vertical=option==0;
  int cross=new int[]{1080,720,1440}[extra];

  double ratio=0;
  for(int i=0;i<files.size();i++){
   report(i+1,files.size());
   Bitmap b=part(files.get(i));
   int small=vertical?b.getWidth():b.getHeight(),large=vertical?b.getHeight():b.getWidth();
   ratio+=(double)large/small;b.recycle();
  }
  cross=Math.min(cross,(int)Math.min(16000/ratio,Math.sqrt(10000000/ratio)));
  if(cross<1)throw new IOException();
  int length=(int)Math.ceil(cross*ratio)+files.size();
  Bitmap result=Bitmap.createBitmap(vertical?cross:length,vertical?length:cross,Bitmap.Config.ARGB_8888);
  try{
   Canvas c=new Canvas(result);Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);int pos=0;
   int index=0;
   for(Uri u:files){
    report(++index,files.size());
    Bitmap b=part(u);
    int span=Math.max(1,Math.round(cross*(vertical?(float)b.getHeight()/b.getWidth():(float)b.getWidth()/b.getHeight())));
    if(pos+span>length)throw new IOException();
    c.drawBitmap(b,null,vertical?new Rect(0,pos,cross,pos+span):new Rect(pos,0,pos+span,cross),paint);
    pos+=span;b.recycle();
   }
   Bitmap trimmed=Bitmap.createBitmap(result,0,0,vertical?cross:pos,vertical?pos:cross);
   if(!trimmed.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();
   if(trimmed!=result)trimmed.recycle();
  }finally{result.recycle();}
 }
 void images(OutputStream out)throws IOException{
  PdfDocument pdf=new PdfDocument();try{
   int i=0;
   for(Uri u:files){
    report(i+1,files.size());
    Bitmap b=decode(u,2600);
    int w=option==1?842:595,h=option==1?595:842;
    if(option==2){w=595;h=Math.max(1,Math.round(595f*b.getHeight()/b.getWidth()));}
    PdfDocument.Page page=pdf.startPage(new PdfDocument.PageInfo.Builder(w,h,++i).create());
    Canvas c=page.getCanvas();c.drawColor(Color.WHITE);
    float margin=Math.min(Math.min(w,h)/4f,extra*18f);float scale=Math.min((w-2*margin)/b.getWidth(),(h-2*margin)/b.getHeight());
    float x=(w-b.getWidth()*scale)/2,y=(h-b.getHeight()*scale)/2;
    c.drawBitmap(b,null,new RectF(x,y,w-x,h-y),new Paint(Paint.FILTER_BITMAP_FLAG));
    pdf.finishPage(page);b.recycle();
   }
   pdf.writeTo(out);}finally{pdf.close();
  }
 }
}
