<div align="center">

```
 █████ █   █ █████ ████  █████
 █     █   █   █   █   █ █
 █████ █████   █   █   █ ████
     █ █   █   █   █   █ █
 █████ █   █ █████ ████  █████
```

**一个从不变成「应用」的安卓终端。**

没有 APK，不用安装，没有图标。一个自解压脚本，拆出 pty 中继和一块悬浮窗口层，
然后在进程列表里把自己抹掉。

[English](README.md) · [简体中文](README.zh-CN.md) · [概览页](docs/overview.html)

</div>

---

## ▍ 概览

`shade.sh` 只有一个文件。跑起来就是一块浮在屏幕上的 `SurfaceControl` 图层，
自己画字、自己读触摸，背后挂着真正的 pty，`xterm-256color`：

```
$ adb push shade.sh /data/local/tmp/ && adb shell su -c 'sh /data/local/tmp/shade.sh'
[shade] uid=0 (root)
[shade] font     : embedded (343140 bytes)
[shade] unpacked : /dev/.m.cbe9a1ec
[shade] window is up (background, detached).
```

三块东西，都不经过包管理器：

| 部件 | 是什么 | 为什么需要 |
|---|---|---|
| `shade.sh` | POSIX sh + base64 载荷 | 承载一切，你只需要拷这一个文件 |
| `console` | 静态 aarch64 ELF | 开 pty、转发字节、把自己藏起来 |
| `a.i`（dex） | 纯 Java，由 `app_process` 跑 | 屏幕、触摸、字体、键盘、窗口 |

全部的诀窍就一句：`app_process` 可以运行你递给它的任何 dex —— 不需要 APK，不需要
`Activity`，不需要签名。那个 ELF 只是给它配的「管道 + pty」适配器。

## ▍ 它想验证什么

安卓上的终端，通常要么让你装个 App，要么保持 `adb` 会话，要么被绑死在某个会随终端
一起消失的 root shell 里。每一种都留下很容易被指认的痕迹：包名、图标、`ps` 里的一行、
最近任务里的一条。

Shade 反过来问：**还能算是终端的最小形态是什么？从外面看它又像什么？**

- 没有包 → `pm list packages` 里没有它
- 没有 Activity → 没有任务、没有最近任务、没有图标
- `prctl(PR_SET_NAME)` + 清空 `argv` → `ps` 里显示成内核线程，`pidof shade` 什么也找不到
- 图层用 `setSecure(true)` 建 → 截图和录屏在那一块是黑的

这些都不是安全边界。它只是一次关于「进程和窗口在现代安卓上到底是什么」的实验，
顺便说明：当你能以 root 或 shell 身份执行代码时，「应用」这套说法里真正不可替代的
部分其实很少。

## ▍ 架构

```
 shade.sh ─── 解包到 $TMP (0700), setsid 脱离 ──────┐
    │  base64: ELF + dex + font.ttf                  │
    ▼                                                ▼
 $TMP/.k  (静态 aarch64 ELF)                  $TMP/.d  (classes.dex)
    │                                                │
    │  forkpty("/system/bin/sh -i") ──► /dev/pts/N   │
    │  poll(master, pipe) ◄──► fd3 / fd4             │
    └──────────── exec app_process ──► a.i ──────────┘
                                          │
                       SurfaceControl + Canvas (1080×2400, 32bpp)
                       /dev/input/event*（原始触摸，不过 InputFlinger）
                       Typeface.createFromFile（内嵌字体，CJK 回退）
```

端到端的数据流：手指把 `ABS_MT_POSITION_*` 写进事件节点 → `a.i` 换算成按键 →
写进 `fd4` → ELF 转给 pty master → shell 回显 → ELF 再从 master 读出来写进 `fd3`
→ `a.i` 解析转义序列、重画 canvas。

两侧之间只共享两根管道和几个环境变量（`CONSOLE_DEV`、`CONSOLE_ABSX`、`CONSOLE_ABSY`、
`CONSOLE_SW`、`CONSOLE_SH`、`CONSOLE_FONT`、`CLASSPATH`）。这是有意的：Java 侧可以
单独重启而不动 pty —— 热重载走的就是这条路。

## ▍ 用法

```
sh shade.sh [选项]

  --no-ui               不开窗口，直接在当前终端里给一个 shell
  --log / --no-log      默认关：什么都不落盘
  --volkeys             音量加显示 / 音量减隐藏
  --hidden              启动即隐藏（只留悬浮球）
  --stop                结束正在跑的实例
  --debug-vis           仅调试：关掉 secure 层
  --help
```

默认是**悬浮球模式**：一个可拖动的球，点开窗口。配置在
`/data/local/tmp/.shade-<uid>/`（0600），记住尺寸、字号、透明度、键盘高度、语言和
球的位置。

窗口里有标题栏（拖动 / 最小化 / 关闭）、三页软键盘（`abc` `123` `#+=`，32 个符号）、
调尺寸的齿轮菜单，以及让它成为「终端」而不是「文本框」的那些键：`Ctrl`、`Alt`、
`Esc`、`Tab`、`↑ ↓ ← →`、`^C ^D ^Z`，还有回滚翻页。

## ▍ 隐身模型：做了什么，没做什么

**做了** —— 每条都有 `adb shell` 上的实测证据，不是推测：

