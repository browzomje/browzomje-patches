#!/usr/bin/env python3
"""Run the complete QuickSave runtime against synthetic 14.44/14.45 API contracts."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest/QuickSave.java'
SOURCES = {
'android/content/Context.java': '''package android.content; public class Context {
 public android.content.res.Resources getResources(){return new android.content.res.Resources();}
 public String getPackageName(){return "fixture";}
}''',
'android/content/res/Resources.java': '''package android.content.res; public class Resources {
 public int getIdentifier(String name,String type,String pkg){return Math.abs(name.hashCode());}
 public CharSequence getText(int id){return "fixture";}
}''',
'android/app/Activity.java': 'package android.app; public class Activity extends android.content.Context { public boolean isFinishing(){return false;} public boolean isDestroyed(){return false;} }',
'android/os/Looper.java': 'package android.os; public class Looper {public static Looper getMainLooper(){return new Looper();}}',
'android/os/Handler.java': 'package android.os; public class Handler {public Handler(Looper l){}public void post(Runnable r){r.run();}}',
'android/os/SystemClock.java': 'package android.os; public class SystemClock {public static long elapsedRealtime(){return 100;}}',
'android/view/View.java': '''package android.view; public class View {
 public static final int VISIBLE=0;public int visibility;public OnClickListener click;public OnLongClickListener hold;public boolean selected;
 public interface OnClickListener {void onClick(View view);}public interface OnLongClickListener {boolean onLongClick(View view);}
 public android.content.Context getContext(){return new android.app.Activity();}
 public android.content.res.Resources getResources(){return getContext().getResources();}
 public int getVisibility(){return visibility;}public boolean isShown(){return visibility==0;}public boolean isEnabled(){return true;}
 public void post(Runnable r){r.run();}public View findViewById(int id){return null;}
 public void setOnClickListener(OnClickListener c){click=c;}public void setOnLongClickListener(OnLongClickListener h){hold=h;}
 public void setContentDescription(CharSequence s){}public void setSelected(boolean s){selected=s;}
}''',
'android/widget/TextView.java': 'package android.widget;public class TextView extends android.view.View {public void setText(int id){}}',
'android/widget/Toast.java': 'package android.widget;public class Toast {public static final int LENGTH_SHORT=0;public static Toast makeText(android.content.Context c,int id,int length){return new Toast();}public void show(){fixture.Test.errors++;}}',
'app/browzomje/extension/pinterest/AdDetector.java': 'package app.browzomje.extension.pinterest;class AdDetector {static Object fieldValueBySerializedName(Object value,String name){return value instanceof java.util.Map?((java.util.Map<?,?>)value).get(name):null;}}',
'app/browzomje/extension/pinterest/PinterestUtils.java': 'package app.browzomje.extension.pinterest;class PinterestUtils {static android.app.Activity activityOf(android.content.Context c){return (android.app.Activity)c;}static android.widget.TextView findTextView(android.view.View v){return (android.widget.TextView)v;}}',
'app/browzomje/extension/pinterest/MorpheLog.java': 'package app.browzomje.extension.pinterest;class MorpheLog {static String BOARD="fixture";static void d(String t,String m){}static void w(String t,String m,Throwable error){throw new AssertionError(m,error);}}',
'kotlin/coroutines/g.java': 'package kotlin.coroutines;public class g {public static final g a=new g();}',
'com/bumptech/glide/c.java': 'package com.bumptech.glide;public class c {public static android.content.Context j(){return new android.content.Context();}public static android.content.Context o(){return j();}public static fixture.Test.Session n(){return fixture.Test.session;}}',
'yb/a0.java': 'package yb;public class a0 {public static fixture.Test.Session C(){return fixture.Test.session;}public static Object B(Class<?> c,Object activity){return fixture.Test.component;}}',
'pd/g.java': 'package pd;public class g {public static Object A(Class<?> c,Object activity){return fixture.Test.component;}}',
'w72/u.java': 'package w72;public class u {public static Object s(android.content.Context c,Class<?> type){return fixture.Test.component;}}',
'hd/s.java': 'package hd;public class s {public static Object o(android.content.Context c,Class<?> type){return fixture.Test.component;}}',
'com/pinterest/repository/pin/PinService.java': '''package com.pinterest.repository.pin;
public interface PinService {
 Object getPinBoards(String id,boolean include,r83.a continuation);
 Object getPinBoards(String id,boolean include,zf3.a continuation);
 Object reconcilePinBoards(String id,String add,String remove,Boolean profile,String sections,r83.a continuation);
 Object reconcilePinBoards(String id,String add,String remove,Boolean profile,String sections,zf3.a continuation);
}''',
'fixture/Test.java': '''package fixture;
import java.util.*;
import android.view.View;
import app.browzomje.extension.pinterest.QuickSave;
public class Test {
 public static int errors,pickers;public static final Session session=new Session();public static final Component component=new Component();public static final Service service=new Service();
 public static class Session {public String id="account-a";public Object d(){return Map.of("id",id);}}
 public static class Provider implements m83.a,uf3.a {public Object get(){return service;}}
 public static class Component {public final Provider h4=new Provider(),n4=h4;public Actions n7(){return new Actions();}public Actions r7(){return new Actions();}}
 public static class Actions {
  public void f(com.pinterest.api.model.pe p,String a,String b,HashMap<?,?> m){pickers++;}
  public void f(com.pinterest.api.model.uu p,String a,String b,HashMap<?,?> m){pickers++;}
 }
 public static class Data {final boolean saved;Data(boolean s){saved=s;}public boolean d(){return saved;}public List<?> c(){return List.of();}public List<?> e(){return List.of();}public String h(){return "success";}public Boolean f(){return saved;}}
 public static class Envelope {public final Data data;Envelope(Data d){data=d;}public Object c(){return data;}}
 public static class Service implements com.pinterest.repository.pin.PinService {
  public boolean profile,delayed;public int writes;public Object pending;public boolean desired;
  Object response(boolean modern){return modern?new j70.b(new Envelope(new Data(profile))):new y60.b(new Envelope(new Data(profile)));}
  public Object getPinBoards(String id,boolean include,r83.a c){check(include,"include profile membership");return response(false);}
  public Object getPinBoards(String id,boolean include,zf3.a c){check(include,"include profile membership");return response(true);}
  Object write(Boolean state,Object continuation,boolean modern,String add,String remove,String sections){
   check(add==null&&remove==null&&sections==null,"board membership preserved");writes++;desired=state;
   if(delayed){pending=continuation;return modern?ag3.a.COROUTINE_SUSPENDED:s83.a.COROUTINE_SUSPENDED;}
   profile=state;return response(modern);
  }
  public Object reconcilePinBoards(String id,String a,String r,Boolean s,String b,r83.a c){return write(s,c,false,a,r,b);}
  public Object reconcilePinBoards(String id,String a,String r,Boolean s,String b,zf3.a c){return write(s,c,true,a,r,b);}
  void finish(boolean modern){profile=desired;Object p=pending;pending=null;if(modern)((zf3.a)p).resumeWith(response(true));else ((r83.a)p).resumeWith(response(false));}
 }
 public static class Button extends android.widget.TextView {public void c(View.OnClickListener listener){setOnClickListener(listener);}}
 public static class Split extends View {public final Button text=new Button();public Button w1(){return text;}public Button x1(){return text;}}
 public static class Binder {public final Button b=new Button();public final Split f=new Split();}
 public static class Selection {Object pin;Selection(Object pin){this.pin=pin;}public Object a(){return pin;}}
 public static class Menu {public final List<Item> e=new ArrayList<>();}
 public static class Item extends android.widget.TextView {
  public int j=Math.abs("context_save".hashCode()),label,icon;
  public void h(int id){label=id;}public void f(int id){icon=id;}public void i(int id){label=id;}public void g(int id){icon=id;}
 }
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 public static void main(String[] args){
  boolean modern=Boolean.parseBoolean(args[0]);Map<String,Object> pin=modern?new com.pinterest.api.model.uu():new com.pinterest.api.model.pe();pin.put("id","10001");
  Binder binder=new Binder();QuickSave.bindButton(binder,0,pin);
  check(binder.b.click!=null&&binder.b.hold!=null,"close-up listeners bound");
  binder.b.click.onClick(binder.b);check(service.profile&&binder.b.selected,"save confirmed");
  binder.b.click.onClick(binder.b);check(!service.profile&&!binder.b.selected,"removal confirmed");
  binder.b.hold.onLongClick(binder.b);check(pickers==1,"native board picker opens");
  binder.b.visibility=8;QuickSave.bindButton(binder,0,pin);check(binder.f.text.click!=null,"split button bound");
  Menu menu=new Menu();Item item=new Item();menu.e.add(item);QuickSave.bindRadial(menu,new Selection(pin));
  check(item.click!=null,"radial action bound to selected Pin");item.click.onClick(item);check(service.profile&&item.label!=0&&item.icon!=0,"radial appearance follows profile state");
  service.delayed=true;item.click.onClick(item);check(service.pending!=null,"suspended request retained");
  session.id="account-b";boolean previous=item.selected;service.finish(modern);check(item.selected==previous,"old account completion does not redraw active account");
  check(errors==0,"no swallowed reflection or API failures");
  System.out.println("PASS complete QuickSave bindings, API, board picker, radial state, and account isolation: "+(modern?"14.45":"14.44"));
 }
}''',
}
for package in ('r83', 'zf3'):
    SOURCES[f'{package}/a.java'] = f'package {package};public interface a {{Object getContext();void resumeWith(Object value);}}'
for package in ('s83', 'ag3'):
    SOURCES[f'{package}/a.java'] = f'package {package};public enum a {{COROUTINE_SUSPENDED}}'
for package in ('m83', 'uf3'):
    SOURCES[f'{package}/a.java'] = f'package {package};public interface a {{Object get();}}'
for package in ('qd0', 'ce0'):
    SOURCES[f'{package}/c.java'] = f'package {package};public interface c {{}}'
for package in ('je1', 'rg1'):
    SOURCES[f'{package}/b.java'] = f'package {package};public interface b {{}}'
for package in ('y60', 'j70'):
    SOURCES[f'{package}/b.java'] = f'package {package};public class b {{public final Object a;public b(Object value){{a=value;}}}}'
for model in ('pe', 'uu'):
    SOURCES[f'com/pinterest/api/model/{model}.java'] = f'package com.pinterest.api.model;public class {model} extends java.util.HashMap<String,Object> {{}}'
with tempfile.TemporaryDirectory(prefix='pinterest-quick-save-bindings-') as temp:
    files=[]
    for name, content in SOURCES.items():
        path=Path(temp)/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        files.append(str(path))
    subprocess.run(['javac','-d',temp,*files,str(SOURCE)],check=True)
    for modern in ('false','true'):
        subprocess.run(['java','-cp',temp,'fixture.Test',modern],check=True,timeout=10)
