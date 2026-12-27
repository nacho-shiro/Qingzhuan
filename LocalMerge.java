package app.qingzhuan.preview;
import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.nio.charset.*;

final class LocalMerge {
 final Activity host;
 final ArrayList<Uri> files=new ArrayList<>();
 final ArrayList<String> labels=new ArrayList<>();
 final String[] exts={"txt","pdf","zip","png","jpg","png","webp","zip","zip","zip","zip","m4a","mp4","pdf","txt","pdf","pdf","docx","json","csv","tsv","csv","vtt","txt","wav","m4a","mp4","srt"}, types={"text/plain","application/pdf","application/zip","image/png","image/jpeg","image/png","image/webp","application/zip","application/zip","application/zip","application/zip","audio/mp4","video/mp4","application/pdf","text/plain","application/pdf","application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/json","text/csv","text/tab-separated-values","text/csv","text/vtt","text/plain","audio/wav","audio/mp4","video/mp4","application/x-subrip"};
 int mode=-1,option,extra,edit;
 void save(android.os.Bundle state){
  if(mode<0)return;
  state.putIntArray("task",new int[]{mode,option,extra});
  state.putInt("edit",edit);
  if(files.size()<=100)state.putParcelableArrayList("picked",new ArrayList<>(files));
  else state.putBoolean("overflow",true);
  if(pending!=null&&progress==null)state.putString("ready",pending.getName());
 }
 void restore(android.os.Bundle state){
  int[] task=state.getIntArray("task");
  if(task==null||task.length!=3||state.getBoolean("overflow"))return;
  mode=task[0];option=task[1];extra=task[2];
  edit=state.getInt("edit");
  ArrayList<Uri> picked=state.getParcelableArrayList("picked");
  if(picked!=null)for(Uri u:picked){files.add(u);labels.add(label(u));}
  String name=state.getString("ready");
  if(name!=null&&name.matches("merge-[0-9]+[.]tmp")){
   File file=new File(host.getCacheDir(),name);
   if(file.isFile()&&file.length()>0){pending=file;busy=true;}
  }
 }
 File pending;
 boolean busy;
 final Outputs outputs;
 volatile boolean cancelled;
 ProgressDialog progress;
 LocalMerge(Activity a){
  host=a;outputs=new Outputs(a);
  File[] old=a.getCacheDir().listFiles((d,n)->n.startsWith("merge-")&&n.endsWith(".tmp"));
  if(old!=null)for(File f:old)if(System.currentTimeMillis()-f.lastModified()>86400000L)f.delete();
 }
 void report(int n,int total)throws IOException{
  if(cancelled||host.isDestroyed())throw new InterruptedIOException();
  if(host.getCacheDir().getUsableSpace()<16777216)throw new IOException();
  if(total>0)host.runOnUiThread(()->{if(progress!=null&&progress.isShowing())progress.setMessage("正在处理 "+n+" / "+total);});
 }
 void note(String s){Toast.makeText(host,s,Toast.LENGTH_LONG).show();}
 void begin(int m,int opt,int ex,int transform){
  if(busy){note("当前任务还未结束");return;}
  if(m<0||m>=exts.length||ex<0||ex>2||(m==3&&opt>1)||opt<0||opt>2)return;
  if(transform<0||transform>=48)return;
  mode=m;option=opt;extra=ex;edit=transform;files.clear();labels.clear();
  pick();
 }
 boolean requiresOrder(){return mode<4||mode==13||mode==25||mode==26;}
 void pick(){
  Intent it=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
   .setType(mode==10||mode==13?"application/pdf":mode==26?"video/*":mode>=14?"*/*":mode>=11?"video/*":mode==0?"text/*":(mode==1||mode>=3)?"image/*":"*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,requiresOrder()||(mode>=7&&mode<=9));
  try{host.startActivityForResult(it,81);}catch(Exception ex){note("系统文件选择器不可用");}
 }
 String label(Uri u){
  try(Cursor c=host.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
   if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)return c.getString(0).replace('/','_').replace((char)92,'_');
  }catch(Exception ignored){}
  return "file-"+files.size();
 }
 void result(int req,int code,Intent data){
  if(mode<0){note("任务已中断，请重新选择文件");return;}
  if(req==81){
   if(code!=Activity.RESULT_OK&&files.isEmpty())return;
   if(code==Activity.RESULT_OK&&data!=null){
    ClipData d=data.getClipData();
    for(int n=0;n<(d==null?1:d.getItemCount());n++){
     Uri u=d==null?data.getData():d.getItemAt(n).getUri();
     if(u!=null&&"content".equals(u.getScheme())&&!files.contains(u)){files.add(u);labels.add(label(u));}
    }
   }
   if(!files.isEmpty()){if(requiresOrder()||mode>=7&&mode<=9)order();else work(null);}
  }else if(req==82){
   if(pending==null&&code==Activity.RESULT_OK)note("临时文件不可用，请重新处理并检查输出位置");
   if(pending==null||code!=Activity.RESULT_OK||data==null||data.getData()==null){
    clear();return;
   }
   Uri dest=data.getData();
   if(!"content".equals(dest.getScheme())||files.contains(dest)){note("请选择新的输出文件");saveAs();return;}
   work(dest);
  }
 }
 void order(){
  String[] lines=new String[labels.size()];
  for(int i=0;i<lines.length;i++)lines[i]=(i+1)+"   "+labels.get(i);
  boolean batch=mode>=7&&mode<=9;
  AlertDialog dlg=new AlertDialog.Builder(host).setTitle("处理顺序 · 点按文件可调整")
    .setItems(lines,(d,i)->new AlertDialog.Builder(host).setTitle(labels.get(i)).setItems(new String[]{"上移","下移","移除"},(a,x)->{
      int j=i+(x==0?-1:1);
      if(x==2){labels.remove(i);files.remove(i);}
      else if(j>=0&&j<files.size()){Collections.swap(files,i,j);Collections.swap(labels,i,j);}
      if(!files.isEmpty())order();
    }).setOnCancelListener(a->order()).show())
    .setPositiveButton(batch?"批量转换":"合并为 "+exts[mode].toUpperCase(Locale.ROOT),(d,i)->work(null))
    .setNegativeButton("取消",null).setNeutralButton("继续添加",(d,i)->pick()).create();
  dlg.show();dlg.getButton(-1).setEnabled(files.size()>=(batch?1:2));
 }
 void clear(){if(pending!=null)pending.delete();pending=null;busy=false;progress=null;}
 void saveAs(){
  try{host.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
      .setType(types[mode]).putExtra(Intent.EXTRA_TITLE,(mode>=7?"轻转导出.":mode>=4?"轻转图片.":"轻转合并.")+exts[mode]),82);}
  catch(Exception e){clear();note("无法打开保存位置");}
 }
 void work(Uri dest){
  busy=true;cancelled=false;
  ProgressDialog dialog=new ProgressDialog(host);dialog.setTitle("轻转");dialog.setMessage(dest==null?"正在本机处理…":"正在保存…");dialog.setIndeterminate(true);dialog.setCancelable(false);
  progress=dialog;
  if(dest==null)dialog.setButton(DialogInterface.BUTTON_NEGATIVE,"取消处理",(d,i)->cancelled=true);
  dialog.show();
  new Thread(()->{
   String error=null;
   try{
    if(dest==null){
     pending=File.createTempFile("merge-",".tmp",host.getCacheDir());
     report(0,0);
     if(mode==24)Streams.wav(this,pending);
     else if(mode==25||mode==26)Streams.join(this,pending,mode==26);
     else if(mode>=11&&mode<=12)MediaTools.extract(host.getContentResolver(),files.get(0),pending,mode==11,this::report);
     else try(OutputStream out=new BufferedOutputStream(new FileOutputStream(pending))){
      if(mode>=13)Documents.convert(this,out);
      else if(mode==10)MediaTools.pages(host.getContentResolver(),files.get(0),out,new int[]{2048,1280,720}[extra],this::report);
      else if(mode>=7)batchImages(out);
      else if(mode>=4)convertImage(out,0,mode);else if(mode==0)text(out);else if(mode==1)images(out);else if(mode==3)stitch(out);else archive(out);
     }
    }else try(InputStream in=new FileInputStream(pending);OutputStream out=host.getContentResolver().openOutputStream(dest,"wt")){copy(in,out);}
   }catch(Exception|OutOfMemoryError e){error=dest==null?"处理失败，请检查格式、文件大小和可用空间。"+(mode==0?"文本需为 UTF-8。":""):"写入失败，请检查目标位置和剩余空间。";}
   final String problem=error;
   host.runOnUiThread(()->{
    if(host.isDestroyed()){clear();return;}
    dialog.dismiss();
    progress=null;
    if(cancelled){clear();note("处理已取消");return;}
    if(problem!=null&&dest!=null&&pending!=null&&pending.isFile()){
     new AlertDialog.Builder(host).setMessage("保存失败，请检查原位置是否有不完整的文件。可以另存到其他目录，无需重新转换。")
      .setNegativeButton("放弃",(d,v)->clear()).setPositiveButton("另存为",(d,v)->saveAs()).setOnCancelListener(d->clear()).show();
     return;
    }
    if(problem!=null){clear();new AlertDialog.Builder(host).setMessage((mode==11||mode==12||mode>=24&&mode<=26)&&dest==null?"无法处理所选轨道。请检查编码、尺寸和采样率是否兼容。":problem).setNegativeButton("关闭",null).setPositiveButton("重试",(d,v)->work(null)).show();return;}
    if(dest!=null){outputs.add(dest,label(dest),types[mode],pending.length());clear();note("已保存，可从本地导出记录打开或分享");return;}
    if(pending==null||pending.length()==0){clear();note("没有生成可保存的内容");return;}
    String details="源文件："+files.size()+" 份\n输出格式："+exts[mode].toUpperCase(Locale.ROOT)
     +"\n实际大小："+android.text.format.Formatter.formatFileSize(host,pending.length());
    if(mode>=4&&mode<=6){
     BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
     BitmapFactory.decodeFile(pending.getPath(),o);
     details+="\n输出尺寸："+o.outWidth+" × "+o.outHeight+" px";
    }
    new AlertDialog.Builder(host).setTitle("核对导出详情").setMessage(details+"\n\n请选择新的保存位置。取消会清除临时结果。")
      .setPositiveButton("选择保存位置",(d,v)->saveAs()).setNegativeButton("取消",(d,v)->clear())
      .setOnCancelListener(d->clear()).show();
   });
  }).start();
 }
 InputStream open(Uri uri)throws IOException{
  InputStream in=host.getContentResolver().openInputStream(uri);
  if(in==null)throw new IOException();return in;
 }
 void copy(InputStream in,OutputStream out)throws IOException{
  byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(cancelled)throw new InterruptedIOException();out.write(b,0,n);}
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
    int n;while((n=r.read(b))!=-1)w.write(b,0,n);
   }
  }
  w.flush();
 }
 void archive(OutputStream out)throws IOException{
  try(ZipOutputStream z=new ZipOutputStream(out)){
   z.setLevel(new int[]{6,1,9}[option]);
   int i=0;
   for(Uri u:files){
    report(0,0);
    String label=labels.get(i);
    String folder=extra==1?String.format(Locale.ROOT,"%03d/",i+1):extra==2?"files/":"";
    z.putNextEntry(new ZipEntry(folder+String.format(Locale.ROOT,"%03d_%s",i+1,label)));i++;
    try(InputStream in=open(u)){copy(in,z);}z.closeEntry();
   }
  }
 }
 Bitmap part(Uri u)throws IOException{
  BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
  try(InputStream in=open(u)){BitmapFactory.decodeStream(in,null,o);}
  int sample=1;
  while(Math.max(o.outWidth,o.outHeight)/sample>2048)sample*=2;
  o.inSampleSize=sample;o.inJustDecodeBounds=false;
  if(android.os.Build.VERSION.SDK_INT>=28){
   final int n=sample;
   return ImageDecoder.decodeBitmap(ImageDecoder.createSource(host.getContentResolver(),u),(d,info,s)->{d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);d.setTargetSampleSize(n);});
  }
  try(InputStream in=open(u)){Bitmap b=BitmapFactory.decodeStream(in,null,o);if(b==null)throw new IOException();return b;}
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
  Bitmap src=part(files.get(index));
  try{
   int limit=new int[]{2048,1280,720}[extra];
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
   for(Uri u:files){
    report(0,0);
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
    report(0,0);
    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
    try(InputStream in=open(u)){BitmapFactory.decodeStream(in,null,o);}
    o.inJustDecodeBounds=false;o.inSampleSize=1;
    while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>2600)o.inSampleSize*=2;
    Bitmap b;
    if(android.os.Build.VERSION.SDK_INT>=28){
     int sample=o.inSampleSize;
     b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(host.getContentResolver(),u),(d,info,s)->{d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);d.setTargetSampleSize(sample);});
    }else try(InputStream in=open(u)){b=BitmapFactory.decodeStream(in,null,o);}
    if(b==null)throw new IOException();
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
