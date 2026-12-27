from playwright.sync_api import sync_playwright
from zipfile import ZipFile
from pathlib import Path
h=ZipFile('Qingzhuan-0.7.0.apk').read('assets/index.html')
assert h==Path('assets/index.html').read_bytes()
with sync_playwright() as p:
 b=p.chromium.launch() if not Path('C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe').exists() else p.chromium.launch(channel='msedge')
 for w in [320,410]:
  t=b.new_page(viewport=dict(width=w,height=780))
  errors=[]
  t.on('pageerror',lambda e:errors.append(str(e)))
  t.set_default_timeout(15000)
  t.set_content(h.decode())
  def c(s):t.locator('[data-do="'+s+'"]').first.click()
  def pick(s,n):
   c('choose:'+s)
   t.locator('.chooser[open] [data-index="'+str(n)+'"]').click()
  c('photo');pick('photoType',1);c('back');c('bulk');c('photos');pick('photoType',2)
  assert 'mode=9' in t.locator('.localLaunch').get_attribute('href')
  pick('turn',1);pick('mirror',1);pick('tone',1)
  assert 'edit=17' in t.locator('.localLaunch').get_attribute('href')
  for tool,n,mode in [('docs',3,17),('dataFiles',7,27),('joinPDF',None,13),('decode',None,24),('joinMedia',1,26)]:
   c('toolbox');c(tool)
   if n is not None:pick('kind',n)
   assert 'mode='+str(mode)+'&' in t.locator('.localLaunch').get_attribute('href')
  c('toolbox');c('pdfPages');pick('photoLimit',2);c('toolbox');c('soundTrack')
  assert 'mode=11' in t.locator('.localLaunch').get_attribute('href')
  c('toolbox');c('tools');c('edit:2:MOV')
  c('choose:target')
  t.locator('.filterChoice').fill('MP4')
  t.locator('.chooser[open] .choiceCard:visible').first.click()
  pick('分辨率',2)
  assert '720p' in t.inner_text('main')
  c('bulk');c('local')
  pick('localMode',3);pick('localOption',1);pick('localExtra',2)
  print(w,t.locator('.localLaunch').get_attribute('href'))
  assert t.evaluate('document.documentElement.scrollWidth<=innerWidth')
  t.set_content(h.decode().replace("let changing=false","window.runCheck=()=>{let count=0,ks=new Set(); for(let i=0;i<sources.length;i++)for(let s of words(sources[i])){start(i,s);for(let f of targetList()){out=f;reset();let html=edit();if(html.includes('undefined'))throw Error(s+f);stats();for(let [k,opts] of flat()){ks.add(k);for(let [x,d] of opts)if(!d)throw Error(k)}count++}}return [count,ks.size]};let changing=false"))
  count,keys=t.evaluate('runCheck()')
  assert count>=1109 and keys>=168 and not errors,errors
  print(count,keys)
 b.close()
