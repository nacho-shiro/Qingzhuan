package app.qingzhuan.preview;

import android.app.*;
import android.net.Uri;
import android.os.Bundle;
import android.graphics.*;
import android.content.Intent;
import android.media.MediaExtractor;
import java.io.*;
import java.util.zip.*;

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
 public void onStart(){
  Bundle result=new Bundle();
  int status=Activity.RESULT_CANCELED;
  File dir=new File(getTargetContext().getCacheDir(),"smoke-"+System.nanoTime());
  try{
   check(dir.mkdir());
   Activity a=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
   LocalMerge m=new LocalMerge(a);
   for(int i=0;i<2;i++){
    File f=new File(dir,i+".png");
    Bitmap b=Bitmap.createBitmap(80,60,Bitmap.Config.ARGB_8888);b.eraseColor(i==0?Color.GREEN:Color.BLUE);
    try(FileOutputStream os=new FileOutputStream(f)){check(b.compress(Bitmap.CompressFormat.PNG,100,os));}
    m.files.add(Uri.fromFile(f));m.labels.add(f.getName());
   }
   ByteArrayOutputStream data=new ByteArrayOutputStream();
   for(int i=4;i<=6;i++){
    data.reset();m.convertImage(data,0,i);
    check(BitmapFactory.decodeByteArray(data.toByteArray(),0,data.size()).getWidth()==80);
   }
   m.mode=7;data.reset();m.batchImages(data);check(count(data.toByteArray())==2);
   data.reset();m.stitch(data);check(BitmapFactory.decodeByteArray(data.toByteArray(),0,data.size()).getHeight()==1620);
   File pdf=new File(dir,"book.pdf");
   try(FileOutputStream os=new FileOutputStream(pdf)){m.images(os);}
   data.reset();MediaTools.pages(a.getContentResolver(),Uri.fromFile(pdf),data,480,m::report);check(count(data.toByteArray())==2);
   data.reset();m.archive(data);check(count(data.toByteArray())==2);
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
   m.mode=4;m.option=1;m.extra=2;
   m.pending=File.createTempFile("merge-",".tmp",a.getCacheDir());
   try{
    try(FileOutputStream out=new FileOutputStream(m.pending)){out.write(1);}
    Bundle state=new Bundle();m.save(state);
    LocalMerge restored=new LocalMerge(a);restored.restore(state);
    check(restored.busy&&restored.pending.equals(m.pending)&&restored.mode==4&&restored.extra==2&&restored.files.size()==2);
    restored.clear();check(!m.pending.exists());
   }finally{m.clear();}
   m.cancelled=true;
   try{m.report(0,0);throw new AssertionError("cancel ignored");}catch(InterruptedIOException expected){}
   result.putString("tests","PASS images batch stitch pdf pages zip text audio video restore cancel");status=Activity.RESULT_OK;
  }catch(Throwable e){result.putString("failure",android.util.Log.getStackTraceString(e));}
  finally{File[] children=dir.listFiles();if(children!=null)for(File f:children)f.delete();dir.delete();finish(status,result);}
 }
}
