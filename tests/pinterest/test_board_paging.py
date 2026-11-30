#!/usr/bin/env python3
"""Exercise complete native-service paging with synthetic pins and bookmarks."""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest/NativeBoardPager.java'
files={
'app/browzomje/extension/pinterest/BoardDownloadQueue.java':'package app.browzomje.extension.pinterest;class BoardDownloadQueue {static void serviceReady(){}}',
'app/browzomje/extension/pinterest/MorpheLog.java':'package app.browzomje.extension.pinterest;class MorpheLog {static String BOARD="b",BOARD_MENU="m";static void i(String a,String b){}}',
'android/net/Uri.java':'''package android.net;public class Uri {public static String encode(String v){return java.net.URLEncoder.encode(v,java.nio.charset.StandardCharsets.UTF_8);}}''',
'com/pinterest/legacy/feeds/DynamicFeed.java':'''package com.pinterest.legacy.feeds;import java.util.*;public class DynamicFeed {public final String bookmark;public DynamicFeed(String b){bookmark=b;}public List<?> items(){List<String> p=new ArrayList<>();int start=bookmark.equals("next")?0:6;for(int i=start;i<(start==0?6:29);i++)p.add("pin_"+i);return p;}}''',
'app/browzomje/extension/pinterest/AdDetector.java':'''package app.browzomje.extension.pinterest;class AdDetector {static Object fieldValueBySerializedName(Object p,String k){return p;}static boolean isCandidateModel(Class<?> c){return c==String.class;}}''',
'app/browzomje/extension/pinterest/PagingTest.java':'''package app.browzomje.extension.pinterest;import java.util.*;import com.pinterest.legacy.feeds.DynamicFeed;
public class PagingTest {
 public static class Stream<T> {final T value;Stream(T v){value=v;}public final Object block(){return value;}}
 public interface Service {Stream<DynamicFeed> next(String url);}
 public static class Api implements Service {List<String> urls=new ArrayList<>();boolean repeat,fail;public Stream<DynamicFeed> next(String url){urls.add(url);if(fail)throw new IllegalStateException();return new Stream<>(new DynamicFeed(repeat||urls.size()==1?"next":"-end-"));}}
 public static void main(String[] a)throws Exception {
  Api api=new Api();NativeBoardPager.capture(api);var pins=NativeBoardPager.all("123");
  if(pins.size()!=29||api.urls.size()!=2||!api.urls.get(1).contains("bookmark=next")||!api.urls.get(0).contains("filter_section_pins=false"))throw new AssertionError("incomplete board");
  if(NativeBoardPager.reading())throw new AssertionError("leaked paging scope");
  api=new Api();api.repeat=true;NativeBoardPager.capture(api);try{NativeBoardPager.all("123");throw new AssertionError("cycle accepted");}catch(IllegalStateException expected){}
  if(NativeBoardPager.reading())throw new AssertionError("leaked failed scope");
  api=new Api();api.fail=true;NativeBoardPager.capture(api);try{NativeBoardPager.all("123");throw new AssertionError("partial success");}catch(java.lang.reflect.InvocationTargetException expected){}
  if(NativeBoardPager.reading())throw new AssertionError("leaked failed scope");
  System.out.println("PASS 29-pin multi-page board, section inclusion, cycle rejection and error scope");
 }
}'''}
with tempfile.TemporaryDirectory() as temp:
 paths=[]
 for name,text in files.items():
  p=Path(temp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(str(p))
 subprocess.run(['javac','-d',temp,*paths,str(SRC)],check=True)
 subprocess.run(['java','-cp',temp,'app.browzomje.extension.pinterest.PagingTest'],check=True)
