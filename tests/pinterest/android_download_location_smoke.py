#!/usr/bin/env python3
"""Test production folder routing against MediaStore on an authorized Android 10+ device.

Builds a separate synthetic instrumentation APK, inserts tiny owned fixture images,
checks their actual paths, and deletes those rows and the test package afterwards.
No Pinterest account, original APK, existing image or app data is read or changed.
"""
import argparse
import ast
import os
from pathlib import Path
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest'
PACKAGE = 'app.browzomje.pinterest.folderfixture'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--serial', required=True)
parser.add_argument('--adb-server-port', type=int, default=5037)
parser.add_argument('--sdk', type=Path, default=os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT'))
parser.add_argument('--output-dir', type=Path, default=ROOT / 'build/pinterest-storage-smoke')
args = parser.parse_args()
if args.sdk is None:
    parser.error('Set ANDROID_HOME or supply --sdk')
args.sdk = args.sdk.resolve()
work = args.output_dir.resolve()
work.mkdir(parents=True, exist_ok=True)
log = work / 'commands.local.log'
adb = [str(args.sdk / 'platform-tools/adb'), '-P', str(args.adb_server_port), '-s', args.serial]


def run(command, timeout=60):
    result = subprocess.run(list(map(str, command)), capture_output=True, text=True, timeout=timeout)
    with log.open('a') as stream:
        stream.write(result.stdout + result.stderr)
    if result.returncode:
        raise RuntimeError(f'{Path(str(command[0])).name} failed; details retained in {log}')
    return result.stdout


sdk_level = int(run([*adb, 'shell', 'getprop', 'ro.build.version.sdk']).strip())
if sdk_level < 29:
    parser.error('The MediaStore Downloads test requires Android 10 or later')
platform = sorted(args.sdk.glob('platforms/*/android.jar'))[-1]
tools = sorted((args.sdk / 'build-tools').glob('*/aapt'))[-1].parent
manifest = work / 'AndroidManifest.xml'
manifest.write_text(f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{PACKAGE}">
<uses-sdk android:minSdkVersion="29" android:targetSdkVersion="36"/>
<application android:debuggable="true" android:testOnly="true" android:label="Folder storage fixture"/>
<instrumentation android:name="app.browzomje.extension.pinterest.FolderStorageInstrumentation" android:targetPackage="{PACKAGE}"/>
</manifest>''')
tree = ast.parse((ROOT / 'tests/pinterest/test_settings_dependencies.py').read_text())
stubs = ast.literal_eval(next(n.value for n in tree.body if isinstance(n, ast.Assign)
                             and any(isinstance(t, ast.Name) and t.id == 'STUBS' for t in n.targets)))
sources = []
for name in ('MorpheLog', 'PinMenuFilter'):
    path = work / (name + '.java')
    path.write_text(stubs[f'app/browzomje/extension/pinterest/{name}.java'])
    sources.append(path)
runner = work / 'FolderStorageInstrumentation.java'
runner.write_text('''package app.browzomje.extension.pinterest;
import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import java.util.*;

public class FolderStorageInstrumentation extends Instrumentation {
 private final List<Uri> rows=new ArrayList<>();
 private void check(boolean passed,String message){if(!passed)throw new AssertionError(message);}
 @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
 @Override public void onStart(){
  Bundle report=new Bundle();int result=Activity.RESULT_CANCELED;
  ContentResolver resolver=getTargetContext().getContentResolver();
  try {
   var prefs=getTargetContext().getSharedPreferences("fixture",0);
   var cached=MorpheSettingsStore.class.getDeclaredField("cachedPrefs");cached.setAccessible(true);cached.set(null,prefs);
   check(MorpheSettingsStore.downloadFolder().isEmpty(),"new install preserves defaults");
   image(resolver,"Download/Pinterest/Pins");
   MorpheSettingsStore.setDownloadFolder("FolderFixture/Pins");
   image(resolver,"Download/FolderFixture/Pins");
   check(DownloadLocation.videoPath("fixture.mp4").equals("FolderFixture/Pins/fixture.mp4"),"direct video route");
   MorpheSettingsStore.setDownloadFolder(DownloadLocation.fromDocumentId("primary:Pictures/FolderFixture/Pins"));
   image(resolver,"Pictures/FolderFixture/Pins");
   MorpheSettingsStore.setDownloadFolder(DownloadLocation.fromDocumentId("primary:DCIM/FolderFixture/Pins"));
   image(resolver,"DCIM/FolderFixture/Pins");
   MorpheSettingsStore.setDownloadFolder("");
   check(DownloadLocation.videoPath("fixture.mp4").equals("fixture.mp4"),"default video path restored");
   image(resolver,"Download/Pinterest/Pins");
   report.putString("stream","\\nPASS native Android storage: Download/Pictures/DCIM/default/reset paths, image bytes and metadata\\n");
   result=Activity.RESULT_OK;
  } catch(Throwable error) {
   report.putString("stream","\\nFAIL native Android storage: "+error+"\\n");
  } finally {
   for(Uri uri:rows)resolver.delete(uri,null,null);
  }
  finish(result,report);
 }
 private void image(ContentResolver resolver,String expected)throws Exception {
  ContentValues values=new ContentValues();
  values.put(MediaStore.MediaColumns.RELATIVE_PATH,"Pictures/100PINT/Pins");
  values.put(MediaStore.MediaColumns.DISPLAY_NAME,"folder_fixture_"+System.nanoTime()+".png");
  values.put(MediaStore.MediaColumns.MIME_TYPE,"image/png");
  values.put(MediaStore.MediaColumns.IS_PENDING,1);
  Uri uri=NativeImageStorage.insert(resolver,MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
  check(uri!=null,"insert returned a row");rows.add(uri);
  byte[] png=android.util.Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jf9sAAAAASUVORK5CYII=",0);
  try(var output=resolver.openOutputStream(uri)){output.write(png);}
  ContentValues complete=new ContentValues();complete.put(MediaStore.MediaColumns.IS_PENDING,0);resolver.update(uri,complete,null,null);
  try(Cursor cursor=resolver.query(uri,new String[]{MediaStore.MediaColumns.RELATIVE_PATH,MediaStore.MediaColumns.MIME_TYPE},null,null,null)){
   check(cursor!=null&&cursor.moveToFirst(),"saved image can be queried");
   check(cursor.getString(0).replaceAll("/+$", "").equals(expected),"actual MediaStore destination");
   check(cursor.getString(1).equals("image/png"),"MIME preserved");
  }
  try(var input=resolver.openInputStream(uri);var bytes=new java.io.ByteArrayOutputStream()){
   byte[] buffer=new byte[256];int count;while((count=input.read(buffer))!=-1)bytes.write(buffer,0,count);
   check(Arrays.equals(png,bytes.toByteArray()),"image bytes preserved");
  }
  check(values.getAsString(MediaStore.MediaColumns.RELATIVE_PATH).equals("Pictures/100PINT/Pins"),"native caller values unchanged");
 }
}
''')
sources += [runner, *(SOURCE / (name + '.java') for name in ('MorpheSettingsStore', 'DownloadLocation', 'NativeImageStorage'))]
classes = work / 'classes'
classes.mkdir(exist_ok=True)
run(['javac', '-source', '17', '-target', '17', '-cp', platform, '-d', classes, *sources])
dex = work / 'dex'
dex.mkdir(exist_ok=True)
run([tools / 'd8', '--lib', platform, '--min-api', '29', '--output', dex, *classes.rglob('*.class')])
unsigned = work / 'unsigned.apk'
run([tools / 'aapt', 'package', '-f', '-M', manifest, '-I', platform, '-F', unsigned])
with zipfile.ZipFile(unsigned, 'a') as apk:
    apk.write(dex / 'classes.dex', 'classes.dex')
key = work / 'fixture.keystore'
if not key.exists():
    run(['keytool', '-genkeypair', '-keystore', key, '-storepass', 'android', '-keypass', 'android',
         '-alias', 'fixture', '-dname', 'CN=Storage Fixture', '-keyalg', 'RSA', '-validity', '30'])
signed = work / 'fixture.apk'
run([tools / 'apksigner', 'sign', '--ks', key, '--ks-key-alias', 'fixture', '--ks-pass', 'pass:android',
     '--key-pass', 'pass:android', '--out', signed, unsigned])
installed = False
try:
    run([*adb, 'install', '-r', '-t', '--user', '0', signed])
    installed = True
    result = run([*adb, 'shell', 'am', 'instrument', '--user', '0', '-w',
                  PACKAGE + '/app.browzomje.extension.pinterest.FolderStorageInstrumentation'])
    if 'PASS native Android storage:' not in result:
        raise RuntimeError(f'Android storage assertions failed; details retained in {log}')
    print('PASS Android API', sdk_level, 'MediaStore Download/Pictures/DCIM/default/reset paths, image bytes and metadata')
finally:
    if installed:
        run([*adb, 'uninstall', '--user', '0', PACKAGE])
