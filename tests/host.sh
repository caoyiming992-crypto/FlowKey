#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME}"
mkdir -p build/test cache
bash tools/assets.sh
fetch() {
    if [[ ! -f cache/$1 ]]; then
        curl -fsSL --retry 2 "https://repo.maven.apache.org/maven2/$2" -o "cache/$1"
    fi
    echo "$3  cache/$1" | sha256sum -c -
}
fetch json.jar org/json/json/20250517/json-20250517.jar 3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796
fetch ort-linux.jar com/microsoft/onnxruntime/onnxruntime/1.22.0/onnxruntime-1.22.0.jar 41bb3b51b6a2e489cd39f538d5a1c74e4333845ab1ccad63e752b6f19ebeee45
cp="build/test:cache/json.jar:cache/ort-linux.jar:$ANDROID_HOME/platforms/android-35/android.jar"
javac -encoding UTF-8 -cp "$cp" -d build/test src/dev/flowkey/{History,OpenAI,Tone,Draft,Marian,WordIndex,Pinyin}.java tests/{PinyinTest,Translate,ContractTest}.java
java -cp "$cp" dev.flowkey.ContractTest
java -cp "$cp" dev.flowkey.PinyinTest jtws=今天晚上 "j't'w's=今天晚上" jintianws=今天晚上 "xi'an=西安" xian=先 n=你 nihao=你好 nh=你好 nihaoma=你好吗 woaini=我爱你 zhongguo=中国 nihaoshijie=你好世界 shurufa=输入法 woxiangqubeijing=我想去北京 jintianwanshang=今天晚上 xiaomishouji=小米手机
java -cp "$cp" dev.flowkey.Translate 我今天有点累 你今天晚上有空吗 明天我们一起去看电影吧 明天下午三点在学校门口见 我想去纽约旅行 我今天不想去上班。 这首歌真好听
if [[ "$#" -gt 0 ]]; then
    fetch vosk-linux.jar com/alphacephei/vosk/0.3.45/vosk-0.3.45.jar 9e38e96e4448a41d889bb254b2f8424945554945c6e77e1cd97a3d8633fac2ba
    fetch jna-linux.jar net/java/dev/jna/jna/5.17.0/jna-5.17.0.jar b3a9408e7c51e08ef0e3bfcc08f443f6ec0f6191ba8cd7c18d53d2b22e5bdbc0
    unzip -qo cache/cn.zip -d build/test
    cp="build/test:cache/vosk-linux.jar:cache/jna-linux.jar:cache/json.jar"
    javac -cp "$cp" -d build/test tests/SpeechTest.java
    java -cp "$cp" dev.flowkey.SpeechTest build/test/vosk-model-small-cn-0.22 "$@"
fi
