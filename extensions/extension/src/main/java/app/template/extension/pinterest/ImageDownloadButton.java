package app.browzomje.extension.pinterest;

import android.content.*;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;
import java.lang.reflect.Field;

/** A closeup image action, with a separate row when the native action row is full. */
public final class ImageDownloadButton {
    // Keyed tags must have a resource package byte; generated view IDs alone are invalid keys.
    private static final int TAG=0x7e000000|View.generateViewId(), MODEL_TAG=0x7e000000|View.generateViewId();
    private ImageDownloadButton(){}
    static boolean available(){return false;}
    public static void bindButton(Object binder,int ignored,Object model){
        try{
            View save=null;
            for(Class<?> type=binder.getClass();type!=null;type=type.getSuperclass())for(Field f:type.getDeclaredFields()){
                if(java.lang.reflect.Modifier.isStatic(f.getModifiers()))continue;
                if(!f.getType().getName().equals("com.pinterest.gestalt.button.view.GestaltButton")&&!f.getType().getName().equals("com.pinterest.gestalt.splitButton.view.GestaltSplitButton"))continue;
                f.setAccessible(true);Object value=f.get(binder);if(value instanceof View&&((View)value).getVisibility()==View.VISIBLE)save=(View)value;
            }
            if(save!=null)bind(save,model);
        }catch(ReflectiveOperationException|RuntimeException failure){MorpheLog.w(MorpheLog.BOARD,"image action binding unavailable",failure);}
    }
    public static void bindModule(Object module,Object model){
        if(!(module instanceof View))return;View root=(View)module;
        root.setTag(MODEL_TAG,model);
        root.post(()->{try{if(root.getTag(MODEL_TAG)!=model)return;int id=root.getResources().getIdentifier("save_pinit_bt","id","com.pinterest");View save=id==0?null:root.findViewById(id);if(save!=null&&save.getVisibility()!=View.VISIBLE){int split=resource(root,"pin_closeup_saved_split_button_stub");save=split==0?null:root.findViewById(split);}if(save!=null)bind(save,model);}catch(RuntimeException failure){MorpheLog.w(MorpheLog.BOARD,"legacy image action unavailable",failure);}});
    }
    private static int resource(View v,String name){return v.getResources().getIdentifier(name,"id","com.pinterest");}
    private static void bind(View save,Object model){
        ViewGroup bar=null;View current=save;
        for(int i=0;i<7&&current.getParent() instanceof ViewGroup;i++){
            current=(View)current.getParent();ViewGroup group=(ViewGroup)current;
            if(hasAction(group,"action_module_overflow_icon")||hasAction(group,"action_module_share_icon")
                    ||hasAction(group,"action_module_share_icon_sab")||hasAction(group,"overflow_button")){bar=group;break;}
        }
        if(bar==null){MorpheLog.d(MorpheLog.BOARD,"image action awaiting native action row");return;}
        State state=bar.getTag(TAG) instanceof State?(State)bar.getTag(TAG):new State(bar);
        bar.setTag(TAG,state);state.bind(save,model);
    }
    private static boolean hasAction(ViewGroup group,String name){int id=resource(group,name);return id!=0&&group.findViewById(id)!=null;}
    static boolean fits(int width,int occupied,int target){return width>0&&width-occupied>=target;}
    private static final class State {
        final ViewGroup bar;final TextView button;Drawable icon;final int originalBottom;final boolean originalClip;
        Object pin;View save,observed;ViewGroup inline;
        final View.OnLayoutChangeListener changes=(v,l,t,r,b,ol,ot,or,ob)->schedule();
        int inlinePadding,assignedWidth,baseWidth,lastMode=-1;boolean posted,updating;
        State(ViewGroup root){
            bar=root;originalBottom=root.getPaddingBottom();originalClip=root.getClipToPadding();
            button=new TextView(root.getContext());button.setGravity(Gravity.CENTER);button.setTextSize(14);
            button.setContentDescription(MorpheStrings.get("download_image_label"));button.setMinHeight(dp(48));button.setMinWidth(dp(48));
            int iconId=root.getResources().getIdentifier("ic_vr_download_gestalt","drawable","com.pinterest");
            if(iconId!=0){icon=root.getContext().getDrawable(iconId);if(icon!=null){icon=icon.mutate();icon.setBounds(0,0,dp(24),dp(24));button.setCompoundDrawables(icon,null,null,null);}}
            button.setCompoundDrawablePadding(dp(6));button.setPadding(dp(12),0,dp(12),0);button.setFocusable(true);
            button.setOnClickListener(v->download(v.getContext(),pin));
            bar.addOnLayoutChangeListener(changes);
        }
        // Read the native action tint on every bind/layout, including reused rows after a theme change.
        void style(){
            ColorStateList colors;
            TypedArray theme=bar.getContext().obtainStyledAttributes(new int[]{android.R.attr.textColorPrimary});
            try{colors=theme.getColorStateList(0);}finally{theme.recycle();}
            ImageView nativeIcon=null;
            for(String name:new String[]{"action_module_share_icon_sab","action_module_share_icon","action_module_overflow_icon","overflow_button"}){
                int id=resource(bar,name);View action=id==0?null:bar.findViewById(id);
                if(action!=null&&action.getVisibility()==View.VISIBLE)nativeIcon=findIcon(action);
                if(nativeIcon!=null)break;
            }
            if(nativeIcon!=null&&nativeIcon.getImageTintList()!=null)colors=nativeIcon.getImageTintList();
            if(colors!=null){button.setTextColor(colors);if(icon!=null)icon.setTintList(colors);}
            if(icon!=null)icon.setColorFilter(nativeIcon==null?null:nativeIcon.getColorFilter());
        }
        ImageView findIcon(View view){
            if(view instanceof ImageView)return (ImageView)view;
            if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View child=group.getChildAt(i);if(child.getVisibility()!=View.VISIBLE)continue;ImageView found=findIcon(child);if(found!=null)return found;}}
            return null;
        }
        void bind(View current,Object model){
            if(save!=current){if(save!=null)save.removeOnLayoutChangeListener(changes);save=current;save.addOnLayoutChangeListener(changes);}
            View parent=current.getParent() instanceof View?(View)current.getParent():null;
            if(observed!=parent){if(observed!=null)observed.removeOnLayoutChangeListener(changes);observed=parent;if(observed!=null&&observed!=bar)observed.addOnLayoutChangeListener(changes);}
            pin=model;schedule();
        }
        int dp(int value){return Math.round(value*bar.getResources().getDisplayMetrics().density);}
        void schedule(){if(posted)return;posted=true;bar.post(()->{posted=false;try{layout();}catch(RuntimeException failure){remove();MorpheLog.w(MorpheLog.BOARD,"image action layout unavailable",failure);}});}
        void remove(){
            button.setTranslationX(0);button.setTranslationY(0);
            if(button.getParent() instanceof ViewGroup)((ViewGroup)button.getParent()).removeView(button);
            if(inline!=null){if(inline instanceof FrameLayout)inline.setPaddingRelative(inlinePadding,inline.getPaddingTop(),inline.getPaddingEnd(),inline.getPaddingBottom());
                if(assignedWidth>0&&inline.getLayoutParams().width==assignedWidth){inline.getLayoutParams().width=baseWidth;inline.requestLayout();}inline=null;assignedWidth=0;}
            bar.setPadding(bar.getPaddingLeft(),bar.getPaddingTop(),bar.getPaddingRight(),originalBottom);bar.setClipToPadding(originalClip);
        }
        void layout(){
            if(updating||save==null)return;updating=true;
            try{
                boolean enabled=MorpheSettingsStore.effective(MorpheSettingsStore.KEY_IMAGE_DOWNLOAD_BUTTON);
                Object image=PinImageMenu.bestImage(pin);
                if(!enabled||pin==null||image==null||AdDetector.isVideoPin(pin)){remove();button.setVisibility(View.GONE);return;}
                style();
                ViewGroup cluster=save.getParent() instanceof ViewGroup?(ViewGroup)save.getParent():null;
                int occupied=0;
                for(int i=0;i<bar.getChildCount();i++){View child=bar.getChildAt(i);if(child!=button&&child.getVisibility()!=View.GONE)occupied+=child.getWidth();}
                // A weighted Save slot may contain enough unused space even when the row fills its parent.
                View slot=save;while(slot.getParent() instanceof View&&slot.getParent()!=bar)slot=(View)slot.getParent();
                boolean horizontal=bar instanceof LinearLayout&&((LinearLayout)bar).getOrientation()==LinearLayout.HORIZONTAL;
                ViewGroup target=horizontal?bar:cluster;
                int owned=inline==null?0:dp(56);
                int internal=cluster==null||slot==cluster?0:slot.getWidth()-cluster.getWidth()+owned;
                int external=bar.getWidth()-bar.getPaddingLeft()-bar.getPaddingRight()-occupied+(inline!=null&&inline!=bar?owned:0);
                int spare=Math.max(internal,external);
                // Existing inline space is counted back when deciding whether to keep it.
                boolean canInline=target!=null&&(horizontal||cluster!=bar&&(cluster instanceof FrameLayout||(cluster instanceof LinearLayout&&((LinearLayout)cluster).getOrientation()==LinearLayout.HORIZONTAL)))
                        &&fits(spare,0,dp(64));
                int mode=canInline?1:2;if(mode!=lastMode){lastMode=mode;MorpheLog.d(MorpheLog.BOARD,"image action mode="+mode+" spare="+spare+" slot="+slot.getWidth()+" cluster="+(cluster==null?0:cluster.getWidth()));}
                if(canInline){
                    if(inline!=target){remove();inline=target;inlinePadding=target.getPaddingStart();baseWidth=target.getLayoutParams().width;
                        if(!horizontal&&baseWidth>0){assignedWidth=baseWidth+dp(56);target.getLayoutParams().width=assignedWidth;target.requestLayout();}
                        if(target instanceof LinearLayout){int index=target.indexOfChild(horizontal?slot:save);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(48),dp(48));p.setMarginEnd(dp(8));target.addView(button,index,p);}
                        else{target.setPaddingRelative(inlinePadding+dp(56),target.getPaddingTop(),target.getPaddingEnd(),target.getPaddingBottom());FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.START|Gravity.CENTER_VERTICAL);p.setMarginStart(-dp(56));target.addView(button,p);}
                    }
                    if(button.length()!=0)button.setText("");button.setVisibility(View.VISIBLE);
                }else{
                    View anchor=bar;ViewGroup host=null;
                    for(int depth=0;depth<4&&anchor.getParent() instanceof ViewGroup;depth++){
                        ViewGroup parent=(ViewGroup)anchor.getParent();
                        if(parent instanceof LinearLayout&&(((LinearLayout)parent).getOrientation()==LinearLayout.VERTICAL||parent.getChildCount()==1)){((LinearLayout)parent).setOrientation(LinearLayout.VERTICAL);host=parent;break;}
                        anchor=parent;
                    }
                    if(host!=null){
                        if(inline!=null||button.getParent()!=host){remove();LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.setMarginStart(dp(8));p.setMarginEnd(dp(8));p.topMargin=p.bottomMargin=dp(4);host.addView(button,host.indexOfChild(anchor)+1,p);}
                        button.setTranslationX(0);button.setTranslationY(0);
                    }else if(!(bar instanceof LinearLayout)){
                        if(inline!=null||button.getParent()!=bar){remove();bar.addView(button,new ViewGroup.LayoutParams(Math.max(dp(48),bar.getWidth()-dp(16)),dp(48)));bar.setClipToPadding(false);bar.setPadding(bar.getPaddingLeft(),bar.getPaddingTop(),bar.getPaddingRight(),originalBottom+dp(56));}
                        int width=Math.max(dp(48),bar.getWidth()-dp(16));if(button.getLayoutParams().width!=width){button.getLayoutParams().width=width;button.requestLayout();}
                        button.setX(dp(8));button.setY(Math.max(0,bar.getHeight()-originalBottom-dp(52)));
                    }else{remove();return;}
                    String label=MorpheStrings.get("download_image_label");if(!label.contentEquals(button.getText()))button.setText(label);button.setVisibility(View.VISIBLE);
                }
            }finally{updating=false;}
        }
    }
    private static void download(Context c,Object pin){
        if(!MorpheSettingsStore.effective(MorpheSettingsStore.KEY_IMAGE_DOWNLOAD_BUTTON))return;
        if(pin==null)return;Object id=AdDetector.fieldValueBySerializedName(pin,"id");if(!(id instanceof String))return;
        Object token=new Object();String preparation=DownloadFeedback.attempt(c,token);
        try{
            Object image=PinImageMenu.bestImage(pin);String url=VisibleCarousel.selectedImage(c,(String)id);
            String original=(String)AdDetector.fieldValueBySerializedName(image,"url");boolean different=url!=null&&!url.equals(original);
            if(url==null)url=original;
            if(url==null){DownloadFeedback.failed(c,preparation,PinterestUtils.getString("no_image"));return;}
            Object w=AdDetector.fieldValueBySerializedName(image,"width"),h=AdDetector.fieldValueBySerializedName(image,"height");
            PinImageDownloader.queue(c,(String)id,url,!different&&w instanceof Number?((Number)w).intValue():0,!different&&h instanceof Number?((Number)h).intValue():0,"Pins",null,preparation);
        }catch(RuntimeException failure){DownloadFeedback.failed(c,preparation,PinterestUtils.getString("download_failed"));}
        finally{DownloadFeedback.forgetAttempt(token);}
    }
}
