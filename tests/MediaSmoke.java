package app.qingzhuan;

import android.os.Bundle;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.zip.*;
import org.json.JSONException;
import org.json.JSONObject;

import static app.qingzhuan.MediaOptions.*;
import static app.qingzhuan.Smoke.check;

/** Synthetic files only. Outputs go through the exact production dispatcher. */
final class MediaSmoke {
 final Smoke.Exports suite;
 final LocalMerge m;
 final File collect;
 MediaSmoke(Smoke.Exports suite,File collect){this.suite=suite;m=suite.m;this.collect=collect;}

 private File sample(String name,File file)throws IOException{
  if(collect!=null)Files.copy(file.toPath(),new File(collect,name).toPath(),StandardCopyOption.REPLACE_EXISTING);
  return file;
 }

 private File export(int mode,String json,File... files)throws Exception{
  m.configureMedia(new MediaOptions(mode,json));
  try{
   File out=suite.export(mode,files);
   check(m.mediaSummary!=null&&!m.mediaSummary.isEmpty());
   return out;
  }catch(Throwable e){throw new AssertionError("Media export "+mode+" "+json,e);}
 }
 private MediaExport.Probe probe(File f)throws Exception{return MediaExport.probe(f,1,true);}
 private void validate(String settings,int mode)throws Exception{
  try{new MediaOptions(mode,settings);throw new AssertionError("Bad parameters accepted "+settings);}
  catch(JSONException expected){}
 }
 // Count the time slots recorded by the muxer, including any empty frames.
 // These small fixtures all use the ordinary RIFF / AVI / LIST hdrl header.
 private void aviFrames(File file,int expected)throws IOException{
  try(RandomAccessFile f=new RandomAccessFile(file,"r")){
   check(f.readInt()==0x52494646); // RIFF
   f.seek(8);
   check(f.readInt()==0x41564920&&f.readInt()==0x4c495354); // AVI, LIST
   f.seek(20);
   check(f.readInt()==0x6864726c&&f.readInt()==0x61766968); // hdrl, avih
   f.seek(48);
   int actual=Integer.reverseBytes(f.readInt());
   if(actual!=expected)throw new AssertionError("AVI header reports "+actual+" frame slots, expected "+expected);
  }
 }
 private void archive(File file,int count,String codec)throws Exception{
  boolean video=!codec.equals("flac");
  String ext=codec.equals("mpeg4")?"avi":video?"mp4":"flac";
  try(ZipInputStream in=new ZipInputStream(new FileInputStream(file))){
   for(int i=1;i<=count;i++){
    ZipEntry entry=in.getNextEntry();
    check(entry!=null&&entry.getName().equals(String.format(Locale.ROOT,(video?"video":"audio")+"-%03d."+ext,i)));
    File item=new File(suite.dir,"item-"+entry.getName());
    try(FileOutputStream os=new FileOutputStream(item)){m.copy(in,os);}
    MediaExport.Probe p=probe(item);
    check((video?p.videoCodec():p.audioCodec()).equals(codec));
    if(codec.equals("mpeg4"))aviFrames(item,15);
    in.closeEntry();
   }
   check(in.getNextEntry()==null);
  }
 }
 private void cancelHevc(File moving)throws Exception{
  // Pace the synthetic input to keep the encoder busy until the cancellation.
  String[] args={"-hide_banner","-loglevel","error","-nostdin","-re","-protocol_whitelist","file",
     "-i",moving.getAbsolutePath(),"-an","-c:v","libkvazaar","-b:v","600k","-f","null","-"};
  int[] steps={0};
  try{
   HevcEncoder.run(m.host,args,time->{if(time>=0&&++steps[0]==2)throw new InterruptedIOException();});
   throw new AssertionError("HEVC cancellation was ignored");
  }catch(InterruptedIOException expected){check(steps[0]==2);}
 }
 void run(File video,File moving)throws Exception{
  validate("{\"format\":\"mp4\"}",AUDIO);
  validate("{\"codec\":\"invalid\"}",VIDEO);
  validate("{\"startMs\":800,\"endMs\":400}",VIDEO);
  validate("{\"format\":\"webm\",\"sample\":44100}",VIDEO);
  validate("{\"format\":\"avi\",\"fps\":0}",VIDEO);
  validate("{\"format\":\"gif\",\"edge\":1920}",VIDEO);
  validate("{\"format\":\"apng\"}",JOIN_VIDEO);
  validate("{\"channels\":0}",JOIN_AUDIO);
  validate("{\"track\":5}",AUDIO);
  validate("{\"format\":\"opus\",\"channels\":1,\"aRate\":320}",AUDIO);
  validate("{\"format\":\"webm\",\"channels\":4,\"aRate\":320}",VIDEO);
  validate("{\"format\":\"mp3\",\"aRate\":-1}",AUDIO);
  validate("{\"level\":1,\"volume\":\"20\"}",AUDIO);
  File first=export(AUDIO,"{\"format\":\"mp3\",\"channels\":1,\"sample\":44100,\"aRate\":96}",video);
  sample("music.mp3",first);
  MediaExport.Probe mp=probe(first);
  check(mp.audioCodec().equals("mp3")&&mp.channels()==1&&mp.hz()==44100&&mp.picture==null&&mp.length>880&&mp.length<1300);
  File second=export(VIDEO,"{\"format\":\"mp4\",\"rotate\":90,\"fps\":15,\"sound\":0,\"vRate\":500}",video);
  sample("rotated.mp4",second);
  MediaExport.Probe rotated=probe(second);
  check(rotated.width()==90&&rotated.height()==160&&rotated.voice==null&&Math.abs(rotated.frameRate()-15)<.5);
  for(String name:new String[]{"m4a","aac","wav","flac","aiff","alac","ogg","opus","wma"}){
   String settings=new JSONObject().put("format",name).put("aRate",128).toString();
   MediaExport.Probe p=probe(sample("music-"+name+"."+(name.equals("alac")?"m4a":name),export(AUDIO,settings,video)));
   check(p.voice!=null&&p.picture==null&&p.channels()==2&&p.length>750&&p.length<1400);
  }
  for(String name:new String[]{"mp4","mov","mkv","webm","avi","gif","apng"}){
   String settings=new JSONObject().put("format",name).put("fps",12).put("vRate",350).toString();
   File clip=sample("short."+name,export(VIDEO,settings,video));
   MediaExport.Probe p=probe(clip);
   check(p.width()==160&&p.height()==90&&(p.voice==null)==(name.equals("gif")||name.equals("apng")));
   if(name.equals("avi"))aviFrames(clip,12);
  }
  for(String settings:new String[]{"{\"format\":\"mp4\",\"codec\":\"hevc\"}","{\"format\":\"webm\",\"codec\":\"vp8\"}"}){
   boolean hevc=settings.contains("hevc");
   MediaExport.Probe p=probe(sample(hevc?"hevc.mp4":"vp8.webm",export(VIDEO,settings,video)));
   check(p.audios==1&&p.length>850&&p.length<1300);
   if(hevc)check(p.width()==160&&p.height()==96);
  }
  File part=export(AUDIO,"{\"format\":\"wav\",\"sample\":16000,\"channels\":1,\"startMs\":100,\"endMs\":850,\"volume\":65,\"fadeIn\":100,\"fadeOut\":150,\"speed\":125}",video);
  MediaExport.Probe section=probe(part);
  check(section.hz()==16000&&section.channels()==1&&Math.abs(section.length-600)<80);
  archive(sample("audio.zip",export(AUDIO_BATCH,"{\"format\":\"flac\"}",video,first)),2,"flac");
  archive(sample("video.zip",export(VIDEO_BATCH,"{\"format\":\"mp4\",\"fps\":24}",video,second)),2,"h264");
  aviTiming(video,second,moving);
  cancelHevc(moving);
  File batch=export(VIDEO_BATCH,"{\"format\":\"mp4\",\"codec\":\"hevc\",\"fps\":24,\"vRate\":500}",video,second);
  archive(sample("hevc.zip",batch),2,"hevc");
  File joinedHevc=export(JOIN_VIDEO,"{\"format\":\"mkv\",\"codec\":\"hevc\",\"edge\":320,\"fps\":24,\"canvas\":1,\"vRate\":500}",video,second);
  MediaExport.Probe merged=probe(sample("combined-hevc.mkv",joinedHevc));
  check(merged.width()==184&&merged.height()==320&&merged.audios==1&&m.mediaSummary.contains("静音"));
  MediaExport.Probe joinedAudio=probe(sample("combined.wav",export(JOIN_AUDIO,"{\"format\":\"wav\",\"channels\":1}",part,first)));
  check(joinedAudio.channels()==1&&joinedAudio.hz()==48000&&Math.abs(joinedAudio.length-1600)<165);
  File joined=export(JOIN_VIDEO,"{\"edge\":320,\"fps\":24,\"canvas\":1,\"vRate\":500}",video,second);
  sample("combined.mp4",joined);
  MediaExport.Probe joinedVideo=probe(joined);
  check(joinedVideo.width()==180&&joinedVideo.height()==320&&joinedVideo.voice!=null&&Math.abs(joinedVideo.length-2000)<200);
  check(m.mediaSummary.contains("静音"));
  m.pending=File.createTempFile("merge-",".tmp",m.host.getCacheDir());
  try{
   try(InputStream in=new FileInputStream(joined);OutputStream out=new FileOutputStream(m.pending)){m.copy(in,out);}
   m.markReady();m.stage=LocalMerge.Stage.REVIEW;
   Bundle b=new Bundle();m.save(b);
   LocalMerge restore=new LocalMerge(m.host);restore.restore(b);
   check(restore.media.mode==JOIN_VIDEO&&restore.media.edge==320&&restore.mediaSummary.equals(m.mediaSummary)&&restore.details().contains("180 × 320"));
  }finally{m.clear();}
  editing(moving);
  for(String config:new String[]{"{\"startMs\":4000}","{\"track\":4}","{\"fadeIn\":5000}"}){
   m.configureMedia(new MediaOptions(AUDIO,config));m.mode=AUDIO;
   m.files.clear();m.files.add(android.net.Uri.fromFile(video));
   try{m.writeResult(new File(suite.dir,"wrong.tmp"));throw new AssertionError("Invalid range or track");}
   catch(MediaExport.Problem expected){}
  }
  m.clear();
  File[] leftovers=m.host.getCacheDir().listFiles((dir,name)->name.startsWith("media-")&&name.endsWith(".tmp"));
  check(leftovers!=null&&leftovers.length==0);
 }

