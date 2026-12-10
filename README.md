# v0.3 自动触发诊断补丁

针对 v0.2 只有手动标记目标时分数才更新的问题，保留 ML Kit 新追踪目标触发，新增**屏幕预览的场景变化代理事件**（需先稳定画面）作为自动候选起点，并在悬浮窗显示采集帧数、OCR 新提示数、自动起点数、有效配对数。新增 `scene_change_proxy` CSV 来源。该触发不包含语义识别、易受镜头运动和亮度变化影响，属于实验性时延候选值；**不能用作精确障碍物出现时刻，也不能用 MOS 判断实际出行安全**。没有新事件时 MOS 保持不变是预期行为。

如果采集帧数递增但自动起点为0，说明尚未检测到稳定场景中的视觉变化或追踪 ID；如果自动起点有数而 OCR 为0，检查好马文字是否在录屏内容及 OCR 区域；如果均有数但有效配对为0，检查事件是否8秒内匹配。

---

# 好马 · AI MOS 测试助手 v0.2（实验性实时评分）

**交付形态：Android Studio 工程源码，可构建 APK。** 当前制作环境缺少 Android SDK / Gradle、无法访问依赖仓库，**尚未在这里产出或验证二进制 APK**。源码的纯 Java 核心逻辑测试已通过，但 Android 工程仍需 Android Studio 编译和真机测试。

## v0.2 新增功能

- 在好马出行模式上显示可拖动、可折叠的悬浮窗，**根据有效的候选事件动态显示 1.00～5.00 的实验性 AI MOS 分数**。
- 自动模式：从屏幕预览中跟踪新出现的目标（ML Kit），与之后新增的文字提示（中文 OCR）做弱时间配对，得到候选“预览目标出现 → 首次可见文字提示”响应间隔。
- 手动模式：按悬浮窗“标记目标出现”作为起始事件，等待新提示。此模式便于诊断，不是精准物体进入场景的时间。
- 每 **1.2 秒**更新 MOS 悬浮窗上的样本数、分数及“距最近测量多少秒”，而**仅在新候选匹配事件产生时才改变分数**。没有足够测量时显示 `--`，不会伪造动态曲线。超过 10 分钟未有有效事件则分数过期并显示 `--`。
- 显示“少量样本”提醒；悬浮窗中长期保留“非正式 AI MOS”的标签。
- 使用新 CSV 文件 `haoma_events_v02.csv`，每条匹配事件新增 `mos_experimental`、`mos_sample_count`、`mos_model` 列。

## 核心指标和评分模型（**实验性代理分，非正式 AI MOS**）

我们目前**无法取得好马内部的视频帧时间戳、模型语义结果和真正物理场景进入时间**。因此，使用截图中检测到的新跟踪目标的候选 `t0` 和新增提示 OCR 的 `t1` 做弱时间匹配。匹配不代表该提示必然对应目标，镜头移动、漏字、识别文字等都可能影响结果。

为了能够在手机端**基于实测数据实时给出有定义的数字**，v0.2 用如下可追溯的实验模型。每次有效配对延迟 `T=t1-t0`（仅接收 100～8000ms）映射为体验分：

| 候选延迟 | 实验分 |
|---|---|
| 400ms 及以下 | 5.00 |
| 1000ms | 4.00 |
| 1800ms | 3.00 |
| 3000ms | 2.00 |
| 5000ms 及以上 | 1.00 |

相邻阈值线性插值。对最近 **10 分钟、最多 20 次有效配对**按下式计算：

`experimental_MOS = 0.7 * latency_score(中位时延) + 0.3 * latency_score(P90 时延)`

**分数不等于主观标定 MOS，不能解释为实际视障行走安全性评分**：未纳入识别正确率、漏报率、误报率、关键障碍风险以及音频提示时延。无匹配超时不会被擅自当成真实漏报并计入 MOS，而是单独记录 `timeout` 供分析。

单个事件可产生分数但会显示“少量样本”；推荐至少 5 个有效配对事件再讨论趋势。原始日志中的 `candidate_match` 保留候选时延，便于对照检查。

## 怎样编译 APK

### Windows 一键脚本

1. 安装 Android Studio（包含 Java 17 运行环境），在 SDK Manager 安装 **Android SDK Platform 35** 和 Build Tools 35；首次构建需要能下载 Google Maven 的 ML Kit 依赖以及 Gradle。
2. 将 ZIP **完整解压**到任意英文路径，在项目根目录打开 PowerShell：

