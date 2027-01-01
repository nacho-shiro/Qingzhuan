package app.qingzhuan;

import com.arthenica.ffmpegkit.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.*;
import org.json.*;
import static app.qingzhuan.MediaOptions.*;

/** Offline media engine. Only staged private files and enumerated codecs reach FFmpeg. */
final class MediaExport {
 private static final ReentrantLock ENGINE=new ReentrantLock();
 // Exclude playlists, manifests, concat scripts and external resource demuxers.
 private static final String FORMATS="mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,avi,asf,flv,mpeg,mpegts,ogg,rm,mxf,"+
    "mp3,aac,wav,w64,flac,aiff,amr,ac3,eac3,dts,caf,au,ape,wv,tta,dsf,mpc,mpc8,alac,loas,opus,oma";
 private static final String PROBE_FIELDS="format=format_name,duration,bit_rate:"+
    "stream=index,codec_type,codec_name,width,height,avg_frame_rate,r_frame_rate,bit_rate,duration,sample_rate,channels,bits_per_sample,bits_per_raw_sample,pix_fmt:"+
    "stream_disposition=attached_pic:stream_side_data=rotation";
 private final LocalMerge owner;
 private final MediaOptions opt;
 private final List<File> scratch=new ArrayList<>();
 private int current;
 private long lastUi;

 private MediaExport(LocalMerge owner){this.owner=owner;opt=owner.media;}
 static final class Problem extends IOException{
  Problem(String s){super(s);}
  Problem(String s,Throwable t){super(s,t);}
 }
 private static final class Args extends ArrayList<String>{
  Args plus(String... tokens){Collections.addAll(this,tokens);return this;}
  String[] array(){return toArray(new String[0]);}
 }

 static String run(LocalMerge owner,File output)throws Exception{
  if(owner.media==null||owner.mode!=owner.media.mode)throw new Problem("参数已失效，请返回转换设置重新选择。");
  if(!ENGINE.tryLock())throw new Problem("上一次音视频任务正在结束，请稍后重试。");
  MediaExport task=new MediaExport(owner);
  try{
   FFmpegKitConfig.setLogRedirectionStrategy(LogRedirectionStrategy.NEVER_PRINT_LOGS);
   FFmpegKitConfig.setSessionHistorySize(2);
   try{return task.convert(output);}
   finally{FFmpegKitConfig.clearSessions();}
  }catch(LinkageError e){
   throw new Problem("当前系统无法加载音视频组件，请确认安装了完整的 64 位版本。",e);
  }finally{
   for(File f:task.scratch)f.delete();
   ENGINE.unlock();
  }
 }

 private File temporary()throws IOException{
  File f=File.createTempFile("media-",".tmp",owner.host.getCacheDir());
  scratch.add(f);
  return f;
 }
 private void status(String msg,boolean force)throws IOException{
  owner.report(0,0);
  long t=android.os.SystemClock.elapsedRealtime();
  if(!force&&t-lastUi<300)return;
  lastUi=t;
  String prefix=(opt.batch||opt.join)&&current>0?"第 "+current+" / "+owner.files.size()+" 项\n":"";
  owner.mediaStatus(prefix+msg);
 }
 private File stage(int i)throws IOException{
  current=i+1;
  owner.report(current,owner.files.size());
  status("正在读取音视频…",true);
  File dest=temporary();
  try(InputStream in=owner.open(owner.files.get(i));OutputStream os=new BufferedOutputStream(new FileOutputStream(dest))){
   byte[] block=new byte[131072];
   long n=0;
   for(int len;(len=in.read(block))>=0;){
    owner.report(0,0);
    os.write(block,0,len);n+=len;
    if(len>0&&n%1048576<len)status("已读取 "+owner.outputs.fileSize(n),false);
   }
   if(n==0)throw new Problem("这个文件没有可读取的内容。");
  }
  return dest;
 }

