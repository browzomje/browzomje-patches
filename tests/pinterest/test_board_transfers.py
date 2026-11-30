#!/usr/bin/env python3
"""Run the production drain against a blocked resolver and controlled DownloadManager."""
from pathlib import Path
import os,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
s=(ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest/PinDownloadQueue.java').read_text()
drain=s[s.index('    static boolean drain('):s.index('    static void completed(')]
activation=s[s.index('    static void activateBoard('):s.index('    static void reconcileBoardHistory(')].replace('SharedPreferences.Editor','Store.Editor')
flight=s[s.index('    private static boolean boardInFlight('):s.index('    static void kickBoard(')]
fixture=r'''
import java.util.*;import org.json.*;
class TransferTest {
 interface Active {boolean get();}
 static final Object HANDOFF_LOCK=new Object();static String resolvingBoard;
 static final Set<String> ACTIVE_REQUESTS=java.util.concurrent.ConcurrentHashMap.newKeySet();static final Map<String,Runnable> CALLBACKS=new HashMap<>();
 static class Context {static String DOWNLOAD_SERVICE="download";int scheduled;final Store store=new Store();final DownloadManager manager=new DownloadManager();Object getSystemService(String n){return manager;}}
 static class Store {final Map<String,String> values=new java.util.concurrent.ConcurrentHashMap<>();Map<String,?> getAll(){return new LinkedHashMap<>(values);}String getString(String k,String d){return values.getOrDefault(k,d);}Editor edit(){return new Editor();}class Editor{final Map<String,String> changes=new HashMap<>();Editor putString(String k,String v){changes.put(k,v);return this;}boolean commit(){values.putAll(changes);return true;}}}
 static Store prefs(Context c){return c.store;}
 static class BoardDownloadQueue {static String active="board_first";static boolean isActive(Context c,String g){return active.equals(g);}}
 static class PinImageResolver {static int resolves;static java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1),release=new java.util.concurrent.CountDownLatch(1);static Result resolve(Context c,String source,int w,int h,boolean q)throws Exception{resolves++;entered.countDown();if(!release.await(3,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("resolver timeout");return new Result(source,"png",1,1,true);}static void fallbackChosen(Object... a){}RESULT_CONTRACT}
 static class Uri {static String parse(String s){return s;}}
 static class DownloadManager {static int STATUS_SUCCESSFUL=8;int enqueued;static class Request {static int VISIBILITY_VISIBLE=0;Request(String u){}Request setTitle(String s){return this;}Request setDescription(String s){return this;}Request setMimeType(String s){return this;}Request setNotificationVisibility(int n){return this;}Request setDestinationInExternalPublicDir(String a,String b){return this;}}void remove(long id){}long enqueue(Request r){return ++enqueued;}}
 static class DownloadLocation {static String queuedDirectory(String d,String f){return d;}static String displayPath(String d){return d;}static java.io.File directory(String d){return new java.io.File("/synthetic-fixture-that-does-not-exist/");}static String publicRoot(String d){return "Pictures";}static String relativePath(String d){return "Fixture";}}
 static class BitmapFactory {static class Options {boolean inJustDecodeBounds;int outWidth,outHeight;}static void decodeFile(String p,Options o){}}
 static boolean reserved(Context c,String d,String f){return false;}
 static void finish(Context c,String k,JSONObject task,boolean ok){c.store.values.remove(k);}
 static void check(Context c,String k,JSONObject task){}
 static class DownloadFeedback {static void failed(Context c,String k,String s){}}
 static class MorpheStrings {static String IMAGE_DOWNLOAD_FALLBACK="fallback";static String get(String k){return k;}}
 static class MorpheLog {static String BOARD="b";static void i(String a,String b){}static void w(String a,String b,Exception e){throw new AssertionError(e);}}
 static class PinterestUtils {static String getString(String k){return k;}}
 static void toast(Context c,String s){}static void schedule(Context c){c.scheduled++;}
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static String task(String batch,boolean ready,boolean video){return new JSONObject().put("batch",batch).put("ready",ready).put("video",video).put("id","fixture").put("hq",true).put("attempt",0).put("manager",0).put("width",1).put("height",1).put("source","https://example.invalid/image").put("folder","Fixture").put("directory","primary:Pictures/Fixture").toString();}
 public static void main(String[] args)throws Exception{
  Context recover=new Context();recover.store.values.put("task_a",task("board_first",false,false));recover.store.values.put("task_b",task("board_second",false,false));activateBoard(recover,"board_first");
  check(new JSONObject(recover.store.values.get("task_a")).getBoolean("ready")&&!new JSONObject(recover.store.values.get("task_b")).getBoolean("ready")&&recover.scheduled==1,"activation commits only the head and registers durable background reconciliation");
  Context c=new Context();c.store.values.put("task_a",task("board_first",true,false));c.store.values.put("task_b",task("board_first",true,false));c.store.values.put("task_c",task("board_second",true,false));c.store.values.put("task_d",task("board_first",false,false));
  var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();Thread worker=new Thread(()->{try{drain(c,()->true,null);}catch(Throwable t){failure.set(t);}});worker.start();
  check(PinImageResolver.entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"first resolver entered");drain(c,()->true,null);
  check(PinImageResolver.resolves==1&&c.manager.enqueued==0,"parallel workers cannot resolve a second board file while the first is preparing");
  PinImageResolver.release.countDown();worker.join(3000);if(failure.get()!=null)throw new AssertionError(failure.get());
  check(!worker.isAlive()&&PinImageResolver.resolves==1&&c.manager.enqueued==1,"one transfer in flight");
  drain(c,()->true,null);check(PinImageResolver.resolves==1&&c.manager.enqueued==1,"next file waits for actual system completion");
  String active=c.store.values.entrySet().stream().filter(e->new JSONObject(e.getValue()).optLong("manager")!=0).findFirst().get().getKey();c.store.values.remove(active);
  drain(c,()->true,null);check(PinImageResolver.resolves==2&&c.manager.enqueued==2,"completion permits exactly one next file");
  check(new JSONObject(c.store.values.get("task_c")).optLong("manager")==0&&new JSONObject(c.store.values.get("task_d")).optLong("manager")==0,"inactive and uncommitted tasks never start");
  c.store.values.clear();c.store.values.put("task_video",task("board_first",true,true));drain(c,()->true,null);
  check(PinImageResolver.resolves==2&&c.manager.enqueued==3,"video shares the same serial transfer slot without image metadata requests");
  System.out.println("PASS one resolver and one board transfer at a time, concurrent drains, terminal handoff, inactive manifests and video serialization");
 }
'''
resolver=(ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest/PinImageResolver.java').read_text()
result=resolver[resolver.index('    public static final class Result {'):resolver.index('    private PinImageResolver()')]
fixture=fixture.replace('RESULT_CONTRACT',result)
with tempfile.TemporaryDirectory(prefix='pinterest-serial-') as temp:
 p=Path(temp)/'TransferTest.java';p.write_text(fixture+drain+activation+flight+'\n}')
 jar=os.environ.get('PINTEREST_JSON_JAR') or str(next((Path.home()/'.gradle/caches').rglob('json-*.jar')))
 subprocess.run(['java','-cp',jar,str(p)],check=True)