```powershell
powershell -ExecutionPolicy Bypass -File .\tools\build-apk-windows.ps1
```

构建成功后安装文件位于：

`app\build\outputs\apk\debug\app-debug.apk`

或者用 Android Studio `Open` 打开项目，使用 Gradle 8.10.2 构建。此项目的源码没有附带已编译的 APK；`gradle-wrapper.jar` 也未内置，Windows 脚本会下载 Gradle。

### GitHub Actions 自动云端构建

将解压后的全部源码提交到**你控制的 GitHub 仓库**。在仓库 Actions 中运行 `Build Android test APK`，工作流会从官方 SDK 和 Gradle 仓库获取工具，生成 debug APK 并上传为 `haoma-mos-probe-debug-apk` artifact。请在自己信任的仓库运行，不要把个人测试日志上传到公开仓库。

## 如何使用

1. 安装 APK → 打开助手 → 授予“在其他应用上层显示”权限。
2. 默认启用自动新目标检测。若国产手机缺少 Google Play 服务，自动目标检测可能无法正常使用，此时关掉自动模式，先使用悬浮窗上的手动事件标记进行功能链路验证。
3. 点击“开始测试/请求录屏授权”；Android 14+ 应选择**整个屏幕**。用户每开始一次录屏会话都需要重新授权。
4. 切换到好马出行模式，固定手机尽可能减少镜头运动；启动后至少等待 5 秒建立基线，再在可控场景中让新物体进入画面。
5. 观察悬浮窗显示：`最近候选响应时延`、`AI MOS*`、`有效样本数`、`更新时间`。只有有效候选目标→新增 OCR 提示配对时才会加入样本和刷新 MOS 值。
6. 测试完成后停止录屏，回到助手点“导出含实验 MOS 的 CSV”，导出文件可以用 Excel / Python 分析。

**建议先在室内测试**，本程序不用于辅助真实视障者出行或判断道路是否安全。

## 已知限制

- 只实现了**弱时序匹配**，尚无目标类别与识别文字的语义一致性检查，存在错误配对风险，分数应标记实验性。
- ML Kit 目标检测器对某些 Android 手机依赖 Google Play 服务动态下载模型；OCR 依赖随 APK 打包的中文模型。
- 某些第三方 App 会限制屏幕采集；黑屏、拍摄预览被系统遮挡时无法测试。
- OCR 区域和目标检测区域按手机竖屏比例配置，需按好马界面实际位置调整。悬浮窗有 `FLAG_SECURE`，以减少自身文字被 OCR 误采集。
- 350ms 只是截屏最小采样间隔，**并不保证 1ms 的时延精度**。真实精度受截屏、目标跟踪、OCR 检测和屏幕绘制延迟影响。
- 未验证真机编译或好马应用实际兼容性。

## 模块

```
app/src/main/java/org/aimos/haomamos/
  MainActivity.java       授权与导出
  CaptureService.java    录屏、OCR、检测、事件配对、MOS 更新及 CSV
  MosScorer.java         新增：纯 Java 评分、时间窗口、计数和置信提醒
  OverlayPanel.java      更新：实时 MOS* 分数、样本数、测量更新时间
  ChartView.java         时延折线图
  EventCorrelator.java   单目标事件弱时序配对、超时
  ObjectTrigger.java     新跟踪目标候选时刻
  PromptFilter.java      中文提示新增检测
 tools/
  CoreTest.java          原始纯 Java 逻辑测试
  MosScorerTest.java     新增：评分、滑动窗口、过期与边界测试
  build-apk-windows.ps1  Windows 生成 APK
.github/workflows/build-apk.yml  GitHub 自动编译 APK
```

## 在电脑上执行纯 Java 核心测试

```bash
mkdir -p /tmp/haoma-test
javac -encoding UTF-8 -d /tmp/haoma-test app/src/main/java/org/aimos/haomamos/{EventCorrelator,ObjectTrigger,PromptFilter,MosScorer}.java tools/{CoreTest,MosScorerTest}.java
java -cp /tmp/haoma-test CoreTest
java -cp /tmp/haoma-test MosScorerTest
```

## 参考

- Android MediaProjection 授权：<https://developer.android.com/media/grow/media-projection>
- ML Kit 对象检测：<https://developers.google.com/ml-kit/vision/object-detection/android>
- ML Kit 中文 OCR：<https://developers.google.com/ml-kit/vision/text-recognition/v2/android>
