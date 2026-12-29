package app.qingzhuan;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.Toast;
import java.util.*;
import org.json.*;

final class Outputs {
 private final Activity host;
 private final SharedPreferences store;
 private JSONArray entries;
 Outputs(Activity a){
  host=a;store=a.getSharedPreferences("outputs",0);
  try{entries=new JSONArray(store.getString("items","[]"));}catch(JSONException e){entries=new JSONArray();}
 }
 void add(Uri uri,String name,String mime,long size){
  try{host.getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
  entries.put(new JSONArray().put(uri.toString()).put(name).put(mime).put(size).put(System.currentTimeMillis()));
  if(entries.length()>100)remove(0);
  save();
 }
 private void save(){store.edit().putString("items",entries.toString()).apply();}
 String fileSize(long bytes){return android.text.format.Formatter.formatFileSize(host,bytes);}
 private void remove(int index){
  String u=((JSONArray)entries.remove(index)).optString(0);
  for(int i=0;i<entries.length();i++)if(entries.optJSONArray(i).optString(0).equals(u))return;
  try{host.getContentResolver().releasePersistableUriPermission(Uri.parse(u),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
 }
 void forget(int index){
  if(index==-1){while(entries.length()>0)remove(entries.length()-1);}
  else if(index>=0&&index<entries.length())remove(index);
  save();
 }
 void show(){
  int count=entries.length();
  AlertDialog.Builder b=new AlertDialog.Builder(host).setTitle("本地导出记录 · "+count).setNegativeButton("关闭",null);
  if(count==0){b.setMessage("还没有保存的文件。").show();return;}
  String[] list=new String[count];
  for(int i=0;i<count;i++){
   JSONArray e=entries.optJSONArray(count-i-1);
   list[i]=e.optString(1)+String.format(Locale.ROOT,"%n%tF %<tR · %s",new Date(e.optLong(4)),fileSize(e.optLong(3)));
  }
  b.setItems(list,(d,i)->detail(count-i-1)).setNeutralButton("清空",(d,i)->confirm(-1)).show();
 }
 private void confirm(int index){
  new AlertDialog.Builder(host).setMessage(index<0?"清空所有本地记录？保留已导出的文件。":"移除这条记录？保留已导出的文件。")
   .setPositiveButton("确认",(d,i)->{forget(index);show();})
   .setNegativeButton("取消",(d,i)->show()).show();
 }
 void detail(int index){
  JSONArray e=entries.optJSONArray(index);
  new AlertDialog.Builder(host).setTitle(e.optString(1)).setItems(new String[]{"打开文件","分享文件","删除记录"},(d,n)->{
   if(n==2){confirm(index);return;}
   Uri u=Uri.parse(e.optString(0));String mime=e.optString(2);
   try{
    Intent it=n==0?new Intent(Intent.ACTION_VIEW).setDataAndType(u,mime):
      new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,u);
    it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    host.startActivity(Intent.createChooser(it,n==0?"打开文件":"分享文件"));
   }catch(Exception ex){Toast.makeText(host,"请在文件管理器中查看文件或检查访问权限。",Toast.LENGTH_LONG).show();}
  }).setNegativeButton("返回",(d,i)->show()).show();
 }
}