 static final class Probe{
  final JSONObject picture,voice;
  final long length,videoLength,audioLength,bytes;
  final int videoIndex,audioIndex,audios;
  final String container;
  Probe(JSONObject root,File file,int wanted)throws JSONException{
   JSONObject fmt=root.optJSONObject("format");
   container=fmt==null?"":fmt.optString("format_name","");
   JSONArray streams=root.getJSONArray("streams");
   JSONObject v=null,a=null;
   int count=0;
   for(int i=0;i<streams.length();i++){
    JSONObject s=streams.getJSONObject(i);
    String type=s.optString("codec_type");
    JSONObject disp=s.optJSONObject("disposition");
    if(type.equals("video")&&v==null&&(disp==null||disp.optInt("attached_pic")==0))v=s;
    if(type.equals("audio")&&++count==wanted)a=s;
   }
   picture=v;voice=a;audios=count;
   videoIndex=v==null?-1:v.getInt("index");audioIndex=a==null?-1:a.getInt("index");
   bytes=file.length();
   long dur=duration(fmt),vd=duration(v),ad=duration(a);
   length=dur>0?dur:Math.max(vd,ad);
   videoLength=vd>0?vd:length;
   audioLength=ad>0?ad:length;
  }
  static long duration(JSONObject o){
   if(o==null)return 0;
   double sec=o.optDouble("duration",0);
   return sec>0&&sec<1e9?Math.round(sec*1000):0;
  }
  String videoCodec(){return picture==null?"":picture.optString("codec_name","");}
  String audioCodec(){return voice==null?"":voice.optString("codec_name","");}
  int width(){return picture==null?0:picture.optInt("width");}
  int height(){return picture==null?0:picture.optInt("height");}
  int channels(){return voice==null?0:voice.optInt("channels");}
  int hz(){return voice==null?0:voice.optInt("sample_rate");}
  double frameRate(){
   if(picture==null)return 0;
   for(String key:new String[]{"avg_frame_rate","r_frame_rate"}){
    String[] frac=picture.optString(key,"").split("/");
    try{
     if(frac.length==2&&Double.parseDouble(frac[1])>0){
      double r=Double.parseDouble(frac[0])/Double.parseDouble(frac[1]);
      if(r>0&&r<1000)return r;
     }
    }catch(NumberFormatException ignored){}
   }
   return 0;
  }
  String compact(){
   List<String> parts=new ArrayList<>();
   if(picture!=null){
    String name=videoCodec().toUpperCase(Locale.ROOT);
    if(name.equals("H264"))name="H.264";
    if(name.equals("HEVC"))name="H.265";
    parts.add(name+" "+width()+" × "+height()+" px"+(frameRate()>0?String.format(Locale.ROOT," · %.2f fps",frameRate()):""));
   }
   if(voice!=null){
    String name=audioCodec().toUpperCase(Locale.ROOT);
    int bits=voice.optInt("bits_per_raw_sample",voice.optInt("bits_per_sample",0));
    if(name.startsWith("PCM_"))name=name.contains("F32")?"PCM 浮点":"PCM";
    parts.add(name+" · "+hz()+" Hz · "+channels()+" 声道"+(bits>0?" · "+bits+" bit":""));
   }
   return String.join("\n",parts);
  }
  String report(){
   return compact()+(length>0?"\n时长："+clock(length)+" · 平均 "+Math.round(bytes*8.0/length)+" kbps":"");
  }
 }

 static Probe probe(File file,int track,boolean result)throws IOException{
  Args args=new Args().plus("-v","error","-hide_banner","-protocol_whitelist","file",
   "-format_whitelist",FORMATS+(result?",gif,apng":""),"-analyzeduration","8000000","-probesize","8388608",
   "-of","json","-show_entries",PROBE_FIELDS,"-i",file.getAbsolutePath());
  FFprobeSession session=FFprobeSession.create(args.array(),null,null,LogRedirectionStrategy.NEVER_PRINT_LOGS);
  FFmpegKitConfig.ffprobeExecute(session);
  StringBuilder text=new StringBuilder();
  for(Log line:session.getAllLogs(3000))if(line.getLevel()==Level.AV_LOG_STDERR)text.append(line.getMessage());
  if(ReturnCode.isSuccess(session.getReturnCode())){
   try{
    return new Probe(new JSONObject(text.toString()),file,track);
   }catch(JSONException error){throw new Problem("未能读取媒体参数，请重试。",error);}
  }
  throw new Problem(result?"未能重新读取转码结果，请更换格式后重试。":"未识别到可读取的音视频。请使用已下载的完整媒体文件，不支持播放列表和受保护内容。");
 }

