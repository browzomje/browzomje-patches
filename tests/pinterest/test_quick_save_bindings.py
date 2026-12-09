#!/usr/bin/env python3
"""Run the complete QuickSave runtime against synthetic Pinterest API contracts."""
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

FLAT_SOURCES = {name: content for name, content in SOURCES.items()
                if name.startswith(('android/', 'app/', 'kotlin/'))}
FLAT_SOURCES.update({
    'fixture/Test.java': 'package fixture;public class Test {public static int errors;}',
    'fixture/Continuation.java': 'package fixture;public interface Continuation {Object getContext();void resumeWith(Object value);}',
    'com/pinterest/repository/pin/PinService.java': '''package com.pinterest.repository.pin;
public interface PinService {
 Object getPinBoards(String id,boolean include,fixture.Continuation continuation);
 Object getPinBoards(String id,boolean include,Runnable unrelated);
 Object reconcilePinBoards(String id,String add,String remove,Boolean profile,String sections,fixture.Continuation continuation);
}''',
    'ihw.java': 'public class ihw extends java.util.HashMap<String,Object> {ihw(String id){put("id",id);}}',
    'gcx.java': 'public class gcx {public final Object b;gcx(Object pin){b=pin;}}',
    'zo6.java': 'public class zo6 {public static FlatFixture.Application m(){return FlatFixture.application;}}',
    'sq00.java': 'public interface sq00 {Object get();}',
    'iit.java': 'public class iit {public final Object a;iit(Object value){a=value;}}',
    't2c.java': 'public enum t2c {COROUTINE_SUSPENDED}',
    'FlatFixture.java': '''import java.util.*;
import android.view.View;
import app.browzomje.extension.pinterest.QuickSave;
import fixture.Continuation;

public class FlatFixture {
 public static final Application application=new Application();
 static final Component component=new Component();
 static final Session session=new Session();
 static final Service service=new Service();
 static int pickers;
 public static class Application {public Object generatedComponent(){return component;}}
 public static class TestActivity extends android.app.Activity {public Object generatedComponent(){return component;}}
 public static class Session {public String id="account-a";public Object d(){return Map.of("id",id);}}
 public static class Component {
  public final sq00 v0=()->session;
  public final sq00 v4=()->service;
  public Actions n(){return new Actions();}
 }
 public static class Actions {public void f(ihw p,String a,String b,HashMap<?,?> m){check("101".equals(p.get("id")),"exact picker model");pickers++;}}
 public static class Data {
  final boolean saved;
  Data(boolean s){saved=s;}
  public boolean d(){return saved;}
  public List<?> c(){return service.boards?List.of("synthetic-board"):List.of();}
  public List<?> e(){return List.of();}
  public String h(){return "success";}
  public Boolean f(){return saved;}
 }
 public static class Envelope {
  final Data data;
  Envelope(boolean profile){data=new Data(profile);}
  public Object c(){return data;}
 }
 public static class Service implements com.pinterest.repository.pin.PinService {
  boolean profile,boards,delayed,failed,desired;
  String lastPin;
  Continuation pending;
  Object response(){return new iit(new Envelope(profile));}
  public Object getPinBoards(String id,boolean include,Continuation continuation){
   check(include&&continuation.getContext()==kotlin.coroutines.g.a,"read supplies profile flag and empty context");
   lastPin=id;
   return response();
  }
  public Object getPinBoards(String id,boolean include,Runnable unrelated){throw new AssertionError("unrelated overload invoked");}
  public Object reconcilePinBoards(String id,String add,String remove,Boolean state,String sections,Continuation continuation){
   check(add==null&&remove==null&&sections==null,"existing board selections retained");
   lastPin=id;
   if(failed)return new Object();
   desired=state;
   if(delayed){pending=continuation;return t2c.COROUTINE_SUSPENDED;}
   profile=state;
   return response();
  }
  void finish(){profile=desired;Continuation continuation=pending;pending=null;continuation.resumeWith(response());}
 }
 public static class Button extends android.widget.TextView {
  public void c(View.OnClickListener listener){setOnClickListener(listener);}
  @Override public android.content.Context getContext(){return new TestActivity();}
 }
 public static class Split extends View {public final Button text=new Button();public Button B1(){return text;}}
 public static class Binder {public final Button b=new Button();public final Split f=new Split();}
 public static class Menu {public final List<Item> e=new ArrayList<>();}
 public static class Item extends Button {
  public final int j=Math.abs("context_save".hashCode());
  int label,icon;
  public void h(int resource){label=resource;}
  public void f(int resource){icon=resource;}
 }
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 public static void main(String[] args) {
  ihw pin=new ihw("101");
  Binder binder=new Binder();
  View.OnClickListener nativeClick=v->{};
  binder.b.setOnClickListener(nativeClick);
  session.id="";
  QuickSave.bindButton(binder,0,pin);
  check(binder.b.click==nativeClick&&binder.b.hold==null,"keep native listeners without an active account");
  session.id="account-a";
  QuickSave.bindButton(binder,0,pin);
  check(binder.b.click!=nativeClick&&binder.b.hold!=null,"close-up bindings installed");
  binder.b.click.onClick(binder.b);
  check(service.profile&&binder.b.selected,"profile save confirmed");
  binder.b.hold.onLongClick(binder.b);
  check(pickers==1,"activity component opens the native picker");
  ihw boarded=new ihw("303");service.profile=false;service.boards=true;
  Binder boardBinder=new Binder();QuickSave.bindButton(boardBinder,0,boarded);
  boardBinder.b.click.onClick(boardBinder.b);
  check(service.profile&&service.boards&&pickers==1,"board-only Pin saves directly to profile without opening picker");
  boardBinder.b.click.onClick(boardBinder.b);
  check(!service.profile&&service.boards,"profile removal retains existing board membership");
  service.profile=true;service.boards=false;

  binder.b.visibility=8;
  QuickSave.bindButton(binder,0,pin);
  check(binder.f.text.click!=null,"split text button bound through its updated accessor");

  Menu menu=new Menu();
  Item item=new Item();
  menu.e.add(item);
  item.setOnClickListener(nativeClick);
  QuickSave.bindRadial(menu,pin,new gcx(new Object()));
  check(item.click==nativeClick,"preserve the native action for a non-Pin callback");
  QuickSave.bindRadial(menu,new gcx(new ihw("202")),new gcx(pin));
  check(item.click!=nativeClick,"radial action bound from the callback");
  service.failed=true;
  item.click.onClick(item);
  check(service.profile&&item.label==Math.abs("one_tap_unsave_pin".hashCode())
          &&fixture.Test.errors==1,"a failed native reply rolls back the optimistic radial state");
  service.failed=false;
  QuickSave.bindRadial(menu,null,new gcx(pin));
  service.delayed=true;
  item.click.onClick(item);
  check(service.pending!=null&&"101".equals(service.lastPin),"suspend marker and selected callback Pin retained");
  int before=item.label;
  session.id="account-b";
  service.finish();
  check(item.label==before,"old account completion does not redraw the active account");
  System.out.println("PASS complete QuickSave bindings, API failures, picker, and radial account isolation: 14.46");
 }
}''',
})


