package app.qingzhuan;

import java.util.*;
import org.json.*;

/** The WebView passes values, never native command fragments or file names. */
final class MediaOptions {
 static final int AUDIO=28, VIDEO=29, AUDIO_BATCH=30, VIDEO_BATCH=31, JOIN_AUDIO=32, JOIN_VIDEO=33;
 static boolean handles(int m){return m>=AUDIO&&m<=JOIN_VIDEO;}
 static boolean batch(int m){return m==AUDIO_BATCH||m==VIDEO_BATCH;}
 static boolean join(int m){return m==JOIN_AUDIO||m==JOIN_VIDEO;}
 static boolean video(int m){return m==VIDEO||m==VIDEO_BATCH||m==JOIN_VIDEO;}

 final int mode;
 final String json,format,codec;
 final boolean video,join,batch,animated,sound,fastStart,normalize;
 final int edge,fps,vRate,rotate,mirror,effect,canvas,loop,colors,track,aRate,sample,channels,
           depth,compression,volume,fadeIn,fadeOut,startMs,endMs,speed;
 private final JSONObject values;
 private static final String[] AUDIO_FORMATS={"mp3","m4a","wav","flac","opus","ogg","aac","aiff","alac","wma"};
 private static final String[] MOVIE_FORMATS={"mp4","mov","mkv","webm","avi","gif","apng"};

 MediaOptions(int mode,String raw)throws JSONException {
  if(!handles(mode)||raw==null||raw.length()>1800)throw new JSONException("Invalid media request");
  this.mode=mode;video=video(mode);join=join(mode);batch=batch(mode);
  values=new JSONObject(raw);json=values.toString();
  format=choice("format",video?"mp4":"mp3",video?MOVIE_FORMATS:AUDIO_FORMATS);
  animated=is("gif","apng");
  if(join&&animated)throw new JSONException("Choose a video format to merge");
  if(!video||animated)codec=format;
  else if(is("webm"))codec=choice("codec","vp9","vp9","vp8");
  else if(is("avi"))codec=choice("codec","mpeg4","mpeg4");
  else if(is("mkv"))codec=choice("codec","h264","h264","hevc","vp9");
  else codec=choice("codec","h264","h264","hevc");
  edge=pick("edge",animated?480:1280,0,240,320,480,640,720,960,1280,1920,2560,3840);
  fps=pick("fps",animated?12:30,0,6,8,10,12,15,20,24,25,30,48,50,60);
  if(animated&&(edge==0||edge>720||fps==0||fps>24))throw new JSONException("Animation dimensions");
  if(join&&video&&(edge==0||fps==0))throw new JSONException("Specify output size and frame rate");
  if(is("avi")&&fps==0)throw new JSONException("AVI requires a constant frame rate");
  vRate=number("vRate",3000,100,80000);
  rotate=pick("rotate",0,0,90,180,270);
  mirror=number("mirror",0,0,2);
  effect=number("effect",0,0,3);
  canvas=number("canvas",0,0,2);
  loop=pick("loop",0,0,1,3,5);
  colors=pick("colors",256,32,64,128,256);
  sound=!video||(!animated&&number("sound",1,0,1)==1);
  track=number("track",1,1,4);
  fastStart=number("fastStart",1,0,1)==1;
  aRate=pick("aRate",video?128:192,48,64,80,96,112,128,160,192,224,256,320);
  sample=pick("sample",is("mp3","wma")?44100:48000,0,16000,22050,24000,32000,44100,48000,88200,96000);
  channels=number("channels",2,0,4);
  depth=pick("depth",16,16,24,32);
  compression=number("compression",5,0,12);
  normalize=number("normalize",0,0,1)==1;
  volume=number("volume",100,0,200);
  fadeIn=number("fadeIn",0,0,30000);fadeOut=number("fadeOut",0,0,30000);
  startMs=number("startMs",0,0,604800000);endMs=number("endMs",0,0,604800000);
  speed=pick("speed",100,50,75,100,125,150,175,200);
  if(endMs!=0&&endMs<=startMs)throw new JSONException("End before start");
  if(join&&(startMs!=0||endMs!=0))throw new JSONException("Trim before merging");
  if(sound){
   if(join&&channels==0)throw new JSONException("Choose one output channel layout");
   if(sample==0&&!is("wav","flac","alac","aiff")||sample==0&&join)throw new JSONException("Unsupported source rate");
   if(is("webm","opus")&&sample!=48000)throw new JSONException("Opus uses 48 kHz");
   if(is("webm","opus")&&channels!=2&&aRate>256)throw new JSONException("Opus exceeds the mono bitrate limit");
   if(is("mp3","avi","wma")&&!(sample==32000||sample==44100||sample==48000))throw new JSONException("Unsupported audio rate");
   if(!lossless()&&sample>48000)throw new JSONException("High sample rate requires lossless output");
   if(!is("wav")&&depth==32)throw new JSONException("Float samples require WAV");
   if((is("wma","ogg")&&aRate>192)||(is("aac","m4a")&&sample<32000&&aRate>128))
    throw new JSONException("Bitrate is too high for this format");
  }
 }

