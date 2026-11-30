package app.browzomje.extension.pinterest;

import android.content.*;
import android.os.*;
import org.json.*;
import java.util.UUID;

/** Durable FIFO. The next board is not fetched until the active batch is terminal. */
final class BoardDownloadQueue {
    private static boolean running;
    private static Context application;
    private BoardDownloadQueue() {}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("morphe_board_queue",0);}
    private static JSONArray read(Context c)throws JSONException{return new JSONArray(prefs(c).getString("jobs","[]"));}
    private static void write(Context c,JSONArray jobs)throws java.io.IOException{
        if(!prefs(c).edit().putString("jobs",jobs.toString()).commit())throw new java.io.IOException("Cannot persist board queue");
    }
    static void enqueue(Context context,String board)throws Exception {
        Context c=context.getApplicationContext();
        String selected=MorpheSettingsStore.downloadFolder();
        boolean hq=MorpheSettingsStore.effective(MorpheSettingsStore.KEY_HIGH_QUALITY_IMAGES);
        int position;
        synchronized(BoardDownloadQueue.class){
            application=c;JSONArray jobs=read(c);position=-1;
            for(int i=0;i<jobs.length();i++){
                JSONObject job=jobs.getJSONObject(i);
                if(job.getString("board").equals(board)&&job.getString("selected").equals(selected)&&job.getBoolean("hq")==hq){position=i;break;}
            }
            if(position<0){position=jobs.length();jobs.put(new JSONObject().put("id","board_"+UUID.randomUUID())
                    .put("board",board).put("selected",selected).put("hq",hq).put("stage","pending"));write(c,jobs);}
        }
        if(position>0)BoardDownloadStatus.queued(context,MorpheStrings.get("board_download_queued").replace("%d",MorpheStrings.number(position+1)));
        resume(c);
    }
    static void serviceReady(){Context c=application;if(c!=null)resume(c);}
    static void resume(Context context){
        Context c=context.getApplicationContext();JSONObject job;
        try{
            synchronized(BoardDownloadQueue.class){
                application=c;if(running)return;
                JSONArray jobs=read(c);if(jobs.length()==0||DownloadMonitor.hasLegacyWork(c))return;job=jobs.getJSONObject(0);
                if(job.getString("stage").equals("pending")&&NativeBoardPager.enabled()&&!NativeBoardPager.available()){BoardDownloadStatus.update(c,job.getString("id"),MorpheStrings.get("download_board_loading"),false);return;}
                running=true;
            }
            final JSONObject selected=job;
            new Thread(() -> {
                try{
                    String stage=selected.getString("stage");
                    if(stage.equals("downloading")){
                        if(!DownloadMonitor.exists(c,selected.getString("id"))){finished(c,selected.getString("id"));return;}
                        PinDownloadQueue.activateBoard(c,selected.getString("id"));
                        PinDownloadQueue.reconcileBoardHistory(c,selected.getString("id"));
                        DownloadMonitor.seal(c,selected.getString("id"));PinDownloadQueue.kickBoard(c);
                    }else if(stage.equals("prepared"))activate(c,selected);
                    else{
                        BoardDownloadStatus.update(c,selected.getString("id"),MorpheStrings.get("download_board_loading"),false);
                        BoardDownloadHandler.prepareQueuedBoard(c,selected);
                    }
                }catch(Exception failure){fail(c,selected.optString("id"),failure);}
            },"morphe-board-queue").start();
        }catch(Exception failure){MorpheLog.w(MorpheLog.BOARD,"cannot resume board queue",failure);}
    }
    static void prepared(Context c,JSONObject request,String folder,JSONArray media,int skipped)throws Exception{
        JSONObject prepared;
        synchronized(BoardDownloadQueue.class){
            JSONArray jobs=read(c);if(jobs.length()==0||!jobs.getJSONObject(0).getString("id").equals(request.getString("id")))return;
            prepared=jobs.getJSONObject(0).put("stage","prepared").put("folder",folder).put("media",media).put("skipped",skipped);
            write(c,jobs);
        }
        activate(c,prepared);
    }
    private static void activate(Context c,JSONObject job)throws Exception{
        String id=job.getString("id");
        String directory=DownloadLocation.boardDirectory(job.getString("folder"),job.getString("selected"));
        DownloadMonitor.beginBoard(c,id,directory,job.getJSONArray("media").length(),job.getInt("skipped"));
        PinDownloadQueue.persistBoardMedia(c,job.getJSONArray("media"),job.getString("folder"),directory,job.getBoolean("hq"),id);
        synchronized(BoardDownloadQueue.class){
            JSONArray jobs=read(c);if(jobs.length()==0||!jobs.getJSONObject(0).getString("id").equals(id))return;
            jobs.getJSONObject(0).put("stage","downloading").remove("media");write(c,jobs);
        }
        PinDownloadQueue.activateBoard(c,id);DownloadMonitor.seal(c,id);PinDownloadQueue.kickBoard(c);
    }
    static synchronized boolean isActive(Context c,String id){
        try{JSONArray jobs=read(c);return jobs.length()>0&&jobs.getJSONObject(0).getString("id").equals(id)
                &&jobs.getJSONObject(0).getString("stage").equals("downloading");}catch(Exception failure){return false;}
    }
    static void finished(Context c,String id){
        try{
            synchronized(BoardDownloadQueue.class){
                JSONArray jobs=read(c);if(jobs.length()==0||!jobs.getJSONObject(0).getString("id").equals(id))return;
                JSONArray remaining=new JSONArray();for(int i=1;i<jobs.length();i++)remaining.put(jobs.get(i));
                write(c,remaining);running=false;
            }
            new Handler(Looper.getMainLooper()).postDelayed(() -> resume(c),1000);
        }catch(Exception failure){MorpheLog.w(MorpheLog.BOARD,"cannot advance board queue",failure);}
    }
    static void fail(Context c,String id,Exception failure){
        MorpheLog.w(MorpheLog.BOARD,"board request failed",failure);
        try {
            boolean retry;
            synchronized(BoardDownloadQueue.class){
                JSONArray jobs=read(c);if(jobs.length()==0||!id.equals(jobs.getJSONObject(0).getString("id")))return;
                JSONObject head=jobs.getJSONObject(0);int attempts=head.optInt("failures")+1;
                // Never abandon a persisted transfer group or start another board beside it.
                retry=!head.getString("stage").equals("pending")||attempts<3;
                head.put("failures",attempts);write(c,jobs);if(retry)running=false;
            }
            BoardDownloadStatus.update(c,id,PinterestUtils.getString("download_failed"),!retry);
            if(retry)new Handler(Looper.getMainLooper()).postDelayed(()->resume(c),30000);
            else finished(c,id);
        }catch(Exception storageFailure){
            synchronized(BoardDownloadQueue.class){running=false;}
            // Keep the durable head in place when its state cannot be safely changed.
            MorpheLog.w(MorpheLog.BOARD,"cannot persist board retry",storageFailure);
        }
    }
}
