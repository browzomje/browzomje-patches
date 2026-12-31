#!/usr/bin/env python3
"""Run production feedback with real Android resources in a disposable cloned package.

Uses synthetic labels and toast capture. Keeps Pinterest and its session untouched.
The fixture package, APK, key and raw instrumentation output remain local.
"""
import argparse
import ast
import os
from pathlib import Path
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'app.browzomje.pinterest.feedbackfixture'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk', type=Path, default=os.environ.get('ANDROID_HOME'))
parser.add_argument('--output-dir', type=Path, default=ROOT / 'build/feedback-smoke')
args = parser.parse_args()
if args.sdk is None:
    parser.error('Supply --sdk or ANDROID_HOME')
sdk = args.sdk.resolve()
work = args.output_dir.resolve()
work.mkdir(parents=True, exist_ok=True)
log = work / 'commands.local.log'


def run(command):
    result = subprocess.run(list(map(str, command)), capture_output=True, text=True, timeout=60)
    with log.open('a') as stream:
        stream.write(result.stdout + result.stderr)
    if result.returncode:
        raise RuntimeError(f'{Path(str(command[0])).name} failed; inspect the local command log')
    return result.stdout


adb = ['adb']
if run([*adb, 'get-state']).strip() != 'device':
    parser.error('Connect one authorized test device')
# Never replace a package that may belong to another test run.
if ('package:' + PACKAGE) in run([*adb, 'shell', 'pm', 'list', 'packages', '--user', '0', PACKAGE]).splitlines():
    parser.error('Fixture package already exists; choose a clean test device')
platform = sorted(sdk.glob('platforms/*/android.jar'))[-1]
tools = sorted(sdk.glob('build-tools/*/aapt'))[-1].parent
manifest = work / 'AndroidManifest.xml'
manifest.write_text(f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{PACKAGE}">
<uses-sdk android:minSdkVersion="29" android:targetSdkVersion="36"/>
<application android:testOnly="true" android:label="Feedback fixture"/>
<instrumentation android:name="app.browzomje.extension.pinterest.FeedbackInstrumentation" android:targetPackage="{PACKAGE}"/>
</manifest>''')
res = work / 'res/values'
res.mkdir(parents=True, exist_ok=True)
(res / 'strings.xml').write_text('<resources><string name="pin_image_download_success">Fixture saved</string></resources>')
# Reuse only helper stubs; every Android API comes from the actual platform.
tree = ast.parse((ROOT / 'tests/pinterest/test_download_feedback.py').read_text())
stubs = ast.literal_eval(next(n.value for n in tree.body if isinstance(n, ast.Assign)
                            and any(isinstance(t, ast.Name) and t.id == 'STUBS' for t in n.targets)))
sources = []
for name in ('MorpheStrings', 'MorpheSettingsStore', 'PinterestReflection', 'PinterestUtils'):
    path = work / (name + '.java')
    path.write_text(stubs[f'app/browzomje/extension/pinterest/{name}.java'])
    sources.append(path)
runner = work / 'FeedbackInstrumentation.java'
runner.write_text('''package app.browzomje.extension.pinterest;
import android.app.*;import android.content.*;import android.content.res.Resources;import android.os.Bundle;
public class FeedbackInstrumentation extends Instrumentation {
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static String last(){var messages=PinterestReflection.messages;return messages.get(messages.size()-1);}
 @Override public void onCreate(Bundle args){super.onCreate(args);start();}
 @Override public void onStart(){Bundle report=new Bundle();int result=Activity.RESULT_CANCELED;
  try {runOnMainSync(()->{
   Context context=getTargetContext();Resources resources=context.getResources();
   check(resources.getIdentifier("pin_image_download_success","string","com.pinterest")==0,"stock namespace absent");
   int id=resources.getIdentifier("pin_image_download_success","string",context.getPackageName());
   check(id!=0,"cloned label exists");
   DownloadFeedback.completed(context,"fixture","Pinterest/Pins",()->{
    check(DownloadFeedback.getString(resources,id).isEmpty(),"cloned native duplicate suppressed");
   });
   check(last().equals("Fixture saved<br>Download/Pinterest/Pins"),"cloned success and destination");
   check(DownloadFeedback.getString(resources,id).equals("Fixture saved"),"native text restored outside callback");
   Resources missing=new Resources(resources.getAssets(),resources.getDisplayMetrics(),resources.getConfiguration()){
    @Override public int getIdentifier(String name,String type,String pkg){return 0;}
   };
   Context unavailable=new ContextWrapper(context){@Override public Resources getResources(){return missing;}};
   DownloadFeedback.completed(unavailable,"fallback","Pinterest/Pins",null);
   check(last().equals("Image saved<br>Download/Pinterest/Pins"),"localized missing-label fallback");
  });
  result=Activity.RESULT_OK;report.putString("stream","PASS Android feedback cloned resource namespace, duplicate suppression and missing-label fallback");
  }catch(Throwable failure){report.putString("stream","FAIL Android feedback: "+failure);}
  finish(result,report);
 }
}''')
sources += [runner, *(ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest' / (name + '.java')
                      for name in ('DownloadFeedback', 'DownloadLocation'))]
classes = work / 'classes'
classes.mkdir(exist_ok=True)
run(['javac', '-source', '17', '-target', '17', '-cp', platform, '-d', classes, *sources])
dex = work / 'dex'
dex.mkdir(exist_ok=True)
run([tools / 'd8', '--lib', platform, '--min-api', '29', '--output', dex, *classes.rglob('*.class')])
unsigned = work / 'unsigned.apk'
run([tools / 'aapt', 'package', '-f', '-M', manifest, '-S', res.parent, '-I', platform, '-F', unsigned])
with zipfile.ZipFile(unsigned, 'a') as apk:
    apk.write(dex / 'classes.dex', 'classes.dex')
key = work / 'fixture.keystore'
if not key.exists():
    run(['keytool', '-genkeypair', '-keystore', key, '-storepass', 'android', '-keypass', 'android',
         '-alias', 'fixture', '-dname', 'CN=Feedback Fixture', '-keyalg', 'RSA', '-validity', '30'])
signed = work / 'fixture.apk'
run([tools / 'apksigner', 'sign', '--ks', key, '--ks-key-alias', 'fixture', '--ks-pass', 'pass:android',
     '--key-pass', 'pass:android', '--out', signed, unsigned])
installed = False
try:
    run([*adb, 'install', '-t', '--user', '0', signed])
    installed = True
    result = run([*adb, 'shell', 'am', 'instrument', '--user', '0', '-w',
                  PACKAGE + '/app.browzomje.extension.pinterest.FeedbackInstrumentation'])
    if 'PASS Android feedback' not in result:
        raise RuntimeError('Android feedback assertions failed; inspect the local command log')
    print('PASS Android feedback cloned resource namespace, duplicate suppression and missing-label fallback')
finally:
    if installed:
        run([*adb, 'uninstall', '--user', '0', PACKAGE])
