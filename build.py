#!/usr/bin/env python3
"""Build Shade: java -> dex, C -> static aarch64 ELF, then one self-extracting .sh.

Everything the phone runs lives inside a single shell script: a static aarch64
ELF, the dex it hands to app_process, and a bitmap font.  No APK, no install.

    python3 build.py --name shade
    python3 build.py --name shade --wsl-gcc        # Windows host, gcc in WSL
    python3 build.py --name shade --skip-java      # reuse build/dex/classes.dex

Why this script exists instead of a Makefile: the host is whatever the author
happens to have.  Windows needs javac locally and gcc through WSL, Linux has
both, and neither has the Android SDK in the same place.  So every tool is
resolved by flag or environment variable, and a missing one is a clear error
rather than a traceback.
"""

import argparse
import base64
import os
import re
import shutil
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
JAVA = os.path.join(HERE, "src", "java", "a", "i.java")
CONSOLE_C = os.path.join(HERE, "src", "console.c")
HEADER = os.path.join(HERE, "src", "launcher_header.sh")
FONT = os.path.join(HERE, "assets", "font.ttf")

BUILD = os.path.join(HERE, "build")
CLASSES = os.path.join(BUILD, "classes")
DEXDIR = os.path.join(BUILD, "dex")
STUB_DIR = os.path.join(HERE, "src", "stub")
STUB_CLASSES = os.path.join(BUILD, "stub-classes")

MAIN_CLASS_DEFAULT = "a.i"


# --------------------------------------------------------------------- utils

def run(cmd, **kw):
    print("  $", " ".join(cmd) if isinstance(cmd, list) else cmd)
    r = subprocess.run(cmd, **kw)
    if r.returncode != 0:
        raise SystemExit("[build] failed (%d): %s" % (r.returncode, cmd))
    return r


def which(name):
    p = shutil.which(name)
    return p or ""


def need(value, what, hint):
    if not value:
        raise SystemExit("[build] %s not found.\n        %s" % (what, hint))
    return value


# --------------------------------------------------------------- block banner
# A 5-row block face, drawn from '#' and '.'.  Hand-rolled instead of pyfiglet
# so a build never depends on a pip package.
FONT5 = {
    "A": (".###.", "#...#", "#####", "#...#", "#...#"),
    "B": ("####.", "#...#", "####.", "#...#", "####."),
    "C": (".####", "#....", "#....", "#....", ".####"),
    "D": ("####.", "#...#", "#...#", "#...#", "####."),
    "E": ("#####", "#....", "####.", "#....", "#####"),
    "F": ("#####", "#....", "####.", "#....", "#...."),
    "G": (".####", "#....", "#..##", "#...#", ".###."),
    "H": ("#...#", "#...#", "#####", "#...#", "#...#"),
    "I": ("###", ".#.", ".#.", ".#.", "###"),
    "J": ("..###", "....#", "....#", "#...#", ".###."),
    "K": ("#...#", "#..#.", "###..", "#..#.", "#...#"),
    "L": ("#....", "#....", "#....", "#....", "#####"),
    "M": ("#...#", "##.##", "#.#.#", "#...#", "#...#"),
    "N": ("#...#", "##..#", "#.#.#", "#..##", "#...#"),
    "O": (".###.", "#...#", "#...#", "#...#", ".###."),
    "P": ("####.", "#...#", "####.", "#....", "#...."),
    "Q": (".###.", "#...#", "#.#.#", "#..#.", ".##.#"),
    "R": ("####.", "#...#", "####.", "#..#.", "#...#"),
    "S": (".####", "#....", ".###.", "....#", "####."),
    "T": ("#####", "..#..", "..#..", "..#..", "..#.."),
    "U": ("#...#", "#...#", "#...#", "#...#", ".###."),
    "V": ("#...#", "#...#", "#...#", ".#.#.", "..#.."),
    "W": ("#...#", "#...#", "#.#.#", "##.##", "#...#"),
    "X": ("#...#", ".#.#.", "..#..", ".#.#.", "#...#"),
    "Y": ("#...#", ".#.#.", "..#..", "..#..", "..#.."),
    "Z": ("#####", "...#.", "..#..", ".#...", "#####"),
    "0": (".###.", "#..##", "#.#.#", "##..#", ".###."),
    "1": (".#.", "##.", ".#.", ".#.", "###"),
    "2": (".###.", "#...#", "..##.", ".#...", "#####"),
    "3": ("####.", "....#", ".###.", "....#", "####."),
    "4": ("#..#.", "#..#.", "#####", "...#.", "...#."),
    "5": ("#####", "#....", "####.", "....#", "####."),
    "6": (".###.", "#....", "####.", "#...#", ".###."),
    "7": ("#####", "...#.", "..#..", ".#...", ".#..."),
    "8": (".###.", "#...#", ".###.", "#...#", ".###."),
    "9": (".###.", "#...#", ".####", "....#", ".###."),
    "-": ("...", "...", "###", "...", "..."),
    " ": ("..", "..", "..", "..", ".."),
}
# Indexed 256-colour ramp used by the banner: cyan -> blue -> cyan.
GRADIENT = ["\x1b[38;5;51m", "\x1b[38;5;45m", "\x1b[38;5;39m",
            "\x1b[38;5;45m", "\x1b[38;5;51m"]


