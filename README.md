<div align="center">

```
 █████ █   █ █████ ████  █████
 █     █   █   █   █   █ █
 █████ █████   █   █   █ ████
     █ █   █   █   █   █ █
 █████ █   █ █████ ████  █████
```

**A terminal for Android that never becomes an app.**

No APK. No install. No launcher icon. One shell script that unpacks itself into a
pty relay and an overlay window — then disappears from the process list.

[![Android 16](https://img.shields.io/badge/verified-Android%2016%20%C2%B7%20SDK%2036-3fb950?style=flat-square)](docs/overview.html)
[![No APK](https://img.shields.io/badge/ships%20as-one%20.sh-1.4%20MiB-4da3ff?style=flat-square)](docs/overview.html)
[![Root or Shizuku](https://img.shields.io/badge/needs-root%20or%20Shizuku-d29922?style=flat-square)](docs/overview.html)
[![Licence](https://img.shields.io/badge/licence-MIT-8b97a6?style=flat-square)](LICENSE)

[English](README.md) | [简体中文](README.zh-CN.md) · [Overview page](docs/overview.html)

</div>

---

## ▍ 概览

`shade.sh` is a single file. Run it and you get an xterm‑256color terminal in a
floating window drawn straight onto a `SurfaceControl` layer, with a real pty
behind it:

```
$ adb push shade.sh /data/local/tmp/ && adb shell su -c 'sh /data/local/tmp/shade.sh'
[shade] uid=0 (root)
[shade] font     : embedded (343140 bytes)
[shade] unpacked : /dev/.m.cbe9a1ec
[shade] window is up (background, detached).
```

Three pieces, none of which needs the package manager:

| Piece | What it is | Why it exists |
|---|---|---|
| `shade.sh` | POSIX shell + base64 payloads | carries everything; the only file you copy |
| `console` | static aarch64 ELF | allocates the pty, relays bytes, hides itself |
| `a.i` (dex) | plain Java, run by `app_process` | screen, touch, font, keys, window |

That's the whole trick: `app_process` will run any dex you hand it, with no APK,
no `Activity`, no signature. The ELF is only a pipes‑and‑pty adapter for it.

## ▍ 这个项目解决什么

Android terminals usually ask you to install an app, or to keep an `adb` session
open, or to run inside a root shell that dies with the terminal emulator. Each of
those leaves a trace that is easy to point at: a package name, a launcher icon, a
`ps` line, a "recently used" entry.

Shade asks the opposite question: **what is the smallest thing that can still be a
terminal, and what does it look like from outside?**

- no package → nothing for `pm list packages` to report
- no activity → no task, no recents entry, no launcher icon
- `prctl(PR_SET_NAME)` + a zeroed `argv` → `ps` renders it as a kernel worker and
  `pidof shade` finds nothing
- the layer is created with `setSecure(true)` → screenshots and screen recording
  come back black where the window is

None of that is a security boundary. It is a study in *what a process and a window
actually are* on modern Android — and in how little of the "app" story is
load‑bearing when you can already run code as root or as shell.

## ▍ 架构

```
 shade.sh ─── unpacks to $TMP (0700), then setsid ──┐
    │  base64: ELF + dex + font.ttf                 │
    ▼                                                ▼
 $TMP/.k  (static aarch64 ELF)                 $TMP/.d  (classes.dex)
    │                                                │
    │  forkpty("/system/bin/sh -i") ──► /dev/pts/N   │
    │  poll(master, pipe) ◄──► fd3 / fd4             │
    └──────────── exec app_process ──► a.i ──────────┘
                                          │
                       SurfaceControl + Canvas (1080×2400, 32bpp)
                       /dev/input/event* (raw touch, no InputFlinger)
                       Typeface.createFromFile (embedded TTF, CJK fallback)
```

Byte flow, end to end: your finger writes `ABS_MT_POSITION_*` to an event node →
`a.i` turns it into a keystroke → writes it into `fd4` → the ELF forwards it to the
pty master → the shell echoes → the ELF reads the master and writes to `fd3` →
`a.i` parses the escape stream and repaints the canvas.

The two sides share nothing but two pipes and a handful of environment variables
(`CONSOLE_DEV`, `CONSOLE_ABSX`, `CONSOLE_ABSY`, `CONSOLE_SW`, `CONSOLE_SH`,
`CONSOLE_FONT`, `CLASSPATH`). That is deliberate: it means the Java side can be
restarted without touching the pty, which is what the hot‑reload path uses.

## ▍ 用法

```
sh shade.sh [options]

  --no-ui               no window; just give me a shell in this terminal
  --log / --no-log      default off — nothing is written to disk
  --volkeys             volume up = show, volume down = hide
  --hidden              start with the window hidden (floating ball only)
  --stop                stop the running instance
  --debug-vis           diagnostic only: turn the secure layer off
  --help
```

Default is **floating‑ball mode**: a draggable ball, tap to open, and a config in
`/data/local/tmp/.shade-<uid>/` (mode 0600) that remembers size, font scale,
opacity, keyboard height, language and ball position.

Inside the window there is a title bar (`drag`, `‑`, `×`), a soft keyboard with
three pages (`abc` `123` `#+=`, 32 symbols), a gear menu for sizes, and the keys
you need for this to be a terminal rather than a text box: `Ctrl`, `Alt`, `Esc`,
`Tab`, `↑ ↓ ← →`, `^C ^D ^Z`, and a scrollback pager.

## ▍ 隐身模型：做与不做

**做** — 每一处都有实测证据（`adb shell` 上跑的，不是推测）：

| 目标 | 做法 | 实测 |
|---|---|---|
| 不出现在 `ps` 的名字里 | `prctl(PR_SET_NAME,"kworker/u16:N")` + `argv` 全清零 | `917 root [kworker/u16:5]`, `/proc/917/cmdline` 为空 |
| `pidof` 找不到 | 依赖上一条 | `pidof shade` → exit 1 |
| 截图拍不到 | `SurfaceControl.Transaction#setSecure(true)` + `setSkipScreenshot(true)` | 日志 `layer: ... secure=true` |
| 不进 recents | 没有 Activity / Task | SurfaceFlinger 只看到 `OverlayView#4405 z=100000` |
| 不写盘 | 默认 `--no-log` | 临时目录 `0700`，退出即 `rm -rf` |
| 隐藏 API 可用 | `VMRuntime.setHiddenApiExemptions` | `hidden api exemptions on` |

**不做** — 这些不是 bug，是我没打算解决的：

- **Java 子进程仍叫 `app_process`。** `ps` 里能看到 `app_process /system/bin a.i`；
  它没法改名，因为 `argv[0]` 由 exec 决定，而 Android 的 `app_process` 不配合。
- **不是不可检测。** 有 root 的机器上，任何有 root 的检测方都能看到 layer 名、
  fd、`/proc/<pid>/maps` 里的 `<tmp>/.d`。
- **不隐藏文件。** `/data/local/tmp/shade.sh` 就摆在那里。
- **secure 层不是加密。** 它让合成器把这块 layer 从截图中排除；root 可以直接读
  framebuffer 或者 hook 合成器。

一句话：这是**降低痕迹**，不是**保证隐匿**。对"我不想让某个 App 的截图/录屏顺手
拍到终端的输出"够用；对"对抗有 root 的分析"不够用。

## ▍ 一次实测

Redmi K40 (`alioth`, `M2012K11AC`), Android 16 / SDK 36, `arm64-v8a`, KernelSU
提供的 root。构建产物 1.4 MiB，跑起来是这样的：

```
[shade] touch  : /dev/input/event2 (fts_ts) raw=8639x19199
[shade] keydev : event1,5          # 音量键分散在两台设备上, 所以是列表
[shade] screen : 1080x2400
[shade] pty    : master=7 shell pid=1019
[shade] secure : always on
[shade] occlusion pass-through ok=false trustedOverlay=true
[shade] layer: Surface(name=OverlayView#4405)/@0x3ef75d4 secure=true
[shade] geom PX=40 PY=260 W=1004 H=1560 TITLE_H=96 KEY_H=464 ROW_H=66 TEXT=30
```

`setTouchOcclusionMode` 在 SDK 36 上已经不存在（`NoSuchMethodException`），代码
按设计退到 `setTrustedOverlay` —— 两个都属于"让触摸穿透过去"的尝试，失败也不影响
终端可用，只是日志里会诚实地写下来。

## ▍ 构建

需要 JDK 17+、Python 3.8+、`android.jar`（API 35）、`r8.jar`、`aarch64-linux-gnu-gcc`。

```sh
export ANDROID_JAR=/path/to/android-35/android.jar
export R8_JAR=/path/to/r8.jar

python3 build.py --name shade          # Linux: uses aarch64-linux-gnu-gcc directly
python  build.py --name shade --wsl-gcc # Windows host: gcc through WSL
```

产物：`build/shade.sh`（自解压）、`build/console`（ELF）、`build/dex/classes.dex`。

两个必须知道的构建事实 —— 都写进 `build.py` 的注释了：

1. **`android.jar` 里没有 `android.view.SurfaceControl`，也没有
   `android.view.Surface`。** 前者是 `@hide`；后者是 Android 15/16 才搬家到
   `android.view` 的（在这台 SDK 36 上实测：`android.view.Surface` 存在，
   `android.graphics.Surface` 不存在）。所以 `src/stub/` 里有一份**只声明用到成员**
   的编译期桩，`build.py` 把它合进一份库 jar 交给 R8：能编译，且**不会被打进 dex**
   —— 打包进去就把系统类影子掉了。
2. **R8 必须用 `--lib` 而不是 `--classpath` 接收这份桩**，否则桩会被当程序类收进
   dex，运行时 `Surface` 就成了一个空壳。

## ▍ 仓库结构

```
src/console.c                 pty relay + 伪装 + 生命周期 (C, 670 行)
src/java/a/i.java             窗口/渲染/触摸/输入法/XTerm 解析 (Java, 2310 行)
src/launcher_header.sh        自解压外壳与实例管理 (sh)
src/stub/                     编译期桩: android.view.Surface / SurfaceControl
assets/font.ttf               内嵌等宽字体 343 KB
build.py                      一条命令从源码到 shade.sh
docs/overview.html            概览页 (深色霓虹, 与 README 同源内容)
```

## ▍ 已知限制

- 需要 **root 或 Shizuku**（`rish`）。没有提权就只能 `--no-ui` 得到一个普通 shell，
  那时它和 `adb shell` 没区别 —— 窗口是 `SurfaceControl` 做的，那需要 system 权限。
- **只做 aarch64。** 32 位设备不适用；ELF 是静态链接的 aarch64。
- **CJK 靠系统字体。** 内嵌字体只有拉丁与符号；中文回退到
  `/system/fonts/NotoSansCJK-Regular.ttc`，字体文件缺失时会退化为方块。
- **`setTouchOcclusionMode` 在新系统上已消失**，触摸穿透依赖 `setTrustedOverlay`。
- **没有剪贴板桥。** 终端里选中复制、粘贴还没有做。
- 旋转、分屏、折叠屏未处理。

## ▍ 许可与出处

MIT，见 [LICENSE](LICENSE)。

代码来自 `wahfffff` 的 kterm 源码包（`/sdcard/kterm-src.tar.gz`），由本仓库重新
组织目录、补上可复现的构建脚本、并在真机上逐项验证。原始实现中互相耦合的
`pack.py`（硬编码 `~/sdk/...` 与 `rm -rf`）被替换为 `build.py`，行为等价但工具路径
可指定、缺工具时报错而不是静默失败。

Minecraft、Magisk、KernelSU、Shizuku 与本项目无关，仅为提及。
