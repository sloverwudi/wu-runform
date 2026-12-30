# 跑姿分析 RunForm

一个纯本地的安卓跑姿分析 App：单摄像头拍摄（原地跑或跑步机上跑 10 / 20 秒）+ MediaPipe 骨骼识别，自动计算步频、躯干前倾、触地、膝髋摆动、摆臂、足落地方式等跑姿指标，生成评分、雷达图、节奏柱状图、趋势曲线、关键帧与改进建议报告，并可保存为长图。全程本机处理，不上传。

> 姊妹项目（坐姿监控）：https://github.com/sloverwudi/wu-sitguard

## 功能

- **两种机位**：正面机位（手机在正前方约 2.5–4 米、与髃同高）与侧面机位（手机在身体正侧方约 3–4 米、与髃同高），原地跑或跑步机上跑，头顶到脚全程入框。
- **实时髃骼叠加**：CameraX 预览 + MediaPipe PoseLandmarker（LIVE_STREAM，33 点，本地 CPU 推理），分析分辨率 480×640，自动按传感器方向旋转。
- **跑姿分析引擎（纯 Java，RunMetrics）**：基于逐帧关键点做时间序列分析——步频（步数/时长）、躯干前倾与侧倾、垂直振荡、过步幅、左右对称性、触地时间、膝/髋最大屈曲、触地时膝角、摆臂幅度与对称、足落地方式（后跟/中掌/前掌占比及触地角）、膝外翻与骨盆下落等；按机位选用对应指标。
- **报告**：综合评分与等级、六维雷达图、关键指标卡（状态：良好 / 注意 / 需改善）、每步节奏柱状图、趋势曲线（含理想区间带）、关键帧（带骨架叠加与标注）、改进建议；可一键保存报告长图到相册 Pictures/RunForm/。
- 深色主题、竖屏锁定；录制倒计时 3-2-1、进度条与实时 HUD（步频 / 前倾或侧倾 / 步数）。

## 使用

1. 选机位（侧面 / 正面）和分析时长（10 秒 / 20 秒），按提示的位置把手机架好。
2. 让全身（头顶到脚）入框，点「开始分析」，3 秒倒计时后原地跑或跑步机上匀速跑。
3. 结束后自动进入报告页；可点「保存报告图片」把报告存为长图。

> 本应用为单摄像头 2D 估算，仅供训练参考，非医疗诊断。

## 构建

环境：JDK 17、Android SDK（platform 34、build-tools）、Gradle 8.7（AGP 8.5.2）。工程路径请保持纯 ASCII。

```powershell
# Windows 一键构建（自动下载姿态模型、生成 local.properties、编译 release 包）
.\build-apk.ps1
```

或手动：

```powershell
$env:JAVA_HOME   = '<jdk17>'
$env:ANDROID_HOME = '<android-sdk>'
# 先准备模型：app\src\main\assets\pose_landmarker_full.task
# https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task
gradle assembleRelease --no-daemon
```

说明：

- 姿态模型 pose_landmarker_full.task（约 9.4 MB）是二进制资产，仓库不收录，build-apk.ps1 会在缺失时自动下载到 app/src/main/assets/。
- release 包使用 debug 签名（自用装机），在 Android 16+ 上不会触发 16 KB 对齐兼容性提示。
- 依赖：CameraX 1.3.4（core / camera2 / lifecycle / view）、com.google.mediapipe:tasks-vision:0.10.26.1。

## 引擎自测（纯 JVM，不需要手机）

```powershell
javac -encoding UTF-8 -d tools\classes app\src\main\java\com\wu\runform\PoseFrame.java `
  app\src\main\java\com\wu\runform\Report.java `
  app\src\main\java\com\wu\runform\RunMetrics.java tools\RunMetricsSelfTest.java
java -cp tools\classes com.wu.runform.RunMetricsSelfTest
```

## 目录结构

```
app/src/main/java/com/wu/runform/
  RunMetrics.java         纯 Java 跑姿分析引擎：步态事件检测、各项指标、评分、建议
  PoseFrame.java          单帧 33 点姿态数据
  Report.java             跑姿报告数据
  PoseTracker.java        MediaPipe PoseLandmarker 封装（LIVE_STREAM）
  MainActivity.java       相机预览、骨架叠加、倒计时、录制、分析入口
  ReportActivity.java     报告页 + 保存长图到相册
  SkeletonOverlayView.java  实时骨架叠加
  ScoreRingView.java / RadarChartView.java / MetricRowView.java
  StepBarChartView.java / TrendLineView.java / KeyframeView.java  报告图表与关键帧
  StageLayout.java / Ui.java / ReportBus.java
 tools/RunMetricsSelfTest.java   JVM 引擎自测
 build-apk.ps1                   一键构建脚本
```

## 许可

MIT License，见 [LICENSE](LICENSE)。姿态识别使用 Google MediaPipe（Apache-2.0）。
