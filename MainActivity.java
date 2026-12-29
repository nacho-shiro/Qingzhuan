package app.qingzhuan;
import android.app.Activity;
import android.os.*;
import android.view.*;
import android.webkit.*;
import java.io.*;
public class MainActivity extends Activity {
 private WebView view;
 LocalMerge merge;
 protected void onActivityResult(int r,int c,android.content.Intent data){super.onActivityResult(r,c,data);merge.result(r,c,data);}
 public void onCreate(Bundle b){
  super.onCreate(b);
  if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->onBackPressed());
  merge=new LocalMerge(this);
  if(b!=null)merge.restore(b);
  view=new WebView(this);
  android.widget.FrameLayout frame=new android.widget.FrameLayout(this);
  frame.setBackgroundColor(0xffeff6f6);
  frame.addView(view,new android.widget.FrameLayout.LayoutParams(-1,-1));
  if(Build.VERSION.SDK_INT>=30){
   getWindow().setDecorFitsSystemWindows(false);
   frame.post(()->{
    WindowInsetsController controller=frame.getWindowInsetsController();
    if(controller!=null)controller.setSystemBarsAppearance(24,24);
    frame.requestApplyInsets();
   });
   frame.setPadding(0,Math.round(28*getResources().getDisplayMetrics().density),0,0);
   frame.setOnApplyWindowInsetsListener((v,w)->{
    android.graphics.Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
    android.graphics.Insets stable=w.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
    v.setPadding(Math.max(stable.left,i.left),Math.max(Math.max(stable.top,i.top),Math.round(24*getResources().getDisplayMetrics().density)),Math.max(stable.right,i.right),Math.max(stable.bottom,i.bottom));return WindowInsets.CONSUMED;
   });
  }
  else {getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);frame.setFitsSystemWindows(true);}
  setContentView(frame);
  frame.requestApplyInsets();
  if(b!=null){
   LocalMerge.Stage restored=merge.stage;
   frame.post(()->{if(restored==merge.stage)merge.resumeTask();});
  }
  WebSettings s=view.getSettings();
  s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
  s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);
  view.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r){
    android.net.Uri u=r.getUrl();
    if(r.hasGesture()&&r.isForMainFrame()&&"qingzhuan://records".equals(u.toString())){merge.outputs.show();return true;}
    if(r.hasGesture()&&r.isForMainFrame()&&"qingzhuan".equals(u.getScheme())&&"merge".equals(u.getHost())){
     try{
      String edit=u.getQueryParameter("edit");
      merge.begin(Integer.parseInt(u.getQueryParameter("mode")),Integer.parseInt(u.getQueryParameter("option")),Integer.parseInt(u.getQueryParameter("extra")),edit==null?0:Integer.parseInt(edit));
     }catch(NumberFormatException ignored){}
    }return true;}
  });
  try(InputStream in=getAssets().open("index.html");ByteArrayOutputStream buf=new ByteArrayOutputStream()){
   byte[] chunk=new byte[8192];int n;
   while((n=in.read(chunk))!=-1)buf.write(chunk,0,n);
   view.loadDataWithBaseURL("https://qingzhuan.invalid/",buf.toString("UTF-8"),"text/html","UTF-8",null);
  }catch(IOException e){throw new IllegalStateException(e);}
 }
 protected void onSaveInstanceState(Bundle state){
  super.onSaveInstanceState(state);
  merge.save(state);
 }
 protected void onDestroy(){
  if(merge!=null)merge.detach();
  super.onDestroy();
 }
 public void onBackPressed(){view.evaluateJavascript("window.qzBack && window.qzBack()",r->{if(!"true".equals(r))finish();});}
}
