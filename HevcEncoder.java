package app.qingzhuan;

import android.app.Service;
import android.content.*;
import android.os.*;
import android.os.Process;
import com.arthenica.ffmpegkit.*;
import java.io.*;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * One private worker process per Kvazaar encode. This library destroys
 * process-global RD mutexes on close even when sampling was not requested.
 * Reopening the encoder in the same process can abort on Android.
 * Only the calling app has access, and only private file paths cross Binder.
 */
public final class HevcEncoder extends Service {
 private static final int START=IBinder.FIRST_CALL_TRANSACTION, POLL=START+1;
 private static final int BUSY=0, DONE=1, FAILED=2, STORAGE=3, MEMORY=4;
 private static final String TOKEN="app.qingzhuan.HevcEncoder";
 private volatile long time;
 private volatile int state=BUSY;
 private volatile boolean started;

 private final IBinder channel=new Binder(){
  @Override protected synchronized boolean onTransact(int code,Parcel request,Parcel reply,int flags)throws RemoteException{
   if(code!=START&&code!=POLL)return super.onTransact(code,request,reply,flags);
   if(Binder.getCallingUid()!=Process.myUid()||Binder.getCallingPid()==Process.myPid())
    throw new SecurityException("Private worker required");
   request.enforceInterface(TOKEN);
   if(code==START){
    if(started)throw new IllegalStateException("HEVC worker already used");
    String[] args=request.createStringArray();
    if(args==null||args.length>256)throw new IllegalArgumentException();
    started=true;
    new Thread(()->encode(args),"Qingzhuan-HEVC").start();
   }
   reply.writeNoException();
   reply.writeInt(state);
   reply.writeLong(time);
   return true;
  }
 };

 @Override public IBinder onBind(Intent intent){return channel;}

 private void encode(String[] args){
  try{
   FFmpegKitConfig.setLogRedirectionStrategy(LogRedirectionStrategy.NEVER_PRINT_LOGS);
   FFmpegSession session=FFmpegSession.create(args,null,null,
      s->time=Math.max(0,(long)s.getTime()),LogRedirectionStrategy.NEVER_PRINT_LOGS);
   FFmpegKitConfig.ffmpegExecute(session);
   if(ReturnCode.isSuccess(session.getReturnCode())){state=DONE;return;}
   String logs=session.getAllLogsAsString(1000).toLowerCase(Locale.ROOT);
   state=logs.contains("no space left")?STORAGE:
     logs.contains("out of memory")||logs.contains("cannot allocate memory")?MEMORY:FAILED;
  }catch(LinkageError|RuntimeException e){state=FAILED;}
 }

 @Override public void onDestroy(){
  super.onDestroy();
  // START is accepted only across processes. Retire this private worker,
  // including on cancellation, before the next clip can bind to it.
  if(started)Process.killProcess(Process.myPid());
 }

 interface Progress {void update(long ms)throws IOException;}

 private static final class Connection implements ServiceConnection {
  final CountDownLatch connected=new CountDownLatch(1),closed=new CountDownLatch(1);
  volatile IBinder remote;
  public void onServiceConnected(ComponentName name,IBinder binder){
   remote=binder;
   connected.countDown();
  }
  public void onServiceDisconnected(ComponentName name){closed.countDown();}
  public void onBindingDied(ComponentName name){closed.countDown();connected.countDown();}
  public void onNullBinding(ComponentName name){closed.countDown();connected.countDown();}

  int exchange(String[] args,Progress progress)throws RemoteException,IOException{
   Parcel query=Parcel.obtain(),result=Parcel.obtain();
   try{
    query.writeInterfaceToken(TOKEN);
    if(args!=null)query.writeStringArray(args);
    if(!remote.transact(args!=null?START:POLL,query,result,0))throw new RemoteException();
    result.readException();
    int state=result.readInt();
    progress.update(result.readLong());
    return state;
   }finally{query.recycle();result.recycle();}
  }
 }

 static void run(Context context,String[] args,Progress progress)throws IOException{
  Context app=context.getApplicationContext();
  Connection link=new Connection();
  String unavailable="H.265 编码组件未能启动或意外退出，请重试或选择 H.264。";
  if(!app.bindService(new Intent(app,HevcEncoder.class),link,Context.BIND_AUTO_CREATE))
   throw new MediaExport.Problem(unavailable);
  boolean linked=false;
  try{
   long until=SystemClock.elapsedRealtime()+20000;
   while(!link.connected.await(160,TimeUnit.MILLISECONDS)){
    progress.update(-1);
    if(SystemClock.elapsedRealtime()>until)throw new MediaExport.Problem(unavailable);
   }
   if(link.remote==null||link.remote instanceof Binder)throw new MediaExport.Problem(unavailable);
   link.remote.linkToDeath(link.closed::countDown,0);
   linked=true;
   int state=link.exchange(args,progress);
   while(state==BUSY){
    if(link.closed.await(160,TimeUnit.MILLISECONDS))throw new MediaExport.Problem(unavailable);
    state=link.exchange(null,progress);
   }
   if(state==STORAGE)throw new LocalMerge.StorageFull();
   if(state==MEMORY)throw new MediaExport.Problem("可用内存不足，请降低视频尺寸或减少片段。");
   if(state!=DONE)throw new MediaExport.Problem("H.265 编码未完成，请降低尺寸或改用 H.264。");
  }catch(RemoteException|IllegalStateException e){
   throw new MediaExport.Problem(unavailable,e);
  }catch(InterruptedException e){
   Thread.currentThread().interrupt();
   throw new InterruptedIOException();
  }finally{
   app.unbindService(link);
   if(linked){
    try{link.closed.await(5,TimeUnit.SECONDS);}
    catch(InterruptedException e){Thread.currentThread().interrupt();}
   }
  }
 }
}