def run(sources, cases):
    with tempfile.TemporaryDirectory(prefix='pinterest-quick-save-bindings-') as temp:
        files = []
        for name, content in sources.items():
            path = Path(temp) / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
            files.append(str(path))
        subprocess.run(['javac', '-d', temp, *files, str(SOURCE)], check=True)
        for case in cases:
            subprocess.run(['java', '-cp', temp, *case], check=True, timeout=10)


run(SOURCES, [('fixture.Test', 'false'), ('fixture.Test', 'true')])
run(FLAT_SOURCES, [('FlatFixture',)])

# Exercise the new release through the same production-code failure/account scenarios.
import re
renames = {"ihw": "rxw", "gcx": "esu", "zo6": "cqc", "sq00": "q910",
           "iit": "zwt", "t2c": "n7c", "B1": "E1", "v4": "s4"}
def renamed47(value):
    value = re.sub(r"\b(?:" + "|".join(renames) + r")\b", lambda m: renames[m[0]], value)
    return value.replace("Application m()", "Application q()").replace("14.46", "14.47").replace("void f(rxw", "void e(rxw")
latest={renamed47(name): renamed47(content) for name, content in FLAT_SOURCES.items()}
latest['FlatFixture.java']=latest['FlatFixture.java'].replace('public final q910 s4=()->service;', 'public final q910 s4=()->service;public final q910 v4=()->{throw new AssertionError("old provider is unrelated on 14.47");};')
run(latest, [('FlatFixture',)])
