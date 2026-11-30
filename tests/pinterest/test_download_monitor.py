#!/usr/bin/env python3
"""Run durable batch/video completion accounting with controlled system downloads."""
from pathlib import Path
import subprocess,tempfile,os
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest'
files={
'app/browzomje/extension/pinterest/BoardDownloadStatus.java':'package app.browzomje.extension.pinterest;class BoardDownloadStatus {static void update(android.content.Context c,String key,String text,boolean done){PinterestReflection.messages.add(text);}}',
'app/browzomje/extension/pinterest/BoardDownloadQueue.java':'package app.browzomje.extension.pinterest;class BoardDownloadQueue {static void finished(android.content.Context c,String key){}static void resume(android.content.Context c){}}',
'android/content/SharedPreferences.java':'''package android.content;import java.util.*;public class SharedPreferences {public final Map<String,Object> values=new HashMap<>();public String getString(String k,String d){return (String)values.getOrDefault(k,d);}public Map<String,?> getAll(){return new HashMap<>(values);}public Editor edit(){return new Editor();}public class Editor {Map<String,Object> edits=new HashMap<>();public Editor putString(String k,String v){edits.put(k,v);return this;}public Editor remove(String k){edits.put(k,null);return this;}public boolean commit(){edits.forEach((k,v)->{if(v==null)values.remove(k);else values.put(k,v);});return true;}}}''',
'android/content/Context.java':'''package android.content;public class Context {public static final String DOWNLOAD_SERVICE="download";public final SharedPreferences prefs=new SharedPreferences();public final android.app.DownloadManager manager=new android.app.DownloadManager();public SharedPreferences getSharedPreferences(String n,int m){return prefs;}public Object getSystemService(String n){return manager;}}''',
'android/database/Cursor.java':'''package android.database;public interface Cursor extends AutoCloseable {boolean moveToFirst();int getInt(int c);int getColumnIndexOrThrow(String n);void close();}''',
'android/app/DownloadManager.java':'''package android.app;public class DownloadManager {public static final String COLUMN_STATUS="status";public static final int STATUS_SUCCESSFUL=8,STATUS_FAILED=16;public int status=2;public boolean exists=true,valid=true;public static class Query {public Query setFilterById(long i){return this;}}public android.database.Cursor query(Query q){return new android.database.Cursor(){public boolean moveToFirst(){return exists;}public int getInt(int c){return status;}public int getColumnIndexOrThrow(String n){return 0;}public void close(){}};}public android.os.ParcelFileDescriptor openDownloadedFile(long id){return new android.os.ParcelFileDescriptor(valid);}}''',
'android/os/ParcelFileDescriptor.java':'''package android.os;public class ParcelFileDescriptor {boolean valid;public ParcelFileDescriptor(boolean v){valid=v;}public static class AutoCloseInputStream extends java.io.ByteArrayInputStream {public AutoCloseInputStream(ParcelFileDescriptor p){super(p.valid?new byte[]{0,0,0,12,'f','t','y','p',0,0,0,0}:new byte[]{'<','h','t','m','l','>',0,0,0,0,0,0});}}}''',
'android/os/Handler.java':'''package android.os;public class Handler {public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}}''',
'android/os/Looper.java':'''package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}''',
'android/text/TextUtils.java':'''package android.text;public class TextUtils {public static String htmlEncode(String s){return s;}}''',
'android/widget/Toast.java':'''package android.widget;public class Toast {public static int LENGTH_LONG=1;public static Toast makeText(android.content.Context c,String t,int d){return new Toast();}public void show(){}public void cancel(){}}''',
'app/browzomje/extension/pinterest/DownloadLocation.java':'''package app.browzomje.extension.pinterest;class DownloadLocation {static String displayPath(String p){return p.startsWith("primary:")?p.substring(8):"Download/"+p;}static String publicRoot(String p){return p.startsWith("primary:Pictures")?"Pictures":"Download";}static String relativePath(String p){return p.substring(p.indexOf('/')+1);}}''',
'app/browzomje/extension/pinterest/MorpheLog.java':'''package app.browzomje.extension.pinterest;class MorpheLog {static String BOARD="board";static void w(String s,String t,Throwable e){throw new AssertionError(e);}}''',
'app/browzomje/extension/pinterest/MorpheStrings.java':'''package app.browzomje.extension.pinterest;class MorpheStrings {static String number(int n){return ""+n;}static String get(String k){return k+" %1/%2 failed %3 skipped %4";}}''',
'app/browzomje/extension/pinterest/PinterestUtils.java':'''package app.browzomje.extension.pinterest;class PinterestUtils {static String getString(String k){return k;}}''',
'app/browzomje/extension/pinterest/PinterestReflection.java':'''package app.browzomje.extension.pinterest;class PinterestReflection {static java.util.List<String> messages=new java.util.ArrayList<>();static Runnable showCancelableToast(android.content.Context c,String s,int d,boolean r){messages.add(s);return ()->{};}}''',
'app/browzomje/extension/pinterest/MonitorTest.java':'''package app.browzomje.extension.pinterest;import android.content.Context;public class MonitorTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}static String last(){return PinterestReflection.messages.getLast();}
 public static void main(String[] a)throws Exception {
  Context c=new Context();String batch=DownloadMonitor.begin(c,"primary:Pictures/Fixture",5,1);
  DownloadMonitor.seal(c,batch);check(last().contains("0/5"),"enqueue is not success");
  for(int i=0;i<4;i++)DownloadMonitor.mark(c,batch,"item"+i,true);
  DownloadMonitor.mark(c,batch,"item0",true);check(c.prefs.values.containsKey(batch),"duplicate does not finish batch early");
  DownloadMonitor.mark(c,batch,"last",false);check(last().contains("download_batch_done 4/5 failed 1 skipped 1")&&last().contains("Pictures/Fixture"),"aggregate terminal status and captured path");
  int count=PinterestReflection.messages.size();DownloadMonitor.mark(c,batch,"last",false);check(count==PinterestReflection.messages.size(),"duplicate terminal no extra message");
  DownloadMonitor.video(c,123,"primary:Pictures/Fixture/video.mp4");check(!last().contains("download_video_done"),"running video not complete");
  c.manager.status=8;DownloadMonitor.reconcile(c);check(last().contains("download_video_done")&&last().contains("Pictures/Fixture"),"video completion path");
  check(c.prefs.values.isEmpty(),"finished durable records cleaned");
  c.manager.status=2;DownloadMonitor.video(c,124,"primary:Pictures/Fixture/video.mp4");c.manager.status=8;c.manager.valid=false;DownloadMonitor.reconcile(c);check(last().contains("download_failed"),"HTML response not successful video");
  System.out.println("PASS batch completion counts, duplicate delivery, persisted video reconciliation, path and invalid bytes");
 }
}'''}
with tempfile.TemporaryDirectory() as temp:
 paths=[]
 for name,text in files.items():
  p=Path(temp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(str(p))
 jar=os.environ.get('PINTEREST_JSON_JAR')
 if not jar:jar=str(next((Path.home()/'.gradle/caches').rglob('json-*.jar')))
 subprocess.run(['javac','-cp',jar,'-d',temp,*paths,str(SRC/'DownloadMonitor.java')],check=True)
 subprocess.run(['java','-cp',temp+os.pathsep+jar,'app.browzomje.extension.pinterest.MonitorTest'],check=True)