def banner(name):
    rows = ["", "", "", "", ""]
    for ch in name.upper():
        glyph = FONT5.get(ch, FONT5[" "])
        for i in range(5):
            rows[i] += glyph[i].replace("#", "\u2588").replace(".", " ") + " "
    out = []
    for i, r in enumerate(rows):
        out.append(GRADIENT[min(i, len(GRADIENT) - 1)] + r.rstrip() + "\x1b[0m")
    return "\n".join(out)


# ---------------------------------------------------------------- source prep

def strip_comments(src):
    """Drop C/Java comments, keeping line count so diagnostics still line up."""
    out = []
    i, n = 0, len(src)
    while i < n:
        c = src[i]
        if c in "\"'":
            q = c
            out.append(c)
            i += 1
            while i < n:
                ch = src[i]
                out.append(ch)
                i += 1
                if ch == "\\" and i < n:
                    out.append(src[i])
                    i += 1
                    continue
                if ch == q:
                    break
            continue
        if src.startswith("/*", i):
            j = src.find("*/", i + 2)
            if j < 0:
                j = n
            out.append("\n" * src.count("\n", i, j))
            i = j + 2 if j <= n else n
            continue
        if src.startswith("//", i):
            j = src.find("\n", i)
            if j < 0:
                j = n
            i = j
            continue
        out.append(c)
        i += 1
    return "".join(out)


def strip_sh(text):
    out = []
    for i, ln in enumerate(text.split("\n")):
        t = ln.strip()
        if i > 0 and t.startswith("#") and not t.startswith("#!"):
            continue
        out.append(ln)
    return "\n".join(out)


# ---------------------------------------------------------------------- steps

def build_lib(android_jar):
    """android.jar + the hidden-api stubs, as one library jar.

    android.jar is the public SDK surface, so it has no SurfaceControl and no
    Surface(SurfaceControl).  The device has both.  Compiling the stubs and
    merging them over android.jar gives javac and R8 one consistent library;
    because it is passed as --lib, R8 emits no implementation and the dex
    references the device's real classes.
    """
    shutil.rmtree(STUB_CLASSES, ignore_errors=True)
    os.makedirs(STUB_CLASSES, exist_ok=True)
    sources = []
    for root, _d, files in os.walk(STUB_DIR):
        sources += [os.path.join(root, f) for f in files if f.endswith(".java")]
    run(["javac", "-nowarn", "-source", "11", "-target", "11", "-encoding", "UTF-8",
         "-classpath", android_jar, "-d", STUB_CLASSES] + sorted(sources))

    overrides = set()
    for root, _d, files in os.walk(STUB_CLASSES):
        for f in files:
            rel = os.path.relpath(os.path.join(root, f), STUB_CLASSES).replace(os.sep, "/")
            overrides.add(rel)

    merged = os.path.join(BUILD, "android-hidden.jar")
    if os.path.exists(merged):
        os.remove(merged)
    with zipfile.ZipFile(android_jar) as src, \
            zipfile.ZipFile(merged, "w", zipfile.ZIP_DEFLATED) as dst:
        for item in src.infolist():
            if item.filename in overrides:
                continue
            dst.writestr(item, src.read(item.filename))
        for root, _d, files in os.walk(STUB_CLASSES):
            for f in files:
                full = os.path.join(root, f)
                rel = os.path.relpath(full, STUB_CLASSES).replace(os.sep, "/")
                dst.write(full, rel)
    print("  lib: %s (+%d stub classes)" % (os.path.basename(merged), len(overrides)))
    return merged


def build_dex(name, android_jar, r8_jar):
    src = strip_comments(open(JAVA, encoding="utf-8").read())
    tmp = os.path.join(BUILD, "i.java")
    open(tmp, "w", encoding="utf-8").write(src)

    lib = build_lib(android_jar)

    shutil.rmtree(CLASSES, ignore_errors=True)
    os.makedirs(CLASSES, exist_ok=True)
    run(["javac", "-nowarn", "-source", "11", "-target", "11", "-encoding", "UTF-8",
         "-classpath", lib, "-d", CLASSES, tmp])

    classes = sorted(
        os.path.join(CLASSES, "a", f)
        for f in os.listdir(os.path.join(CLASSES, "a"))
        if f.endswith(".class")
    )

    pg = os.path.join(BUILD, "rules.pro")
    open(pg, "w").write("-dontwarn **\n"
                        "-keep class a.i {\n"
                        "    public static void main(java.lang.String[]);\n"
                        "}\n")

    shutil.rmtree(DEXDIR, ignore_errors=True)
    os.makedirs(DEXDIR, exist_ok=True)
    mapping = os.path.join(BUILD, "mapping.txt")
    run(["java", "-cp", r8_jar, "com.android.tools.r8.R8", "--release",
         "--min-api", "29", "--lib", lib,
         "--pg-conf", pg, "--pg-map-output", mapping,
         "--output", DEXDIR] + classes)

    dex = os.path.join(DEXDIR, "classes.dex")
    if not os.path.exists(dex):
        raise SystemExit("[build] r8 produced no classes.dex")
    main_class = MAIN_CLASS_DEFAULT
    if os.path.exists(mapping):
        for ln in open(mapping, encoding="utf-8"):
            if ln.startswith("a.i -> "):
                main_class = ln.split(" -> ")[1].split(":")[0].strip()
                break
    print("  entry class:", main_class, " dex:", os.path.getsize(dex), "bytes")
    return dex, main_class


