#!/usr/bin/env python3
"""Persistent progress view identity, queued notices and Activity recreation."""
import ast,subprocess,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
tree=ast.parse(Path(__file__).with_name('test_image_download_button.py').read_text())
files=ast.literal_eval(next(n.value for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='files' for t in n.targets)))
files.pop('app/browzomje/extension/pinterest/ButtonTest.java')
files['android/view/View.java']=files['android/view/View.java'].replace('public static final int VISIBLE=0,GONE=8;','public static final int VISIBLE=0,GONE=8,ACCESSIBILITY_LIVE_REGION_POLITE=1;').replace(' public void setTag(', ' public void setAccessibilityLiveRegion(int n){}public interface OnApplyWindowInsetsListener {WindowInsets onApplyWindowInsets(View v,WindowInsets i);}public void setOnApplyWindowInsetsListener(OnApplyWindowInsetsListener l){}public void requestApplyInsets(){}public void setClickable(boolean b){}\n public void setTag(')
files['android/graphics/Color.java']=files['android/graphics/Color.java'].replace('BLACK=0xff000000','WHITE=0xffffffff,BLACK=0xff000000')
files['android/widget/LinearLayout.java']=files['android/widget/LinearLayout.java'].replace('public static int HORIZONTAL','public LinearLayout(android.content.Context c){super(c);}public LinearLayout(){super();}public static int HORIZONTAL')
files['android/widget/FrameLayout.java']=files['android/widget/FrameLayout.java'].replace('public LayoutParams(int w,int h,int gravity)', 'public int leftMargin,rightMargin,bottomMargin;public LayoutParams(int w,int h,int gravity)')
files['android/view/Gravity.java']=files['android/view/Gravity.java'].replace('CENTER=17','BOTTOM=80,CENTER=17')
files['android/view/ViewGroup.java']=files['android/view/ViewGroup.java'].replace('public void addView(View v,LayoutParams p)', 'public void addView(View v){addView(v,v.getLayoutParams());}public void addView(View v,LayoutParams p)')
files.update({
'android/view/WindowInsets.java':'package android.view;public class WindowInsets {public int getSystemWindowInsetBottom(){return 12;}}',
'android/view/Window.java':'package android.view;public class Window {public final android.widget.FrameLayout decor=new android.widget.FrameLayout();public View getDecorView(){return decor;}}',
'android/os/Bundle.java':'package android.os;public class Bundle {}',
'android/os/Looper.java':'package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}',
'android/os/Handler.java':'''package android.os;public class Handler {record Pending(Runnable r,long delay){}static java.util.List<Pending> tasks=new java.util.ArrayList<>();public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}public boolean postDelayed(Runnable r,long d){tasks.add(new Pending(r,d));return true;}public static void flush(long delay){for(var t:new java.util.ArrayList<>(tasks))if(t.delay==delay){tasks.remove(t);t.r.run();}}}''',
'android/content/Context.java':'package android.content;public class Context {public Context getApplicationContext(){return android.app.Application.instance;}public android.content.res.Resources getResources(){return new android.content.res.Resources();}public android.graphics.drawable.Drawable getDrawable(int n){return new android.graphics.drawable.Drawable();}}',
'android/app/Application.java':'''package android.app;public class Application extends android.content.Context {public static Application instance=new Application();public ActivityLifecycleCallbacks callback;public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){callback=c;}public interface ActivityLifecycleCallbacks {void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivityDestroyed(Activity a);void onActivityCreated(Activity a,android.os.Bundle b);void onActivityStarted(Activity a);void onActivityStopped(Activity a);void onActivitySaveInstanceState(Activity a,android.os.Bundle b);}}''',
'android/app/Activity.java':'package android.app;public class Activity extends android.content.Context {public final android.view.Window window=new android.view.Window();public boolean isFinishing(){return false;}public boolean isDestroyed(){return false;}public android.view.Window getWindow(){return window;}}',
'app/browzomje/extension/pinterest/PinterestUtils.java':'package app.browzomje.extension.pinterest;class PinterestUtils {static android.app.Activity current;static android.app.Activity activityOf(android.content.Context c){return current;}}',
'app/browzomje/extension/pinterest/StatusTest.java':'''package app.browzomje.extension.pinterest;import android.app.*;import android.widget.*;import android.view.View;public class StatusTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}static LinearLayout panel(Activity a){return (LinearLayout)a.window.decor.getChildAt(0);}
 public static void main(String[] args){Activity first=new Activity();PinterestUtils.current=first;
  BoardDownloadStatus.update(first,"first","0/3",false);LinearLayout panel=panel(first);TextView progress=(TextView)panel.getChildAt(0);
  BoardDownloadStatus.update(first,"first","1/3",false);BoardDownloadStatus.update(first,"first","2/3",false);
  check(panel(first)==panel&&panel.getChildAt(0)==progress&&progress.text.equals("2/3"),"every completion updates one persistent view in place");
  BoardDownloadStatus.queued(first,"Queued 2");TextView notice=(TextView)panel.getChildAt(1);check(notice.text.equals("Queued 2")&&progress.text.equals("2/3"),"queued notice is below active progress");
  android.os.Handler.flush(3000);check(notice.visibility==View.GONE&&progress.visibility==View.VISIBLE,"notice expires without removing active progress");
  BoardDownloadStatus.update(first,"first","3/3",true);BoardDownloadStatus.update(first,"second","0/2",false);android.os.Handler.flush(4500);
  check(progress.text.equals("0/2")&&progress.visibility==View.VISIBLE,"previous terminal timer cannot clear the next board");
  Application.instance.callback.onActivityPaused(first);check(first.window.decor.children.isEmpty(),"paused Activity releases its overlay");
  Activity next=new Activity();PinterestUtils.current=next;Application.instance.callback.onActivityResumed(next);
  check(((TextView)panel(next).getChildAt(0)).text.equals("0/2"),"recreated or resumed Activity reattaches current progress before window focus");
  BoardDownloadStatus.update(next,"second","2/2",true);android.os.Handler.flush(4500);check(panel(next).visibility==View.GONE,"only terminal progress expires");
  System.out.println("PASS persistent view identity, every-count updates, separate queue notice, stale timers and Activity lifecycle recovery");
 }
}''',
})
with tempfile.TemporaryDirectory(prefix='pinterest-status-') as temp:
 paths=[]
 for name,text in files.items():
  p=Path(temp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(str(p))
 subprocess.run(['javac','-d',temp,*paths,str(ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest/BoardDownloadStatus.java')],check=True)
 subprocess.run(['java','-cp',temp,'app.browzomje.extension.pinterest.StatusTest'],check=True)
