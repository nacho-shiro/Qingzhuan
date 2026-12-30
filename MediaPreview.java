package app.qingzhuan;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.media.*;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Locale;

/** Plays only the private, completed output. No URI grants or export record. */
final class MediaPreview implements SurfaceHolder.Callback {
 final LocalMerge owner;
 final boolean video;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private final DisplayMetrics metrics;
 private final LinearLayout content;
 private final TextView label;
 private final SeekBar position;
 private final FrameLayout frame;
 private SurfaceView screen;
 private MediaPlayer player;
 private Button toggle;
 private boolean closing,disposed,dragging,ended;
 private int duration;
 boolean ready;
 AlertDialog dialog;

 MediaPreview(LocalMerge task,boolean video){
  owner=task;this.video=video;
  metrics=task.host.getResources().getDisplayMetrics();
  content=new LinearLayout(task.host);
  content.setOrientation(LinearLayout.VERTICAL);
  content.setPadding(dp(18),dp(12),dp(18),dp(6));
  frame=new FrameLayout(task.host);
  if(video){
   frame.setBackgroundColor(Color.BLACK);
   int height=Math.min(dp(330),Math.max(dp(98),metrics.heightPixels/3));
   content.addView(frame,new LinearLayout.LayoutParams(-1,height));
   screen=new SurfaceView(task.host);
   frame.addView(screen,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
  }
  label=new TextView(task.host);label.setPadding(dp(6),dp(10),dp(6),dp(4));
  label.setText("正在准备本地播放…");
  content.addView(label);
  position=new SeekBar(task.host);position.setEnabled(false);
  content.addView(position,new LinearLayout.LayoutParams(-1,dp(44)));
  position.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar b){dragging=true;}
   public void onProgressChanged(SeekBar b,int value,boolean fromUser){if(fromUser)time(value);}
   public void onStopTrackingTouch(SeekBar b){
    dragging=false;
    if(ready){
     player.seekTo(b.getProgress(),MediaPlayer.SEEK_CLOSEST);
     ended=false;toggle.setText(player.isPlaying()?"暂停":"播放");
    }
   }
  });
 }
 private int dp(int value){return Math.round(value*metrics.density);}
 private String clock(int n){int s=Math.max(0,n)/1000;return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
 private void time(int n){label.setText(clock(n)+"  /  "+clock(duration));}
 private final Runnable update=new Runnable(){
  public void run(){
   if(!ready||player==null||ended)return;
   if(!dragging){int n=player.getCurrentPosition();position.setProgress(n);time(n);}
   if(player.isPlaying())handler.postDelayed(this,220);
  }
 };
 void show(){
  dialog=new AlertDialog.Builder(owner.host).setTitle(video?"预览成品":"试听成品").setView(content)
    .setPositiveButton("播放",null).setNegativeButton("返回核对",null).create();
  dialog.setOnDismissListener(d->{
   dispose();
   if(owner.preview==this)owner.preview=null;
   if(!closing&&owner.stage==LocalMerge.Stage.REVIEW&&!owner.host.isFinishing()&&!owner.host.isDestroyed()){
    if(owner.hasResult())owner.review();
    else{owner.clear();owner.note("临时结果已失效，请重新转换。");}
   }
  });
  dialog.show();
  toggle=dialog.getButton(DialogInterface.BUTTON_POSITIVE);toggle.setEnabled(false);
  toggle.setOnClickListener(v->{
   if(!ready)return;
   if(player.isPlaying()){pause();return;}
   if(ended){player.seekTo(0);ended=false;}
   player.start();toggle.setText("暂停");
   handler.removeCallbacks(update);handler.post(update);
  });
  if(video){
   screen.getHolder().addCallback(this);
   if(screen.getHolder().getSurface().isValid())prepare(screen.getHolder());
  }else prepare(null);
 }
 private void prepare(SurfaceHolder holder){
  if(player!=null||disposed)return;
  try(FileInputStream file=new FileInputStream(owner.pending)){
   player=new MediaPlayer();
   player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
     .setContentType(video?AudioAttributes.CONTENT_TYPE_MOVIE:AudioAttributes.CONTENT_TYPE_MUSIC).build());
   if(holder!=null)player.setDisplay(holder);
   player.setDataSource(file.getFD());
   player.setOnErrorListener((p,what,extra)->{failed();return true;});
   player.setOnVideoSizeChangedListener((p,w,h)->fit(w,h));
   player.setOnPreparedListener(p->{
    if(disposed)return;
    duration=p.getDuration();ready=true;
    if(duration>0){position.setMax(duration);position.setEnabled(true);}
    time(0);toggle.setEnabled(true);
    if(video){fit(p.getVideoWidth(),p.getVideoHeight());p.seekTo(0);}
   });
   player.setOnCompletionListener(p->{
    ended=true;position.setProgress(duration);time(duration);toggle.setText("重播");
   });
   player.prepareAsync();
  }catch(IOException|RuntimeException e){failed();}
 }
 private void fit(int w,int h){
  if(!video||w<1||h<1||frame.getWidth()<1||frame.getHeight()<1)return;
  double scale=Math.min(frame.getWidth()/(double)w,frame.getHeight()/(double)h);
  screen.setLayoutParams(new FrameLayout.LayoutParams(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),Gravity.CENTER));
 }
 public void surfaceCreated(SurfaceHolder holder){
  if(disposed)return;
  if(player==null)prepare(holder);else player.setDisplay(holder);
 }
 public void surfaceChanged(SurfaceHolder h,int format,int width,int height){}
 public void surfaceDestroyed(SurfaceHolder holder){pause();if(player!=null)player.setDisplay(null);}
 void pause(){
  if(ready&&player.isPlaying()){player.pause();toggle.setText("播放");}
  handler.removeCallbacks(update);
 }
 void close(){closing=true;dispose();if(dialog!=null)dialog.dismiss();}
 private void failed(){
  dispose();
  frame.setVisibility(View.GONE);position.setVisibility(View.GONE);toggle.setEnabled(false);
  label.setText("系统播放器无法预览此编码。可返回核对页保存文件，再用支持该格式的播放器打开。");
 }
 private void dispose(){
  ready=false;disposed=true;handler.removeCallbacks(update);
  if(screen!=null)screen.getHolder().removeCallback(this);
  if(player!=null){player.release();player=null;}
 }
}