 private Probe inspect(File file)throws IOException{
  status("正在分析轨道…",true);
  Probe in=probe(file,opt.track,false);
  if(opt.video&&in.picture==null)throw new Problem("没有可转换的视频画面。音频文件请使用「音频转换」。");
  if(opt.sound&&in.voice==null&&(!opt.video||in.audios>0))
   throw new Problem(in.audios==0?"没有可用的音轨，请换一个有声音的文件。":"文件含 "+in.audios+" 条音轨，无法读取第 "+opt.track+" 条。");
  if(opt.video&&(in.width()<1||in.height()<1||in.width()>8192||in.height()>8192||(long)in.width()*in.height()>36000000))
   throw new Problem("视频尺寸异常或超出本机处理范围，请使用 8K 以内的素材。");
  if(opt.video&&!opt.join&&opt.edge==0&&Math.max(in.width(),in.height())>4096)
   throw new Problem("原始长边超过 4096 像素，请在画面设置里选择长边上限。");
  if(opt.sound&&opt.channels==4&&in.voice!=null&&in.channels()==1)
   throw new Problem("源文件只有一个声道，无法单独提取右声道。请改用单声道或立体声。");
  return in;
 }

 private long interval(Probe p)throws Problem{
  long len=opt.video?p.videoLength:p.audioLength;
  if(opt.join&&len<=0)throw new Problem("无法获取该片段的时长，不能对齐合并。请先单独转换。");
  if(len>0&&opt.startMs>=len)throw new Problem("起点超出文件时长 "+clock(len)+"，请调小开始时间。");
  long end=opt.endMs>0&&(len==0||opt.endMs<len)?opt.endMs:len;
  if(end==0&&(opt.animated||opt.fadeOut>0))throw new Problem("无法确定文件时长，请设置结束时间。");
  long portion=end>0?end-opt.startMs:0;
  if(portion>0&&portion<40)throw new Problem("截取区间不足 0.04 秒，请延长时长。");
  return portion;
 }
 private void checkDuration(long outputMs,boolean hasSound)throws Problem{
  if(opt.animated&&(outputMs<=0||outputMs>30000||outputMs*opt.fps>600000))
   throw new Problem("动图最多 30 秒、600 帧。请在剪辑设置里缩短区间或降低帧率。");
  if(hasSound&&outputMs>0&&opt.fadeIn+opt.fadeOut>outputMs)
   throw new Problem("淡入和淡出的总时间超过转换后的时长，请缩短过渡。");
 }

