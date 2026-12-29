package app.qingzhuan;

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
 static final class InputError extends IOException {
  InputError(String reason){super(reason);}
 }
 private static InputError tooLarge(){return new InputError("文本或解压后的正文 XML 超过 8 MiB，请分段处理。");}
 private static InputError badTable(){return new InputError("表格引号不完整，或 JSON 不是二维数组。请检查源数据格式。");}
 private static void checkCells(int count)throws InputError{
  if(count>300000)throw new InputError("表格超过 30 万个字段，请按行拆分后再转换。");
 }
 static byte[] read(InputStream in)throws IOException{
  ByteArrayOutputStream b=new ByteArrayOutputStream();
  byte[] bytes=new byte[32768];int n;
  while((n=in.read(bytes))!=-1){
   if(b.size()+n>LIMIT)throw tooLarge();
   b.write(bytes,0,n);
  }
  return b.toByteArray();
 }
 static String utf(InputStream in)throws IOException{
  return java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(read(in))).toString().replaceFirst("^\uFEFF","");
 }
 // File numbering and ZIP order can both differ from the actual slide list.
 private static InputError badSlides(){return new InputError("无法核对 PPTX 页序或缺少幻灯片，请重新保存原文件后再试。");}
 private static final class SlideOrder {
  final List<String> ids=new ArrayList<>();
  final Map<String,Integer> pages=new HashMap<>();
  void read(XmlPullParser p,boolean listing)throws Exception{
   int listDepth=-1;
   for(int ev=p.next();ev!=XmlPullParser.END_DOCUMENT;ev=p.next()){
    if(ev==XmlPullParser.END_TAG&&p.getDepth()==listDepth)listDepth=-1;
    if(ev!=XmlPullParser.START_TAG)continue;
    if(listing){
     if("sldIdLst".equals(p.getName())&&p.getDepth()==2)listDepth=p.getDepth();
     if(!"sldId".equals(p.getName())||p.getDepth()!=listDepth+1)continue;
     String ref=null;
     for(int i=0;i<p.getAttributeCount();i++){
      String ns=p.getAttributeNamespace(i);
      if("id".equals(p.getAttributeName(i))&&ns!=null&&ns.endsWith("/relationships"))ref=p.getAttributeValue(i);
     }
     if(ref==null||ref.isEmpty())throw badSlides();
     ids.add(ref);
    }else if("Relationship".equals(p.getName())){
     String type=p.getAttributeValue(null,"Type"),target=p.getAttributeValue(null,"Target"),id=p.getAttributeValue(null,"Id");
     if(type==null||!type.endsWith("/slide")||"External".equals(p.getAttributeValue(null,"TargetMode")))continue;
     if(id==null||target==null||!target.matches("(?:/ppt/|\\./)?slides/slide[0-9]+\\.xml"))continue;
     if(pages.put(id,Integer.parseInt(target.replaceAll("\\D","")))!=null)throw badSlides();
    }
   }
  }
  String join(Map<Integer,String> blocks)throws InputError{
   List<String> ordered=new ArrayList<>();
   Set<Integer> used=new HashSet<>();
   for(String id:ids){
    Integer page=pages.get(id);
    if(page==null||!used.add(page)||!blocks.containsKey(page))throw badSlides();
    ordered.add(blocks.get(page));
   }
   if(ordered.isEmpty())throw badSlides();
   return TextUtils.join("\n",ordered);
  }
 }
 static String office(InputStream in)throws Exception{
  TreeMap<Integer,String> blocks=new TreeMap<>();
  SlideOrder slides=null;
  int total=0;
  try(ZipInputStream z=new ZipInputStream(in)){
   ZipEntry entry;
   while((entry=z.getNextEntry())!=null){
    String name=entry.getName();
    boolean odt=name.equals("content.xml");
    boolean listing=name.equals("ppt/presentation.xml"),rels=name.equals("ppt/_rels/presentation.xml.rels");
    if(!listing&&!rels&&!odt&&!name.equals("word/document.xml")&&!name.matches("ppt/slides/slide[0-9]+\\.xml"))continue;
    byte[] xml=read(z);total+=xml.length;if(total>LIMIT)throw tooLarge();
    XmlPullParser p=Xml.newPullParser();
    p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
    p.setInput(new ByteArrayInputStream(xml),null);
    if(listing||rels){
     if(slides==null)slides=new SlideOrder();
     slides.read(p,listing);continue;
    }
    int page=name.startsWith("ppt/")?Integer.parseInt(name.replaceAll("\\D","")):0;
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
  String result=slides==null?TextUtils.join("\n",blocks.values()):slides.join(blocks);
  if(result.trim().isEmpty())throw new InputError("未读到正文。请使用含可选中文字且没有密码的 DOCX、PPTX 或 ODT 文件。");
  return result;
 }
 static JSONArray table(String text,char sep)throws Exception{
  JSONArray rows=new JSONArray(),row=new JSONArray();StringBuilder cell=new StringBuilder();
  boolean q=false,closed=false;int cells=0;
  for(int i=0;i<text.length();i++){
   char c=text.charAt(i);
   if(closed&&c!=sep&&c!='\r'&&c!='\n')throw badTable();
   if(c=='"'){
    if(q&&i+1<text.length()&&text.charAt(i+1)=='"'){cell.append('"');i++;}
    else if(q){q=false;closed=true;}
    else if(cell.length()==0)q=true;else throw badTable();
   }else if(!q&&(c==sep||c=='\r'||c=='\n')){
    checkCells(++cells);row.put(cell.toString());cell.setLength(0);closed=false;
    if(c!=sep){rows.put(row);row=new JSONArray();if(c=='\r'&&i+1<text.length()&&text.charAt(i+1)=='\n')i++;}
   }else cell.append(c);
  }
  if(q)throw badTable();
  if(cell.length()>0||row.length()>0||closed){checkCells(++cells);rows.put(row.put(cell.toString()));}
  if(rows.length()==0)throw new IOException();
  return rows;
 }
 static String csv(JSONArray rows,char sep)throws Exception{
  StringBuilder b=new StringBuilder();int cells=0;
  if(rows.length()==0)throw badTable();
  for(int i=0;i<rows.length();i++){
   JSONArray row=rows.optJSONArray(i);
   if(row==null||row.length()==0)throw badTable();
   cells+=row.length();checkCells(cells);
   for(int j=0;j<row.length();j++){
    if(row.get(j) instanceof JSONObject||row.get(j) instanceof JSONArray)throw badTable();
    if(j>0)b.append(sep);
    b.append('"').append((row.isNull(j)?"":row.getString(j)).replace("\"","\"\"")).append('"');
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
 static long timestamp(String clock,String ms)throws InputError{
  String[] parts=clock.split(":");
  int len=parts.length;
  int min=Integer.parseInt(parts[len-2]),sec=Integer.parseInt(parts[len-1]);
  if(min>=60||sec>=60||len==3&&parts[0].length()>8)throw new InputError("字幕时间码超出有效范围。");
  return ((len==3?Long.parseLong(parts[0]):0)*3600+min*60+sec)*1000+Integer.parseInt(ms);
 }
 static String captions(String text,int mode)throws IOException{
  StringBuilder result=new StringBuilder(mode==22?"WEBVTT\n\n":"");
  java.util.regex.Pattern time=java.util.regex.Pattern.compile("^((?:\\d{2,}:)?\\d{2}:\\d{2})[.,](\\d{3})\\s+-->\\s+((?:\\d{2,}:)?\\d{2}:\\d{2})[.,](\\d{3})(?:\\s+.*)?$");
  int index=0;
  for(String block:text.replace("\r\n","\n").replace('\r','\n').split("\n[ \t]*\n+")){
   if(block.trim().isEmpty())continue;
   String[] lines=block.trim().split("\n");
   if(lines[0].matches("(WEBVTT|STYLE|NOTE|REGION)(\\s.*)?"))continue;
   int pos=lines[0].contains("-->")?0:1;
   if(pos+1>=lines.length)throw new InputError("发现不含正文的字幕条，请检查时间码和分段。");
   java.util.regex.Matcher m=time.matcher(lines[pos].trim());
   if(!m.matches())throw new InputError("无法识别第 "+(index+1)+" 条字幕的时间码。");
   long start=timestamp(m.group(1),m.group(2)),end=timestamp(m.group(3),m.group(4));
   if(end<=start)throw new InputError("第 "+(index+1)+" 条字幕的结束时间必须晚于开始时间。");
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
  if(index==0)throw new InputError("没有发现有效的字幕条。");
  return result.toString();
 }
 static void convert(LocalMerge t,OutputStream out)throws Exception{
  if(t.mode==13){mergePdf(t,out);return;}
  try(InputStream in=t.open(t.files.get(0))){
   String s=t.mode==14||t.mode==15?office(in):utf(in);
   t.report(0,0);
   switch(t.mode){
    case 14:break; // office() already extracted the text to be written below.
    case 15:case 16:pdf(out,s,t.option,t::report);return;
    case 17:docx(out,s);return;
    case 18:s=table(s,t.option==1?'\t':',').toString(2);break;
    case 19:
     try{
      JSONTokener parser=new JSONTokener(s);
      Object value=parser.nextValue();
      if(!(value instanceof JSONArray)||parser.nextClean()!=0)throw badTable();
      s=csv((JSONArray)value,',');
     }catch(JSONException e){throw badTable();}
     break;
    case 20:s=csv(table(s,','),'\t');break;
    case 21:s=csv(table(s,'\t'),',');break;
    case 22:case 23:case 27:s=captions(s,t.mode);break;
    default:throw new IOException("Unknown conversion");
   }
   t.report(0,0);
   out.write(s.getBytes("UTF-8"));
  }
 }
}
