"""Check release payload, provenance, production identity and test-code separation."""
from pathlib import Path
from zipfile import ZipFile
import argparse
import subprocess
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument('--apk', required=True)
parser.add_argument('--source')
args = parser.parse_args()
manifest = ET.parse('AndroidManifest.xml').getroot()
android = '{http://schemas.android.com/apk/res/android}'
assert manifest.attrib['package'] == 'app.qingzhuan'
version = manifest.attrib[android+'versionName']
version_code = manifest.attrib[android+'versionCode']
assert version_code.isdecimal() and int(version_code)>0
assert Path('CHANGELOG.md').read_text(encoding='utf8').splitlines()[0]=='# '+version
assert '轻转 '+version+' 数据处理说明' in Path('PRIVACY.md').read_text(encoding='utf8')
assert f'版本号 {version}，versionCode {version_code}，' in Path('RELEASE-CHECKLIST.md').read_text(encoding='utf8')
release=Path('docs/release.md').read_text(encoding='utf8')
assert release.startswith('# 轻转 '+version+' · Android')
assert f'Qingzhuan-{version}.apk' in release
assert '轻转 '+version+' · Android' in Path('assets/index.html').read_text(encoding='utf8')
assert not any(element.tag.startswith('uses-permission') for element in manifest)
assert not manifest.findall('instrumentation')
assert manifest.find('application').attrib.get(android+'debuggable','false') == 'false'
with ZipFile(args.apk) as package:
    assert not package.testzip()
    names = set(package.namelist())
    assert len(names) == len(package.infolist())
    assert names == {'assets/index.html','classes.dex','resources.arsc',
                     'res/drawable/icon.xml','AndroidManifest.xml'}, names
    assert package.read('assets/index.html') == Path('assets/index.html').read_bytes()
    dex = package.read('classes.dex')
    assert b'Lapp/qingzhuan/MainActivity;' in dex
    assert b'Lapp/qingzhuan/Smoke' not in dex and b'app.qingzhuan.qa.fixture' not in dex
    print('APK payload OK',version)
if args.source:
    with ZipFile(args.source) as source:
        assert not source.testzip()
        prefix = 'Qingzhuan-'+version+'/'
        assert all(p.startswith(prefix) for p in source.namelist())
        names = {p[len(prefix):] for p in source.namelist() if not p.endswith('/')}
        tracked = set(subprocess.check_output(['git','ls-tree','-r','--name-only','HEAD']).decode().splitlines())
        assert names == tracked
        for name in names:
            assert not name.startswith(('.tools/', 'build/', 'dist/', '.git/'))
            assert not name.lower().endswith(('.jks','.p12','.key','.pem','.dpapi','.apk','.idsig'))
            assert source.read(prefix+name) == subprocess.check_output(['git','show','HEAD:'+name])
        print('Source matches HEAD:',len(names),'files')
