# WearTemp · 三星手表皮温探针

一个只做一件事的 Wear OS 应用：把 Galaxy Watch 的红外温度传感器读数直接显示出来。

针对 **Galaxy Watch6 44mm（SM-R940，480×480 圆形屏）** 开发，Galaxy Watch5 及之后机型通用。

![界面](preview.png)

---

## 它测的是什么

**手腕皮肤表面温度**，不是体温。

| | 典型范围 | 说明 |
|---|---|---|
| 核心体温（腋温/口温） | 36.0–37.2℃ | 医学上判断发热用这个 |
| **本应用显示的手腕皮温** | **约 30–34℃** | 受室温、血流、被子、佩戴松紧影响，波动可达 2℃ |

表背的红外传感器测的是皮肤辐射，物理上拿不到核心体温。三星官方也没有提供"点一下测体温"的接口，Samsung Health 里的「睡眠期间皮肤温度」用的就是同一个传感器。

所以：**看趋势有意义，读绝对值没有意义**。想判断有没有发热，用额温枪或耳温枪。

---

## 下载

编译好的 release 包挂在 [Releases](https://github.com/aynh0001/weartemp/releases) 上：

| 版本 | 文件 | MD5 |
|---|---|---|
| **1.1.0**（最新） | [WearTemp-1.1.0.apk](https://github.com/aynh0001/weartemp/releases/download/v1.1.0/WearTemp-1.1.0.apk) · 1.75 MB | `994dd7f82757013adc7d69f80a92180c` |

永远指向最新版的短链接：<https://github.com/aynh0001/weartemp/releases/latest>

覆盖安装即可，签名不变，不需要先卸载。

## 安装

```bash
adb install -r WearTemp-1.1.0.apk
```

或用任何能装 APK 的方式侧载。签名与 BusWatch 相同（debug 证书），不影响另一个 App。

规格：`com.weartemp` 1.1.0（versionCode 4），minSdk 30 / targetSdk 34，release 包 1.75 MB。

---

## 首次使用会碰到两道门

装好不代表能出数，有两层授权，缺一层都只显示引导页。

### 第一道：身体传感器权限（系统弹窗）

首次打开会弹「允许访问身体传感器」，点允许即可。拒绝了也没关系，界面上的「重试」会再拉起一次。

### 第二道：Health Sensor Service 开发者模式（关键）

三星 Health Sensor SDK 默认只对已注册的合作方包名开放。本地自己编的 App 想读传感器，必须打开这个开关。

**官方文档**：<https://developer.samsung.com/health/sensor/guide/developer-mode.html>

官方步骤，按原文：

1. 点亮屏幕，点 **设置** 图标
2. 点 **应用**，向下滑，找到 **Health Sensor Service**（部分固件版本叫 **Health Platform**）
3. 在**应用名那行标题**上连点约 10 次
4. 版本号下方会出现 **Developer mode** 按钮
5. 点它，同意 *Samsung Health Partner Service & SDK License*，打开开关

⚠️ 有两个细节容易踩空：

- 点的是**标题区域**（应用名那几个字），不是版本号。版本号那条在部分固件上点了没反应。
- 每次点击间隔不要超过 10 秒，否则计数会重置。

**App 里已经内置了直达入口**：错误页上的「打开设置」按钮会用三星导出的 action 直接跳过去，省得在手表设置里翻。

```bash
# 手动拉起（等价于上面的按钮）
adb shell am start -a com.samsung.android.service.health.intent.action.START_SETTINGS_ACTIVITY
```

开关打开后，App 不需要上架、不需要审核，任何本地包名都能读数据。

**开发者模式 ≠ ADB 调试**。手表设置里的「开发者选项」（连点软件版本 5 次）只开 ADB，和这个传感器授权完全无关，两个都开才能跑通。

> 补充：手机上 Samsung Health 的开发者模式（设置 → 关于 Samsung Health → 连点版本号 10 次）是给 **Health Data SDK** 用的，和手表上的传感器读取不是一回事，别找错地方。

---

## 界面状态

| 状态 | 显示 | 含义 |
|---|---|---|
| 正常 | 蓝色大数字 + 波动范围 | 上一轮测量成功 |
| 偏高 / 偏凉 | 橙 / 青色 | 落在 30℃ 以下或 36℃ 以上，只换配色，不做医学判断 |
| 测量中 | `--.-` + 「测量中 12s」 | 已发起一轮测量，秒数在走 |
| 测量失败 | `--.-` + 「第 2 次未出数（超时）」 | 这一轮没拿到有效值，5 秒后自动重测 |
| 暂停 | 灰字 + 「继续测量」 | 手动停止，传感器已释放 |
| 需要开发者模式 | 红色标题 + 三步引导 + 「打开设置」直达按钮 | `SDK_POLICY_ERROR` |
| 缺少传感器权限 | 红色标题 | `PERMISSION_ERROR` |
| 本机不支持皮温 | 红色标题 | capability 里没有皮温 tracker |

错误页给的是**下一步该点哪里**，不是转圈等待。

**长按「皮肤温度」标题**会弹出一个两项菜单：

- **加到表盘** —— 三步引导，说明怎么把皮温挂到表盘上
- **运行诊断** —— tracker 类型、已测轮数、成功数、连败次数、最近一帧的 `STATUS` 与原始温度、capability 支持的完整类型列表。排查「一直不出数」时先看这一页


---

## 表盘组件

长按标题 → **加到表盘**，按引导操作：

1. 长按表盘，点「编辑」
2. 点一个空位，选「复杂功能」
3. 在列表里找「**皮温**」（图标是一支温度计）

支持 `SHORT_TEXT`、`LONG_TEXT`、`RANGED_VALUE` 三种类型，选哪个位置都能显示。

### 表盘上显示什么

| 状态 | 上面一行 | 数值 |
|---|---|---|
| 2 分钟内测过 | 皮温 | `33.4°` |
| 2–30 分钟前 | `12 分钟前` | `33.4°` |
| 超过 30 分钟 | 打开 App | `--°` |

点一下组件打开 App，App 一启动就自动发起一轮测量，测到后表盘跟着更新。

### 为什么表盘不自己测

皮温必须连三星健康服务、按需测一轮，一轮 20–40 秒。而 `onComplicationRequest` 是表盘进程发来的 binder 调用，几秒内不回就会超时——在回调里现测，表盘只会显示成坏掉的占位。

所以表盘读的是 App 写下的**快照**（`SharedPreferences`），毫秒级返回。代价是数字一定落后于真实值，因此 30 分钟后强制显示 `--°`：两小时前的读数拿来当现在用，比留白更容易误判。

### 为什么返回 timeline 而不是单条

系统对 complication 的定时刷新下限是 **5 分钟**（`UPDATE_PERIOD_SECONDS`），息屏下还会往后推。只返回一条数据的话，标题上的「3 分钟前」会卡整整 5 分钟不动，看着像停了。

这里返回 `ComplicationDataTimeline`：把到过期为止每分钟的文案一次性交出去，表盘自己按时间切换。等于**不唤醒 App、不耗电也在走**。5 分钟后系统再来要，又续上新的半小时。

App 每测到新值还会主动 `requestUpdateAll()`（自带 60 秒节流），所以刚从 App 退出来那一刻，表盘上的数字就已经是新的。

---

## 技术实现

### 调用链

```
HealthTrackingService(listener, context)   // 必须在有 Looper 的线程构造
        ↓ connectService()
onConnectionSuccess()
        ↓
trackingCapability.supportHealthTrackerTypes   // 查能力
        ↓ 命中 SKIN_TEMPERATURE_ON_DEMAND / _CONTINUOUS
getHealthTracker(type)                     // 只能在连接成功后调用
        ↓
    ┌── 测量循环（每 1.5–20 秒一轮）─────────────┐
    │   setEventListener(...)   ← 这一句就是「开始测这一次」
    │           ↓
    │   onDataReceived(List<DataPoint>)
    │           ↓ getValue(ValueKey.SkinTemperatureSet.OBJECT_TEMPERATURE)
    │   写进 StateFlow
    │           ↓
    │   unsetEventListener()    ← 不卸载就不会有下一次
    └────────────────────────────────────────────┘
```

采样类型优先 `SKIN_TEMPERATURE_ON_DEMAND`，其次 `_CONTINUOUS`，最后裸 `SKIN_TEMPERATURE`。

**顺序和旧版相反是有原因的**：`CONTINUOUS` 名义上是常驻监听，但三星为省电把它绑在睡眠场景，白天挂上去只会静默；`ON_DEMAND` 才是白天唯一真正会出数的通道。

### 为什么必须循环

`setEventListener()` 在 on-demand tracker 上**只触发一次测量**，结果回来一条就静默。如果写成「挂上 listener 然后等」，等价于只测了第一次——那一次要是 `STATUS` 是失败（手腕没戴稳、环境温度不达标），界面就永远停在「等待采样」，看着像卡死，实际上 SDK 早就没在干活了。

现在的循环：测一次 → 等结果（最长 45 秒）→ 卸载 → 成功隔 1.5 秒、失败隔 5 秒再来；连败 4 次退避到 20 秒，但仍会重试。

另外 25 秒还没有任何回调时会补一次 `flush()`——部分固件必须显式 flush 才真正启动采样。只在「一帧都没收到」时补这一脚，走正常路径的机器不受影响。

### 几个容易踩的坑

**1. 构造和连接必须回主线程**

SDK 内部用 `Handler` 绑 Looper，在后台线程构造会静默拿不到回调。代码里统一 `main.post { }`。

**2. `retry()` 是 stop + start，两者都排队**

如果 `start()` 在调用线程同步判断 `service != null`，就会在「已排队的 teardown 之前」抢先重挂 tracker，结果连到一个正在断开的服务上。所以判断也放进 `main.post` 里，靠队列保证顺序。

**3. 回调线程跟着 `setEventListener` 的调用线程走**

在主线程挂 listener，`onDataReceived` 就在主线程回调；一旦改到后台线程挂，就要自己切回来。代码里只把「读 DataPoint」放在回调线程，所有状态改写统一 `main.post`。

**4. 单位没有文档保证**

`OBJECT_TEMPERATURE` 官方只写 Float，没写单位。真机是摄氏度，但历史固件出现过开尔文和毫度的偏差，代码按数值区间兜了一层，20–45℃ 之外的帧直接丢弃（传感器未稳定时的 0 / -1 也在这里被过滤）。

### 错误码映射

| SDK 信号 | 界面 | 用户动作 |
|---|---|---|
| `HealthTrackerException.PACKAGE_NOT_INSTALLED` (0) | 缺少健康服务 | 更新 Samsung Health |
| `HealthTrackerException.OLD_PLATFORM_VERSION` (1) | 健康服务版本过低 | 更新 Samsung Health |
| `TrackerError.SDK_POLICY_ERROR` | 需要开发者模式 | 连点版本号 10 次 |
| `TrackerError.PERMISSION_ERROR` | 缺少传感器权限 | 授予身体传感器 |
| capability 无皮温项 | 本机不支持 | 无解（Watch4 之前机型） |

### 省电

- 只在 `onStart`–`onStop` 之间采样，退到后台立刻 `unsetEventListener()` + `disconnectService()`
- 成功一轮后隔 1.5 秒才测下一轮：皮温几分钟才变 0.1℃，测太密只是白耗电
- 失败退避（5 秒 → 20 秒），不会在测不出来时疯狂重试
- 历史窗口只留 2 分钟，避免「刚戴上偏凉」的旧值污染波动范围
- 表盘组件只读快照，从不自己唤传感器；通知表盘更新带 60 秒节流
- 纯黑背景 + 单一读数，AMOLED 大部分像素不发光

---

## 代码结构

```
app/src/main/java/com/weartemp/
├── MainActivity.kt                 权限申请 / 前后台生命周期 / 每秒走时
├── TempViewModel.kt                采样窗口（2 分钟）
├── health/
│   ├── TempModel.kt                数据结构 + 状态机 + 文案
│   ├── SamsungSkinTempSource.kt    SDK 接入（连接、能力、解析、错误）
│   └── SkinTempSourceFactory.kt    工厂 + SDK 缺失占位（不造假数据）
├── data/
│   └── TempStore.kt                最近一次读数快照（表盘读这个）
├── complication/
│   ├── TempComplicationService.kt  表盘数据源（timeline + 过期判定）
│   └── ComplicationUpdater.kt      测到新值后通知表盘（60 秒节流）
└── ui/
    ├── TempScreen.kt               单屏布局 + 长按菜单 + 表盘引导
    └── theme/Theme.kt              配色与字阶
```

### 为什么单独一个 App

传感器权限（`BODY_SENSORS`、Health Platform 开发者模式）和公交 App 的网络轮询、常亮息屏、表盘 complication 完全是两套东西。混在一起会让权限申请复杂化，且任一功能出问题都会连累对方。

---

## 构建

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleRelease
```

依赖 `app/libs/samsung-health-sensor-api.aar`（1.4.1，三星官网登录后可下载，未进 Maven）。

**这个 aar 不在仓库里**——三星只在官网分发，不随项目转发。构建前从
<https://developer.samsung.com/health/privileged/overview.html> 下载，解压后放到：

```
app/libs/samsung-health-sensor-api.aar
```

该 aar 用 `files()` 引入，其自带的 consumer ProGuard 规则**不会自动生效**，所以 `app/proguard-rules.pro` 里显式复制了一份 keep 规则。少了它，R8 会把 `HealthTrackingService` 等类名混淆掉，装到手表上直接 `ClassNotFoundException`——release 包构建后可以用下面的方式自查：

```bash
unzip -o app-release.apk classes.dex
strings classes.dex | grep HealthTrackingService
```

---

## 已知限制

- 一条数据源只测皮肤温度，不掺心率血氧
- 皮温读数依赖贴腕状态，戴松了会偏低，摘下来会掉到室温
- 单轮 on-demand 测量要 20–40 秒，急着看数只能等；`STATUS` 失败时这一轮直接作废
- 三星把皮温定位成睡眠场景的功能，白天能不能稳定出数取决于固件策略，App 侧改不了
- 表盘上的数字是「最后一次测量的结果」，不是实时值；App 不在前台时不会自动更新
- 三星改一次 Health Platform 的授权策略，这条路就可能失效（依赖开发者模式，不是公开 API 承诺）
