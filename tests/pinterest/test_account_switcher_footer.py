#!/usr/bin/env python3
"""Exercise the native final account row and exact native navigation with synthetic UI."""
from test_account_switcher_actions import files as original,EXT
from pathlib import Path
import subprocess,tempfile
files=dict(original)
del files['app/browzomje/extension/pinterest/AccountTest.java']
files['android/util/TypedValue.java']=files['android/util/TypedValue.java'].replace('public int resourceId,data;','public static int COMPLEX_UNIT_SP=2;public int resourceId,data;')
files['android/view/Gravity.java']=files['android/view/Gravity.java'].replace('CENTER_VERTICAL=16','START=3,CENTER_VERTICAL=16')
files['android/graphics/drawable/Drawable.java']=files['android/graphics/drawable/Drawable.java'].replace('public Drawable mutate()', 'public void setBounds(int a,int b,int c,int d){}public Drawable mutate()')
files['android/view/View.java']=files['android/view/View.java'].replace('public static int GONE', '''public Object tag;public int height=80;public OnLayoutChangeListener layout;public interface OnLayoutChangeListener {void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob);}public void addOnLayoutChangeListener(OnLayoutChangeListener listener){layout=listener;}public int getHeight(){return height;}public void requestLayout(){}public void setTag(Object t){tag=t;}public View findViewWithTag(Object t){return t.equals(tag)?this:null;}public static int GONE''')
files['android/view/View.java']=files['android/view/View.java'].replace('public void setPadding(int a,int b,int c,int d){}', 'public int startInset;public void setPadding(int a,int b,int c,int d){startInset=a;}')
files['android/view/ViewGroup.java']=files['android/view/ViewGroup.java'].replace('WRAP_CONTENT=-2','MATCH_PARENT=-1,WRAP_CONTENT=-2').replace('public int indexOfChild', 'public View findViewWithTag(Object t){View match=super.findViewWithTag(t);if(match!=null)return match;for(View child:children){match=child.findViewWithTag(t);if(match!=null)return match;}return null;}public int indexOfChild')
files['android/graphics/Paint.java']=files['android/graphics/Paint.java'].replace('public static int ANTI_ALIAS_FLAG', 'public float stroke;public enum Style {STROKE}public enum Cap {ROUND}public void setStyle(Style s){}public void setStrokeWidth(float w){stroke=w;}public void setStrokeCap(Cap c){}public static int ANTI_ALIAS_FLAG')
files['android/graphics/Canvas.java']=files['android/graphics/Canvas.java'].replace('public int save()', 'public float diameter,stroke,cx,cy;public int lines;public void drawLine(float a,float b,float c,float d,Paint p){lines++;}public int save()').replace('public void drawCircle(float x,float y,float r,Paint p){}','public void drawCircle(float x,float y,float r,Paint p){cx=x;cy=y;stroke=p.stroke;diameter=2*r+p.stroke;}')
files['android/widget/TextView.java']='''package android.widget;public class TextView extends android.view.View {public String text;public android.graphics.drawable.Drawable icon;public TextView(android.content.Context c){super(c);}public void setText(String s){text=s;}public void setTextSize(int u,int s){}public void setGravity(int g){}public void setTextColor(int c){}public int getCurrentTextColor(){return 0;}public void setCompoundDrawablesRelative(android.graphics.drawable.Drawable d,android.graphics.drawable.Drawable t,android.graphics.drawable.Drawable r,android.graphics.drawable.Drawable b){icon=d;}public void setCompoundDrawablePadding(int p){}}'''
files['com/pinterest/framework/screens/ScreenLocation.java']='package com.pinterest.framework.screens;public interface ScreenLocation {}'
files['com/pinterest/settingsAccount/framework/screens/SettingsAccountFeatureLocation.java']='package com.pinterest.settingsAccount.framework.screens;public enum SettingsAccountFeatureLocation implements com.pinterest.framework.screens.ScreenLocation {SETTINGS_ADD_ACCOUNT}'
files['com/pinterest/navigation/Navigation.java']='''package com.pinterest.navigation;public class Navigation {public static Object J(com.pinterest.framework.screens.ScreenLocation l,String s,int flag){if(!s.isEmpty()||flag!=77)throw new AssertionError("native navigation arguments");return l;}}'''
files['app/browzomje/extension/pinterest/FooterTest.java']='''package app.browzomje.extension.pinterest;
import android.view.*;import android.widget.*;import android.content.*;
public class FooterTest {
 public enum Transition {DEFAULT_TRANSITION_WITHOUT_ALPHA_ANIMATION;public int getValue(){return 77;}}
 public static class Router {public Object request;public int calls;public void c(Object r){request=r;calls++;}}
 public static class Fragment {public Router router=new Router();public Router U8(){return router;}public Router Q8(){return router;}}
 public static class Height {public int calls,last;public Object invoke(Object h){calls++;last=(Integer)h;return null;}}
 public static class Footer extends LinearLayout {public Height j=new Height();public Footer(Context c){super(c);}}
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
 Context c=new Context();LinearLayout sheet=new LinearLayout(c),accounts=new LinearLayout(c),container=new LinearLayout(c);Footer footer=new Footer(c);footer.id="gestalt_sheet_footer".hashCode();container.id="footer_container".hashCode();
 accounts.id="account_switcher_modal_container".hashCode();View row=new View(c),second=new View(c);accounts.addView(row,new ViewGroup.LayoutParams(100,48));accounts.addView(second,new ViewGroup.LayoutParams(100,48));sheet.addView(accounts,new ViewGroup.LayoutParams(100,300));sheet.addView(footer,new ViewGroup.LayoutParams(100,80));footer.addView(container,new ViewGroup.LayoutParams(100,56));
 Fragment fragment=new Fragment();AccountSwitcherFooter.configure(args[0],Transition.class);AccountSwitcherFooter.schedule(fragment,accounts);AccountSwitcherFooter.schedule(fragment,accounts);View.flush();
 check(container.getChildCount()==0&&accounts.getChildCount()==3&&accounts.getChildAt(0)==row&&accounts.getChildAt(1)==second,"Add Account is a third list row after both accounts, never an overlay");TextView add=(TextView)accounts.getChildAt(2);check(add.startInset==0&&add.params.height==56&&add.icon!=null,"label and circled plus have accessible row height");
 check(footer.j.calls==0,"list measures its own extra row without footer inset callbacks");android.graphics.Canvas canvas=new android.graphics.Canvas();add.icon.draw(canvas);check(canvas.stroke==1.5f&&canvas.diameter==48&&canvas.cx==24&&canvas.cy==24&&canvas.lines==2&&add.icon.getIntrinsicWidth()==48&&add.icon.getIntrinsicHeight()==48,"thin centered circle matches 48dp avatar geometry");
 add.performClick();check(fragment.router.calls==1&&fragment.router.request==com.pinterest.settingsAccount.framework.screens.SettingsAccountFeatureLocation.SETTINGS_ADD_ACCOUNT,"native Add Account screen used");check(c.prefs.commits==0&&PinterestUtils.failures==0,"opening add account does not alter saved logins");System.out.println("PASS third account-list row, idempotent binding, native Add Account navigation: "+args[0]);
 }}'''
with tempfile.TemporaryDirectory() as temp:
 paths=[]
 for name,text in files.items():
  p=Path(temp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(str(p))
 subprocess.run(['javac','-d',temp,*paths,str(EXT/'AccountSwitcherFooter.java')],check=True)
 for getter in ['U8','Q8']:subprocess.run(['java','-cp',temp,'app.browzomje.extension.pinterest.FooterTest',getter],check=True)
