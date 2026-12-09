#!/usr/bin/env python3
"""Apply production patches to synthetic APKs with distinct native API symbols.

No Pinterest binaries or extracted sources are used. Requires a built bundle,
the Morphe CLI fat JAR, and an Android SDK (aapt and an android.jar platform).
"""
import argparse
import os
import re
from pathlib import Path
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('bundle', type=Path)
parser.add_argument('cli', type=Path)
args = parser.parse_args()
args.bundle = args.bundle.resolve()
args.cli = args.cli.resolve()
sdk = Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])
aapt = sorted(sdk.glob('build-tools/*/aapt'))[-1]
android = sorted(sdk.glob('platforms/*/android.jar'))[-1]


def run(command, **kwargs):
    result = subprocess.run(list(map(str, command)), text=True, capture_output=True, **kwargs)
    if result.returncode:
        raise RuntimeError(f'{command[0]} failed:\n{result.stdout}\n{result.stderr}')
    return result


# Inspect the built bundle, not generated catalog files that may be stale.
listing = run(['java', '-jar', args.cli, 'list-patches', '--patches', args.bundle,
               '-f', 'com.pinterest', '-p', '-v'])
versions = set(re.findall(r'^\s+(14\.\d+\.\d+)\s*$', listing.stdout + listing.stderr, re.MULTILINE))
expected_versions = {'14.39.0', '14.43.0', '14.44.0', '14.45.0', '14.46.0', '14.47.0'}
if versions != expected_versions:
    raise AssertionError(f'Unexpected Pinterest compatibility in built bundle: {sorted(versions)}; '
                         f'expected {sorted(expected_versions)}')
print('PASS built bundle advertises only the supported Pinterest versions')


