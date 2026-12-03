"""Exercise native list-menu download options using runtime supplied class tokens."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'app/browzomje/extension/pinterest'
SOURCE = ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest'
FIXTURES = {
 'android/content/Context.java': '''package android.content;
public class Context {
 public static int label = 42;
 public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
 public String getPackageName() { return "fixture.app"; }
}''',
 'android/content/res/Resources.java': '''package android.content.res;
public class Resources { public int getIdentifier(String n,String t,String p) { return android.content.Context.label; } }''',
 'kotlin/Pair.java': '''package kotlin;
public record Pair(Object first, Object second) {}''',
 f'{PACKAGE}/MorpheSettingsStore.java': '''package app.browzomje.extension.pinterest;
class MorpheSettingsStore {
 static boolean enabled = true;
 static android.content.Context appContext() { return new android.content.Context(); }
 static boolean isLongPressDownloadEnabled() { return enabled; }
}''',
 f'{PACKAGE}/MorpheLog.java': '''package app.browzomje.extension.pinterest;
class MorpheLog { static final String BOARD="board"; static void w(String tag,String message,Throwable failure) {} }''',
 f'{PACKAGE}/BoardDownloadHandler.java': '''package app.browzomje.extension.pinterest;
class BoardDownloadHandler { static Object selected; static void downloadSinglePin(android.content.Context c,Object p) { selected=p; } }''',
 f'{PACKAGE}/ComposeDownloadTest.java': '''package app.browzomje.extension.pinterest;
import java.util.ArrayList;
public class ComposeDownloadTest {
 public interface NativeOption { Object iconAndLabel(); String getAnalyticsName(); }
 public interface ChangedOption { Object iconAndLabel(); String getAnalyticsName(); }
 public enum Icon { DOWNLOAD }
 public enum ChangedIcon { DOWNLOAD }
 static void check(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
 public static void main(String[] args) throws Exception {
  var options=new ArrayList<Object>();
  ComposePinDownload.append(options);
  check(options.isEmpty(),"unconfigured menu leaves native options alone");
  ComposePinDownload.configure(NativeOption.class, Icon.class);
  ComposePinDownload.append(options);
  check(options.size()==1,"one download option added");
  NativeOption option=(NativeOption)options.get(0);
  kotlin.Pair pair=(kotlin.Pair)option.iconAndLabel();
  check(pair.first()==Icon.DOWNLOAD && pair.second().equals(42),"native icon and resource label");
  check(option.equals(option) && !option.equals(new Object()),"proxy identity");
  Object pin=new Object();
  check(ComposePinDownload.download(option,pin) && BoardDownloadHandler.selected==pin,"exact selected Pin reaches download");
  check(!ComposePinDownload.download(new Object(),pin),"native options retain native dispatch");
  ComposePinDownload.configure(ChangedOption.class, ChangedIcon.class);
  options.clear(); ComposePinDownload.append(options);
  check(options.get(0) instanceof ChangedOption,"renamed interface supplied by patch");
  check(((kotlin.Pair)((ChangedOption)options.get(0)).iconAndLabel()).first()==ChangedIcon.DOWNLOAD,"renamed icon supplied by patch");
  MorpheSettingsStore.enabled=false; BoardDownloadHandler.selected=null;
  check(ComposePinDownload.download(options.get(0),pin) && BoardDownloadHandler.selected==null,"disabled stale action cannot download");
  options.clear(); ComposePinDownload.append(options); check(options.isEmpty(),"disabled action absent");
  MorpheSettingsStore.enabled=true; android.content.Context.label=0;
  ComposePinDownload.append(options); check(options.isEmpty(),"missing native label fallback");
  android.content.Context.label=42; ComposePinDownload.configure(Object.class, Icon.class);
  ComposePinDownload.append(options); check(options.isEmpty(),"non-interface is rejected");
  System.out.println("PASS Compose menu class tokens, exact selection, native fallback and disabled action");
 }
}''',
}
with tempfile.TemporaryDirectory() as tmp:
    paths=[]
    for name, body in FIXTURES.items():
        path=Path(tmp)/name
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text(body)
        paths.append(str(path))
    subprocess.run(['javac','-d',tmp,*paths,str(SOURCE/'ComposePinDownload.java')],check=True)
    subprocess.run(['java','-cp',tmp,'app.browzomje.extension.pinterest.ComposeDownloadTest'],check=True)
