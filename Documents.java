package app.qingzhuan.preview;

import android.graphics.*;
import android.graphics.pdf.*;
import android.os.ParcelFileDescriptor;
import android.text.*;
import android.util.Xml;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;
import org.xmlpull.v1.XmlPullParser;

final class Documents {
 static final int LIMIT=8*1024*1024;
 static byte[] read(InputStream in)throws IOException{
  ByteArrayOutputStream b=new ByteArrayOutputStream();
  byte[] bytes=new byte[32768];int n;
  while((n=in.read(bytes))!=-1){
   if(b.size()+n>LIMIT)throw new IOException("File too large");
   b.write(bytes,0,n);
  }
  return b.toByteArray();
 }
 static String utf(InputStream in)throws IOException{
  return java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(read(in))).toString().replaceFirst("^\uFEFF","");
 }
 static String office(InputStream in)throws Exception{
  TreeMap<Integer,String> blocks=new TreeMap<>();
  int total=0;
  try(ZipInputStream z=new ZipInputStream(in)){
   ZipEntry entry;
   while((entry=z.getNextEntry())!=null){
    String name=entry.getName();
    boolean odt=name.equals("content.xml");
    if(!odt&&!name.equals("word/document.xml")&&!name.matches("ppt/slides/slide[0-9]+\\.xml"))continue;
    int page=name.startsWith("ppt/")?Integer.parseInt(name.replaceAll("\\D","")):0;
    byte[] xml=read(z);total+=xml.length;if(total>LIMIT)throw new IOException();
    XmlPullParser p=Xml.newPullParser();
    p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
    p.setInput(new ByteArrayInputStream(xml),null);
    StringBuilder text=new StringBuilder();boolean writing=false;
    for(int ev=p.next();ev!=XmlPullParser.END_DOCUMENT;ev=p.next()){
     String tag=p.getName();
     if(ev==XmlPullParser.START_TAG){
      if("t".equals(tag)||odt&&("p".equals(tag)||"h".equals(tag)))writing=true;
      if("tab".equals(tag))text.append('\t');
      if("br".equals(tag)||"line-break".equals(tag))text.append('\n');
     }else if(ev==XmlPullParser.TEXT&&writing)text.append(p.getText());
     else if(ev==XmlPullParser.END_TAG){
      if("p".equals(tag)||"h".equals(tag)){text.append('\n');writing=false;}
      if("t".equals(tag)&&!odt)writing=false;
     }
    }
    blocks.put(page,text.toString());
   }
  }
  String result=TextUtils.join("\n",blocks.values());
  if(result.trim().isEmpty())throw new IOException();
  return result;
 }
 static JSONArray table(String text,char sep)throws Exception{
  JSONArray rows=new JSONArray(),row=new JSONArray();StringBuilder cell=new StringBuilder();
  boolean q=false;
  for(int i=0;i<text.length();i++){
   char c=text.charAt(i);
   if(c=='"'){
    if(q&&i+1<text.length()&&text.charAt(i+1)=='"'){cell.append('"');i++;}
    else if(q||cell.length()==0)q=!q;else cell.append(c);
   }else if(!q&&(c==sep||c=='\r'||c=='\n')){
    row.put(cell.toString());cell.setLength(0);
    if(c!=sep){rows.put(row);row=new JSONArray();if(c=='\r'&&i+1<text.length()&&text.charAt(i+1)=='\n')i++;}
   }else cell.append(c);
  }
  if(q)throw new IOException();
  if(cell.length()>0||row.length()>0||text.endsWith("\""))rows.put(row.put(cell.toString()));
  if(rows.length()==0)throw new IOException();
  return rows;
 }
 static String csv(JSONArray rows,char sep)throws Exception{
  StringBuilder b=new StringBuilder();
  for(int i=0;i<rows.length();i++){
   JSONArray row=rows.getJSONArray(i);
   for(int j=0;j<row.length();j++){
    if(j>0)b.append(sep);
    b.append('"').append(row.getString(j).replace("\"","\"\"")).append('"');
   }
   b.append("\r\n");
  }
  return b.toString();
 }
 static void xmlEntry(ZipOutputStream z,String path,String data)throws IOException{
  z.putNextEntry(new ZipEntry(path));z.write(data.getBytes("UTF-8"));z.closeEntry();
 }
 static void docx(OutputStream out,String text)throws Exception{
  try(ZipOutputStream z=new ZipOutputStream(out)){
   xmlEntry(z,"[Content_Types].xml","<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>");
   xmlEntry(z,"_rels/.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
   StringBuilder xml=new StringBuilder("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
   for(String line:text.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]","").split("\\r\\n|\\r|\\n",-1))
    xml.append("<w:p><w:r><w:t xml:space=\"preserve\">").append(line.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")).append("</w:t></w:r></w:p>");
   xmlEntry(z,"word/document.xml",xml.append("</w:body></w:document>").toString());
  }
 }
 static void pdf(OutputStream out,String text,int opt,MediaTools.Progress pr)throws Exception{
  TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);paint.setTextSize(new int[]{12,16,10}[opt]);
  StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,515).setLineSpacing(3,1).build();
  PdfDocument pdf=new PdfDocument();try{
   int line=0,count=0;
   while(line<layout.getLineCount()){
    pr.update(0,0);
    int y=layout.getLineTop(line),next=line+1;
    while(next<layout.getLineCount()&&layout.getLineBottom(next)-y<=762)next++;
    PdfDocument.Page page=pdf.startPage(new PdfDocument.PageInfo.Builder(595,842,++count).create());
    Canvas c=page.getCanvas();c.translate(40,40-y);c.clipRect(0,y,515,layout.getLineBottom(next-1));layout.draw(c);
    pdf.finishPage(page);line=next;
   }
   pdf.writeTo(out);
  }finally{pdf.close();}
 }
 static void mergePdf(LocalMerge task,OutputStream out)throws Exception{
  PdfDocument target=new PdfDocument();try{
   int index=0;
   for(int n=0;n<task.files.size();n++){
    try(ParcelFileDescriptor fd=task.host.getContentResolver().openFileDescriptor(task.files.get(n),"r");PdfRenderer src=new PdfRenderer(fd)){
     for(int j=0;j<src.getPageCount();j++){
      task.report(n+1,task.files.size());
      try(PdfRenderer.Page p=src.openPage(j)){
       float f=new int[]{1600,2304,1024}[task.option]/(float)Math.max(p.getWidth(),p.getHeight());
       Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(p.getWidth()*f)),Math.max(1,Math.round(p.getHeight()*f)),Bitmap.Config.ARGB_8888);
       try{
        b.eraseColor(Color.WHITE);p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
        PdfDocument.Page page=target.startPage(new PdfDocument.PageInfo.Builder(p.getWidth(),p.getHeight(),++index).create());
        page.getCanvas().drawBitmap(b,null,new Rect(0,0,p.getWidth(),p.getHeight()),new Paint(Paint.FILTER_BITMAP_FLAG));target.finishPage(page);
       }finally{b.recycle();}
      }
     }
    }
   }
   if(index==0)throw new IOException();target.writeTo(out);
  }finally{target.close();}
 }
 static String captions(String text,int mode)throws IOException{
  StringBuilder result=new StringBuilder(mode==22?"WEBVTT\n\n":"");
  java.util.regex.Pattern time=java.util.regex.Pattern.compile("^((?:\\d{2,}:)?\\d{2}:\\d{2})[.,](\\d{3})\\s+-->\\s+((?:\\d{2,}:)?\\d{2}:\\d{2})[.,](\\d{3})(?:\\s+.*)?$");
  int index=0;
  for(String block:text.replace("\r\n","\n").replace('\r','\n').split("\n[ \t]*\n+")){
   String[] lines=block.trim().split("\n");
   if(lines[0].matches("(WEBVTT|STYLE|NOTE|REGION)(\\s.*)?"))continue;
   int pos=lines[0].contains("-->")?0:1;
   if(pos+1>=lines.length)throw new IOException("Incomplete cue");
   java.util.regex.Matcher m=time.matcher(lines[pos].trim());
   if(!m.matches())throw new IOException("Invalid timestamp");
   index++;
   if(mode==27)result.append(index).append('\n');
   if(mode!=23){
    for(int n=1;n<=3;n+=2){
     if(m.group(n).length()==5)result.append("00:");
     result.append(m.group(n)).append(mode==22?'.':',').append(m.group(n+1)).append(n==1?" --> ":"\n");
    }
   }
   for(int j=pos+1;j<lines.length;j++)result.append(lines[j]).append('\n');
   if(mode!=23)result.append('\n');
  }
  if(index==0)throw new IOException("Missing captions");
  return result.toString();
 }
 static void convert(LocalMerge t,OutputStream out)throws Exception{
  if(t.mode==13){mergePdf(t,out);return;}
  try(InputStream in=t.open(t.files.get(0))){
   String s=t.mode==14||t.mode==15?office(in):utf(in);
   switch(t.mode){
    case 15:case 16:pdf(out,s,t.option,t::report);return;
    case 17:docx(out,s);return;
    case 18:s=table(s,t.option==1?'\t':',').toString(2);break;
    case 19:s=csv(new JSONArray(s),',');break;
    case 20:s=csv(table(s,','),'\t');break;
    case 21:s=csv(table(s,'\t'),',');break;
    case 22:case 23:case 27:s=captions(s,t.mode);break;
    default:throw new IOException("Unknown conversion");
   }
   out.write(s.getBytes("UTF-8"));
  }
 }
}