with tempfile.TemporaryDirectory(prefix='pinterest-targets-') as temp:
    root = Path(temp)
    fixtures = [
        ('14.44.0', 'Lcom/pinterest/api/model/pe;', 'Lfixture/OldSurface;', 'Lfixture/CloseupBinder;', 'b'),
        ('14.45.0', 'Lcom/pinterest/api/model/uu;', 'Lfixture/NewSurface;', 'Lfixture/CloseupBinder;', 'b'),
        ('14.47.0', 'LFixtureNextPin;', 'Lfixture/NextSurface;', 'Lfixture/NextBinder;', 'update'),
        ('14.46.0', 'LFixturePin;', 'Lfixture/UpdatedSurface;', 'Lfixture/UpdatedBinder;', 'bind'),
    ]
    for version, pin, surface, binder, bind_method in fixtures:
        work = root / version
        smali = work / 'smali'
        smali.mkdir(parents=True)
        radial = ('m(Lfixture/Anchor;Lfixture/SelectedPinCallback;)' if version in ('14.46.0', '14.47.0')
                  else f'n(Lfixture/Selection;{surface})')
        # Deliberately use different owner names from the real applications.
        # Only the shared Pin type, native widgets, signatures and diagnostics
        # form the matching contract. Values and bodies below are synthetic.
        sources = {
            'Pin': f'''
.class public {pin}
.super Ljava/lang/Object;
''',
            'Binder': f'''
.class public {binder}
.super Ljava/lang/Object;
.field public b:Lcom/pinterest/gestalt/button/view/GestaltButton;
.field public f:Lcom/pinterest/gestalt/splitButton/view/GestaltSplitButton;
.method public {bind_method}(I{pin})V
 .registers 4
 if-gez p1, :done
 return-void
 :done
 return-void
.end method
''',
            'Module': f'''
.class public Lcom/pinterest/activity/pin/view/modules/PinCloseupBaseModule;
.super Landroid/view/View;
.method public updatePin({pin})V
 .registers 2
 return-void
.end method
''',
            'Radial': f'''
.class public Lcom/pinterest/ui/menu/ContextMenuView;
.super Ljava/lang/Object;
.method public {radial}V
 .registers 3
 return-void
.end method
''',
            'Config': f'''
.class public Lfixture/MenuConfig;
.super Ljava/lang/Object;
.field public a:Z
.method public constructor <init>({'Z'*15}{surface}{'Z'*5}Lkotlin/jvm/functions/Function0;)V
 .registers 23
 invoke-direct {{p0}}, Ljava/lang/Object;-><init>()V
 iput-boolean p1, p0, Lfixture/MenuConfig;->a:Z
 return-void
.end method
.method public toString()Ljava/lang/String;
 .registers 2
 const-string v0, "PinContextMenuOptionsConfig(isRepinnable="
 const-string v0, ", isMeOwnerOrCollaborator="
 return-object v0
.end method
''',
            'Downloader': '''
.class public Lfixture/ImageRequest;
.super Ljava/lang/Object;
.field public normalSuccess:Z
.method public constructor <init>(Ljava/lang/String;Ljava/lang/String;)V
 .registers 3
 invoke-direct {p0}, Ljava/lang/Object;-><init>()V
 return-void
.end method
.method public c(Landroid/content/Context;Lkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function0;)V
 .registers 5
 sget-object v0, Lfixture/Analytics;->PIN_DOWNLOAD_BUTTON:Ljava/lang/Object;
 return-void
.end method
''',
            'ImageSuccess': '''
.class public Lfixture/ImageSuccess;
.super Ljava/lang/Object;
.method public completed(Landroid/net/Uri;)V
 .registers 4
 const/4 v0, 0x0
 check-cast v0, Lfixture/ImageRequest;
 iget-boolean v1, v0, Lfixture/ImageRequest;->normalSuccess:Z
 sget v0, Lfixture/Strings;->pin_image_download_success:I
 if-eqz v1, :upsell
 return-void
 :upsell
 invoke-static {}, Lfixture/Share;->offer()V
 return-void
.end method
''',
            'LegacyStorage': '''
.class public Lfixture/LegacyStorage;
.super Ljava/lang/Object;
.method public static directory()Ljava/io/File;
 .registers 4
 const-string v0, "100PINT%s%s"
 new-instance v1, Ljava/io/File;
 const/4 v2, 0x0
 const-string v3, "Pins"
 invoke-direct {v1, v2, v3}, Ljava/io/File;-><init>(Ljava/io/File;Ljava/lang/String;)V
 return-object v1
.end method
''',
            'Writer': '''
.class public Lfixture/ImageWriter;
.super Ljava/lang/Object;
.method public static save(Landroid/content/Context;Ljava/io/InputStream;Ljava/lang/String;ZLfixture/Result;)V
 .registers 22
 const-string v0, "100PINT%s%s"
 return-void
.end method
''',
            'Presenter': '''
.class public Lfixture/ToastPresenter;
.super Ljava/lang/Object;
.method public show(Lcom/pinterest/gestalt/toast/GestaltToast;)V
 .registers 2
 return-void
.end method
.method public text(Landroid/content/res/Resources;I)Ljava/lang/String;
 .registers 4
 invoke-virtual {p1, p2}, Landroid/content/res/Resources;->getString(I)Ljava/lang/String;
 move-result-object v0
 return-object v0
.end method
''',
            'Storage': '''
.class public Lfixture/ImageInsert;
.super Ljava/lang/Object;
.method public call()Ljava/lang/Object;
 .registers 5
 const-string v0, "Device failed to resolve "
 const/4 v0, 0x0
 sget-object v1, Landroid/provider/MediaStore$Images$Media;->EXTERNAL_CONTENT_URI:Landroid/net/Uri;
 const/4 v2, 0x0
 invoke-virtual {v0, v1, v2}, Landroid/content/ContentResolver;->insert(Landroid/net/Uri;Landroid/content/ContentValues;)Landroid/net/Uri;
 move-result-object v0
 return-object v0
.end method
''',
        }
        for name, source in sources.items():
            (smali / f'{name}.smali').write_text(source)
        run(['java', '-cp', args.cli, 'com.android.tools.smali.smali.Main', 'assemble', smali, '-o', work / 'classes.dex'])
        manifest = work / 'AndroidManifest.xml'
        manifest.write_text(f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.pinterest" android:versionCode="1" android:versionName="{version}"><uses-sdk android:minSdkVersion="29" android:targetSdkVersion="36"/><application android:label="Synthetic patch fixture"/></manifest>''')
        apk = work / 'fixture.apk'
        run([aapt, 'package', '-f', '-M', manifest, '-I', android, '-F', apk])
        import zipfile
        with zipfile.ZipFile(apk, 'a') as archive:
            archive.write(work / 'classes.dex', 'classes.dex')
        names = ['Quick save to profile', 'Hide repeat Save in saved pin menus',
                 'Download images in highest available quality', 'Show image download button']
        command = ['java', '-jar', args.cli, 'patch', '--exclusive', '--unsigned', '-p', args.bundle]
        for name in names:
            command += ['-e', name]
        command += [apk, '-o', work / 'patched.apk']
        result = run(command, cwd=work)
        log = result.stdout + result.stderr
        for name in names:
            if f'Applied: {name}' not in log:
                raise AssertionError(f'{version}: required patch not applied: {name}\n{log}')
        for marker in ['bind profile toggle and board picker', 'bind profile toggle to legacy close-up modules', 'bind profile toggle to radial pin', 'shared saved pin long-press options', 'unify native image destination', 'configurable legacy image destination', 'native image completion destination', 'image success message destination', 'native image success without share upsell', 'bind responsive image download action']:
            if marker not in log:
                raise AssertionError(f'{version}: required hook missing: {marker}\n{log}')
        print(f'PASS {version}: production fingerprints and injections on a synthetic APK')
