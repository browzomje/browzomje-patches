#!/usr/bin/env python3
"""Immediate download acknowledgement, handoff ownership and stale native timers."""
import ast
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/'extensions/extension/src/main/java/app/template/extension/pinterest/DownloadFeedback.java'
tree=ast.parse(Path(__file__).with_name('test_download_feedback.py').read_text())
STUBS=ast.literal_eval(next(n.value for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='STUBS' for t in n.targets)))
STUBS['android/os/Handler.java'] = 'package android.os;public class Handler {public static final java.util.List<Runnable> pending=new java.util.ArrayList<>();public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}public boolean postDelayed(Runnable r,long delay){if(delay!=30000)throw new AssertionError("delay");pending.add(r);return true;}public static void flush(){var copy=new java.util.ArrayList<>(pending);pending.clear();for(var r:copy)r.run();}}'
STUBS['app/browzomje/extension/pinterest/FeedbackTest.java'] = '''package app.browzomje.extension.pinterest;
public class FeedbackTest {
 static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
 public static void main(String[] args) {
  android.content.Context c=new android.content.Context();Object owner=new Object();
  int start=PinterestReflection.messages.size();String preparation=DownloadFeedback.attempt(c,owner);
  check(PinterestReflection.messages.size()==start+1,"acknowledgement happens before resolving a URL or persisting a request");
  DownloadFeedback.started(c,"durable",preparation);DownloadFeedback.forgetAttempt(owner);
  check(PinterestReflection.messages.size()==start+1,"queue handoff reuses the visible acknowledgement");
  int cancelled=PinterestReflection.cancelled;android.os.Handler.flush();
  check(PinterestReflection.cancelled==cancelled,"native timeout cannot cancel the adopted durable request");
  DownloadFeedback.completed(c,"durable","Saved",null);
  check(PinterestReflection.cancelled>cancelled,"completion cancels progress before showing the destination");
  int terminal=PinterestReflection.messages.size();DownloadFeedback.started(c,"durable");
  check(PinterestReflection.messages.size()==terminal,"late start cannot replace success");
  DownloadFeedback.attempt(c,owner);Runnable old=android.os.Handler.pending.remove(0);
  DownloadFeedback.attempt(c,owner);cancelled=PinterestReflection.cancelled;old.run();
  check(PinterestReflection.cancelled==cancelled,"old timeout must not cancel a reused native handler");
  DownloadFeedback.finishAttempt(owner);check(PinterestReflection.cancelled==cancelled+1,"native success or failure removes its own progress");
  android.os.Handler.flush();check(PinterestReflection.cancelled==cancelled+1,"cleanup is idempotent");
  System.out.println("PASS immediate feedback, one handoff message, reused native handlers and late timer suppression");
 }
}'''
with tempfile.TemporaryDirectory(prefix='pinterest-feedback-') as temp:
 files=[]
 for name,content in STUBS.items():
  path=Path(temp)/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(content);files.append(str(path))
 subprocess.run(['javac','-d',temp,*files,str(SOURCE), str(SOURCE.with_name('DownloadLocation.java'))],check=True)
 subprocess.run(['java','-cp',temp,'app.browzomje.extension.pinterest.FeedbackTest'],check=True)
