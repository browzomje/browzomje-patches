#!/usr/bin/env python3
"""Run production cancellation against a synthetic native container, queued and visible models."""
from pathlib import Path
import subprocess
import tempfile

ROOT=Path(__file__).resolve().parents[2]
source=(ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest/PinterestReflection.java').read_text()
start=source.index('    private static void dismissOwnedToast(')
methods=source[start:source.index('\n    /**',start)]
stubs={
 'android/view/View.java': '''package android.view;public class View {
 public static final int GONE=8;public int visibility;public Object tag;public Object getTag(){return tag;}public void setVisibility(int v){visibility=v;}}''',
 'android/view/ViewGroup.java': '''package android.view;public class ViewGroup extends View {
 public final java.util.List<View> children=new java.util.ArrayList<>();public int getChildCount(){return children.size();}public View getChildAt(int i){return children.get(i);}}''',
 'android/view/Window.java': '''package android.view;public class Window {public View root;public View getDecorView(){return root;}}''',
 'android/app/Activity.java': '''package android.app;public class Activity {public android.view.Window window=new android.view.Window();public android.view.Window getWindow(){return window;}}''',
 'com/pinterest/gestalt/toast/PinterestToastContainer.java': '''package com.pinterest.gestalt.toast;
 public class PinterestToastContainer extends android.view.ViewGroup {
 public java.util.List<Object> top=new java.util.ArrayList<>(),bottom=new java.util.ArrayList<>();
 public java.util.List<android.view.View> active=new java.util.ArrayList<>();public int dismissals;
 public static boolean unrelated(android.view.View v){throw new AssertionError("static method invoked");}
 public boolean nativeDismiss(android.view.View v){dismissals++;return true;}
 }''',
 'ToastCancellationTest.java': '''import android.view.*;import android.app.*;import java.lang.reflect.*;
 class ToastCancellationTest {
 static class MorpheLog {static final String REFLECTION="reflection";static void d(String t,String m){throw new AssertionError(m);}}
 static class ChildContainer extends com.pinterest.gestalt.toast.PinterestToastContainer {}
 static class DeliveryBase {boolean required;public void renamedRequired(){required=true;}}
 static class Model extends DeliveryBase {public boolean equals(Object other){return true;}}
 static class Ambiguous {public void one(){}public void two(){}}
 static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception {
  Activity activity=new Activity();ViewGroup root=new ViewGroup();ChildContainer nativeContainer=new ChildContainer();root.children.add(nativeContainer);activity.window.root=root;
  Model owned=new Model(),other=new Model();
  check(requireToastDelivery(owned)&&owned.required,"native duplicate filter bypass resolved without obfuscated names");
  check(!requireToastDelivery(new Ambiguous()),"ambiguous delivery API rejected for safe fallback");
  nativeContainer.top.add(other);nativeContainer.top.add(owned);nativeContainer.bottom.add(owned);
  View toast=new View();toast.tag=owned;View otherToast=new View();otherToast.tag=other;
  ViewGroup wrapper=new ViewGroup();wrapper.children.add(toast);nativeContainer.children.add(wrapper);nativeContainer.children.add(otherToast);nativeContainer.active.add(toast);
  dismissOwnedToast(activity,owned);
  check(nativeContainer.dismissals==1&&toast.visibility==View.GONE,"visible owned toast hidden using native bookkeeping");
  check(otherToast.visibility==0&&nativeContainer.top.size()==1&&nativeContainer.top.get(0)==other,"equal but unrelated model untouched");
  check(nativeContainer.bottom.isEmpty()&&nativeContainer.active.get(0)==toast,"queued model removed, active native view list preserved");
  Model waiting=new Model();nativeContainer.top.add(waiting);dismissOwnedToast(activity,waiting);
  check(nativeContainer.top.size()==1&&nativeContainer.dismissals==1,"queued-only cancellation does not touch another visible toast");
  dismissOwnedToast(null,owned);dismissOwnedToast(activity,new Model());
  check(nativeContainer.dismissals==1,"missing owner/model is harmless");
  System.out.println("PASS native toast cancellation: visible, pending, inherited container and unrelated messages");
 }
 '''+methods+'\n}',
}
with tempfile.TemporaryDirectory(prefix='pinterest-toast-') as temp:
 files=[]
 for name,text in stubs.items():
  path=Path(temp)/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);files.append(str(path))
 subprocess.run(['javac','-d',temp,*files],check=True)
 subprocess.run(['java','-cp',temp,'ToastCancellationTest'],check=True)