def build_elf(name, main_class, cc, wsl):
    out = os.path.join(BUILD, "console")
    args = ["-O2", "-static", "-s",
            '-DAPP_NAME="%s"' % name, '-DMAIN_CLASS="%s"' % main_class,
            "-o", out, "src/console.c", "-lutil", "-lpthread"]
    if wsl:
        # The host has javac but no aarch64 gcc; WSL has the cross compiler.
        run(["wsl", "-e", "sh", "-c",
             "cd %s && %s -O2 -static -s -DAPP_NAME=\\\"%s\\\" -DMAIN_CLASS=\\\"%s\\\" "
             "-o build/console src/console.c -lutil -lpthread"
             % (_wsl_path(HERE), cc, name, main_class)])
    else:
        run([cc] + args, cwd=HERE)
    if not os.path.exists(out):
        raise SystemExit("[build] no ELF at " + out)
    print("  elf:", os.path.getsize(out), "bytes")
    return out


def _wsl_path(p):
    """C:\\a\\b -> /mnt/c/a/b"""
    p = os.path.abspath(p).replace("\\", "/")
    if len(p) > 2 and p[1] == ":":
        return "/mnt/" + p[0].lower() + p[2:]
    return p


def assemble(name, elf, dex, font):
    def b64(path):
        return base64.b64encode(open(path, "rb").read()).decode()

    def wrap(s, n=76):
        return "\n".join(s[i:i + n] for i in range(0, len(s), n))

    hdr = strip_sh(open(HEADER, encoding="utf-8").read())
    hdr = hdr.replace("__CONSOLE_NAME__", name).replace("__BANNER_ART__", banner(name))

    parts = [hdr, "\n__CONSOLE_ELF_B64__\n", wrap(b64(elf)),
             "\n__CONSOLE_DEX_B64__\n", wrap(b64(dex)),
             "\n__CONSOLE_RISH_B64__\n", "",
             "\n__CONSOLE_RISHDEX_B64__\n", "",
             "\n__CONSOLE_FONT_B64__\n", wrap(b64(font)) if font else "",
             "\n__CONSOLE_END__\n"]
    data = "".join(parts)
    out = os.path.join(BUILD, name + ".sh")
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write(data)
    os.chmod(out, 0o755)
    return out


# ----------------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--name", default="shade", help="program name (dirs, log prefix, banner)")
    ap.add_argument("--android-jar", default=os.environ.get("ANDROID_JAR", ""))
    ap.add_argument("--r8-jar", default=os.environ.get("R8_JAR", ""))
    ap.add_argument("--cc", default=os.environ.get("CROSS_CC", "aarch64-linux-gnu-gcc"))
    ap.add_argument("--wsl-gcc", action="store_true", help="run the cross gcc through WSL")
    ap.add_argument("--skip-java", action="store_true", help="reuse the existing dex")
    ap.add_argument("--no-font", action="store_true", help="do not embed assets/font.ttf")
    args = ap.parse_args()

    os.makedirs(BUILD, exist_ok=True)
    print("[build] java")
    if args.skip_java:
        dex = os.path.join(BUILD, "dex", "classes.dex")
        if not os.path.exists(dex):
            raise SystemExit("[build] --skip-java but no " + dex)
        main_class = MAIN_CLASS_DEFAULT
        m = os.path.join(BUILD, "mapping.txt")
        if os.path.exists(m):
            for ln in open(m, encoding="utf-8"):
                if ln.startswith("a.i -> "):
                    main_class = ln.split(" -> ")[1].split(":")[0].strip()
                    break
    else:
        android_jar = need(args.android_jar, "android.jar",
                           "pass --android-jar or set ANDROID_JAR")
        r8_jar = need(args.r8_jar, "r8.jar", "pass --r8-jar or set R8_JAR")
        dex, main_class = build_dex(args.name, android_jar, r8_jar)

    print("[build] elf")
    elf = build_elf(args.name, main_class, args.cc, args.wsl_gcc)

    print("[build] pack")
    font = FONT if (not args.no_font and os.path.exists(FONT)) else None
    out = assemble(args.name, elf, dex, font)
    print("[build] %s  %.1f KiB" % (out, os.path.getsize(out) / 1024.0))
    print("[build] push it:  adb push %s /data/local/tmp/ && adb shell su -c 'sh %s/shade.sh'"
          % (os.path.basename(out), "/data/local/tmp"))


if __name__ == "__main__":
    main()
