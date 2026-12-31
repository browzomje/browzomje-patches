#!/usr/bin/env python3
"""Run production account controls with synthetic saved logins and Android stubs."""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
EXT=ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest'
files={
'android/R.java':'''package android;public class R {public static class attr {public static int selectableItemBackgroundBorderless=1,textColorPrimary=2;}public static class string {public static int cancel=3;}}''',
'android/util/TypedValue.java':'''package android.util;public class TypedValue {public int resourceId,data;}''',
'android/util/DisplayMetrics.java':'''package android.util;public class DisplayMetrics {public float density=1;}''',
'android/graphics/Color.java':'''package android.graphics;public class Color {public static int TRANSPARENT=0,WHITE=-1;}''',
 'android/graphics/ColorFilter.java': 'package android.graphics;public class ColorFilter {}',
'android/graphics/PixelFormat.java': 'package android.graphics;public class PixelFormat {public static int TRANSLUCENT=-3;}',
'android/graphics/Rect.java': 'package android.graphics;public class Rect {public int left,top;public int width(){return 24;}public int height(){return 24;}}',
'android/graphics/Paint.java': 'package android.graphics;public class Paint {public static int ANTI_ALIAS_FLAG=1;public Paint(int f){}public void setColor(int c){}public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}}',
'android/graphics/Path.java': 'package android.graphics;public class Path {public void moveTo(float x,float y){}public void lineTo(float x,float y){}public void cubicTo(float a,float b,float c,float d,float e,float f){}public void close(){}}',
'android/graphics/Canvas.java': 'package android.graphics;public class Canvas {public int save(){return 1;}public void translate(float x,float y){}public void scale(float x,float y){}public void drawCircle(float x,float y,float r,Paint p){}public void drawPath(Path p,Paint c){}public void restoreToCount(int n){}}',
'android/graphics/drawable/Drawable.java': 'package android.graphics.drawable;public class Drawable {public Drawable mutate(){return this;}public void setTint(int value){}public android.graphics.Rect getBounds(){return new android.graphics.Rect();}public void invalidateSelf(){}public void draw(android.graphics.Canvas c){}public void setAlpha(int a){}public void setColorFilter(android.graphics.ColorFilter f){}public int getOpacity(){return 0;}public int getIntrinsicWidth(){return 24;}public int getIntrinsicHeight(){return 24;}}',
'android/content/res/ColorStateList.java':'''package android.content.res;public class ColorStateList {public int getDefaultColor(){return 0;}}''',
'android/content/res/Resources.java':'''package android.content.res;public class Resources {public static class Theme {public boolean resolveAttribute(int id,android.util.TypedValue v,boolean ref){return false;}}public int getIdentifier(String n,String t,String p){return n.hashCode();}public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}public ColorStateList getColorStateList(int id,Theme theme){return new ColorStateList();}}''',
'android/content/SharedPreferences.java':'''package android.content;public interface SharedPreferences {boolean contains(String id);String getString(String id,String fallback);Editor edit();interface Editor {Editor remove(String id);Editor putString(String id,String value);boolean commit();}}''',
'android/content/Context.java':'''package android.content;public class Context {
 public static int MODE_PRIVATE=0;public final Pref prefs=new Pref();public static class Pref implements SharedPreferences {public java.util.Map<String,String> values=new java.util.HashMap<>();public boolean fail;public int commits;
 public boolean contains(String id){return values.containsKey(id);}public String getString(String id,String f){return values.getOrDefault(id,f);}public SharedPreferences.Editor edit(){return new SharedPreferences.Editor(){String id,value;boolean delete;public SharedPreferences.Editor remove(String i){id=i;delete=true;return this;}public SharedPreferences.Editor putString(String i,String v){id=i;value=v;return this;}public boolean commit(){commits++;if(delete)values.remove(id);else values.put(id,value);return !fail;}};}}
 public SharedPreferences getSharedPreferences(String name,int mode){if(!name.equals("PREF_MY_USER_USER_ACCOUNTS_4"))throw new AssertionError("wrong store");return prefs;}public android.content.res.Resources getResources(){return new android.content.res.Resources();}public android.content.res.Resources.Theme getTheme(){return new android.content.res.Resources.Theme();}public android.graphics.drawable.Drawable getDrawable(int id){return new android.graphics.drawable.Drawable();}public String getPackageName(){return "com.example.fixture";}public String getString(int id){return "Switch account";}}
''',
'android/content/DialogInterface.java':'''package android.content;public interface DialogInterface {interface OnClickListener {void onClick(DialogInterface dialog,int which);}}''',
'android/app/AlertDialog.java':'''package android.app;public class AlertDialog implements android.content.DialogInterface {public static AlertDialog last;public android.content.DialogInterface.OnClickListener positive;public static class Builder {AlertDialog d=new AlertDialog();public Builder(android.content.Context c){}public Builder setTitle(String s){return this;}public Builder setMessage(String s){return this;}public Builder setNegativeButton(int i,android.content.DialogInterface.OnClickListener l){return this;}public Builder setPositiveButton(String s,android.content.DialogInterface.OnClickListener l){d.positive=l;return this;}public AlertDialog show(){last=d;return d;}}public void confirm(){positive.onClick(this,1);}public void cancel(){}}''',
'android/view/Gravity.java':'''package android.view;public class Gravity {public static int CENTER_VERTICAL=16;}''',
'android/view/MotionEvent.java':'''package android.view;public class MotionEvent {public static int ACTION_DOWN=0;private final int action;private final float x,y;public MotionEvent(int action,float x,float y){this.action=action;this.x=x;this.y=y;}public int getAction(){return action;}public float getX(){return x;}public float getY(){return y;}}''',
'android/view/View.java':'''package android.view;public class View {
 public static int GONE=8,VISIBLE=0;public static java.util.Queue<Runnable> posted=new java.util.ArrayDeque<>();public static void flush(){while(!posted.isEmpty())posted.remove().run();}public ViewGroup parent;public int visibility,id;public boolean attached=true;public OnClickListener click;public android.content.Context context;public ViewGroup.LayoutParams params=new ViewGroup.LayoutParams(100,48);public View(android.content.Context c){context=c;}public Object getParent(){return parent;}public ViewGroup.LayoutParams getLayoutParams(){return params;}public android.content.Context getContext(){return context;}public android.content.res.Resources getResources(){return context.getResources();}public void post(Runnable r){posted.add(r);}public boolean isAttachedToWindow(){return attached;}public void setVisibility(int v){visibility=v;}public int getVisibility(){return visibility;}public int getLeft(){return 0;}public int getRight(){return 0;}public int getTop(){return 0;}public int getBottom(){return 0;}public View getRootView(){return parent==null?this:parent.getRootView();}public View findViewById(int i){return id==i?this:null;}public interface OnClickListener {void onClick(View v);}public void setOnClickListener(OnClickListener l){click=l;}public boolean performClick(){if(click==null)return false;click.onClick(this);return true;}public void setContentDescription(String s){}public void setPadding(int a,int b,int c,int d){}public void setBackgroundResource(int id){}public void setBackgroundColor(int color){}}
''',
'android/view/ViewGroup.java':'''package android.view;public class ViewGroup extends View {public java.util.List<View> children=new java.util.ArrayList<>();public static class LayoutParams {public static int WRAP_CONTENT=-2;public int width,height;public LayoutParams(int w,int h){width=w;height=h;}}public ViewGroup(android.content.Context c){super(c);}public int indexOfChild(View v){return children.indexOf(v);}public void removeView(View v){children.remove(v);v.parent=null;}public void addView(View v,LayoutParams p){addView(v,children.size(),p);}public void addView(View v,int at,LayoutParams p){if(v.parent!=null)throw new AssertionError("double parent");children.add(at,v);v.parent=this;v.params=p;}public int getChildCount(){return children.size();}public View getChildAt(int i){return children.get(i);}public View findViewById(int id){View found=super.findViewById(id);if(found!=null)return found;for(View v:children){found=v.findViewById(id);if(found!=null)return found;}return null;}public boolean onInterceptTouchEvent(MotionEvent ev){return false;}}
''',
'android/widget/LinearLayout.java':'''package android.widget;public class LinearLayout extends android.view.ViewGroup {public static int HORIZONTAL=0;public static class LayoutParams extends android.view.ViewGroup.LayoutParams {public LayoutParams(int w,int h){super(w,h);}public LayoutParams(int w,int h,int weight){super(w,h);}}public LinearLayout(android.content.Context c){super(c);}public void setOrientation(int i){}public void setGravity(int i){}}''',
'android/widget/ImageButton.java':'''package android.widget;public class ImageButton extends android.view.View {public ImageButton(android.content.Context c){super(c);}public void setImageDrawable(android.graphics.drawable.Drawable d){}}''',
'app/browzomje/extension/pinterest/MorpheStrings.java':'''package app.browzomje.extension.pinterest;class MorpheStrings {static String get(String key){return key;}}''',
'app/browzomje/extension/pinterest/PinterestUtils.java':'''package app.browzomje.extension.pinterest;class PinterestUtils {static int failures;static void showNativeToast(android.content.Context c,String text){failures++;}}''',
 'app/browzomje/extension/pinterest/AccountRemovalDialog.java': 'package app.browzomje.extension.pinterest;class AccountRemovalDialog {static void show(android.content.Context c,Runnable action){new android.app.AlertDialog.Builder(c).setPositiveButton("synthetic",(d,w)->action.run()).show();}}',
'app/browzomje/extension/pinterest/AccountTest.java':'''package app.browzomje.extension.pinterest;
import android.view.*;import android.widget.*;import android.content.*;import android.app.AlertDialog;
public class AccountTest {
 public static class Account {public String a;Account(String id){a=id;}}
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 public static void main(String[] args){
  Context c=new Context();c.prefs.values.put("101","synthetic-a");c.prefs.values.put("202","synthetic-b");
  ViewGroup list=new LinearLayout(c);View row=new View(c);list.addView(row,new ViewGroup.LayoutParams(300,80));final int[] switched={0};row.setOnClickListener(v->switched[0]++);
  AccountSwitcherActions.bindInactive(row,new Account("101"));View.flush();ViewGroup actions=(ViewGroup)list.getChildAt(0);
  check(actions.getChildAt(0)==row&&actions.getChildCount()==3,"native row and two actions");check(actions.getChildAt(2).params.width==48&&actions.getChildAt(1).params.width==48,"accessible touch targets");
  final java.util.List<String> tapped=new java.util.ArrayList<>();
  AccountSwitcherActions.switchClickListener=tapped::add;
  row.performClick();actions.getChildAt(1).performClick();check(switched[0]==2,"row and switch use same native listener");
  check(tapped.size()==1&&"101".equals(tapped.get(0)),"switch button notifies tapped inactive account id");
  check(!actions.onInterceptTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,10,10)),"intercept never consumes native touch");
  check(tapped.size()==2&&"101".equals(tapped.get(1)),"touch down on row notifies tapped inactive account id");
  actions.getChildAt(2).performClick();check(c.prefs.contains("101")&&c.prefs.commits==0,"opening confirmation is read only");AlertDialog.last.cancel();check(c.prefs.contains("101")&&c.prefs.commits==0,"cancel preserves saved login");
  actions.getChildAt(2).performClick();AlertDialog stale=AlertDialog.last;AccountSwitcherActions.bind(row,new Account("202"),false);View.flush();stale.confirm();check(c.prefs.values.size()==2,"stale dialog cannot remove rebound account");check(list.getChildAt(0)==actions&&actions.getChildCount()==3,"rebind does not duplicate controls");
  AccountSwitcherActions.bind(row,new Account("101"),true);View.flush();int beforeCurrent=tapped.size();actions.getChildAt(1).performClick();actions.onInterceptTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,10,10));check(tapped.size()==beforeCurrent,"current account never emits manual switch tap");actions.getChildAt(2).performClick();check(c.prefs.commits==0&&actions.getChildAt(2).visibility==View.GONE,"active account never removed");
  AccountSwitcherActions.bind(row,new Account("101"),false);View.flush();c.prefs.fail=true;actions.getChildAt(2).performClick();AlertDialog.last.confirm();check(c.prefs.contains("101")&&list.getChildCount()==1&&PinterestUtils.failures==1,"failed persistence restores login and retains row");
  c.prefs.fail=false;actions.getChildAt(2).performClick();AlertDialog.last.confirm();check(!c.prefs.contains("101")&&c.prefs.contains("202")&&list.getChildCount()==0,"confirmation removes exactly selected login and its row");
  View active=new View(c);list.addView(active,new ViewGroup.LayoutParams(300,80));AccountSwitcherActions.bind(active,new Account("202"),true);View.flush();check(list.getChildAt(0)==active,"current row layout remains native");
  View malformed=new View(c);list.addView(malformed,new ViewGroup.LayoutParams(300,80));AccountSwitcherActions.bind(malformed,new Account("../other"),false);View.flush();check(list.getChildAt(1)==malformed,"invalid ID never obtains destructive actions");
  System.out.println("PASS native row/switch clicks, confirmation/cancel, exact local removal, current-account guard, stale/reused rows and persistence failure");
 }
}'''}
def run():
 with tempfile.TemporaryDirectory() as temp:
  paths=[]
  for name,text in files.items():
   p=Path(temp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(str(p))
  subprocess.run(['javac','-d',temp,*paths,str(EXT/'AccountSwitcherActions.java'),str(EXT/'SavedAccountRemoval.java')],check=True)
  subprocess.run(['java','-cp',temp,'app.browzomje.extension.pinterest.AccountTest'],check=True)

if __name__ == "__main__":
 run()
