#!/usr/bin/env python3
"""Exercise the real radial resolver against board events and Pin callbacks."""
from pathlib import Path
import subprocess, tempfile
ROOT=Path(__file__).resolve().parents[2]
EXT=ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest'
files={
 'app/browzomje/extension/pinterest/MorpheLog.java':'''package app.browzomje.extension.pinterest;class MorpheLog {static String ADS="a",REFLECTION="r",BOARD_MENU="b";static void d(String a,String b){}static void i(String a,String b){}static void w(String a,String b,Throwable c){}}''',
 'esu.java':'''public class esu {public Object b;public esu(Object model){b=model;}}''',
 'gcx.java':'''public class gcx {public Object b;public gcx(Object value){b=value;}public void V(){}}''',
 'app/browzomje/extension/pinterest/RadialTest.java':'''package app.browzomje.extension.pinterest;
import java.lang.annotation.*;
public class RadialTest {
 @Retention(RetentionPolicy.RUNTIME) public @interface Wire {String value();}
 public static class Pin {@Wire("id") String id="101";@Wire("is_promoted") boolean promoted;}
 public static class Board {@Wire("id") String id="202";@Wire("name") String name="Fixture";@Wire("pin_count") int count=42;Pin cover=new Pin();}
 public static class Event {Object value;public Event(Object v){value=v;}public Object a(){return value;}}
 public static class LegacyEvent {public Object a;public LegacyEvent(Object v){a=v;}public Object a(){return new Object();}}
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 public static void main(String[] args)throws Exception {
  Board board=new Board();Pin pin=new Pin();
  check(RadialSelection.resolve(new Event(board),null)==board,"board with native null callback");
  check(RadialSelection.resolve(new LegacyEvent(board),null)==board,"14.46 anchor accessor is not the selected board");
  Object callback=Class.forName("esu").getConstructor(Object.class).newInstance(pin);
  check(RadialSelection.resolve(new Event(board),callback)==board,"board event wins over unrelated cover callback");
  check(RadialSelection.resolve(new Event(new Pin()),callback)==pin,"callback supplies selected Pin");
  check(RadialSelection.resolve(new Event(pin),null)==pin,"event supplied Pin fallback");
  check(RadialSelection.resolve(null,callback)==pin,"flattened Pin callback");
  Object old=Class.forName("gcx").getConstructor(Object.class).newInstance(pin);
  check(RadialSelection.resolve(old,null)==pin,"14.46 callback field; V is a void action");
  check(RadialSelection.resolve(new Event(new Object()),null)==null,"unknown event rejected");
  check(RadialSelection.resolve(null,null)==null,"no stale selection after menu reuse");
  System.out.println("PASS board/null-callback routing, cover rejection, selected Pin and old callback contracts");
 }
}'''}
with tempfile.TemporaryDirectory() as temp:
 paths=[]
 for name,text in files.items():
  p=Path(temp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(str(p))
 subprocess.run(['javac','-d',temp,*paths,*[str(EXT/name) for name in ['AdDetector.java','BoardSelection.java','RadialSelection.java']]],check=True)
 subprocess.run(['java','-cp',temp,'app.browzomje.extension.pinterest.RadialTest'],check=True)