 // FFmpeg runs in process. Poll from the job thread to allow cancellation and
 // low-disk checks even while an encoder produces no statistics.
 private void execute(Args args,long duration)throws Exception{execute(args,duration,false);}
 private void execute(Args args,long duration,boolean checking)throws Exception{
  AtomicLong position=new AtomicLong();
  FFmpegSession session=FFmpegSession.create(args.array(),null,null,
     s->position.set(Math.max(0,(long)s.getTime())),LogRedirectionStrategy.NEVER_PRINT_LOGS);
  AtomicReference<Throwable> failure=new AtomicReference<>();
  Thread worker=new Thread(()->{
   try{FFmpegKitConfig.ffmpegExecute(session);}catch(Throwable t){failure.set(t);}
  },"Qingzhuan-encoder");
  status(checking?"正在验证成品可解码…":"正在编码…",true);
  worker.start();
  IOException stop=null;
  boolean interrupted=false;
  while(worker.isAlive()){
   try{worker.join(160);}catch(InterruptedException e){interrupted=true;stop=new InterruptedIOException();}
   if(stop==null){
    try{
     long ms=position.get();
     String done=duration>0?Math.min(99,Math.round(100.0*ms/duration))+"%":clock(ms);
     status(checking?"正在验证成品可解码…":"正在编码 "+done+" · "+opt.format.toUpperCase(Locale.ROOT),false);
    }catch(IOException e){stop=e;}
   }
   if(stop!=null&&worker.isAlive())FFmpegKit.cancel(session.getSessionId());
  }
  if(interrupted)Thread.currentThread().interrupt();
  if(stop!=null)throw stop;
  owner.report(0,0);
  if(failure.get()!=null||!ReturnCode.isSuccess(session.getReturnCode())){
   if(checking)throw new Problem("生成的媒体未通过解码检查。请改用其他编码后重试。");
   String logs=session.getAllLogsAsString(1500).toLowerCase(Locale.ROOT);
   if(logs.contains("no space left"))throw new LocalMerge.StorageFull();
   if(logs.contains("out of memory")||logs.contains("cannot allocate memory"))
    throw new Problem("可用内存不足，请降低画面尺寸或减少合并片段。");
   if(logs.contains("invalid data")||logs.contains("error while decoding"))
    throw new Problem("无法解码所选内容，请检查文件是否完整，或尝试其他音轨。");
   throw new Problem(opt.video?"编码未完成。请降低画面尺寸、帧率或切换编码器。":"音频编码未完成。请检查音轨，或改用 48 kHz 的 WAV。");
  }
 }
 private static String joinFilters(List<String> parts){return String.join(",",parts);}
 private List<String> videoFilters(boolean scale){
  ArrayList<String> f=new ArrayList<>();
  switch(opt.rotate){
   case 90:f.add("transpose=clock");break;
   case 180:f.add("hflip");f.add("vflip");break;
   case 270:f.add("transpose=cclock");break;
  }
  if(opt.mirror!=0)f.add(opt.mirror==1?"hflip":"vflip");
  if(scale){
   int edge=opt.edge>0?opt.edge:4096;
   f.add("scale=w='max(2,min(iw*sar,"+edge+"))':h='max(2,min(ih,"+edge+"))':"+
      "force_original_aspect_ratio=decrease:force_divisible_by=2:reset_sar=1");
  }
  if(opt.effect==1)f.add("hue=s=0");
  if(opt.effect==2)f.add("eq=saturation=1.3");
  if(opt.effect==3)f.add("eq=contrast=1.15");
  if(opt.speed!=100)f.add("setpts=PTS*100/"+opt.speed);
  if(opt.fps>0&&(scale||opt.speed!=100))f.add("fps="+opt.fps);
  // Kvazaar requires multiples of eight. Keep every pixel and the original
  // aspect ratio. Edge presets are multiples of eight, so no cap is exceeded.
  if(opt.codec.equals("hevc"))f.add("pad=ceil(iw/8)*8:ceil(ih/8)*8:(ow-iw)/2:(oh-ih)/2:black");
  if(opt.codec.equals("vp9")){
   // Do not pass an unspecified or RGB matrix to the VP9 profile 0 encoder.
   f.add("scale=iw:ih:out_color_matrix=bt709:out_range=tv");
   f.add("setparams=range=tv:colorspace=bt709");
  }
  if(!opt.animated)f.add("format=yuv420p");
  if(opt.is("gif"))f.add("split[pal_src][gif_src];[pal_src]palettegen=stats_mode=single:max_colors="+
     opt.colors+"[palette];[gif_src][palette]paletteuse=new=1:dither=bayer:bayer_scale=3");
  return f;
 }
 private List<String> audioFilters(long ms,boolean mixed){
  ArrayList<String> f=new ArrayList<>();
  if(!mixed&&opt.channels>=3)f.add("pan=mono|c0=c"+(opt.channels-3));
  if(opt.speed!=100)f.add("atempo="+(opt.speed/100.0));
  if(opt.normalize)f.add("dynaudnorm=f=150:g=7:p=0.95:m=5");
  if(opt.volume!=100)f.add("volume="+(opt.volume/100.0));
  if(opt.fadeIn>0)f.add("afade=t=in:st=0:d="+seconds(opt.fadeIn));
  if(opt.fadeOut>0)f.add("afade=t=out:st="+seconds(Math.max(0,ms-opt.fadeOut))+":d="+seconds(opt.fadeOut));
  return f;
 }
 private Args base(){
  return new Args().plus("-hide_banner","-nostdin","-loglevel","error","-nostats","-xerror","-y",
    "-filter_threads","2","-filter_complex_threads","2");
 }
 private void addInput(Args a,File file){
  a.plus("-threads","2","-protocol_whitelist","file","-format_whitelist",FORMATS);
  if(opt.startMs!=0)a.plus("-ss",seconds(opt.startMs));
  if(opt.endMs!=0)a.plus("-t",seconds(opt.endMs-opt.startMs));
  a.plus("-i",file.getAbsolutePath());
 }
 private void encode(Args a,File out,boolean withAudio,Probe in,long ms)throws Exception{
  boolean hevc=opt.codec.equals("hevc"),rewrap=hevc&&opt.is("mkv");
  a.plus("-map_metadata","-1","-map_metadata:s","-1","-map_chapters","-1","-sn","-dn");
  if(opt.video){
   a.plus("-c:v",opt.videoEncoder(),"-threads:v","2");
   if(opt.animated){
    if(opt.is("gif"))a.plus("-loop",opt.loop==0?"0":opt.loop==1?"-1":Integer.toString(opt.loop-1));
    else a.plus("-plays",Integer.toString(opt.loop));
   }else{
    a.plus("-pix_fmt","yuv420p","-b:v",opt.vRate+"k","-g",Integer.toString(opt.fps==0?60:opt.fps*2));
    if(hevc){
     // Kvazaar can produce an inconsistent PPS before the first frame has
     // initialized its QP state. MOV/MP4 can obtain the parameter sets from
     // that first encoded frame instead. Its options use commas as separators.
     a.plus("-kvazaar-params","preset=ultrafast,threads=2,gop=0","-flags:v","-global_header","-tag:v","hvc1");
    }
    if(opt.codec.startsWith("vp"))a.plus("-deadline","realtime","-cpu-used","5");
    if(opt.codec.equals("vp9"))a.plus("-colorspace:v","bt709","-color_range:v","tv","-profile:v","0");
    if(opt.fps==0&&!opt.is("avi"))a.plus("-fps_mode","vfr");
   }
  }else a.plus("-vn");
  if(withAudio){
   a.plus("-c:a",opt.audioEncoder());
   if(!opt.lossless())a.plus("-b:a",opt.aRate+"k");
   if(opt.is("flac","alac"))a.plus("-sample_fmt",opt.depth==24?(opt.is("flac")?"s32":"s32p"):(opt.is("flac")?"s16":"s16p"));
   if(opt.is("flac"))a.plus("-compression_level",Integer.toString(opt.compression));
   if(opt.is("wav"))a.plus("-rf64","auto");
   if(opt.sample!=0)a.plus("-ar",Integer.toString(opt.sample));
   int count=opt.channels==0?Math.min(2,Math.max(1,in.channels())):opt.channels==2?2:1;
   a.plus("-ac",Integer.toString(count));
  }else a.plus("-an");
  if(opt.fastStart&&opt.is("mp4","mov","m4a","alac"))a.plus("-movflags","+faststart");
  // MP3 priming starts before zero. Shifting all streams to compensate
  // makes AVI insert empty frame slots after the first video frame.
  if(opt.is("avi")&&withAudio)a.plus("-avoid_negative_ts","disabled");
  // Matroska needs the codec data up front. Reuse the first frame's
  // headers without transcoding the tracks a second time.
  File encoded=rewrap?temporary():out;
  try{
   a.plus("-f",rewrap?"mp4":opt.muxer(),encoded.getAbsolutePath());
   if(hevc){
    status("正在启动 H.265 编码…",true);
    HevcEncoder.run(owner.host,a.array(),position->{
     if(position<0){owner.report(0,0);return;}
     String done=ms>0?Math.min(99,Math.round(100.0*position/ms))+"%":clock(position);
     status("正在编码 "+done+" · H.265",false);
    });
   }else execute(a,ms);
   if(rewrap){
    Args wrap=base().plus("-protocol_whitelist","file","-format_whitelist","mov,mp4,m4a,3gp,3g2,mj2",
       "-i",encoded.getAbsolutePath(),"-map","0:v:0");
    if(withAudio)wrap.plus("-map","0:a:0");
    wrap.plus("-map_metadata","-1","-map_metadata:s","-1","-c","copy","-f","matroska",out.getAbsolutePath());
    execute(wrap,ms);
   }
  }finally{if(rewrap)encoded.delete();}
 }
 private Probe verify(File file,boolean withAudio)throws Exception{
  if(!file.isFile()||file.length()==0)throw new Problem("未生成有效输出，请检查截取区间。");
  if(opt.codec.equals("hevc")){
   // New decoders may continue after rejecting a malformed PPS. Validate
   // the stored headers independently before offering the result for export.
   Args scan=base().plus("-protocol_whitelist","file","-format_whitelist",FORMATS,
     "-i",file.getAbsolutePath(),"-map","0:v:0","-c:v","copy","-bsf:v","trace_headers",
     "-frames:v","1","-f","null","-");
   execute(scan,1,true);
  }
  Args play=base().plus("-abort_on","empty_output","-threads","2","-protocol_whitelist","file",
    "-format_whitelist",FORMATS+",gif,apng","-i",file.getAbsolutePath());
  if(opt.video)play.plus("-map","0:v:0");
  if(withAudio)play.plus("-map","0:a:0");
  play.plus("-t","0.35","-f","null","-");
  execute(play,350,true);
  status("正在核对输出轨道…",true);
  Probe p=probe(file,1,true);
  if((p.picture!=null)!=opt.video||(p.voice!=null)!=withAudio||p.audios!=(withAudio?1:0))
   throw new Problem("成品轨道与设置不符，已停止保存。");
  if(opt.video){
   if(!p.videoCodec().equals(opt.codec)||p.width()<1||p.height()<1)
    throw new Problem("视频编码或尺寸与设置不符，请更换输出格式。");
   if(opt.edge>0&&Math.max(p.width(),p.height())>opt.edge+1)throw new Problem("画面超过设定的长边限制。");
  }
  if(withAudio){
   String wanted=opt.audioEncoder();
   if(wanted.equals("libmp3lame"))wanted="mp3";
   if(wanted.equals("libvorbis"))wanted="vorbis";
   if(wanted.equals("libopus"))wanted="opus";
   if(!p.audioCodec().equals(wanted)||p.hz()<=0||p.channels()<=0||opt.sample!=0&&p.hz()!=opt.sample||
       opt.channels!=0&&p.channels()!=(opt.channels==2?2:1))
    throw new Problem("输出音轨的编码、采样率或声道不符合设置，请更换参数。");
  }
  return p;
 }
 private String single(int index,File out)throws Exception{
  File file=stage(index);
  try{
   Probe in=inspect(file);
   boolean withAudio=opt.sound&&in.voice!=null;
   long ms=Math.round(interval(in)*100.0/opt.speed);
   checkDuration(ms,withAudio);
   Args a=base();
   addInput(a,file);
   if(opt.video){
    a.plus("-map","0:"+in.videoIndex);
    List<String> vf=videoFilters(true);
    if(!vf.isEmpty())a.plus("-vf",joinFilters(vf));
   }
   if(withAudio){
    a.plus("-map","0:"+in.audioIndex);
    List<String> af=audioFilters(ms,false);
    if(!af.isEmpty())a.plus("-af",joinFilters(af));
   }
   encode(a,out,withAudio,in,ms);
   Probe after=verify(out,withAudio);
   String summary=after.report();
   if(opt.video&&opt.sound&&!withAudio)summary+="\n原片无音轨，输出为无声视频。";
   if(!opt.batch){
    String from=in.compact();
    summary+="\n\n源文件："+owner.outputs.fileSize(in.bytes)+(in.length>0?" · "+clock(in.length):"")+"\n"+from;
    if(in.audios>1&&withAudio)summary+="\n取第 "+opt.track+" / "+in.audios+" 条音轨";
   }
   return summary;
  }finally{file.delete();}
 }

