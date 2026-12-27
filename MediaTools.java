package app.qingzhuan;

import android.content.ContentResolver;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.media.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.zip.*;

final class MediaTools {
 interface Progress { void update(int done,int total) throws IOException; }

 static void pages(ContentResolver resolver,Uri file,OutputStream out,int limit,Progress progress)throws IOException{
  try(ParcelFileDescriptor fd=resolver.openFileDescriptor(file,"r")){
   if(fd==null)throw new IOException();
   try(PdfRenderer pdf=new PdfRenderer(fd);ZipOutputStream zip=new ZipOutputStream(out)){
    zip.setLevel(0);
    int count=pdf.getPageCount();
    if(count<1)throw new IOException();
    for(int i=0;i<count;i++){
     progress.update(i+1,count);
     try(PdfRenderer.Page p=pdf.openPage(i)){
      float scale=(float)limit/Math.max(p.getWidth(),p.getHeight());
      Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(p.getWidth()*scale)),Math.max(1,Math.round(p.getHeight()*scale)),Bitmap.Config.ARGB_8888);
      try{
       b.eraseColor(Color.WHITE);
       p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
       zip.putNextEntry(new ZipEntry(String.format(Locale.ROOT,"page-%04d.png",i+1)));
       if(!b.compress(Bitmap.CompressFormat.PNG,100,zip))throw new IOException();
       zip.closeEntry();
      }finally{b.recycle();}
     }
    }
   }
  }
 }

 // Copy compatible streams without decoding or re-encoding.
 static void extract(ContentResolver resolver,Uri file,File output,boolean audio,Progress progress)throws IOException{
  MediaExtractor ex=new MediaExtractor();
  try{
   try(ParcelFileDescriptor fd=resolver.openFileDescriptor(file,"r")){
    if(fd==null)throw new IOException();
    ex.setDataSource(fd.getFileDescriptor());
   }
   for(int i=0;i<ex.getTrackCount();i++){
    MediaFormat f=ex.getTrackFormat(i);
    String type=f.getString(MediaFormat.KEY_MIME);
    if(audio?!"audio/mp4a-latm".equals(type):!("video/avc".equals(type)||"video/hevc".equals(type)))continue;
    ex.selectTrack(i);
    MediaMuxer mux=new MediaMuxer(output.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
    try{
     if(!audio&&f.containsKey(MediaFormat.KEY_ROTATION))mux.setOrientationHint(f.getInteger(MediaFormat.KEY_ROTATION));
     int track=mux.addTrack(f);
     ByteBuffer data=ByteBuffer.allocateDirect(audio?1048576:16777216);
     MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
     mux.start();
     long start=ex.getSampleTime();
     // AAC priming may put the first valid sample before time zero.
     if(ex.getSampleTrackIndex()!=i)throw new IOException();
     int frames=0;
     do{
      // Some older extractors report one more advance at the end.
      if(ex.getSampleTrackIndex()<0)break;
      if(frames%64==0)progress.update(0,0);
      data.clear();
      int size=ex.readSampleData(data,0);
      if(size<0){
       if(frames>0&&ex.getSampleTime()<0)break;
       throw new IOException("Cannot read sample "+frames+" of "+type);
      }
      int flags=(ex.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)!=0?MediaCodec.BUFFER_FLAG_KEY_FRAME:0;
      info.set(0,size,Math.max(0,ex.getSampleTime()-start),flags);
      mux.writeSampleData(track,data,info);frames++;
     }while(ex.advance());
     if(frames==0)throw new IOException("Empty media track");
     mux.stop();return;
    }finally{mux.release();}
   }
   throw new IOException("No compatible stream");
  }finally{ex.release();}
 }
}
