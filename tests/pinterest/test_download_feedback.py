#!/usr/bin/env python3
"""Exercise production completion scoping and native saved-URI lookup with JVM stubs."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest/DownloadFeedback.java'
STUBS = {
 'app/browzomje/extension/pinterest/MorpheStrings.java': 'package app.browzomje.extension.pinterest;class MorpheStrings {static final String IMAGE_DOWNLOAD_SAVED="image_download_saved";static String get(String k){return k.equals(IMAGE_DOWNLOAD_SAVED)?"Image saved":"Downloading image…";}}',
 'app/browzomje/extension/pinterest/MorpheSettingsStore.java': 'package app.browzomje.extension.pinterest;class MorpheSettingsStore {static boolean enabled=true;static String KEY_DOWNLOAD_MASTER="downloads";static boolean effective(String k){return enabled;}static String downloadFolder(){return "";}static String normalizeDownloadFolder(String value){return value;}}',
 'android/content/res/Resources.java': '''package android.content.res;
 public class Resources {
  public static class NotFoundException extends RuntimeException {}
  public String resourcePackage="com.pinterest"; public boolean missing,stale;
  public int getIdentifier(String name,String type,String pkg){return !missing&&pkg.equals(resourcePackage)&&name.equals("pin_image_download_success")?7:0;}
  public String getString(int id){if(id==0||(id==7&&stale))throw new NotFoundException();return id==7?"Image downloaded!":"Other message";}
  public String getResourceEntryName(int id){if(id==0)throw new NotFoundException();return id==7?"pin_image_download_success":"other";}
 }''',
 'android/os/Handler.java': 'package android.os;public class Handler {public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}public boolean postDelayed(Runnable r,long delay){r.run();return true;}}',
 'android/os/Looper.java': 'package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}',
 'android/widget/Toast.java': 'package android.widget;public class Toast {public static final int LENGTH_SHORT=0,LENGTH_LONG=1;public static Toast makeText(android.content.Context c,String s,int d){return new Toast();}public void show(){}public void cancel(){}}',
 'android/text/TextUtils.java': 'package android.text;public class TextUtils {public static String htmlEncode(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");}}',
 'app/browzomje/extension/pinterest/PinterestReflection.java': '''package app.browzomje.extension.pinterest;
 public class PinterestReflection {static int cancelled;static java.util.List<String> messages=new java.util.ArrayList<>();
 static final java.util.Set<String> recent=new java.util.HashSet<>();
 static Runnable showCancelableToast(android.content.Context c,String text,int duration,boolean required){
  if(required||!recent.contains(text)){messages.add(text);recent.add(text);}return ()->cancelled++;
 }}''',
 'android/content/Context.java': '''package android.content;
 public class Context {
  public final ContentResolver resolver=new ContentResolver();
  public String packageName="com.pinterest";public String getPackageName(){return packageName;}
  public final android.content.res.Resources resources=new android.content.res.Resources();
  public Context getApplicationContext(){return this;}public android.content.res.Resources getResources(){return resources;}
  public ContentResolver getContentResolver(){return resolver;}
 }''',
 'android/content/ContentResolver.java': '''package android.content;
 public class ContentResolver {
  public String path="Download/Original/Pins/"; public boolean denied,closed;
  public android.database.Cursor query(android.net.Uri uri,String[] columns,String s,String[] a,String sort){
   if(denied)throw new SecurityException();
   return new android.database.Cursor(){public boolean moveToFirst(){return path!=null;}public String getString(int i){return path;}public void close(){closed=true;}};
  }
 }''',
 'android/database/Cursor.java': '''package android.database;public interface Cursor extends AutoCloseable {
 boolean moveToFirst();String getString(int i);void close();}''',
 'android/net/Uri.java': '''package android.net;public record Uri(String value){
 public String getScheme(){return value.substring(0,value.indexOf(':'));}
 public String getPath(){return value.substring(value.indexOf(":")+3);}
 }''',
 'android/os/Environment.java': '''package android.os;public class Environment {
 public static final String DIRECTORY_DOWNLOADS="Download";
 public static java.io.File getExternalStoragePublicDirectory(String root){return new java.io.File(root);}
 public static java.io.File getExternalStorageDirectory(){return new java.io.File("/storage/fixture");}
 }''',
 'app/browzomje/extension/pinterest/PinterestUtils.java': '''package app.browzomje.extension.pinterest;
 public class PinterestUtils {static final java.util.List<String> shown=new java.util.ArrayList<>();
 static String getString(String key){return "Downloading image...";}static void showNativeToast(android.content.Context c,String text){shown.add(text);}}
''',
 'app/browzomje/extension/pinterest/FeedbackTest.java': r'''package app.browzomje.extension.pinterest;
import android.content.Context;import android.net.Uri;import java.util.*;
public class FeedbackTest {
 public interface NativeResult {void saved(Uri uri);void onError(Throwable error);}
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static Context context=new Context();static int calls;static Throwable delivered;
 static String message(){return DownloadFeedback.getString(context.getResources(),7);}
 static String last(){return PinterestReflection.messages.getLast();}
 public static void main(String[] args)throws Exception {
  check(message().equals("Image downloaded!"),"unrelated native success retained");
  DownloadFeedback.completed(context,"pictures","primary:Pictures/100PINT/Pins",null);
  check(last().equals("Image downloaded!<br>Pictures/100PINT/Pins"),"Pictures confirmation has actual root");
  DownloadFeedback.completed(context,"no_callback","Pinterest/Pins",null);
  check(last().equals("Image downloaded!<br>Download/Pinterest/Pins"),"no-callback completion shown");
  int count=PinterestReflection.messages.size();
  for(int i=0;i<20;i++) {
   String key="burst_"+i;DownloadFeedback.started(context,key);
   int cancelled= PinterestReflection.cancelled;
   DownloadFeedback.completed(context,key,"Pinterest/Pins",()->{
    calls++;check(PinterestReflection.cancelled>cancelled,"progress removed before callback");
    check(message().isEmpty(),"native duplicate suppressed, own completion required");
    check(DownloadFeedback.getString(context.getResources(),8).equals("Other message"),"other messages unchanged");
   });
   check(last().equals("Image downloaded!<br>Download/Pinterest/Pins"),"same destination confirmation always shown within native eight-second window");
   int delivered= PinterestReflection.messages.size();DownloadFeedback.started(context,key);
   check(PinterestReflection.messages.size()==delivered,"late start cannot replace completion");
  }
  check(calls==20 && PinterestReflection.messages.size()==count+40,"one progress and one terminal presentation per request");
  DownloadFeedback.completed(context,"captured","A&B/<Pins>",()->{
   check(message().isEmpty(),"resource lookup is not treated as delivered UI");
   var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
   Thread other=new Thread(()->{try{check(message().equals("Image downloaded!"),"concurrent thread cannot borrow scope");}catch(Throwable t){failure.set(t);}});
   other.start();try{other.join();}catch(Exception e){throw new AssertionError(e);}
   check(failure.get()==null,"thread isolation");
  });
  check(last().equals("Image downloaded!<br>Download/A&amp;B/&lt;Pins&gt;"),"snapshot and escaped path retained");
  RuntimeException error=new IllegalStateException("fixture");
  try{DownloadFeedback.completed(context,"throwing","Saved",()->{throw error;});throw new AssertionError();}
  catch(RuntimeException expected){check(expected==error,"callback exception retained");}
  check(last().endsWith("Download/Saved"),"saved-file confirmation survives optional callback exception");
  check(message().equals("Image downloaded!"),"scope cleared after exception");
  DownloadFeedback.started(context,"failed");int cancelled=PinterestReflection.cancelled;
  DownloadFeedback.failed(context,"failed","Failed");
  check(PinterestReflection.cancelled>cancelled&&PinterestUtils.shown.getLast().equals("Failed"),"terminal failure clears progress");
  NativeResult nativeResult=new NativeResult(){
   public void saved(Uri uri){calls++;check(message().isEmpty(),"native callback confirmation centralized");}
   public void onError(Throwable t){delivered=t;check(message().equals("Image downloaded!"),"error has no success scope");}
  };
  MorpheSettingsStore.enabled=false;
  check(DownloadFeedback.nativeCallback(context,nativeResult)==nativeResult,"disabled download group preserves native callback");
  MorpheSettingsStore.enabled=true;
  NativeResult wrapped=(NativeResult)DownloadFeedback.nativeCallback(context,nativeResult);
  wrapped.saved(new Uri("content://fixture/123"));
  check(last().endsWith("Download/Original/Pins")&&context.resolver.closed,"native confirmation uses actual provider directory");
  context.resolver.path="Pictures/100PINT/Pins/";wrapped.saved(new Uri("content://fixture/124"));
  check(last().endsWith("Pictures/100PINT/Pins"),"native old directory not guessed");
  context.resolver.denied=true;wrapped.saved(new Uri("content://fixture/125"));
  check(last().equals("Image downloaded!"),"query failure still confirms success without guessed path");
  wrapped.onError(error);check(delivered==error,"original failure delivered");
  wrapped.saved(new Uri("file:///storage/fixture/DCIM/100PINT/Pin/image.jpg"));
  check(last().endsWith("DCIM/100PINT/Pin"),"public file path relative to storage");
  wrapped.saved(new Uri("file:///private/image.jpg"));check(last().equals("Image downloaded!"),"private path never exposed");
  int before= PinterestReflection.messages.size();
  NativeResult export=new NativeResult(){public void saved(Uri uri){}public void onError(Throwable t){}};
  ((NativeResult)DownloadFeedback.nativeCallback(context,export)).saved(new Uri("content://fixture/126"));
  check(PinterestReflection.messages.size()==before,"unrelated exports do not gain a toast");
  check(DownloadFeedback.nativeCallback(context,null)==null,"null callback preserved");
  Object unknown=new Object();check(DownloadFeedback.nativeCallback(context,unknown)==unknown,"unknown callback preserved");
  context.packageName="com.pinterest.morphe";
  context.resources.resourcePackage=context.packageName;
  DownloadFeedback.completed(context,"clone","Pinterest/Pins",()->check(message().isEmpty(),"cloned native duplicate suppressed"));
  check(last().equals("Image downloaded!<br>Download/Pinterest/Pins"),"cloned resource namespace resolved");
  context.resources.missing=true;
  DownloadFeedback.completed(context,"missing","Pinterest/Pins",null);
  check(last().equals("Image saved<br>Download/Pinterest/Pins"),"missing label uses localized success fallback");
  context.resources.missing=false;context.resources.stale=true;
  DownloadFeedback.completed(context,"stale","Pinterest/Pins",null);
  check(last().equals("Image saved<br>Download/Pinterest/Pins"),"unreadable label uses localized success fallback");
  context.resources.stale=false;
  System.out.println("PASS cloned/missing resources, required repeated confirmations, one terminal message, callback exceptions, native URI paths and scope isolation");
 }
}''',
}
with tempfile.TemporaryDirectory(prefix='pinterest-feedback-') as temp:
 files=[]
 for name,content in STUBS.items():
  path=Path(temp)/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(content);files.append(str(path))
 subprocess.run(['javac','-d',temp,*files,str(SOURCE), str(SOURCE.with_name('DownloadLocation.java'))],check=True)
 subprocess.run(['java','-cp',temp,'app.browzomje.extension.pinterest.FeedbackTest'],check=True)
