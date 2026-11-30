package app.browzomje.extension.pinterest;

import android.app.*;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;

/** One persistent board status view, updated in place; queued notices use a second row. */
final class BoardDownloadStatus {
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static boolean registered;
    private static WeakReference<Activity> owner=new WeakReference<>(null);
    private static LinearLayout panel;
    private static TextView progress,notice;
    private static String key,text,queued;
    private static long noticeSequence,statusSequence;
    private BoardDownloadStatus(){}
    static void update(Context c,String id,String message,boolean done){
        MAIN.post(() -> {
            register(c);key=id;text=message;long sequence=++statusSequence;attach(PinterestUtils.activityOf(c));render();
            if(done)MAIN.postDelayed(() -> {if(sequence==statusSequence&&id.equals(key)){text=null;render();}},4500);
        });
    }
    static void queued(Context c,String message){
        MAIN.post(() -> {
            register(c);queued=message;long sequence=++noticeSequence;attach(PinterestUtils.activityOf(c));render();
            MAIN.postDelayed(() -> {if(sequence==noticeSequence){queued=null;render();}},3000);
        });
    }
    private static void register(Context c){
        if(registered)return;Context app=c.getApplicationContext();if(!(app instanceof Application))return;
        registered=true;((Application)app).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks(){
            public void onActivityResumed(Activity a){attach(a);render();}
            public void onActivityPaused(Activity a){if(owner.get()==a)detach();}
            public void onActivityDestroyed(Activity a){if(owner.get()==a)detach();}
            public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}
            public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}
        });
    }
    private static int dp(Context c,int value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
    private static TextView row(Activity a){
        TextView v=new TextView(a);v.setTextColor(Color.WHITE);v.setTextSize(14);v.setPadding(dp(a,16),dp(a,12),dp(a,16),dp(a,12));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xff292929);bg.setCornerRadius(dp(a,14));v.setBackground(bg);
        v.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(a,6);v.setLayoutParams(p);return v;
    }
    private static void attach(Activity a){
        if(a==null||a.isFinishing()||a.isDestroyed())return;
        if(owner.get()==a&&panel!=null)return;detach();
        View decor=a.getWindow().getDecorView();if(!(decor instanceof FrameLayout))return;
        panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);panel.setClickable(false);
        progress=row(a);notice=row(a);panel.addView(progress);panel.addView(notice);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);p.leftMargin=p.rightMargin=dp(a,16);p.bottomMargin=dp(a,100);
        ((FrameLayout)decor).addView(panel,p);owner=new WeakReference<>(a);
        panel.setOnApplyWindowInsetsListener((v,insets)->{FrameLayout.LayoutParams current=(FrameLayout.LayoutParams)v.getLayoutParams();current.bottomMargin=dp(a,88)+insets.getSystemWindowInsetBottom();v.setLayoutParams(current);return insets;});
        panel.requestApplyInsets();
    }
    private static void render(){
        if(panel==null)return;
        progress.setVisibility(text==null?View.GONE:View.VISIBLE);if(text!=null)progress.setText(text);
        notice.setVisibility(queued==null?View.GONE:View.VISIBLE);if(queued!=null)notice.setText(queued);
        panel.setVisibility(text==null&&queued==null?View.GONE:View.VISIBLE);
    }
    private static void detach(){
        if(panel!=null&&panel.getParent() instanceof ViewGroup)((ViewGroup)panel.getParent()).removeView(panel);
        panel=null;progress=null;notice=null;owner=new WeakReference<>(null);
    }
}
