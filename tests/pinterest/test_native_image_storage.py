#!/usr/bin/env python3
"""Exercise the production MediaStore fallback with synthetic image requests."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest/NativeImageStorage.java'
STUBS = {
    'android/net/Uri.java': 'package android.net; public record Uri(String value) {}',
    'android/os/Build.java': 'package android.os; public class Build { public static class VERSION { public static int SDK_INT=37; } }',
    'android/os/Environment.java': 'package android.os; public class Environment { public static final String DIRECTORY_PICTURES="Pictures", DIRECTORY_DOWNLOADS="Download"; public static java.io.File getExternalStoragePublicDirectory(String root){return new java.io.File("public",root);} }',
    'android/content/ContentValues.java': '''package android.content;
public class ContentValues extends java.util.HashMap<String,Object> {
 public ContentValues() {} public ContentValues(ContentValues source) { super(source); }
 public String getAsString(String key) { return (String)get(key); }
}''',
    'android/content/ContentResolver.java': '''package android.content;
public class ContentResolver {
 public android.net.Uri collection; public ContentValues values; public RuntimeException failure;
 public android.net.Uri insert(android.net.Uri collection,ContentValues values) {
  if(failure!=null) throw failure; this.collection=collection; this.values=values; return collection;
 }
}''',
    'android/provider/MediaStore.java': '''package android.provider;
public class MediaStore {
 public static class MediaColumns { public static final String RELATIVE_PATH="relative_path"; }
 public static class Images { public static class Media { public static final android.net.Uri EXTERNAL_CONTENT_URI=new android.net.Uri("images"); } }
 public static class Downloads { public static final android.net.Uri EXTERNAL_CONTENT_URI=new android.net.Uri("downloads"); }
}''',
    'app/browzomje/extension/pinterest/MorpheSettingsStore.java': 'package app.browzomje.extension.pinterest;public class MorpheSettingsStore {public static String folder="";static String downloadFolder(){return folder;}static String normalizeDownloadFolder(String value){return value;}}',
    'StorageTest.java': '''
import android.content.*;
import android.net.Uri;
import app.browzomje.extension.pinterest.NativeImageStorage;
class StorageTest {
 static void check(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
 public static void main(String[] args) {
  ContentResolver resolver=new ContentResolver(); Uri images=new Uri("images");
  for(int sdk:new int[]{29,34,37}) for(String suffix:new String[]{"","/"}) {
   android.os.Build.VERSION.SDK_INT=sdk;
   ContentValues values=new ContentValues(); values.put("relative_path","Pictures/100PINT/Pins"+suffix);
   values.put("mime_type","image/gif"); values.put("_display_name","fixture.gif"); values.put("is_pending",1);
   Uri result=NativeImageStorage.insert(resolver,images,values);
   check(result.value().equals("downloads"),"Downloads collection required for Download directory");
   check(resolver.values.get("relative_path").equals("Download/Pinterest/Pins"),"queue and native destination agree");
   check(values.get("relative_path").equals("Pictures/100PINT/Pins"+suffix),"caller values preserved");
   check(resolver.values.get("mime_type").equals("image/gif") && resolver.values.get("is_pending").equals(1),"metadata preserved");
  }
  app.browzomje.extension.pinterest.MorpheSettingsStore.folder="My albums/Pins";
  ContentValues custom=new ContentValues();custom.put("relative_path","Pictures/100PINT/Pins");
  NativeImageStorage.insert(resolver,images,custom);
  check(resolver.values.get("relative_path").equals("Download/My albums/Pins"),"native fallback uses the selected folder");
  app.browzomje.extension.pinterest.MorpheSettingsStore.folder="primary:Pictures/100PINT/Pins";
  NativeImageStorage.insert(resolver,images,custom);
  check(resolver.values.get("relative_path").equals("Pictures/100PINT/Pins"),"Pictures path has no Download prefix");
  check(resolver.collection.value().equals("images"),"Pictures uses Images collection");
  app.browzomje.extension.pinterest.MorpheSettingsStore.folder="";
  for(String path:new String[]{"Pictures/Other","Pictures/100PINT/Pins/Other","Download/Pinterest/Pins","Pictures/100PINT/Pins-copy"}) {
   ContentValues values=new ContentValues();values.put("relative_path",path);
   NativeImageStorage.insert(resolver,images,values);
   check(resolver.collection==images && resolver.values==values,"unrelated storage untouched");
  }
  ContentValues missing=new ContentValues();NativeImageStorage.insert(resolver,images,missing);
  check(resolver.values==missing,"missing relative path unchanged");
  android.os.Build.VERSION.SDK_INT=28;
  ContentValues legacy=new ContentValues();legacy.put("relative_path","Pictures/100PINT/Pins");
  NativeImageStorage.insert(resolver,images,legacy);check(resolver.values==legacy,"legacy path unchanged");
  android.os.Build.VERSION.SDK_INT=37;resolver.failure=new SecurityException("fixture");
  try { NativeImageStorage.insert(resolver,images,legacy);throw new AssertionError("failure swallowed"); }
  catch(SecurityException expected) { check(expected==resolver.failure,"original failure delivered to native callbacks"); }
  System.out.println("PASS native fallback destination, metadata, API levels, and failure propagation");
 }
}''',
}
with tempfile.TemporaryDirectory(prefix='pinterest-storage-test-') as temp:
    files=[]
    for name, content in STUBS.items():
        path=Path(temp)/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        files.append(str(path))
    subprocess.run(['javac','-d',temp,*files,str(SOURCE),str(SOURCE.with_name('DownloadLocation.java'))],check=True)
    subprocess.run(['java','-cp',temp,'StorageTest'],check=True)