 // Decode clips to a common time base, frame geometry and audio layout.
 // Silence for missing tracks keeps all following clips aligned.
 private String merge(File output)throws Exception{
  int n=owner.files.size();
  if(n<2||n>(opt.video?8:16))throw new Problem(opt.video?"转码合并支持 2 至 8 个视频。":"转码合并支持 2 至 16 个音频或视频。");
  Args args=base();
  List<Probe> inputs=new ArrayList<>();
  long total=0;
  boolean audio=false;
  int missing=0;
  for(int i=0;i<n;i++){
   File f=stage(i);Probe p=inspect(f);
   total+=interval(p);
   inputs.add(p);addInput(args,f);
   if(p.voice!=null&&opt.sound)audio=true;else missing++;
  }
  long ms=Math.round(total*100.0/opt.speed);
  checkDuration(ms,audio);
  current=0;
  owner.clearActiveItem();
  int small=Math.max(2,Math.round(opt.edge*9/32f)*2);
  int width=opt.canvas==1?small:opt.edge,height=opt.canvas==0?small:opt.edge;
  String layout=(opt.channels==2||opt.channels==0)?"stereo":"mono";
  StringBuilder filters=new StringBuilder(),pads=new StringBuilder();
  for(int i=0;i<n;i++){
   Probe p=inputs.get(i);
   String dur=seconds(interval(p));
   if(opt.video){
    filters.append("[").append(i).append(":").append(p.videoIndex).append("]setpts=PTS-STARTPTS,")
      .append("scale=").append(width).append(":").append(height)
      .append(":force_original_aspect_ratio=decrease:force_divisible_by=2:reset_sar=1,")
      .append("pad=").append(width).append(":").append(height).append(":(ow-iw)/2:(oh-ih)/2:black,")
      .append("setsar=1,fps=").append(opt.fps).append(",format=yuv420p[v").append(i).append("];");
    pads.append("[v").append(i).append("]");
   }
   if(audio){
    if(p.voice!=null){
     filters.append("[").append(i).append(":").append(p.audioIndex).append("]asetpts=PTS-STARTPTS,");
     if(opt.channels>=3)filters.append("pan=mono|c0=c").append(opt.channels-3).append(",");
     filters.append("aresample=").append(opt.sample).append(",aformat=sample_fmts=fltp:channel_layouts=").append(layout);
     if(opt.video)filters.append(",apad=whole_dur=").append(dur).append(",atrim=duration=").append(dur);
    }else{
     filters.append("anullsrc=r=").append(opt.sample).append(":cl=").append(layout).append(":d=").append(dur)
      .append(",aformat=sample_fmts=fltp");
    }
    filters.append("[a").append(i).append("];");pads.append("[a").append(i).append("]");
   }
  }
  filters.append(pads).append("concat=n=").append(n).append(":v=").append(opt.video?1:0).append(":a=").append(audio?1:0);
  if(opt.video)filters.append("[vc]");
  if(audio)filters.append("[ac]");
  if(opt.video)filters.append(";[vc]").append(joinFilters(videoFilters(false))).append("[vo]");
  if(audio){
   List<String> af=audioFilters(ms,true);
   filters.append(";[ac]").append(af.isEmpty()?"anull":joinFilters(af)).append("[ao]");
  }
  args.plus("-filter_complex",filters.toString());
  if(opt.video)args.plus("-map","[vo]");
  if(audio)args.plus("-map","[ao]");
  encode(args,output,audio,inputs.get(0),ms);
  Probe p=verify(output,audio);
  if(p.length>0&&Math.abs(p.length-ms)>Math.max(450,n*90L))throw new Problem("合并时长与素材不符，请检查各片段时间码。");
  String msg=p.report()+"\n合并片段："+n+" 份";
  if(audio&&missing>0)msg+="\n其中 "+missing+" 段原片无声，已按时长补静音。";
  if(!audio&&opt.sound)msg+="\n全部片段无音轨，输出为无声视频。";
  return msg;
 }