 boolean is(String... items){for(String s:items)if(s.equals(format))return true;return false;}
 boolean lossless(){return is("wav","flac","alac","aiff");}
 private String choice(String key,String fallback,String... choices)throws JSONException{
  if(!values.has(key))return fallback;
  Object value=values.get(key);
  for(String s:choices)if(s.equals(value))return s;
  throw new JSONException("Invalid "+key);
 }
 private int number(String key,int fallback,int min,int max)throws JSONException{
  if(!values.has(key))return fallback;
  Object v=values.get(key);
  if(!(v instanceof Integer)||(Integer)v<min||(Integer)v>max)throw new JSONException("Invalid "+key);
  return (Integer)v;
 }
 private int pick(String key,int fallback,int... choices)throws JSONException{
  int n=number(key,fallback,0,Integer.MAX_VALUE);
  for(int v:choices)if(n==v)return n;
  throw new JSONException("Invalid "+key);
 }
 String extension(){return is("alac")?"m4a":format;}
 String mime(){
  if(batch)return "application/zip";
  switch(format){
   case "mp3":return "audio/mpeg";
   case "alac":case "m4a":return "audio/mp4";
   case "opus":return "audio/ogg";
   case "wma":return "audio/x-ms-wma";
   case "mov":return "video/quicktime";
   case "mkv":return "video/x-matroska";
   case "avi":return "video/x-msvideo";
   case "gif":case "apng":return "image/"+format;
   default:return (video?"video/":"audio/")+format;
  }
 }
 String muxer(){
  switch(format){
   case "alac":case "m4a":return "ipod";
   case "aac":return "adts";
   case "wma":return "asf";
   case "mkv":return "matroska";
   default:return format;
  }
 }
 String videoEncoder(){
  switch(codec){
   case "h264":return "libopenh264";
   case "hevc":return "libkvazaar";
   case "vp9":return "libvpx-vp9";
   case "vp8":return "libvpx";
   default:return codec;
  }
 }
 String audioEncoder(){
  switch(format){
   case "mp3":case "avi":return "libmp3lame";
   case "wav":return depth==32?"pcm_f32le":"pcm_s"+depth+"le";
   case "aiff":return "pcm_s"+depth+"be";
   case "flac":case "alac":return format;
   case "ogg":return "libvorbis";
   case "opus":case "webm":return "libopus";
   case "wma":return "wmav2";
   default:return "aac";
  }
 }
 static String seconds(long value){return String.format(Locale.ROOT,"%.3f",value/1000.0);}
 static String clock(long ms){
  return String.format(Locale.ROOT,"%02d:%02d:%02d.%03d",ms/3600000,ms/60000%60,ms/1000%60,ms%1000);
 }
 String description(){
  StringBuilder b=new StringBuilder();
  if(startMs!=0||endMs!=0)b.append("\n截取区间：").append(clock(startMs)).append(" – ").append(endMs==0?"末尾":clock(endMs));
  if(speed!=100)b.append("\n播放速度：").append(speed/100.0).append("×");
  if(video){
   if(animated)b.append("\n播放次数：").append(loop==0?"无限循环":String.valueOf(loop));
   else b.append("\n视频目标码率：").append(vRate).append(" kbps");
   if(rotate!=0)b.append("\n顺时针旋转：").append(rotate).append("°");
   if(mirror!=0)b.append(mirror==1?" · 水平镜像":" · 垂直镜像");
   if(effect!=0)b.append("\n画面：").append(new String[]{"原色","灰度","鲜艳","高对比"}[effect]);
   if(!sound&&!animated)b.append("\n声音：已移除");
  }
  if(sound){
   if(volume!=100||normalize)b.append("\n音量：").append(volume).append("%").append(normalize?" · 动态均衡":"");
   if(fadeIn>0||fadeOut>0)b.append("\n淡入 / 淡出：").append(seconds(fadeIn)).append(" / ").append(seconds(fadeOut)).append(" 秒");
  }
  return b.toString();
 }
}
