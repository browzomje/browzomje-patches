#!/usr/bin/env python3
"""Exercise the production durable FIFO and terminal accounting with controlled transfers."""
import ast,os,subprocess,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest'
tree=ast.parse(Path(__file__).with_name('test_download_monitor.py').read_text())
files=ast.literal_eval(next(n.value for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='files' for t in n.targets)))
files.pop('app/browzomje/extension/pinterest/BoardDownloadQueue.java')
files.pop('app/browzomje/extension/pinterest/MonitorTest.java')
files.update({
'android/content/Context.java':'''package android.content;public class Context {public static final String DOWNLOAD_SERVICE="download";final java.util.Map<String,SharedPreferences> stores=new java.util.concurrent.ConcurrentHashMap<>();public Context getApplicationContext(){return this;}public SharedPreferences getSharedPreferences(String n,int m){return stores.computeIfAbsent(n,k->new SharedPreferences());}public Object getSystemService(String n){return new android.app.DownloadManager();}}''',
'android/os/Handler.java':'''package android.os;public class Handler {record Pending(Runnable task,long delay){}static final java.util.List<Pending> pending=new java.util.concurrent.CopyOnWriteArrayList<>();public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}public boolean postDelayed(Runnable r,long delay){pending.add(new Pending(r,delay));return true;}public static void flush(long delay){for(var p:pending)if(p.delay==delay&&pending.remove(p))p.task.run();}}''',
'app/browzomje/extension/pinterest/MorpheLog.java':'''package app.browzomje.extension.pinterest;class MorpheLog {static String BOARD="b";static void w(String a,String b,Throwable e){}}''',
'app/browzomje/extension/pinterest/MorpheSettingsStore.java':'''package app.browzomje.extension.pinterest;class MorpheSettingsStore {static String folder="primary:Pictures/Fixture",KEY_HIGH_QUALITY_IMAGES="hq";static boolean quality=true;static String downloadFolder(){return folder;}static boolean effective(String k){return quality;}}''',
'app/browzomje/extension/pinterest/NativeBoardPager.java':'''package app.browzomje.extension.pinterest;class NativeBoardPager {static boolean ready=true;static boolean enabled(){return true;}static boolean available(){return ready;}}''',
'app/browzomje/extension/pinterest/BoardDownloadHandler.java':'''package app.browzomje.extension.pinterest;class BoardDownloadHandler {static final java.util.concurrent.BlockingQueue<org.json.JSONObject> fetched=new java.util.concurrent.LinkedBlockingQueue<>();static void prepareQueuedBoard(android.content.Context c,org.json.JSONObject job){fetched.add(job);}}''',
'app/browzomje/extension/pinterest/DownloadLocation.java':'''package app.browzomje.extension.pinterest;class DownloadLocation {static String displayPath(String p){return p.startsWith("primary:")?p.substring(8):"Download/"+p;}static String boardDirectory(String f,String selected){return selected+"/"+f;}static String publicRoot(String p){return "Download";}static String relativePath(String p){return p;}}''',
'app/browzomje/extension/pinterest/BoardDownloadStatus.java':'''package app.browzomje.extension.pinterest;class BoardDownloadStatus {static final java.util.List<String> updates=new java.util.concurrent.CopyOnWriteArrayList<>();static String queued;static void update(android.content.Context c,String id,String text,boolean done){updates.add(text);}static void queued(android.content.Context c,String text){queued=text;}}''',
'app/browzomje/extension/pinterest/PinDownloadQueue.java':'''package app.browzomje.extension.pinterest;class PinDownloadQueue {static boolean fail;static int persists;static final java.util.concurrent.BlockingQueue<String> activations=new java.util.concurrent.LinkedBlockingQueue<>();static final java.util.Map<String,org.json.JSONArray> media=new java.util.HashMap<>();static void persistBoardMedia(android.content.Context c,org.json.JSONArray items,String folder,String dir,boolean hq,String batch)throws Exception{if(fail)throw new java.io.IOException();media.put(batch,items);persists++;}static void activateBoard(android.content.Context c,String batch){if(!BoardDownloadQueue.isActive(c,batch))throw new AssertionError("transfer activated outside the FIFO head");activations.add(batch);}static void reconcileBoardHistory(android.content.Context c,String batch){}static void kickBoard(android.content.Context c){}}''',
'app/browzomje/extension/pinterest/QueueTest.java':'''package app.browzomje.extension.pinterest;import android.content.Context;import org.json.*;public class QueueTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static JSONObject fetch()throws Exception{JSONObject j=BoardDownloadHandler.fetched.poll(3,java.util.concurrent.TimeUnit.SECONDS);check(j!=null,"active board is fetched");return j;}
 static JSONArray jobs(Context c)throws Exception{return new JSONArray(c.getSharedPreferences("morphe_board_queue",0).getString("jobs","[]"));}
 static String last(){return BoardDownloadStatus.updates.getLast();}
 static void restart()throws Exception{var f=BoardDownloadQueue.class.getDeclaredField("running");f.setAccessible(true);f.set(null,false);}
 static JSONArray media(int n){JSONArray a=new JSONArray();for(int i=0;i<n;i++)a.put(new JSONObject().put("id","fixture_"+i));return a;}
 public static void main(String[] args)throws Exception{
  Context c=new Context();BoardDownloadQueue.enqueue(c,"101");JSONObject first=fetch();String id=first.getString("id");
  MorpheSettingsStore.folder="primary:Download/Other";MorpheSettingsStore.quality=false;
  BoardDownloadQueue.enqueue(c,"202");BoardDownloadQueue.enqueue(c,"202");
  check(jobs(c).length()==2,"duplicate request coalesces without losing queue position");
  check(BoardDownloadStatus.queued.contains("2"),"queued notice includes its position");check(BoardDownloadHandler.fetched.isEmpty(),"queued board is not prefetched");
  BoardDownloadQueue.prepared(c,first,"First",media(3),1);
  check(last().contains("0/3")&&last().contains("Pictures/Fixture/First"),"initial progress and original folder snapshot");
  DownloadMonitor.mark(c,id,"one",true);check(last().contains("1/3"),"first file updates without throttling");
  DownloadMonitor.mark(c,id,"two",true);check(last().contains("2/3"),"second file updates without throttling");
  DownloadMonitor.mark(c,id,"two",true);check(last().contains("2/3"),"duplicate completion not counted");
  PinDownloadQueue.activations.clear();restart();BoardDownloadQueue.resume(c);check(id.equals(PinDownloadQueue.activations.poll(3,java.util.concurrent.TimeUnit.SECONDS)),"active transfers resumed after restart");
  check(jobs(c).getJSONObject(0).getString("id").equals(id)&&BoardDownloadHandler.fetched.isEmpty(),"restart resumes the active batch, keeps second board idle");
  DownloadMonitor.mark(c,id,"three",true);check(last().contains("3/3"),"all actual completions produce terminal count");
  check(jobs(c).length()==1&&BoardDownloadHandler.fetched.isEmpty(),"next board waits for terminal presentation");
  android.os.Handler.flush(1000);JSONObject second=fetch();String next=second.getString("id");
  check(second.getString("board").equals("202")&&!second.getBoolean("hq")&&second.getString("selected").equals("primary:Download/Other"),"FIFO preserves each request's settings");
  BoardDownloadQueue.prepared(c,second,"Second",media(1),0);DownloadMonitor.mark(c,next,"failed",false);
  check(last().contains("0/1 failed 1")&&jobs(c).length()==0,"failure is terminal, not a saved file");
  android.os.Handler.flush(1000);
  NativeBoardPager.ready=false;BoardDownloadQueue.enqueue(c,"303");check(BoardDownloadHandler.fetched.isEmpty(),"wait for authenticated native service");
  NativeBoardPager.ready=true;BoardDownloadQueue.serviceReady();JSONObject third=fetch();BoardDownloadQueue.enqueue(c,"404");
  for(int i=0;i<2;i++){BoardDownloadQueue.fail(c,third.getString("id"),new Exception());check(jobs(c).length()==2,"retry retains head");android.os.Handler.flush(30000);fetch();}
  BoardDownloadQueue.fail(c,third.getString("id"),new Exception());android.os.Handler.flush(1000);JSONObject fourth=fetch();check(fourth.getString("board").equals("404"),"failed preparation releases next board only after bounded retries");
  BoardDownloadQueue.enqueue(c,"505");PinDownloadQueue.fail=true;try{BoardDownloadQueue.prepared(c,fourth,"Fourth",media(2),0);throw new AssertionError("write failure accepted");}catch(java.io.IOException expected){BoardDownloadQueue.fail(c,fourth.getString("id"),expected);}
  check(jobs(c).length()==2&&jobs(c).getJSONObject(0).getString("stage").equals("prepared"),"persisted transfer manifest cannot be abandoned on failure");
  PinDownloadQueue.activations.clear();PinDownloadQueue.fail=false;android.os.Handler.flush(30000);check(fourth.getString("id").equals(PinDownloadQueue.activations.poll(3,java.util.concurrent.TimeUnit.SECONDS)),"saved manifest activation retried");
  check(BoardDownloadQueue.isActive(c,fourth.getString("id"))&&BoardDownloadHandler.fetched.isEmpty(),"retry activates saved manifest before touching next board");
  System.out.println("PASS durable FIFO, duplicate requests, per-file progress, restart, folder snapshots, failure accounting and persisted manifest recovery");
 }
}''',
})
with tempfile.TemporaryDirectory(prefix='pinterest-board-queue-') as temp:
 paths=[]
 for name,text in files.items():
  p=Path(temp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(str(p))
 jar=os.environ.get('PINTEREST_JSON_JAR') or str(next((Path.home()/'.gradle/caches').rglob('json-*.jar')))
 subprocess.run(['javac','-cp',jar,'-d',temp,*paths,str(SRC/'BoardDownloadQueue.java'),str(SRC/'DownloadMonitor.java')],check=True)
 subprocess.run(['java','-cp',temp+os.pathsep+jar,'app.browzomje.extension.pinterest.QueueTest'],check=True)
