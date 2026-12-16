from pathlib import Path
import shutil,sys,zipfile
abi=sys.argv[1]
assert abi in ['arm64-v8a','x86_64','armeabi-v7a']
apk=Path('build/packed.apk')
shutil.copy('build/base.apk',apk)
with zipfile.ZipFile(apk,'a',compression=zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    z.write('build/dex/classes.dex','classes.dex')
    for folder in ('assets','licenses','build/assets','build/lib/'+abi):
        for f in sorted(Path(folder).iterdir()):
            if not f.is_file() or f.name=='english.txt' or f.suffix=='.onnx':continue
            if folder.startswith('build/lib'):name='lib/'+abi+'/'+f.name
            elif folder=='licenses':name='assets/licenses/'+f.name
            else:name='assets/'+f.name
            z.write(f,name,compress_type=zipfile.ZIP_STORED if f.suffix in ['.zip','.flow'] else zipfile.ZIP_DEFLATED)
