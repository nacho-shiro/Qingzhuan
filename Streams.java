package app.qingzhuan.preview;

import android.media.*;
import android.os.ParcelFileDescriptor;
import android.net.Uri;
import java.io.*;
import java.nio.*;
import java.util.*;

final class Streams {
 static MediaExtractor open(LocalMerge m,Uri u)throws IOException{
  MediaExtractor ex=new MediaExtractor();
  try(ParcelFileDescriptor fd=m.host.getContentResolver().openFileDescriptor(u,"r")){
   if(fd==null)throw new IOException();
   ex.setDataSource(fd.getFileDescriptor());return ex;
  }catch(IOException|RuntimeException e){ex.release();throw e;}
 }
 static int first(MediaExtractor ex,boolean audio)throws IOException{
  for(int i=0;i<ex.getTrackCount();i++)if(ex.getTrackFormat(i).getString("mime").startsWith(audio?"audio/":"video/"))return i;
  throw new IOException("Missing track");
 }
 static void wav(LocalMerge m,File dest)throws IOException{
  MediaExtractor ex=open(m,m.files.get(0));
  try(RandomAccessFile out=new RandomAccessFile(dest,"rw")){
   int index=first(ex,true);ex.selectTrack(index);
   MediaFormat fmt=ex.getTrackFormat(index);
   String mime=fmt.getString("mime");
   MediaCodec codec=MediaCodec.createDecoderByType(mime);
   try{
    codec.configure(fmt,null,null,0);codec.start();
    out.seek(44);
    MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    boolean sent=false;int hz=0,channels=0,idle=0;
    byte[] bytes=new byte[32768];
    while(true){
     m.report(0,0);
     if(++idle>1500)throw new IOException("Audio timeout");
     if(!sent){
      int k=codec.dequeueInputBuffer(10000);
      if(k>=0){
       ByteBuffer buffer=codec.getInputBuffer(k);buffer.clear();
       int n=ex.readSampleData(buffer,0);sent=n<0;
       codec.queueInputBuffer(k,0,Math.max(0,n),Math.max(0,ex.getSampleTime()),sent?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
       if(!sent)ex.advance();
      }
     }
     int slot=codec.dequeueOutputBuffer(info,10000);
     if(slot==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
      MediaFormat f=codec.getOutputFormat();
      if(f.containsKey("pcm-encoding")&&f.getInteger("pcm-encoding")!=AudioFormat.ENCODING_PCM_16BIT)throw new IOException();
      if(hz!=0&&(hz!=f.getInteger("sample-rate")||channels!=f.getInteger("channel-count")))throw new IOException();
      hz=f.getInteger("sample-rate");channels=f.getInteger("channel-count");
     }
     if(slot<0)continue;
     idle=0;
     if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
      ByteBuffer pcm=codec.getOutputBuffer(slot);pcm.position(info.offset);pcm.limit(info.offset+info.size);
      while(pcm.hasRemaining()){int n=Math.min(pcm.remaining(),bytes.length);pcm.get(bytes,0,n);out.write(bytes,0,n);}
     }
     codec.releaseOutputBuffer(slot,false);
     if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
    }
    long len=out.length()-44;
    if(len<=0||len>4294967259L||channels<1||channels>2||hz<1)throw new IOException();
    ByteBuffer head=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
    head.putInt(0x46464952).putInt((int)len+36).putInt(0x45564157).putInt(0x20746d66).putInt(16);
    head.putShort((short)1).putShort((short)channels).putInt(hz).putInt(hz*channels*2).putShort((short)(channels*2)).putShort((short)16);
    head.putInt(0x61746164).putInt((int)len);
    out.seek(0);out.write(head.array());
   }finally{codec.release();}
  }finally{ex.release();}
 }
 static void join(LocalMerge m,File dest,boolean video)throws IOException{
  MediaMuxer mux=new MediaMuxer(dest.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
  try{
   long offset=0;
   ByteBuffer buf=ByteBuffer.allocateDirect(video?16777216:1048576);
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
   Map<Integer,MediaFormat> formats=new HashMap<>();
   int[] tracks={-1,-1};
   boolean audio=true;
   for(int n=0;n<m.files.size();n++){
    m.report(n+1,m.files.size());
    MediaExtractor ex=open(m,m.files.get(n));
    try{
     int[] source={-1,-1};
     if(video)source[0]=first(ex,false);
     try{source[1]=first(ex,true);}catch(IOException e){if(!video)throw e;}
     if(n==0)audio=source[1]>=0;
     if(audio!=(source[1]>=0))throw new IOException();
     long duration=0;
     for(int t=0;t<2;t++){
      if(source[t]<0)continue;
      MediaFormat f=ex.getTrackFormat(source[t]);String mime=f.getString("mime");
      if(t==1?!"audio/mp4a-latm".equals(mime):!("video/avc".equals(mime)||"video/hevc".equals(mime)))throw new IOException();
      if(n==0){
       if(t==0&&f.containsKey("rotation-degrees"))mux.setOrientationHint(f.getInteger("rotation-degrees"));
       formats.put(t,f);tracks[t]=mux.addTrack(f);
      }else{
       MediaFormat ref=formats.get(t);
       if(!mime.equals(ref.getString("mime")))throw new IOException();
       for(String key:new String[]{"width","height","sample-rate","channel-count","rotation-degrees"})
        if((ref.containsKey(key)?ref.getInteger(key):0)!=(f.containsKey(key)?f.getInteger(key):0))throw new IOException();
       for(String key:new String[]{"csd-0","csd-1","csd-2"})
        if(!Objects.equals(ref.getByteBuffer(key),f.getByteBuffer(key)))throw new IOException();
      }
      if(f.containsKey("durationUs"))duration=Math.max(duration,f.getLong("durationUs"));
      ex.selectTrack(source[t]);
     }
     if(n==0)mux.start();
     long base=ex.getSampleTime();int samples=0;
     while(ex.getSampleTrackIndex()>=0){
      if(samples++%64==0)m.report(0,0);
      int track=ex.getSampleTrackIndex()==source[0]?0:1;
      buf.clear();int size=ex.readSampleData(buf,0);if(size<0)throw new IOException();
      long at=Math.max(0,ex.getSampleTime()-base);
      duration=Math.max(duration,at+1);
      info.set(0,size,offset+at,(ex.getSampleFlags()&1)!=0?1:0);
      mux.writeSampleData(tracks[track],buf,info);
      if(!ex.advance())break;
     }
     if(samples==0)throw new IOException();
     offset+=duration;
    }finally{ex.release();}
   }
   mux.stop();
  }finally{mux.release();}
 }
}
