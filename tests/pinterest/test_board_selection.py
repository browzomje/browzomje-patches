#!/usr/bin/env python3
"""Resolve menu-bound boards and reject ambiguous or cover-Pin-only selections."""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest/BoardSelection.java'
files={
'app/browzomje/extension/pinterest/MorpheLog.java':'package app.browzomje.extension.pinterest;class MorpheLog {static String BOARD="b",BOARD_MENU="m";static void i(String a,String b){}}',
'AdDetector.java':'''package app.browzomje.extension.pinterest;class AdDetector {static boolean hasSerializedField(Object o,String n){try{return o!=null&&o.getClass().getDeclaredField(n)!=null;}catch(Exception e){return false;}}static Object fieldValueBySerializedName(Object o,String n){try{var f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}catch(Exception e){return null;}}}''',
'SelectionTest.java':'''package app.browzomje.extension.pinterest;public class SelectionTest {
 static class Board {String id,name="Fixture";Integer pin_count=null;Board(String i){id=i;}}
 static class Handler {Object target;Handler(Object v){target=v;}}
 static class Pair {Object a,b;Pair(Object a,Object b){this.a=a;this.b=b;}}
 static class Pin {String id="999";}
 public static void main(String[] a){
  if(!"123".equals(BoardSelection.id(new Handler(new Handler(new Board("123"))))))throw new AssertionError("menu binding");
  if(BoardSelection.id(new Handler(new Pin()))!=null)throw new AssertionError("cover Pin treated as board");
  if(BoardSelection.id(new Pair(new Board("123"),new Board("456")))!=null)throw new AssertionError("ambiguous board guessed");
  if(!"123".equals(BoardSelection.id(new Pair(new Board("123"),new Handler(new Board("456"))))))throw new AssertionError("deeper unrelated board overrides selection");
  BoardSelection.bind(new Board("123"));if(!"123".equals(BoardSelection.take())||BoardSelection.take()!=null)throw new AssertionError("menu binding must be consumed exactly once");
  BoardSelection.bind(new Board("123"));BoardSelection.bind(new Pin());if(BoardSelection.take()!=null)throw new AssertionError("reused menu retained old board");
  Handler cycle=new Handler(null);cycle.target=cycle;if(BoardSelection.id(cycle)!=null)throw new AssertionError("cycle");
  System.out.println("PASS menu-bound board identity, cover rejection, ambiguity and cycles");
 }
}'''}
with tempfile.TemporaryDirectory() as temp:
 paths=[]
 for name,text in files.items():
  p=Path(temp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(str(p))
 subprocess.run(['javac','-d',temp,*paths,str(SRC)],check=True)
 subprocess.run(['java','-cp',temp,'app.browzomje.extension.pinterest.SelectionTest'],check=True)
