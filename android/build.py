from pathlib import Path
import zipfile, subprocess, shutil, secrets, hashlib, os, struct
import xml.etree.ElementTree as ET

BASE = Path(__file__).resolve().parent
TOOLS = Path(os.environ.get('FUBIAN_ANDROID_TOOLS', str(BASE / 'tools')))
SOURCE = BASE
SITE = BASE.parent
OUT = BASE / 'dist'
OUT.mkdir(exist_ok=True)
for name in ('jdk', 'platform', 'build-tools'):
    dest = TOOLS / name
    if not dest.exists():
        print('Extracting', name, flush=True)
        with zipfile.ZipFile(TOOLS / (name + '.zip')) as z: z.extractall(dest)
JAVAC = next((TOOLS/'jdk').rglob('javac.exe'))
JAVA = JAVAC.with_name('java.exe')
JAR = next((TOOLS/'platform').rglob('android.jar'))
BT = next((TOOLS/'build-tools').rglob('aapt2.exe')).parent
manifest = SOURCE / 'AndroidManifest.xml'
android = '{http://schemas.android.com/apk/res/android}'
app = ET.parse(manifest).getroot()
version = app.attrib[android + 'versionName']
min_sdk = app.find('uses-sdk').attrib[android + 'minSdkVersion']
BUILD = BASE/'build'
for folder in ('classes','dex','res/drawable','assets/icons'):
    (BUILD/folder).mkdir(parents=True, exist_ok=True)
shutil.copy2(SITE/'icons/review-192.png', BUILD/'res/drawable/icon.png')
for path in (SITE/'icons').glob('*.png'): shutil.copy2(path, BUILD/'assets/icons'/path.name)
html = (SITE/'index.html').read_text(encoding='utf-8').strip() + '\n'
(BUILD/'assets/index.html').write_bytes(html.encode('utf-8'))
shutil.copy2(SITE/'manifest.webmanifest', BUILD/'assets/manifest.webmanifest')
def run(*args):
    args = [str(x) for x in args]
    print('Running', Path(args[0]).name, flush=True)
    subprocess.run(args, check=True)
run(JAVAC, '-encoding','UTF-8','-source','8','-target','8','-classpath',JAR,'-d',BUILD/'classes',*(SOURCE/'src').rglob('*.java'))
run(JAVA,'-cp',BT/'lib/d8.jar','com.android.tools.r8.D8','--lib',JAR,'--min-api',min_sdk,'--output',BUILD/'dex',* (BUILD/'classes').rglob('*.class'))
run(BT/'aapt2.exe','compile','--dir',BUILD/'res','-o',BUILD/'resources.zip')
run(BT/'aapt2.exe','link','-o',BUILD/'unsigned.apk','-I',JAR,'--manifest',manifest,'-A',BUILD/'assets',BUILD/'resources.zip')
with zipfile.ZipFile(BUILD/'unsigned.apk') as original, zipfile.ZipFile(BUILD/'repacked.apk','w',compression=zipfile.ZIP_DEFLATED) as z:
    for item in original.infolist():
        z.writestr(item.filename, original.read(item), compress_type=item.compress_type)
    z.write(BUILD/'dex/classes.dex','classes.dex')
run(BT/'zipalign.exe','-f','4',BUILD/'repacked.apk',BUILD/'aligned.apk')
SIGN = SITE/'android/signing'
SIGN.mkdir(parents=True,exist_ok=True)
password_file = SIGN/'password.txt'
if not password_file.exists(): password_file.write_text(secrets.token_urlsafe(24),encoding='ascii')
password = password_file.read_text(encoding='ascii')
if not (SIGN/'release.jks').exists():
    run(JAVAC.with_name('keytool.exe'),'-genkeypair','-keystore',SIGN/'release.jks','-storepass',password,'-keypass',password,'-alias','fubian','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=Fubian Study, O=Lagom, C=CN')
apk = OUT/f'Fubian-{version}.apk'
run(JAVA,'-jar',BT/'lib/apksigner.jar','sign','--v4-signing-enabled','false','--ks',SIGN/'release.jks','--ks-pass','file:'+str(password_file),'--ks-key-alias','fubian','--out',apk,BUILD/'aligned.apk')
run(JAVA,'-jar',BT/'lib/apksigner.jar','verify','--verbose','--print-certs',apk)
run(BT/'zipalign.exe','-c','4',apk)
run(BT/'aapt2.exe','dump','badging',apk)
with zipfile.ZipFile(apk) as z:
    assert z.testzip() is None
    # Android 11+ rejects compressed or misaligned resource tables.
    resources = z.getinfo('resources.arsc')
    assert resources.compress_type == zipfile.ZIP_STORED
    with apk.open('rb') as stream:
        stream.seek(resources.header_offset + 26)
        name_length, extra_length = struct.unpack('<HH', stream.read(4))
    assert (resources.header_offset + 30 + name_length + extra_length) % 4 == 0
    assert {'classes.dex','AndroidManifest.xml','assets/index.html'} <= set(z.namelist())
    assert z.read('assets/index.html').decode('utf-8') == html
print('APK:',apk,'bytes:',apk.stat().st_size,'SHA256:',hashlib.sha256(apk.read_bytes()).hexdigest(),flush=True)
