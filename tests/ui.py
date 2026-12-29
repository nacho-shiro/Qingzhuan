from playwright.sync_api import sync_playwright
from zipfile import ZipFile
from pathlib import Path
import argparse
import re
from urllib.parse import parse_qs, urlsplit
args=argparse.ArgumentParser()
args.add_argument('--apk',default='build/dev.apk')
args.add_argument('--screenshots',action='store_true')
cli=args.parse_args()
with ZipFile(cli.apk) as apk:
 assert apk.testzip() is None
 assert {'AndroidManifest.xml','classes.dex','assets/index.html'}<=set(apk.namelist())
 assert not any(n.endswith(('.jks','.keystore','.p12','.mp4')) for n in apk.namelist())
 h=apk.read('assets/index.html')
version=re.search('android:versionName="([^"]+)"',Path('AndroidManifest.xml').read_text(encoding='utf8')).group(1)
assert '轻转 '+version in h.decode()
assert h==Path('assets/index.html').read_bytes()
with sync_playwright() as p:
 b=p.chromium.launch() if not Path('C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe').exists() else p.chromium.launch(channel='msedge')
 for w in [320,390,410]:
  t=b.new_page(viewport=dict(width=w,height=844),color_scheme="dark" if w==410 else "light",has_touch=True)
  errors=[]
  t.on('pageerror',lambda e:errors.append(str(e)))
  t.set_default_timeout(15000)
  t.route('**/*',lambda r:r.fulfill(body=h,content_type="text/html; charset=utf-8"))
  t.goto('https://qingzhuan.invalid/')
  def fit():
   assert t.evaluate('document.documentElement.scrollWidth<=innerWidth')
  def capture(name):
   fit()
   if cli.screenshots and w==390:
    t.wait_for_timeout(550)
    if name=='toolbox':
     t.set_viewport_size({'width':w,'height':t.evaluate('document.documentElement.scrollHeight')})
     t.wait_for_timeout(150)
    t.screenshot(path='docs/'+name+'.png',full_page=True)
    t.set_viewport_size({'width':w,'height':844})
  def launch():
   return parse_qs(urlsplit(t.locator('.localLaunch').get_attribute('href')).query)
  def c(s):t.locator('[data-do="'+s+'"]').first.click()
  def pick(s,n):
   c('choose:'+s)
   t.locator('.chooser[open] [data-index="'+str(n)+'"]').click()
  capture('home')
  c('toolbox');capture('toolbox')
  c('local');c('back')
  assert '本地工具' in t.inner_text('main')
  c('bulk');capture('bulk')
  c('local');t.evaluate("window.qzBack()")
  assert '批量工具' in t.inner_text('main')
  c('home');c('photo');pick('photoType',1)
  assert t.locator('[data-do="choose:photoQuality"]').count()==0
  c('styles');t.locator('#photoName').fill('蓝图 <样本>');c('newStyle')
  assert '蓝图 <样本>' in t.inner_text('main')
  c('back');c('back');c('bulk');c('photos')
  pick('photoType',0);c('styles');c('useStyle:0')
  assert launch()['mode']==['8']
  t.reload();c('photo');c('styles');c('askStyle:0');c('noStyleDelete')
  c('askStyle:0');c('deleteStyle:0')
  assert '蓝图 <样本>' not in t.inner_text('main')
  c('back');c('bulk');c('photos');pick('photoType',2)
  assert 'mode=9' in t.locator('.localLaunch').get_attribute('href')
  pick('turn',1);pick('mirror',1);pick('tone',1)
  assert 'edit=17' in t.locator('.localLaunch').get_attribute('href')
  for tool,n,mode in [('docs',3,17),('dataFiles',7,27),('joinPDF',None,13),('decode',None,24),('joinMedia',1,26)]:
   c('toolbox');c(tool)
   if n is not None:pick('kind',n)
   assert 'mode='+str(mode)+'&' in t.locator('.localLaunch').get_attribute('href')
  c('toolbox');c('photo');c('styles');c('sampleStyle:0')
  assert launch()['extra']==['1']
  c('toolbox');c('pdfPages')
  assert launch()['extra']==['0']
  pick('pdfLimit',2)
  assert launch()['extra']==['2']
  for tool in ['photo','photos']:
   c('toolbox');c(tool)
   assert launch()['extra']==['1']
  t.reload();c('toolbox');c('pdfPages')
  assert launch()['extra']==['2']
  c('toolbox');c('photo')
  assert launch()['extra']==['0']
  c('toolbox');c('soundTrack')
  assert 'mode=11' in t.locator('.localLaunch').get_attribute('href')
  c('toolbox');c('tools');c('edit:2:MOV')
  c('choose:target')
  t.locator('.filterChoice').fill('MP4')
  t.locator('.chooser[open] .choiceCard:visible').first.click()
  pick('分辨率',2)
  assert '720p' in t.inner_text('main')
  c('bulk');c('local')
  pick('localMode',3);pick('localOption',1);pick('localExtra',2)
  assert launch()['extra']==['2'] and launch()['option']==['1']
  seen=set()
  for tool,choice,ids in [('local','localMode',range(4)),('photo','photoType',range(4,7)),('photos','photoType',range(7,10)),('docs','kind',range(14,18)),('dataFiles','kind',[18,18,19,20,21,22,23,27]),('joinMedia','kind',[25,26]),('decode',None,[24]),('pdfPages',None,[10]),('joinPDF',None,[13]),('soundTrack',None,[11]),('muteVideo',None,[12])]:
   c('toolbox');c(tool)
   for i,mode in enumerate(ids):
    if choice:pick(choice,i)
    assert launch()['mode']==[str(mode)]
    if mode==18:assert launch()['option']==[str(i)]
    fit()
    seen.add(mode)
   c('back')
   assert '本地工具' in t.inner_text('main')
  assert seen==set(range(28))
  c('toolbox');c('tools');c('edit:2:MOV');c('preview');c('go')
  c('saved')
  assert t.locator('.localLaunch').get_attribute('href')=='qingzhuan://records'
  c('history');c('removeRecord:0');c('keepRecord')
  c('removeRecord:all');c('confirmRecord');t.reload()
  c('saved');c('history')
  assert t.locator('.hrow').count()==0
  c('bulk');c('local')
  print(w,t.locator('.localLaunch').get_attribute('href'))
  assert t.evaluate('document.documentElement.scrollWidth<=innerWidth')
  t.set_content(h.decode().replace("let changing=false","window.runCheck=()=>{let count=0,ks=new Set(); for(let i=0;i<sources.length;i++)for(let s of words(sources[i])){start(i,s);for(let f of targetList()){out=f;reset();let html=edit();if(html.includes('undefined'))throw Error(s+f);stats();for(let [k,opts] of flat()){ks.add(k);for(let [x,d] of opts)if(!d)throw Error(k)}count++}}return [count,ks.size]};let changing=false"))
  count,keys=t.evaluate('runCheck()')
  assert count>=1109 and keys>=168 and not errors,errors
  print(count,keys)
 b.close()