| 目标 | 做法 | 实测 |
|---|---|---|
| `ps` 里不叫自己 | `prctl(PR_SET_NAME,"kworker/u16:N")` + `argv` 清零 | `917 root [kworker/u16:5]`，`/proc/917/cmdline` 为空 |
| `pidof` 找不到 | 依赖上一条 | `pidof shade` → exit 1 |
| 截图拍不到 | `setSecure(true)` + `setSkipScreenshot(true)` | 日志 `layer: ... secure=true` |
| 不进最近任务 | 没有 Activity / Task | SurfaceFlinger 里只有 `OverlayView#4405 z=100000` |
| 不写盘 | 默认 `--no-log` | 临时目录 `0700`，退出 `rm -rf` |
| 能用隐藏 API | `VMRuntime.setHiddenApiExemptions` | `hidden api exemptions on` |

**没做** —— 这些不是 bug，是没打算解决：

- **Java 子进程仍叫 `app_process`。** `ps` 里能看到 `app_process /system/bin a.i`。
  改不了：`argv[0]` 由 exec 决定，而安卓的 `app_process` 不配合。
- **不是不可检测。** 有 root 的机器上，任何有 root 的检测方都能看到图层名、fd、
  `/proc/<pid>/maps` 里的 `<tmp>/.d`。
- **不隐藏文件。** `/data/local/tmp/shade.sh` 就在那。
- **secure 层不是加密。** 它让合成器把这块图层排除出截图；root 可以直接读
  framebuffer 或 hook 合成器。

一句话：这是**降低痕迹**，不是**保证隐匿**。用来挡住「某个 App 顺手截图/录屏拍到你
的终端输出」够用；用来对抗有 root 的分析不够用。

## ▍ 一次实测

Redmi K40（`alioth`，`M2012K11AC`）、Android 16 / SDK 36、`arm64-v8a`、KernelSU 的 root。
构建产物 1.4 MiB：

```
[shade] touch  : /dev/input/event2 (fts_ts) raw=8639x19199
[shade] keydev : event1,5          # 音量键分散在两台设备上, 所以这里是列表
[shade] screen : 1080x2400
[shade] pty    : master=7 shell pid=1019
[shade] secure : always on
[shade] occlusion pass-through ok=false trustedOverlay=true
[shade] layer: Surface(name=OverlayView#4405)/@0x3ef75d4 secure=true
[shade] geom PX=40 PY=260 W=1004 H=1560 TITLE_H=96 KEY_H=464 ROW_H=66 TEXT=30
```

`setTouchOcclusionMode` 在 SDK 36 上已经不存在（`NoSuchMethodException`），代码按设计
退到 `setTrustedOverlay` —— 两者都是「让触摸穿透」的尝试，失败不影响终端可用，只是
日志会老实写下来。

## ▍ 构建

需要 JDK 17+、Python 3.8+、`android.jar`（API 35）、`r8.jar`、`aarch64-linux-gnu-gcc`。

```sh
export ANDROID_JAR=/path/to/android-35/android.jar
export R8_JAR=/path/to/r8.jar

python3 build.py --name shade           # Linux：直接调交叉 gcc
python  build.py --name shade --wsl-gcc # Windows 宿主：gcc 走 WSL
```

产物：`build/shade.sh`（自解压）、`build/console`（ELF）、`build/dex/classes.dex`。

两个必须知道的构建事实（都写在 `build.py` 注释里）：

1. **`android.jar` 里没有 `android.view.SurfaceControl`，也没有 `android.view.Surface`。**
   前者是 `@hide`；后者是 Android 15/16 才搬到 `android.view` 的（在这台 SDK 36 上实测：
   `android.view.Surface` 存在，`android.graphics.Surface` 不存在）。所以 `src/stub/`
   里有一份**只声明被用到成员**的编译期桩，`build.py` 把它合进一份库 jar 交给 R8：
   能编译，且**不会进 dex** —— 进了就把系统类影子掉了。
2. **R8 必须用 `--lib` 收这份桩，不能用 `--classpath`**，否则桩被当程序类打进 dex，
   运行时的 `Surface` 就成了空壳。

## ▍ 目录

```
src/console.c                 pty 中继 + 伪装 + 生命周期（C，670 行）
src/java/a/i.java             窗口/渲染/触摸/输入法/XTerm 解析（Java，2310 行）
src/launcher_header.sh        自解压外壳与实例管理（sh）
src/stub/                     编译期桩：android.view.Surface / SurfaceControl
assets/font.ttf               内嵌等宽字体 343 KB
build.py                      一条命令：源码 → shade.sh
docs/overview.html            概览页（深色霓虹，与 README 同源）
```

## ▍ 已知限制

- 需要 **root 或 Shizuku**（`rish`）。没有提权只能 `--no-ui` 拿个普通 shell，那和
  `adb shell` 没区别 —— 窗口是 `SurfaceControl` 做的，那需要 system 权限。
- **只做 aarch64。** 32 位设备不适用；ELF 是静态 aarch64。
- **中文靠系统字体。** 内嵌字体只有拉丁与符号，CJK 回退到
  `/system/fonts/NotoSansCJK-Regular.ttc`，缺字体时退化成方块。
- **`setTouchOcclusionMode` 在新系统上已消失**，触摸穿透依赖 `setTrustedOverlay`。
- **没有剪贴板桥。** 终端内选中复制 / 粘贴还没做。
- 旋转、分屏、折叠屏未处理。

## ▍ 许可与出处

MIT，见 [LICENSE](LICENSE)。

代码来自 `wahfffff` 的 kterm 源码包（`/sdcard/kterm-src.tar.gz`）；本仓库重新组织了
目录、补上可复现的构建脚本，并在真机上逐项验证。原实现里互相耦合的 `pack.py`
（硬编码 `~/sdk/...`、无条件 `rm -rf`）被替换为 `build.py`：行为等价，但工具路径可指定、
缺工具时报错而不是静默失败。

Minecraft、Magisk、KernelSU、Shizuku 与本项目无关，仅为提及。
