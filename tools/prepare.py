"""Download locked model artifacts, verify digests, and prepare Android/JVM files."""
import hashlib, json, math, shutil, struct, subprocess, zipfile
from pathlib import Path
from decoder import prepare

root = Path(__file__).resolve().parents[1]
cache, out = root/'cache', root/'build'
assets = out/'assets'
assets.mkdir(exist_ok=True, parents=True)
maven='https://repo.maven.apache.org/maven2/'
source='https://huggingface.co/Xenova/opus-mt-zh-en/resolve/39d480d52a9ea3065a1f117adfe4dbc55de10e6f/'
def get(name, url, digest):
    path=cache/name
    if not path.exists():
        path.parent.mkdir(exist_ok=True, parents=True)
        subprocess.run(['curl','--proto','=https','--proto-redir','=https','-fLsS','--retry','2',url,'-o',str(path)+'.part'],check=True)
        Path(str(path)+'.part').replace(path)
    if hashlib.sha256(path.read_bytes()).hexdigest()!=digest:
        raise ValueError('SHA256 mismatch: '+name)
    return path

for name, url, digest in [
 ('vosk75.aar','com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar','ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad'),
 ('jna17.aar','net/java/dev/jna/jna/5.17.0/jna-5.17.0.aar','4dbeffffa665d97ad5aa7eee297531d3c841a86716ab7f774fd6956422b3cf38'),
 ('ort.aar','com/microsoft/onnxruntime/onnxruntime-android/1.22.0/onnxruntime-android-1.22.0.aar','04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2')]:
    with zipfile.ZipFile(get(name,maven+url,digest)) as aar:
        (out/(name+'.jar')).write_bytes(aar.read('classes.jar'))
        for f in aar.namelist():
            if f.endswith('.so'):
                path=out/f.replace('jni/', 'lib/')
                path.parent.mkdir(exist_ok=True,parents=True)
                path.write_bytes(aar.read(f))

speech=get('cn.zip','https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip','3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba')
shutil.copy(speech,assets/'cn.zip')
models={}
for part,sha in [('encoder','84d5e171b626bc8b6b220d022ac58696e9528c25deeacca62b5cbf4364547a99'),
                 ('decoder','debcc3054b9ff9aaed972bd6e251a459abe1e2f1402da1efa63163dc2f46ef73')]:
    name=part+'_model_quantized.onnx'
    model=get('mt/'+name,source+'onnx/'+name,sha)
    models[part]=model
prepare(models['encoder'],models['decoder'],assets)
tok=get('mt/tokenizer.json',source+'tokenizer.json','b306d0301cf280bfd647d7067b5ade2a97b987e6d678df110703c002433643ff')
# Flat UTF-16 table, token offsets and scores. All original IDs are retained.
pieces=json.loads(tok.read_text())['model']['vocab']
assert len(pieces)==65001
with (assets/'pieces.bin').open('wb') as file:
    text=bytearray()
    offsets=[]
    for piece, score in pieces:
        offsets.append(len(text)//2)
        text.extend(piece.encode('utf-16-be'))
    offsets.append(len(text)//2)
    file.write(struct.pack('>65002I',*offsets))
    file.write(struct.pack('>65001f',*(score for piece,score in pieces)))
    file.write(text)

# AOSP PinyinIME simplified vocabulary, indexed both by full spelling and initials.
raw=get('dict.txt','https://raw.githubusercontent.com/lizhangqu/PinyinIME/8fb1dfd87d6b415a24f586721f9c3efe020e91f9/app/src/main/cpp/data/rawdict_utf16_65105_freq.txt','408700f28a56091fa07f3b849a0f134fbfc71e6b2ae9b3f52973a5b076f599ff')
from indexes import build
build(root,raw,assets)

# Bake partial-syllable hits with the same ranking and tie order as WordIndex.
classes=out/'indexer'
classes.mkdir(exist_ok=True)
subprocess.run(['javac','-encoding','UTF-8','-d',classes,root/'src/dev/flowkey/WordIndex.java',
                root/'tools/Initials.java'],check=True)
subprocess.run(['java','-cp',classes,'dev.flowkey.Initials',out/'words.bin',assets/'pinyin.bin'],check=True)
