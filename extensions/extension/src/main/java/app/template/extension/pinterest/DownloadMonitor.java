package app.browzomje.extension.pinterest;

import android.app.DownloadManager;
import android.content.*;
import android.database.Cursor;
import android.os.*;
import org.json.*;
import java.util.*;

/** Durable terminal accounting; enqueueing is never reported as successful saving. */
final class DownloadMonitor {
    private static final Map<String,Runnable> VISIBLE = new HashMap<>();
    private static final Map<String,Long> SHOWN = new HashMap<>();
    private static final java.util.concurrent.atomic.AtomicBoolean RECONCILING=new java.util.concurrent.atomic.AtomicBoolean();
    private DownloadMonitor() {}
    static void resume(Context c) {
        if(!RECONCILING.compareAndSet(false,true))return;
        new Thread(() -> {try{reconcile(c);}finally{RECONCILING.set(false);}},"morphe-download-status").start();
    }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("morphe_download_status",0); }
    static synchronized String begin(Context c,String path,int total,int skipped) throws Exception {
        String key = "batch_" + UUID.randomUUID();
        JSONObject state = new JSONObject().put("path",DownloadLocation.displayPath(path))
                .put("total",total).put("skipped",skipped).put("results",new JSONObject()).put("sealed",false);
        if (!prefs(c).edit().putString(key,state.toString()).commit()) throw new java.io.IOException("Cannot save download status");
        return key;
    }
    static boolean hasLegacyWork(Context c){
        for(String key:prefs(c).getAll().keySet())if(key.startsWith("batch_"))return true;
        return false;
    }
    static synchronized boolean exists(Context c,String id){return prefs(c).getString(id,null)!=null;}
    static synchronized void beginBoard(Context c,String id,String path,int total,int skipped)throws Exception{
        if(exists(c,id))return;
        JSONObject state=new JSONObject().put("path",DownloadLocation.displayPath(path)).put("total",total)
                .put("skipped",skipped).put("results",new JSONObject()).put("sealed",false);
        if(!prefs(c).edit().putString(id,state.toString()).commit())throw new java.io.IOException("Cannot save board status");
    }
    static synchronized void seal(Context c,String batch) throws Exception {
        String raw=prefs(c).getString(batch,null);if(raw==null)return;
        JSONObject state = new JSONObject(raw);
        state.put("sealed",true);
        if (!prefs(c).edit().putString(batch,state.toString()).commit()) throw new java.io.IOException("Cannot save download status");
        display(c,batch,state);
    }
    static synchronized void mark(Context c,String batch,String item,boolean success) {
        if (batch == null || batch.isEmpty()) return;
        try {
            String raw=prefs(c).getString(batch,null); if(raw==null)return;
            JSONObject state=new JSONObject(raw), results=state.getJSONObject("results");
            if (results.has(item)) return;
            results.put(item,success);
            if (prefs(c).edit().putString(batch,state.toString()).commit()) display(c,batch,state);
        } catch(Exception failure){MorpheLog.w(MorpheLog.BOARD,"download accounting failed",failure);}
    }
    static synchronized void external(Context c,long id,String batch,String item) throws Exception {
        JSONObject record=new JSONObject().put("batch",batch).put("item",item);
        if(!prefs(c).edit().putString("manager_"+id,record.toString()).commit()) throw new java.io.IOException("Cannot track system download");
        reconcile(c);
    }
    static void video(Context c,long id,String destination) throws Exception {
        String root=DownloadLocation.publicRoot(destination), relative=DownloadLocation.relativePath(destination);
        int slash=relative.lastIndexOf('/');
        String directory="primary:"+root+(slash<0?"":"/"+relative.substring(0,slash));
        String batch=begin(c,directory,1,0);
        JSONObject state=new JSONObject(prefs(c).getString(batch,"{}"));state.put("video",true);
        prefs(c).edit().putString(batch,state.toString()).commit();
        external(c,id,batch,"video");seal(c,batch);
    }
    static void reconcile(Context c) {
        DownloadManager manager=(DownloadManager)c.getSystemService(Context.DOWNLOAD_SERVICE);
        if(manager==null)return;
        for(Map.Entry<String,?> entry:prefs(c).getAll().entrySet()) {
            if(!entry.getKey().startsWith("manager_"))continue;
            try {
                long id=Long.parseLong(entry.getKey().substring(8));
                try(Cursor cursor=manager.query(new DownloadManager.Query().setFilterById(id))) {
                    if(cursor==null)continue;
                    boolean present=cursor.moveToFirst();
                    int status=present?cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)):DownloadManager.STATUS_FAILED;
                    if(status!=DownloadManager.STATUS_SUCCESSFUL && status!=DownloadManager.STATUS_FAILED)continue;
                    JSONObject record=new JSONObject((String)entry.getValue());
                    boolean success=status==DownloadManager.STATUS_SUCCESSFUL;
                    if(success)try(android.os.ParcelFileDescriptor.AutoCloseInputStream input=
                            new android.os.ParcelFileDescriptor.AutoCloseInputStream(manager.openDownloadedFile(id))){
                        byte[] header=new byte[12];success=input.read(header)==12 && header[4]=='f' && header[5]=='t' && header[6]=='y' && header[7]=='p';
                    }catch(java.io.IOException unavailable){success=false;}
                    mark(c,record.getString("batch"),record.getString("item"),success);
                    prefs(c).edit().remove(entry.getKey()).commit();
                }
            }catch(Exception failure){MorpheLog.w(MorpheLog.BOARD,"system download reconciliation failed",failure);}
        }
    }
    private static void display(Context c,String key,JSONObject state) throws Exception {
        if(!state.optBoolean("sealed"))return;
        JSONObject results=state.getJSONObject("results");int total=state.getInt("total"), saved=0;
        for(Iterator<String> it=results.keys();it.hasNext();)if(results.getBoolean(it.next()))saved++;
        int failed=results.length()-saved; boolean done=results.length()>=total;
        if(!key.startsWith("board_") && !done && System.currentTimeMillis()-(SHOWN.containsKey(key)?SHOWN.get(key):0L)<1000)return;
        SHOWN.put(key,System.currentTimeMillis());
        String title=state.optBoolean("video")?MorpheStrings.get(done?"download_video_done":"video_download_started")
                :MorpheStrings.get(done?"download_batch_done":"download_batch_progress");
        String message=title.replace("%1",MorpheStrings.number(saved)).replace("%2",MorpheStrings.number(total))
                .replace("%3",MorpheStrings.number(failed)).replace("%4",MorpheStrings.number(state.optInt("skipped")))
                +"\n"+state.getString("path");
        if(done && failed>0 && state.optBoolean("video"))message= PinterestUtils.getString("download_failed")+"\n"+state.getString("path");
        final String text=message;
        if(key.startsWith("board_")) BoardDownloadStatus.update(c,key,text,done);
        else {
        new Handler(Looper.getMainLooper()).post(() -> {
            Runnable old=VISIBLE.remove(key);if(old!=null)old.run();
            Runnable cancel=PinterestReflection.showCancelableToast(c,android.text.TextUtils.htmlEncode(text).replace("\n","<br>"),5000,true);
            if(cancel==null){android.widget.Toast toast=android.widget.Toast.makeText(c,text,android.widget.Toast.LENGTH_LONG);toast.show();cancel=toast::cancel;}
            if(!done)VISIBLE.put(key,cancel);
        });
        }
        if(done){prefs(c).edit().remove(key).commit();SHOWN.remove(key);if(key.startsWith("board_"))BoardDownloadQueue.finished(c,key);else BoardDownloadQueue.resume(c);}
    }
}