 private void aviTiming(File video,File silent,File moving)throws Exception{
  File cut=export(VIDEO,"{\"format\":\"avi\",\"fps\":30,\"sample\":44100,\"edge\":320,\"startMs\":200,\"endMs\":2200}",moving);
  aviFrames(sample("trimmed.avi",cut),60);
  File muted=export(VIDEO,"{\"format\":\"avi\",\"fps\":30,\"sound\":0}",video);
  aviFrames(sample("muted.avi",muted),30);
  File joined=export(JOIN_VIDEO,"{\"format\":\"avi\",\"fps\":60,\"sample\":32000,\"edge\":320}",video,silent);
  aviFrames(sample("combined.avi",joined),120);
  File batch=export(VIDEO_BATCH,"{\"format\":\"avi\",\"fps\":15,\"sample\":44100}",video,silent);
  archive(sample("avi.zip",batch),2,"mpeg4");
 }

 private void editing(File moving)throws Exception{
  for(int channel:new int[]{3,4}){
   File f=export(AUDIO,new JSONObject().put("format","wav").put("channels",channel).put("sample",48000)
      .put("startMs",250).put("endMs",2250).put("volume",50).put("fadeIn",300).put("fadeOut",350).toString(),moving);
   MediaExport.Probe p=probe(f);
   check(p.hz()==48000&&p.channels()==1&&Math.abs(p.length-2000)<50);
   sample(channel==3?"left.wav":"right.wav",f);
  }
  File voice=export(AUDIO,"{\"format\":\"wav\",\"track\":2,\"depth\":24,\"sample\":0,\"channels\":0}",moving);
  check(probe(voice).audioCodec().equals("pcm_s24le"));
  sample("track2.wav",voice);
  File floating=export(AUDIO,"{\"format\":\"wav\",\"depth\":32,\"normalize\":1,\"sample\":96000}",moving);
  check(probe(floating).audioCodec().equals("pcm_f32le")&&probe(floating).hz()==96000);
  sample("float.wav",floating);
  File cut=export(VIDEO,"{\"format\":\"mp4\",\"fps\":20,\"edge\":320,\"startMs\":200,\"endMs\":2200,\"speed\":200,\"mirror\":1,\"effect\":1,\"vRate\":550,\"sample\":44100,\"aRate\":96}",moving);
  MediaExport.Probe p=probe(cut);
  check(p.width()==320&&p.height()==180&&Math.abs(p.frameRate()-20)<.6&&p.hz()==44100&&Math.abs(p.length-1000)<110);
  sample("edited.mp4",cut);
  for(String fmt:new String[]{"mov","mkv","mp4"}){
   String settings=new JSONObject().put("format",fmt).put("codec","hevc").put("vRate",900)
     .put("fps",fmt.equals("mov")?0:24).put("sound",fmt.equals("mkv")?1:0).put("edge",320).toString();
   File clip=export(VIDEO,settings,moving);
   MediaExport.Probe info=probe(clip);
   check(info.width()==320&&info.height()==184&&info.videoCodec().equals("hevc"));
   check(info.audios==(fmt.equals("mkv")?1:0)&&Math.abs(info.length-2400)<170);
   sample("moving-hevc."+fmt,clip);
  }
  for(String fmt:new String[]{"aiff","alac","flac"}){
   File f=export(AUDIO,new JSONObject().put("format",fmt).put("depth",24).put("sample",96000).toString(),moving);
   check(probe(f).hz()==96000);
   sample("lossless-"+fmt+"."+(fmt.equals("alac")?"m4a":fmt),f);
  }
  File fast=export(AUDIO,"{\"format\":\"mp3\",\"sample\":32000,\"channels\":1,\"aRate\":64,\"normalize\":1}",moving);
  sample("voice.mp3",fast);
  for(int channels:new int[]{1,2}){
   String settings=new JSONObject().put("format","opus").put("channels",channels).put("aRate",channels==1?256:320).toString();
   MediaExport.Probe opus=probe(export(AUDIO,settings,moving));
   check(opus.channels()==channels&&opus.hz()==48000&&opus.audioCodec().equals("opus"));
  }
 }
}
