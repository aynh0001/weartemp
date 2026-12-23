# WearTemp · 三星手表皮温探针

只做一件事的 Wear OS 应用：把 Galaxy Watch 的红外温度传感器读数直接显示出来，并可挂到表盘。针对 **Galaxy Watch6 44mm（SM-R940）** 开发，Watch5 及之后机型通用。

![界面](preview.png)

## 它测的是什么

**手腕皮肤表面温度，不是体温**（约 30–34℃，受室温、血流、佩戴松紧影响波动可达 2℃）。表背红外传感器测的是皮肤辐射，物理上拿不到核心体温；看趋势有意义，判断发热请用额温枪/耳温枪。

## 下载与安装

[Releases](https://github.com/aynh0001/weartemp/releases/latest) 提供最新版 `WearTemp-1.1.0.apk`（1.75 MB，MD5 `994dd7f82757013adc7d69f80a92180c`）。签名不变，覆盖安装即可：

```bash
adb install -r WearTemp-1.1.0.apk
```

规格：`com.weartemp` 1.1.0，minSdk 30 / targetSdk 34。

## 首次使用：两道授权

### 1. 身体传感器权限
首次打开会弹「允许访问身体传感器」，点允许；拒绝后可用界面「重试」重新拉起。

### 2. Health Sensor Service 开发者模式（关键）
三星 Health Sensor SDK 默认只对合作方包名开放，本地自编译 App 读传感器必须打开此开关：

1. 设置 → 应用 → **Health Sensor Service**（部分固件叫 Health Platform）
2. 在**应用名标题**上连点约 10 次（间隔不超过 10 秒，点标题而非版本号）
3. 点出现的 **Developer mode**，同意协议并打开开关

App 错误页的「打开设置」按钮可直达该设置；也可手动 `adb shell am start -a com.samsung.android.service.health.intent.action.START_SETTINGS_ACTIVITY`。官方文档见 <https://developer.samsung.com/health/sensor/guide/developer-mode.html>。

> 注意：这与手表的「开发者选项」（ADB 调试）是两回事，两者都要开；手机上 Samsung Health 的开发者模式是给 Health Data SDK 用的，别找错地方。

## 界面与表盘

- 正常显示蓝色大数字 + 波动范围；偏高/偏凉换配色不做医学判断；测量失败 5 秒后自动重测。错误页给出下一步操作指引。
- 长按标题可「**加到表盘**」（支持 SHORT_TEXT / LONG_TEXT / RANGED_VALUE）或「**运行诊断**」（排查不出数时先看这一页）。
- 表盘显示的是 App 写下的最近一次测量快照：2 分钟内测过显示数值，2–30 分钟前标注「N 分钟前」，超过 30 分钟显示「打开 App」，点组件打开 App 即自动测一轮。表盘不自己测（on-demand 一轮需 20–40 秒，会超时），通过 timeline 逐分钟递减，不唤醒 App、不耗电。

## 构建

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleRelease
```

依赖 `app/libs/samsung-health-sensor-api.aar`（1.4.1，三星官网登录后可下载，不随仓库分发），需自行下载放入。`app/proguard-rules.pro` 已含必要的 keep 规则，防止 R8 混淆 SDK 类名导致 `ClassNotFoundException`。

## 已知限制

- 只测皮肤温度，不掺心率血氧；读数依赖贴腕状态，戴松偏低，摘下掉到室温。
- 单轮测量 20–40 秒；三星把皮温定位为睡眠场景，白天能否稳定出数取决于固件策略。
- 表盘数字是最后一次测量快照，非实时值，App 不在前台时不自动更新。
- 依赖 Health Sensor Service 开发者模式，三星调整授权策略后可能失效。
