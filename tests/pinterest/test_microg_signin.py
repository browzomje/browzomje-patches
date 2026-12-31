#!/usr/bin/env python3
"""Exercise the production MicroG 8 guard and preserve picker launch arguments."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest/MicroGSignIn.java'
STUBS = {
    'android/content/Intent.java': '''package android.content; public class Intent {
        public final String action; public String pkg;
        public Intent(String action){this.action=action;} public Intent setPackage(String p){pkg=p;return this;}
    }''',
    'android/content/IntentSender.java': '''package android.content; public class IntentSender {
        public static class SendIntentException extends Exception {}
    }''',
    'android/content/pm/PackageManager.java': '''package android.content.pm; public class PackageManager {
        public String installed="app.morphe.android.gms"; public int checks;
        public Object resolveService(android.content.Intent i,int flags){checks++;
            if(!i.pkg.equals("app.morphe.android.gms")||!i.action.equals(i.pkg+".auth.api.identity.service.signin.START"))throw new AssertionError("inconsistent provider");
            return i.pkg.equals(installed)?new Object():null;
        }
    }''',
    'android/app/Application.java': '''package android.app; public class Application {
        public final android.content.pm.PackageManager pm=new android.content.pm.PackageManager();
        public android.content.pm.PackageManager getPackageManager(){return pm;}
    }''',
    'android/os/Bundle.java': 'package android.os; public class Bundle {public int mode;}',
    'android/os/Build.java': 'package android.os; public class Build {public static class VERSION {public static int SDK_INT=33;}}',
    'android/app/ActivityOptions.java': '''package android.app; public class ActivityOptions {
        public static final int MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE=2,MODE_BACKGROUND_ACTIVITY_START_ALLOWED=1;
        private int mode;public static ActivityOptions makeBasic(){return new ActivityOptions();}
        public void setPendingIntentBackgroundActivityStartMode(int m){mode=m;}
        public android.os.Bundle toBundle(){var b=new android.os.Bundle();b.mode=mode;return b;}
    }''',
    'android/app/Activity.java': '''package android.app; public class Activity {
        public boolean finishing,fail;public android.os.Bundle received;
        public boolean isFinishing(){return finishing;}
        public void startIntentSenderForResult(android.content.IntentSender sender,int request,android.content.Intent fill,int mask,int values,int extra,android.os.Bundle options)throws android.content.IntentSender.SendIntentException {
            if(sender!=app.browzomje.extension.pinterest.MicroGTest.sender||fill!=app.browzomje.extension.pinterest.MicroGTest.fill||request!=42||mask!=3||values!=4||extra!=5)throw new AssertionError("picker arguments changed");
            received=options;if(fail)throw new android.content.IntentSender.SendIntentException();
        }
    }''',
    'app/browzomje/extension/pinterest/MorpheSettingsStore.java': '''package app.browzomje.extension.pinterest; class MorpheSettingsStore {
        static android.app.Application context;static android.app.Application appContext(){return context;}
    }''',
    'app/browzomje/extension/pinterest/MorpheStrings.java': '''package app.browzomje.extension.pinterest;class MorpheStrings {
        static final String MICROG_SIGNIN_MISSING="missing";static String get(String key){return key;}
    }''',
    'app/browzomje/extension/pinterest/PinterestUtils.java': '''package app.browzomje.extension.pinterest;class PinterestUtils {
        static int missing;static void showNativeToast(android.app.Application c,String text){if(!text.equals("missing"))throw new AssertionError();missing++;}
    }''',
    'app/browzomje/extension/pinterest/MicroGTest.java': '''package app.browzomje.extension.pinterest; public class MicroGTest {
        public static final android.content.IntentSender sender=new android.content.IntentSender();
        public static final android.content.Intent fill=new android.content.Intent("fixture");
        static void check(boolean pass){if(!pass)throw new AssertionError();}
        static void launch(android.app.Activity a,android.os.Bundle b)throws Exception {MicroGSignIn.launch(a,sender,42,fill,3,4,5,b);}
        public static void main(String[] args)throws Exception {
            check(!MicroGSignIn.canStart());MorpheSettingsStore.context=new android.app.Application();
            check(MicroGSignIn.canStart());var pm=MorpheSettingsStore.context.pm;
            pm.installed="app.revanced.android.gms";check(!MicroGSignIn.canStart());check(PinterestUtils.missing==1);
            pm.installed=null;check(!MicroGSignIn.canStart());check(PinterestUtils.missing==2);
            var activity=new android.app.Activity();launch(activity,null);check(activity.received==null);
            android.os.Build.VERSION.SDK_INT=34;launch(activity,null);check(activity.received.mode==1);
            android.os.Build.VERSION.SDK_INT=36;launch(activity,null);check(activity.received.mode==2);
            var original=new android.os.Bundle();launch(activity,original);check(activity.received==original);
            activity.finishing=true;launch(activity,null);check(activity.received==null);
            activity.fail=true;try{launch(activity,null);throw new AssertionError();}catch(android.content.IntentSender.SendIntentException expected){}
            System.out.println("PASS MicroG 8 provider, missing/legacy provider guard and preserved credential picker launch");
        }
    }''',
}
with tempfile.TemporaryDirectory(prefix='pinterest-microg-') as temp:
    files = []
    for name, content in STUBS.items():
        path = Path(temp) / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        files.append(str(path))
    subprocess.run(['javac', '-d', temp, *files, str(SOURCE)], check=True)
    subprocess.run(['java', '-cp', temp, 'app.browzomje.extension.pinterest.MicroGTest'], check=True)
