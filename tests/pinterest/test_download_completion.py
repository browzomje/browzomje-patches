#!/usr/bin/env python3
"""Run the production queue reconciliation with controlled DownloadManager results."""
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
source = (ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest/PinDownloadQueue.java').read_text()
method = source[source.index('    private static synchronized void check('):source.index('    static final class HistoryEntry')]
fixture = r'''
import org.json.JSONObject;
import java.util.*;
class QueueCompletionTest {
 static final Map<String,Runnable> CALLBACKS=new HashMap<>();
 static class Context {String raw;DownloadManager manager=new DownloadManager();static final String DOWNLOAD_SERVICE="downloads";Object getSystemService(String s){return manager;}}
 record Store(Context context){String getString(String k,String f){return context.raw;}Editor edit(){return new Editor(context);}}
 record Editor(Context context){Editor putString(String k,String v){context.raw=v;return this;}boolean commit(){return true;}}
 static Store prefs(Context c){return new Store(c);}
 static class DownloadManager {
  static final int STATUS_FAILED=16,STATUS_SUCCESSFUL=8;static final String COLUMN_STATUS="status";
  int status=8;boolean valid=true;int removed;
  static class Query{Query setFilterById(long id){return this;}}
  Cursor query(Query q){return new Cursor(status);}
  ParcelFileDescriptor openDownloadedFile(long id){return new ParcelFileDescriptor(valid);}
  void remove(long id){removed++;}
 }
 static class Cursor implements AutoCloseable {int status;Cursor(int s){status=s;}boolean moveToFirst(){return true;}int getInt(int i){return status;}int getColumnIndexOrThrow(String s){return 0;}public void close(){}}
 static class ParcelFileDescriptor implements AutoCloseable {
  boolean valid;ParcelFileDescriptor(boolean v){valid=v;}Object getFileDescriptor(){return this;}public void close(){}
  static class AutoCloseInputStream extends java.io.ByteArrayInputStream {AutoCloseInputStream(ParcelFileDescriptor f){super(new byte[f.valid?12:1]);}}
 }
 static class BitmapFactory {static class Options{boolean inJustDecodeBounds;int outWidth,outHeight;}static void decodeFileDescriptor(Object f,Object padding,Options o){o.outWidth=1;o.outHeight=1;}}
 static class PinImageResolver {static String format(byte[] magic){return "png";}static void invalidate(Object... args){}}
 static class MorpheLog {static final String BOARD="board";static void i(String t,String m){}}
 static class MorpheStrings {static final String IMAGE_DOWNLOAD_FALLBACK="fallback";static String get(String s){return s;}}
 static class PinterestUtils {static String getString(String s){return s;}}
 static class DownloadLocation {static String queuedDirectory(String snapshot,String folder){return snapshot==null?"Pinterest/"+folder:snapshot;}}
 static class DownloadFeedback {static final List<String> paths=new ArrayList<>();static void failed(Context c,String key,String message){}static void completed(Context c,String key,String d,Runnable cb){paths.add(d);if(cb!=null)cb.run();}}
 static int callbacks,failures,saved;
 static void finish(Context c,String key,JSONObject task,boolean ok){c.raw=null;if(ok)saved++;else failures++;}
 static void toast(Context c,String msg){}
 static void schedule(Context c){}
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 static JSONObject task(String directory){var t=new JSONObject().put("manager",1).put("folder","Pins").put("attempt",1).put("source","https://example.invalid/a.png").put("width",1).put("height",1).put("hq",false).put("selected",new JSONObject().put("ext","png").put("width",1).put("height",1).put("original",false));if(directory!=null)t.put("directory",directory);return t;}
 static Context context(JSONObject task){var c=new Context();c.raw=task.toString();return c;}
 public static void main(String[] args)throws Exception {
  var task=task("Captured/Pins");var c=context(task);c.manager.status=2;CALLBACKS.put("task_one",()->callbacks++);
  check(c,"task_one",task);check(DownloadFeedback.paths.isEmpty()&&callbacks==0&&c.raw!=null,"running download never reports success");
  c.manager.status=8;check(c,"task_one",task);
  check(DownloadFeedback.paths.equals(List.of("Captured/Pins"))&&callbacks==1&&saved==1,"validated completion retains request path and callback");
  check(c,"task_one",task);check(DownloadFeedback.paths.size()==1&&callbacks==1,"duplicate broadcast does not repeat confirmation");
  task=task("BeforeRestart");c=context(task);check(c,"task_two",task);
  check(DownloadFeedback.paths.getLast().equals("BeforeRestart"),"process recovery needs no in-memory callback");
  task=task(null);c=context(task);check(c,"task_old",task);
  check(DownloadFeedback.paths.getLast().equals("Pinterest/Pins"),"old queued requests retain historical destination");
  int messages=DownloadFeedback.paths.size();
  task=task("Captured/Pins");c=context(task);c.manager.valid=false;check(c,"task_bad_bytes",task);
  check(DownloadFeedback.paths.size()==messages&&c.manager.removed==1&&failures==1,"invalid response removed without success");
  task=task("Captured/Pins");c=context(task);c.manager.status=16;check(c,"task_failed",task);
  check(DownloadFeedback.paths.size()==messages&&failures==2,"failed download never reports saved path");
  task=task("Board");task.put("folder","Board_One");c=context(task);check(c,"task_board",task);
  check(DownloadFeedback.paths.size()==messages,"board batches do not emit per-image confirmations");
  System.out.println("PASS queue completion: saved snapshots, callbacks, recovery, duplicates, running, invalid and failed downloads");
 }
''' + method + '\n}'
handler='''package android.os;public class Handler {public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}}'''
looper='''package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}'''
jar=os.environ.get('PINTEREST_JSON_JAR') or str(next((Path.home()/'.gradle/caches').rglob('json-*.jar')))
with tempfile.TemporaryDirectory(prefix='pinterest-completion-') as temp:
 files=[]
 for name,text in [('QueueCompletionTest.java',fixture),('android/os/Handler.java',handler),('android/os/Looper.java',looper)]:
  path=Path(temp)/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);files.append(str(path))
 subprocess.run(['javac','-cp',jar,'-d',temp,*files],check=True)
 subprocess.run(['java','-cp',temp+os.pathsep+jar,'QueueCompletionTest'],check=True)