 private String convert(File output)throws Exception{
  int n=owner.files.size();
  if(n==0||!opt.join&&!opt.batch&&n!=1)throw new Problem("请重新选择要处理的文件。");
  String result;
  if(opt.join)result=merge(output);
  else if(!opt.batch)result=single(0,output);
  else{
   if(n>100)throw new Problem("一次最多转换 100 份媒体文件，请分批选择。");
   StringBuilder text=new StringBuilder("批量格式：").append(opt.format.toUpperCase(Locale.ROOT)).append(" · 共 ").append(n).append(" 份");
   try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(output)))){
    zip.setLevel(0);
    for(int i=0;i<n;i++){
     File item=temporary();
     try{
      String note=single(i,item);
      String name=String.format(Locale.ROOT,"%s-%03d.%s",opt.video?"video":"audio",i+1,opt.extension());
      status("正在打包第 "+(i+1)+" 份文件…",true);
      zip.putNextEntry(new ZipEntry(name));
      try(InputStream stream=new FileInputStream(item)){owner.copy(stream,zip);}
      zip.closeEntry();
      text.append("\n\n").append(name).append(" · ").append(owner.outputs.fileSize(item.length())).append('\n').append(note);
     }finally{item.delete();}
    }
   }
   result=text.toString();
  }
  owner.report(0,0);
  return result+opt.description();
 }
}
