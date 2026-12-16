# Flow 语音输入法

Android 原生 InputMethodService 测试版。详见 [使用说明](使用说明.md) 和 [第三方来源](licenses/00-Sources.txt)。

## 安装或拉取项目

本项目包含中文全键盘、个性化选词与缩写、离线语音识别、中译英、口语风格和可选的 OpenAI API。Android 8.0 及以上的 ARM64 手机可使用 0.4 版。详细的启用方法见[使用说明](使用说明.md)。

**手机直接安装**　[下载 FlowKey-0.4-arm64.apk（113.4 MiB）](https://github.com/caoyiming992-crypto/FlowKey/releases/download/v0.4.0/FlowKey-0.4-arm64.apk) · [查看发布页](https://github.com/caoyiming992-crypto/FlowKey/releases/tag/v0.4.0)

**电脑获取项目**　[下载项目 ZIP](https://github.com/caoyiming992-crypto/FlowKey/archive/refs/heads/main.zip) 并完整解压，或用下面的 Git 命令拉取。

```bash
git clone https://github.com/caoyiming992-crypto/FlowKey.git
cd FlowKey
```

如果手机直链下载失败，可以从项目中还原相同的原签名安装包。无需编译或另外下载模型。请勿把单个分卷改名安装。

- **Windows** 下进入 `install` 文件夹，双击 `restore-apk.cmd`。出现 `SHA-256 OK` 后即可使用。
- **macOS、Linux 或 WSL** 下在项目根目录运行 `bash install/restore-apk.sh`。

两个脚本都在本机合并分卷并核对 [SHA-256](install/SHA256SUMS.txt)。把生成的 **`install/FlowKey-0.4-arm64.apk`** 传到手机安装，打开「Flow 语音输入法」按提示启用。签名证书 SHA-256 为 `ba8ee112954dc817cb88e3bd1b05bf71ab03d7b9499a11a11e30f2188c46a872`。

## 在新电脑上构建

推荐 x86_64 的 Linux 或 Windows 11 上的 WSL2，使用 Ubuntu 24.04 和 Python 3.12。Windows 用户请将项目克隆到 WSL 自己的用户目录，避免 Windows 挂载盘的执行权限或换行差异。仅安装现成 APK 时无需构建工具。

```bash
sudo apt-get update
sudo apt-get install -y git curl ca-certificates python3 python3-venv zip unzip tar gzip libstdc++6 libgomp1
bash local-build.sh --test
```

脚本将 Corretto JDK 21、Android SDK Platform 35、Build Tools 35.0.0 和独立的 Python 环境准备在项目的 `.local-build/`，不会替换系统工具。首次运行需要联网获取官方工具、运行库和模型，使用前请阅读 [Android SDK 条款](https://developer.android.com/studio/terms)。Python 包见 [tools/requirements.lock](tools/requirements.lock)，其他依赖的来源和校验值见 [tools/prepare.py](tools/prepare.py) 和 [local-build.sh](local-build.sh)。已缓存的依赖可以复用。只做构建时运行 `bash local-build.sh`。

本地构建的安装包位于 `build/FlowKey-arm64-v8a.apk`。首次构建自动创建本机测试签名，无法直接覆盖使用其他签名安装的版本。不要将签名文件或 API 密钥提交到仓库。

## 使用已有 SDK 构建

Linux、JDK 21、Android SDK Platform 35、Build Tools 35.0.0、Python 3.11 或 3.12、curl、zip 和 unzip。将 ANDROID_HOME 指向 SDK 目录，保证 Java 工具在 PATH 上。

```bash
python3 -m venv /tmp/flowkey-venv
source /tmp/flowkey-venv/bin/activate
python3 -m pip install -r tools/requirements.txt
bash build.sh arm64-v8a
bash tests/host.sh
```

首次构建由 tools/prepare.py 从 GitHub、Maven Central、Vosk 和 Hugging Face 下载模型、源词典和依赖并核对 SHA-256。缓存保存在 cache/。输出位于 build/FlowKey-arm64-v8a.apk。仓库中包含独立数据库 assets/slang.db，构建时不会重新下载完整英文词典。清理构建时可以移走 build/，请先保管好签名文件。

脚本默认生成自用的临时测试签名 build/test.jks，签名文件未随源码提供。分发前请自行保管独立的签名，使用 FLOW_KEYSTORE 和 FLOW_PASSWORD 环境变量指定密钥库路径和口令。换签后无法直接覆盖原版，如需另装请先导出或记录设置。别把 OpenAI 密钥编译进 APK。

## 自动检查

tests/host.sh 核对拼音首选、语气、否定、数字时间、OpenAI 请求与响应解析、WAV 封装、Unicode 删除及量化模型的英文输出。还可以传入一个或多个 16 kHz 单声道有符号 16 位小端 PCM 文件以运行桌面 Vosk 识别。桌面用 Vosk 0.3.45，安卓为 0.3.75，采用同一普通话模型。公开试音素材取自 [Sherpa-ONNX 测试包](https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-zh-14M-2023-02-23.tar.bz2) 的 test_wavs/0.wav 和 1.wav，素材未打包。

```bash
ffmpeg -i demo.wav -ar 16000 -ac 1 -f s16le test.pcm
bash tests/host.sh test.pcm
bash build.sh x86_64
bash tests/device.sh test.pcm
adb install -r build/FlowKey-x86_64.apk
adb install -r build/tests.apk
adb shell am instrument -w -e mode core dev.flowkey.tests/dev.flowkey.DeviceChecks
adb shell am instrument -w -e mode translation dev.flowkey.tests/dev.flowkey.DeviceChecks
adb shell am instrument -w -e mode memory dev.flowkey.tests/dev.flowkey.DeviceChecks
adb shell am instrument -w -e mode asr dev.flowkey.tests/dev.flowkey.DeviceChecks
```

仅在没有个人数据的独立测试模拟器中运行，core 会清空测试应用的学习记录并操作 nh 自定义短语。安卓侧 core 检查真实 EditText 的删除与撤回、SQLite 词典与短句翻译。translation 和 asr 直接加载本机模型，asr 模式需要构建测试 APK 时传入讲话清晰的普通话音频。测试程序不在正式键盘中。联网服务需要个人 API 额度，通过设置页手动测试。

## 源码

- FlowIME.java 管理输入会话、语音任务取消和防止跨窗口误填。Keyboard.java 与 Panel.java 实现键盘和语音面板。
- Pinyin.java 以全拼与首字母索引做动态规划，拼音来自 [PinyinIME](https://github.com/lizhangqu/PinyinIME) 提交 8fb1dfd87d6b415a24f586721f9c3efe020e91f9 的词表。新增短语可编辑 tools/common.txt。tools/indexes.py 合并词表，生成带有词频、分词边界的全拼、简拼及常用混拼索引。WordIndex.java 通过二分查找读取候选，Pinyin.java 在显式分隔约束内保留多条切分路径。Personal.java 管理应用私有的选词偏好、缩写、接续词以及手动短语。
- 词表扩展数据已附带。若需更新 tools/expanded.txt.gz 与 assets/english.txt，可在隔离 Python 环境中安装 jieba==0.42.1、pypinyin==0.55.0、wordfreq==3.1.1，运行 python3 tools/expand.py 和 python3 tools/prepare.py。扩充数据采用 MIT 和 CC BY-SA 4.0 许可，见 licenses 目录。tools/follows.txt 提供高优先级的聊天接续词。
- Dictation.java 将录音与解码分线程处理。Models.java 用单线程管理本地引擎。Marian.java 使用 OPUS-MT 分词分数和量化 ONNX 模型逐词生成。
- OpenAI.java 和 Cloud.java 分别负责 API 格式、HTTPS 与本机密钥加密。参考 [Responses API](https://developers.openai.com/api/docs/guides/text/) 和 [语音识别](https://developers.openai.com/api/docs/guides/speech-to-text/)。
- Tone.java、assets/phrases.txt、assets/hints.txt 定义风格与日常表达。Lexicon.java 支持完整英文词头检索、常用中文场景提示与联网翻译的相关词查询。词典中的标签和释义未经逐条人工校订。全文库不会整体发给远端。
- 独立数据库可通过 python3 tools/lexicon.py /path/to/kaikki.org-dictionary-English.jsonl 重建。输入数据来自 [Kaikki](https://kaikki.org/dictionary/English/)，不同词典版本的条目数量会变化。数据库更新后还应更新应用里的数据库文件版本名。
- 项目调研还包括 [Xime](https://github.com/ximeiorg/Xime) 38adcd5 与 [VoxPen](https://github.com/soanseng/voxpen-android) 3541af4，只参考交互。未使用它们的程序代码或图片资源。

当前版本按提供的参考图设计，重点实现全键盘和普通话中译英，支持本机学习选词，还没有九宫格、原厂账号或多方言模型。适合个人试用。

## 0.2 实测范围

在 API 28 x86_64 模拟器中启用并实际点按了键盘，核对简拼候选、下一词联想、英文补全、长按字母弹窗、滑动清空与撤回。独立测试程序还检查了 EditText 选区、词典检索、个性学习和手动短语排序。语音识别和通用翻译使用同一工程中的本地模型，通过安卓测试程序分别对录音样本和文字样本验证。普通话录音有错词。没有在小米真机上做过麦克风端到端测试，没有使用真实 OpenAI API 密钥产生付费调用。


## 0.3 实现与验证

- 构建时用 tools/Initials.java 预生成 26 个首字母的补全结果。Pinyin 保留当前拼写的每个前缀，修改分词符会从受影响的位置重算。候选返回独立副本，个性排序和自定义短语仍在最后生效。切换输入框或结束拼写时清除会话数据。
- 候选条仅测量到可见范围。滑到后面的词时按需测量，点开候选后使用独立网格。键帽布局按键盘状态复用。录音面板仅在临时识别文字变化时刷新字幕。
- tools/decoder.py 只改离线中译英模型的解码计算图。保留原权重，末位隐藏状态用两次整数乘法估计词分数，第二次补偿量化残差。按权重范数和剩余误差确定需要用浮点复算的候选，保留结束符和首词限制。使用安装包内只读模型映射，确保升级后使用新版解码器。
- Draft 仅为一次本地译文预览保留基础译文。取消、填入、重新录音或切换输入框时丢弃。短语表始终按当前风格取值。OpenAI 请求独立处理，不复用本地译文。
- 新版 APK 沿用原有应用标识，仍需相同签名才能覆盖安装。签名私钥、录音和测试输出均不随源码发布。

## 0.4 安装包与内存

- tools/indexes.py 为每份词库建立共享词语表。偏移量使用 3 字节。拼音前三位由查找范围表示，分词边界使用变长整数。英文补全和接续词已经排好序，直接保存排序后的词条引用。
- tools/decoder.py 逐值核对编码器和解码器的词嵌入。两个模型共用解码器中的一份原始权重。解码器一次矩阵运算同时计算量化值和残差，保留浮点复算。构建时使用固定的 ONNX Runtime 1.22.0 转为 ORT 格式，模型头记录解压长度与共享表起点，正文用 gzip 无损压缩。打包脚本跳过旧构建目录里的 ONNX 文件。
- Marian.java 将模型分块读入两段直接内存，编码器的输入引用解码器里的词嵌入。所有词元保留原 ID 与分数，分词查表使用连续字符数组和整数索引。Android 8.1 起通过匿名共享内存承载模型，关闭会话后解除映射。Android 8.0 采用直接缓冲区，由系统回收。翻译不生成额外磁盘副本，语音识别仍使用原先的本地解压目录。
- FlowIME.java 在键盘隐藏约 20 秒、模型闲置约 60 秒或系统请求回收内存时排队卸载模型。卸载与推理在同一工作线程执行。系统的原生内存分配器可能保留部分页面，进程内存不会立即归零。
- 旧版与新版的安装包、模型和词库分别留存可用于复测。memory 模式在同一进程中按顺序测量词库、翻译、翻译与语音同时加载和卸载后的内存。PSS 为进程分摊内存，VmHWM 为历史驻留峰值。不同系统的绝对值可能不同。

### 复现实测

完成构建和主机检查后运行下列命令。前两个脚本分别测拼音与翻译。可把第一个参数的点换为已构建的 0.3 项目路径，使用同一套测试比较。更早的 0.2 使用 tests/LegacyDraft.java 复现换风格逻辑。脚本输出的是计算耗时，不含 Android 按键派发、绘制或网络。若设置 CPU 亲和性，两版应使用相同的可用核心。

```bash
bash tests/performance.sh . typing
bash tests/performance.sh . mt
python3 tests/decoder_test.py
# 将下方路径换成 0.3 构建目录或从旧 APK 提取的 assets 目录
javac -d build/test src/dev/flowkey/WordIndex.java tests/IndexParity.java
java -cp build/test dev.flowkey.IndexParity ../FlowKey-0.3/build/assets
```

分词一致性摘要覆盖 1,754 次输入与编辑，逐项记录候选文本、顺序、已消费的拼写长度和分词边界。解码检查用固定种子生成不同长度的 48 组状态，对照原始解码器的起始词与后续词选择。测试样本无法覆盖所有句子和芯片。实际数字见 [性能实测](性能实测.md)。
