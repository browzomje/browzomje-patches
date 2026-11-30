#!/usr/bin/env python3
"""Run production preferences and routing: defaults, opt-in paths, upgrades and reset."""
import ast
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest'
tree = ast.parse(Path(__file__).with_name('test_settings_dependencies.py').read_text())
stubs = ast.literal_eval(next(n.value for n in tree.body if isinstance(n, ast.Assign)
                             and any(isinstance(t, ast.Name) and t.id == 'STUBS' for t in n.targets)))
stubs.pop('app/browzomje/extension/pinterest/SettingsTest.java')
stubs['android/os/Environment.java'] = '''package android.os; public class Environment {
 public static final String DIRECTORY_DOWNLOADS="Download";
 public static java.io.File getExternalStoragePublicDirectory(String root){return new java.io.File("public",root);}
}'''
stubs['app/browzomje/extension/pinterest/LocationTest.java'] = '''package app.browzomje.extension.pinterest;
class LocationTest {
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 public static void main(String[] args)throws Exception {
  android.content.SharedPreferences prefs=new android.content.SharedPreferences();
  java.lang.reflect.Field field=MorpheSettingsStore.class.getDeclaredField("cachedPrefs");field.setAccessible(true);field.set(null,prefs);
  check(MorpheSettingsStore.downloadFolder().isEmpty(),"upgrade does not enable custom routing");
  check(DownloadLocation.imageDirectory().equals("Pinterest/Pins"),"default images unchanged");
  check(DownloadLocation.boardDirectory("Board_One").equals("Pinterest/Board_One"),"default boards unchanged");
  check(DownloadLocation.videoPath("fixture.mp4").equals("fixture.mp4"),"default direct videos unchanged");
  java.io.File original=new java.io.File("DCIM/100PINT/Pin");
  check(DownloadLocation.legacyDirectory(original)==original,"default legacy native directory unchanged");
  MorpheSettingsStore.setDownloadFolder("  My downloads/Pins  ");
  check(MorpheSettingsStore.downloadFolder().equals("My downloads/Pins"),"normalized preference persisted");
  check(DownloadLocation.imageDirectory().equals("My downloads/Pins"),"custom single images");
  check(DownloadLocation.videoPath("fixture.mp4").equals("My downloads/Pins/fixture.mp4"),"same folder for direct videos");
  check(DownloadLocation.boardDirectory("Board_One").equals("My downloads/Pins/Board_One"),"board organization retained");
  check(DownloadLocation.legacyDirectory(original).equals(new java.io.File("public/Download/My downloads/Pins")),"legacy native custom routing");
  String snapshot=DownloadLocation.imageDirectory();
  MorpheSettingsStore.setDownloadFolder("Other/Pins");
  check(DownloadLocation.queuedDirectory(snapshot,"Pins").equals("My downloads/Pins"),"pending requests retain enqueue destination");
  check(DownloadLocation.queuedDirectory(null,"Pins").equals("Pinterest/Pins"),"pre-upgrade single request keeps legacy destination");
  check(DownloadLocation.queuedDirectory(null,"Board_One").equals("Pinterest/Board_One"),"pre-upgrade board request keeps legacy destination");
  check(DownloadLocation.queuedDirectory("../escape","Pins").equals("Pinterest/Pins"),"invalid saved request cannot escape download root");
  check(DownloadLocation.queuedDirectory("Other/Pins/.Board", ".Board").equals("Other/Pins/.Board"),"board names do not redirect a stored request");
  check(DownloadLocation.queuedDirectory("A/"+"b".repeat(210),"Board").startsWith("A/"),"generated board snapshots retain their destination");
  MorpheSettingsStore.applyRecommended();
  check(MorpheSettingsStore.downloadFolder().equals("Other/Pins"),"recommended preset preserves explicit folder");
  for(String invalid:new String[]{"/absolute","../Pins","A/../B","A/./B","A//B","A/",".hidden","A/.hidden","A/ B","A\\\\B","content://folder","A:B","A*B","A\\nB","A\\nB\\nC","A\\rB\\nC","a".repeat(201),"界".repeat(67)}) {
   try {MorpheSettingsStore.setDownloadFolder(invalid);throw new AssertionError("accepted invalid path");}
   catch(IllegalArgumentException expected){}
   check(MorpheSettingsStore.downloadFolder().equals("Other/Pins"),"invalid input preserves selection");
  }
  check(DownloadLocation.fromInput("Pictures/100PINT/Pins").equals("primary:Pictures/100PINT/Pins"),"typed public path");
  check(DownloadLocation.fromInput("Download/My Pins").equals("primary:Download/My Pins"),"typed Download root");
  check(DownloadLocation.fromInput("My Pins").equals("My Pins"),"typed relative path retains old meaning");
  check(DownloadLocation.inputText("primary:Pictures/100PINT/Pins").equals("Pictures/100PINT/Pins"),"UI hides storage encoding");
  String picked = DownloadLocation.fromDocumentId("primary:Pictures/100PINT/Pins");
  MorpheSettingsStore.setDownloadFolder(picked);
  check(DownloadLocation.displayPath(DownloadLocation.imageDirectory()).equals("Pictures/100PINT/Pins"),"picker retains Pictures root");
  check(DownloadLocation.publicRoot(DownloadLocation.videoPath("fixture.mp4")).equals("Pictures"),"video public root");
  check(DownloadLocation.relativePath(DownloadLocation.videoPath("fixture.mp4")).equals("100PINT/Pins/fixture.mp4"),"video relative path");
  check(DownloadLocation.directory(DownloadLocation.imageDirectory()).equals(new java.io.File("public/Pictures/100PINT/Pins")),"queue filesystem root");
  check(DownloadLocation.legacyDirectory(original).equals(new java.io.File("public/Pictures/100PINT/Pins")),"legacy Pictures root");
  check(DownloadLocation.queuedDirectory(picked,"Pins").equals(picked),"qualified queue snapshot retained");
  check(DownloadLocation.boardDirectory("Board").equals(picked+"/Board"),"qualified board child");
  check(DownloadLocation.fromDocumentId("primary:Downloads/Test").equals("primary:Download/Test"),"Downloads alias");
  check(DownloadLocation.displayPath(DownloadLocation.fromDocumentId("primary:Pictures")).equals("Pictures"),"public Pictures root");
  for(String invalid:new String[]{"secondary:Pictures/Test","primary:Android/data","primary:Pictures/../outside","primary:Pictures/.hidden","primary:Pictures//Test"}) {
   try {DownloadLocation.fromDocumentId(invalid);throw new AssertionError("accepted unsafe picker result");}
   catch(IllegalArgumentException expected){}
  }
  MorpheSettingsStore.setDownloadFolder("相片/Été 2026");
  check(DownloadLocation.imageDirectory().equals("相片/Été 2026"),"Unicode and spaces supported");
  MorpheSettingsStore.setDownloadFolder("");
  check(DownloadLocation.imageDirectory().equals("Pinterest/Pins")&&DownloadLocation.videoPath("fixture.mp4").equals("fixture.mp4"),"reset restores exact defaults");
  prefs.values.put(MorpheSettingsStore.KEY_DOWNLOAD_FOLDER,true);
  check(MorpheSettingsStore.downloadFolder().isEmpty(),"malformed stored type falls back safely");
  prefs.values.put(MorpheSettingsStore.KEY_DOWNLOAD_FOLDER,"../../outside");
  check(MorpheSettingsStore.downloadFolder().isEmpty(),"malformed stored path falls back safely");
  field.set(null,null);
  try {MorpheSettingsStore.setDownloadFolder("Pins");throw new AssertionError("missing preferences ignored");}
  catch(java.io.IOException expected){}
  System.out.println("PASS default/custom download paths, queued snapshots, legacy routing, validation, preset and reset");
 }
}'''
with tempfile.TemporaryDirectory(prefix='pinterest-location-test-') as temp:
    files = []
    for name, content in stubs.items():
        path = Path(temp) / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        files.append(str(path))
    subprocess.run(['javac', '-d', temp, *files, str(SOURCE / 'MorpheSettingsStore.java'),
                    str(SOURCE / 'DownloadLocation.java')], check=True)
    subprocess.run(['java', '-cp', temp, 'app.browzomje.extension.pinterest.LocationTest'], check=True)
