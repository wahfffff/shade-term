package a;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceControl;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;


public class i {


    static final int BW = 93, BH = 65, BF = 100, BK = 30;
    static int wpct = BW, hpct = BH, fpct = BF, kpct = BK;
    static int W = 1000;
    static int H = 1560;
    static int TITLE_H = 96;
    static int KEY_H = 470;
    static int ROW_H = 76;
    static int GAP = 8;
    static int KPAD = 14;
    static int LINE_H = 40;
    static int TEXT = 30;
    static int OPACITY = 255;


    static boolean settingsOpen = false;
    static boolean menuOpen = false;
    static int menuHover = -1;
    static final int MENU_N = 8;
    static final int SET_ROW_H = 64;
    static final int SLIDER_ROW_H = 92;
    static final String CONF = "/data/local/tmp/.console/console.conf";


    static boolean zh = true;


    static boolean volKeys = false;
    static boolean ballMode = true;
    static boolean fontDead = false;
    static SurfaceControl bsc;
    static Surface bsurf;
    static int BX = 0, BY = 0, BS = 0;
    static boolean ballDrag = false, ballMoved = false;
    static int ballDX = 0, ballDY = 0;
    static volatile boolean ballDirty = true;
    /* 日志前缀跟随程序名(CONSOLE_NAME), 不再写死 console */
    static final String LP = System.getenv("CONSOLE_NAME") != null
            && System.getenv("CONSOLE_NAME").length() > 0
            ? "[" + System.getenv("CONSOLE_NAME") + "]" : "[console]";
    static volatile boolean volKeysOn = true;
    static volatile boolean windowVisible = true;
    static volatile float winAlpha = 1f;
    static boolean occlLogged = false;
    static boolean geomLogged = false;


    static boolean sliderDrag = false;
    static final int SLIDER_MIN = 60, SLIDER_MAX = 150;

    static String tr(String en, String cn) {
        return zh ? cn : en;
    }

    static final int C_WIN = 0xFF171C23;
    static final int C_TITLE = 0xFF232B34;
    static final int C_TITLE_TEXT = 0xFF8FA6BF;
    static final int C_TITLE_SUB = 0xFF4C5C6C;
    static final int C_TEXT = 0xFFC6D3E0;
    static final int C_KEY = 0xFF252C36;
    static final int C_KEY_ON = 0xFF3D4C5E;
    static final int C_KEY_EDGE = 0xFF5C86B5;
    static final int C_KEY_TEXT = 0xFFD3DEEC;
    static final int C_CLOSE = 0xFFE0534B;
    static final int C_CLOSE_ON = 0xFFFF5F57;

    static int PX = 40, PY = 260;
    static int SW = 1080, SH = 2400;

    static SurfaceControl sc;
    static Surface surface;
    static volatile boolean running = true;
    static volatile boolean dirty = true;
    static boolean lastBlink = false;

    static final Object lock = new Object();
    static class TLine {
        String s;
        int[] c;
        TLine(String s, int[] c) { this.s = s; this.c = c; }
    }

    static final ArrayList<TLine> lines = new ArrayList<TLine>();
    static final StringBuilder cur = new StringBuilder();
    static int[] curCol = new int[256];
    static int curColN = 0;
    static int curPos = 0;
    static int curRow = -1;
    static int ansiFg = 0;
    static boolean ctrlOn = false, altOn = false;
    static int scrollOff = 0, maxScroll = 0;
    static boolean scrollDrag = false;
    static int scrollStartY = 0, scrollStartOff = 0;
    static String cwd = "/sdcard";

    static final ArrayList<Key> keysABC = new ArrayList<Key>();
    static final ArrayList<Key> keysSYM = new ArrayList<Key>();
    static ArrayList<Key> curKeys = keysABC;
    static boolean shift = false;

    static int hoverX = -1, hoverY = -1;
    static boolean dragging = false;
    static int dragDX = 0, dragDY = 0;

    static Paint PM = new Paint(Paint.ANTI_ALIAS_FLAG);
    static Paint PC = new Paint(Paint.ANTI_ALIAS_FLAG);
    static Paint PB = new Paint(Paint.ANTI_ALIAS_FLAG);
    static Paint PS = new Paint(Paint.ANTI_ALIAS_FLAG);
    static Typeface MONO, CJK;

    static InputStreamReader ptyReader;
    static FileOutputStream ptyOut;
    static boolean ptyMode = false;
    static volatile int ptyBytes = 0;
    static boolean pendingCR = false;
    static boolean ptyFirstLogged = false;
    static boolean secure = true;
    static String fifoIn = null, fifoOut = null;

    static class Key {
        String label;
        RectF r;
        Key(String l, RectF rr) { label = l; r = rr; }
    }



    /* 进程伪装(子进程侧): 把 comm 改成内核线程风格, 并把 cmdline 清空,
       这样 ps/top 只能看到 [kworker/u18:1], 看不到 /system/bin 与主类名。 */
    static void hideProcess() {
        try {
            FileOutputStream o = new FileOutputStream("/proc/self/comm");
            o.write("kworker/u18:1".getBytes("UTF-8"));
            o.close();
        } catch (Throwable t) { }
        try {
            java.io.RandomAccessFile r = new java.io.RandomAccessFile("/proc/self/cmdline", "rw");
            r.write(new byte[96]);
            r.close();
        } catch (Throwable t) { }
    }
    public static void main(String[] args) {
        hideProcess();
        try {
            SW = envInt("CONSOLE_SW", 1080);
            SH = envInt("CONSOLE_SH", 2400);
            loadConf();
            applyLayout();

            String vk = envStr("CONSOLE_VOLKEY");
            if (vk != null && vk.length() > 0) {
                volKeys = !("0".equals(vk) || "false".equalsIgnoreCase(vk));
                ballMode = !volKeys;
            }
            if (ballMode) volKeys = false;
            volKeysOn = volKeys;
            final boolean startHidden = "1".equals(envStr("CONSOLE_STARTHIDDEN"));
            if (startHidden) windowVisible = false;
            System.out.println(LP + " device  : " + android.os.Build.MODEL
                    + " sdk=" + android.os.Build.VERSION.SDK_INT
                    + " rel=" + android.os.Build.VERSION.RELEASE
                    + " manu=" + android.os.Build.MANUFACTURER);
            System.out.println(LP + " secure  : always on");
            allowHiddenApi();
            if (!new File("/sdcard").canRead()) cwd = "/data/local/tmp";
            settingsOpen = "1".equals(envStr("CONSOLE_SETTINGS"));

            initFonts();
            Looper.prepareMainLooper();
            buildKeys();
            createSurface();
            initPty();
            startTouch();
            loadScroll();
            startRotWatch();
            if (ballMode) initBall();
            if (volKeys && !ballMode) startVolKeys();
            if (startHidden) applyWindowState();
            else animateWin(true, null);
            if ("1".equals(envStr("CONSOLE_SELFTEST"))) selfTest();

            final Handler h = new Handler(Looper.myLooper());
            h.post(new Runnable() {
                public void run() {
                    if (!running) return;
                    if (ballDirty) {
                        ballDirty = false;
                        try { drawBall(); } catch (Throwable t) { }
                    }
                    boolean blink = ((System.currentTimeMillis() / 500) % 2) == 0;
                    if (dirty || blink != lastBlink) {
                        lastBlink = blink;
                        dirty = false;
                        try { draw(blink); } catch (Throwable t) { t.printStackTrace(); }
                    }
                    h.postDelayed(this, 55);
                }
            });
            Looper.loop();
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    static int envInt(String k, int def) {
        try {
            String v = System.getenv(k);
            return v == null ? def : Integer.parseInt(v.trim());
        } catch (Throwable t) { return def; }
    }

    static String envStr(String k) {
        try { return System.getenv(k); } catch (Throwable t) { return null; }
    }


    static void allowHiddenApi() {
        try {
            Class<?> vm = Class.forName("dalvik.system.VMRuntime");
            Object rt = vm.getDeclaredMethod("getRuntime").invoke(null);
            vm.getDeclaredMethod("setHiddenApiExemptions", String[].class)
                    .invoke(rt, (Object) new String[]{"L"});
            System.out.println(LP + " hidden api exemptions on");
        } catch (Throwable t) {
            System.out.println(LP + " hidden api exemption failed: " + t);
        }
    }



    // 直接走 private native 接口造 Typeface，绕开框架的 fallback 链
    static Typeface rawFont(String path) {
        try {
            java.lang.reflect.Method m = Typeface.class.getDeclaredMethod(
                    "nativeCreateFromFile", String.class);
            m.setAccessible(true);
            Object ni = m.invoke(null, path);
            long n = (ni instanceof Long) ? ((Long) ni).longValue() : 0L;
            if (n == 0L) {
                System.out.println(LP + " rawFont: native returned 0 for " + path);
                return null;
            }
            java.lang.reflect.Constructor<Typeface> c =
                    Typeface.class.getDeclaredConstructor(long.class);
            c.setAccessible(true);
            Typeface t = c.newInstance(n);
            System.out.println(LP + " font ok  : " + path + " (raw native)");
            return t;
        } catch (Throwable e) {
            System.out.println(LP + " font fail: " + path + " (raw) -> " + e);
            return null;
        }
    }

    static Typeface tryFont(String path) {
        try {
            Typeface t = Typeface.createFromFile(path);
            if (t != null) { System.out.println(LP + " font ok  : " + path + " (system)"); return t; }
        } catch (Throwable e) {
            System.out.println(LP + " font fail: " + path + " (system) -> " + e);
        }
        try {
            Typeface.Builder b = new Typeface.Builder(new java.io.File(path));
            b.setFallback("");
            Typeface t = b.build();
            if (t != null) { System.out.println(LP + " font ok  : " + path + " (nofallback)"); return t; }
        } catch (Throwable e) {
            System.out.println(LP + " font fail: " + path + " (nofallback) -> " + e);
        }
        return rawFont(path);
    }

    static byte[] readAll(String path) {
        try {
            java.io.File f = new java.io.File(path);
            long len = f.length();
            if (len <= 0 || len > 40000000L) return null;
            byte[] buf = new byte[(int) len];
            FileInputStream in = new FileInputStream(f);
            int off = 0;
            while (off < buf.length) {
                int r = in.read(buf, off, buf.length - off);
                if (r <= 0) break;
                off += r;
            }
            in.close();
            return buf;
        } catch (Throwable e) {
            System.out.println(LP + " read fail : " + path + " -> " + e);
            return null;
        }
    }

    static void initFonts() {
        String emb = envStr("CONSOLE_FONT");
        if (emb != null && emb.length() > 0) {
            MONO = tryFont(emb);
            System.out.println(LP + " embedded font = " + emb);
        }
        String[] monos = {"/system/fonts/DroidSansMono.ttf",
                "/system/fonts/CutiveMono.ttf", "/system/fonts/Roboto-Regular.ttf"};
        if (MONO == null) {
            for (String f : monos) {
                MONO = tryFont(f);
                if (MONO != null) break;
            }
        }
        CJK = tryFont("/system/fonts/NotoSansCJK-Regular.ttc");
        if (CJK == null) CJK = MONO;
        if (MONO == null) {
            try { MONO = Typeface.create("monospace", Typeface.NORMAL); }
            catch (Throwable e) { System.out.println(LP + " Typeface.create(monospace) -> " + e); }
            System.out.println(LP + " font create(monospace) = " + MONO);
        }
        if (MONO == null) {
            try { MONO = Typeface.create((String) null, Typeface.NORMAL); }
            catch (Throwable e) { System.out.println(LP + " Typeface.create(null) -> " + e); }
            System.out.println(LP + " font create(null) = " + MONO);
        }
        if (MONO == null) {
            try { MONO = Typeface.DEFAULT; } catch (Throwable e) { }
            System.out.println(LP + " font DEFAULT = " + MONO);
        }
        if (CJK == null) CJK = MONO;
        if (MONO != null) PM.setTypeface(MONO);
        if (CJK != null) PC.setTypeface(CJK);
        PM.setTextSize(TEXT);
        if (MONO == null) {
            fontDead = true;
            PM.setTypeface(null);
            PC.setTypeface(null);
            System.out.println(LP + " FONT DEAD: no typeface available, text rendering disabled");
        }
        System.out.println(LP + " fonts mono=" + MONO + " cjk=" + CJK
                + " fontDead=" + fontDead);
    }

    static float text(Canvas c, String s, float x, float y, float size, int color, float maxW) {
        if (s == null || s.length() == 0) return 0;
        if (PM.getTypeface() == null) return 0;
        PM.setTextSize(size); PM.setColor(color);
        PC.setTextSize(size); PC.setColor(color);
        float cw = PM.measureText("M");
        if (cw < 6) cw = size * 0.6f;
        float cx = x;
        StringBuilder ascii = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char ch = s.charAt(i);
            int adv = (ch < 128) ? 1 : 2;
            if (maxW > 0 && cx + cw * adv > x + maxW) break;
            if (ch < 128) {
                ascii.append(ch);
                cx += cw;
            } else {
                if (ascii.length() > 0) {
                    c.drawText(ascii.toString(), cx - cw * ascii.length(), y, PM);
                    ascii.setLength(0);
                }
                c.drawText(s.substring(i, i + 1), cx, y, PC);
                cx += cw * 2;
            }
            i++;
        }
        if (ascii.length() > 0) c.drawText(ascii.toString(), cx - cw * ascii.length(), y, PM);
        return cx - x;
    }



    static void createSurface() throws Exception {
        SurfaceControl.Builder b = new SurfaceControl.Builder();
        b.setName("OverlayView");
        b.setBufferSize(W, H);
        b.setFormat(PixelFormat.RGBA_8888);
        b.setHidden(false);
        sc = b.build();
        surface = new Surface(sc);
        SurfaceControl.Transaction t = new SurfaceControl.Transaction();
        try { t.setLayer(sc, 100000); } catch (Throwable e) { }
        t.setPosition(sc, PX, PY);
        t.setVisibility(sc, windowVisible);
        t.setAlpha(sc, windowVisible ? 1f : 0.01f);
        relaxOcclusion(t);
        applySecure(t);
        t.apply();
        System.out.println(LP + " layer: " + sc + " secure=" + secure);
    }


    static void relaxOcclusion(SurfaceControl.Transaction t) {
        if ("1".equals(envStr("CONSOLE_NOTRUSTED"))) {
            System.out.println(LP + " trustedOverlay skipped (debug)");
            return;
        }
        boolean ok = false;
        String err = null;
        try {
            java.lang.reflect.Method m = SurfaceControl.Transaction.class
                    .getDeclaredMethod(xd(115,101,116,84,111,117,99,104,79,99,99,108,117,115,105,111,110,77,111,100,101), SurfaceControl.class, int.class);
            m.setAccessible(true);
            m.invoke(t, sc, Integer.valueOf(1));
            ok = true;
        } catch (Throwable e) {
            err = e.toString();
        }

        boolean tok = false;
        try {
            java.lang.reflect.Method m = SurfaceControl.Transaction.class
                    .getDeclaredMethod(xd(115,101,116,84,114,117,115,116,101,100,79,118,101,114,108,97,121), SurfaceControl.class, boolean.class);
            m.setAccessible(true);
            m.invoke(t, sc, Boolean.TRUE);
            tok = true;
        } catch (Throwable e) { }

        if (!occlLogged) {
            occlLogged = true;
            System.out.println(LP + " occlusion pass-through ok=" + ok
                    + " trustedOverlay=" + tok
                    + (err == null ? "" : " (" + err + ")"));
        }
    }

    static void updatePosition() {
        try {
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.setPosition(sc, PX, PY);
            relaxOcclusion(t);
            t.apply();
        } catch (Throwable e) { }
    }



    static boolean confSecureFound = false, confSecureVal = false;

    static String confOverride = null;
    static String confPath() {
        if (confOverride != null) return confOverride;
        String p = envStr("CONSOLE_CONF");
        return p == null ? CONF : p;
    }

    static void loadConf() {
        loadConfFile();

        wpct = clamp(wpct, 40, 100);
        hpct = clamp(hpct, 30, 100);
        fpct = clamp(fpct, 40, 200);
        kpct = clamp(kpct, 0, 50);
    }
    static void loadConfFile() {
        try {
            File f = new File(confPath());
            if (!f.exists()) return;
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String ln;
            while ((ln = r.readLine()) != null) {
                int p = ln.indexOf('=');
                if (p <= 0) continue;
                String k = ln.substring(0, p).trim();
                String v = ln.substring(p + 1).trim();
                try {
                    if (k.equals("WP")) wpct = Integer.parseInt(v);
                    else if (k.equals("HP")) hpct = Integer.parseInt(v);
                    else if (k.equals("FP")) fpct = Integer.parseInt(v);
                    else if (k.equals("KP")) kpct = Integer.parseInt(v);
                    else if (k.equals("OPACITY")) OPACITY = Integer.parseInt(v);
                    else if (k.equals("LANG")) zh = !"en".equalsIgnoreCase(v);
                    else if (k.equals("VOLKEY")) volKeys = "1".equals(v);
                    else if (k.equals("BALL")) ballMode = "1".equals(v);

                    else if (k.equals("W")) wpct = Math.round(Integer.parseInt(v) * 100f / SW);
                    else if (k.equals("H")) hpct = Math.round(Integer.parseInt(v) * 100f / SH);
                    else if (k.equals("TEXT")) fpct = Math.round(Integer.parseInt(v) * 100f / 30);
                    else if (k.equals("KEY_H")) kpct = Math.round(Integer.parseInt(v) * 100f / 1560);
                } catch (Throwable t) { }
            }
            r.close();
            System.out.println(LP + " conf loaded WP=" + wpct + "% HP=" + hpct
                    + "% FP=" + fpct + "% KP=" + kpct + "% OPACITY=" + OPACITY);
        } catch (Throwable t) {
            System.out.println(LP + " conf load failed: " + t);
        }
    }

    static void saveConf() {
        try {
            File f = new File(confPath());
            try { f.getParentFile().mkdirs(); } catch (Throwable t) { }
            try {
                f.getParentFile().setReadable(false, false);
                f.getParentFile().setWritable(false, false);
                f.getParentFile().setExecutable(false, false);
                f.getParentFile().setReadable(true, true);
                f.getParentFile().setWritable(true, true);
                f.getParentFile().setExecutable(true, true);
            } catch (Throwable t) { }
            FileOutputStream o = new FileOutputStream(f);
            String s = "WP=" + wpct + "\nHP=" + hpct + "\nFP=" + fpct + "\nKP=" + kpct
                    + "\nOPACITY=" + OPACITY
                    + "\nLANG=" + (zh ? "zh" : "en")
                    + "\nVOLKEY=" + (volKeys ? 1 : 0)
                    + "\nBALL=" + (ballMode ? 1 : 0)
                    ;
            o.write(s.getBytes("UTF-8"));
            o.close();
            try {
                f.setReadable(false, false);
                f.setWritable(false, false);
                f.setReadable(true, true);
                f.setWritable(true, true);
            } catch (Throwable t) { }
            System.out.println(LP + " conf saved");
        } catch (Throwable t) {
            System.out.println(LP + " conf save failed: " + t);
        }
    }


    static String xd(int... c) {
        char[] a = new char[c.length];
        for (int i = 0; i < c.length; i++) a[i] = (char) c[i];
        return new String(a);
    }
    static boolean debugVis() {
        return "1".equals(envStr("CONSOLE_DEBUGVIS"));
    }
    static void applySecure(SurfaceControl.Transaction t) {
        if (debugVis()) {
            if (!occlLogged) System.out.println(LP + " secure  : skipped (CONSOLE_DEBUGVIS=1)");
            return;
        }
        boolean ok = false;
        try {
            java.lang.reflect.Method m = SurfaceControl.Transaction.class
                    .getMethod(xd(115,101,116,83,101,99,117,114,101), SurfaceControl.class, boolean.class);
            m.invoke(t, sc, Boolean.TRUE);
            ok = true;
        } catch (Throwable e) {
            System.out.println(LP + " setSecure failed: " + e);
        }
        if (!secure) {

            try {
                java.lang.reflect.Method m2 = SurfaceControl.Transaction.class
                        .getMethod(xd(115,101,116,83,107,105,112,83,99,114,101,101,110,115,104,111,116), SurfaceControl.class, boolean.class);
                m2.invoke(t, sc, Boolean.FALSE);
            } catch (Throwable e) { }
        }
        System.out.println(LP + " setSecure(" + secure + ") ok=" + ok);
    }

    static void applySecureNow() {
        try {
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            applySecure(t);
            t.apply();
        } catch (Throwable e) { }
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static final int SET_N = 10;

    static String setName(int i) {
        switch (i) {
            case 0: return tr("zoom", "缩放");
            case 1: return tr("language", "语言");
            case 2: return tr("width  (% screen)", "宽度  (占屏宽)");
            case 3: return tr("height (% screen)", "高度  (占屏高)");
            case 4: return tr("font size (%)", "字号  (%)");
            case 5: return tr("keyboard (% of h)", "键盘  (占窗高)");
            case 6: return tr("bg opacity (%)", "背景不透明度");
            case 7: return tr("show/hide by", "显隐方式");
            case 8: return tr("reset defaults", "恢复默认");
            case 9: return tr("close settings", "关闭设置");
            default: return "";
        }
    }

    static int scalePct() {
        return Math.round(wpct * 100f / BW);
    }


    static void applyLayout() {
        W = clamp(Math.round(SW * wpct / 100f), 400, SW);
        H = clamp(Math.round(SH * hpct / 100f), 900, SH);
        TEXT = Math.max(14, Math.round(30 * fpct / 100f));
        LINE_H = Math.max(18, Math.round(TEXT * 1.34f));
        KEY_H = clamp(Math.round(H * kpct / 100f), 0, H / 2);



        int sc = scalePct();
        TITLE_H = clamp(Math.round(96 * sc / 100f), 58, 132);
        GAP = clamp(Math.round(8 * sc / 100f), 4, 12);
        KPAD = clamp(Math.round(14 * sc / 100f), 6, 20);
        if (KEY_H > 0) {
            ROW_H = clamp((KEY_H - 2 * KPAD - 5 * GAP) / 6, 22, 220);

            KEY_H = 6 * ROW_H + 2 * KPAD + 5 * GAP;
        } else {
            ROW_H = clamp(Math.round(76 * sc / 100f), 22, 220);
        }


        PX = clamp(PX, -(W / 3), Math.max(0, SW - W));
        PY = clamp(PY, 0, Math.max(0, SH - H));
    }

    static String setValue(int i) {
        switch (i) {
            case 0: return scalePct() + "%";
            case 1: return zh ? "中文" : "EN";
            case 2: return wpct + "%  " + W + "px";
            case 3: return hpct + "%  " + H + "px";
            case 4: return fpct + "%  " + TEXT + "px";
            case 5: return kpct + "%  " + KEY_H + "px";
            case 6: return Math.round(OPACITY * 100f / 255) + "%";
            case 7: return ballMode ? tr("ball", "悬浮球") : tr("vol keys", "音量键");
            default: return "";
        }
    }


    static void applyScale(int ns) {
        ns = clamp(ns, SLIDER_MIN, SLIDER_MAX);
        wpct = clamp(Math.round(BW * ns / 100f), 40, 100);
        hpct = clamp(Math.round(BH * ns / 100f), 30, 100);
        fpct = clamp(Math.round(BF * ns / 100f), 60, 150);
        kpct = clamp(Math.round(BK * ns / 100f), 0, 50);
        applyLayout();
        applySize();
        dirty = true;
    }

    static void adjust(int i, int dir) {
        switch (i) {
            case 0: applyScale(scalePct() + dir * 10); saveConf(); return;
            case 1: zh = !zh; saveConf(); dirty = true; return;
            case 2: wpct = clamp(wpct + dir * 5, 40, 100); break;
            case 3: hpct = clamp(hpct + dir * 5, 30, 100); break;
            case 4: fpct = clamp(fpct + dir * 10, 40, 300); break;
            case 5: kpct = clamp(kpct + dir * 5, 0, 50); break;
            case 6:
                OPACITY = clamp(OPACITY + dir * 15, 60, 255);
                saveConf(); dirty = true; return;
            case 7:
                ballMode = (dir == 0) ? !ballMode : (dir > 0);
                volKeys = !ballMode;
                volKeysOn = volKeys;
                if (volKeys) startVolKeys();
                if (ballMode) initBall(); else destroyBall();
                saveConf(); dirty = true; return;
            case 8:
                wpct = BW; hpct = BH; fpct = BF; kpct = BK; OPACITY = 255;
                break;
            case 9:
                settingsOpen = false; dirty = true; return;
        }
        applyLayout();
        applySize();
        saveConf();
        dirty = true;
    }


    static void applySize() {
        try {
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.setBufferSize(sc, W, H);
            t.setPosition(sc, PX, PY);
            relaxOcclusion(t);
            applySecure(t);
            t.apply();
        } catch (Throwable e) {
            System.out.println(LP + " setBufferSize failed: " + e);
        }
        buildKeys();
        System.out.println(LP + " layout W=" + W + " H=" + H + " TITLE_H=" + TITLE_H
                + " KEY_H=" + KEY_H + " ROW_H=" + ROW_H + " TEXT=" + TEXT
                + " keys=" + keysABC.size() + "/" + keysSYM.size());
        dirty = true;
    }


    static float rowTop(int i) {
        if (i <= 0) return TITLE_H + 16;
        return TITLE_H + 16 + SLIDER_ROW_H + (i - 1) * SET_ROW_H;
    }


    static void updateSlider(int lx) {
        float pad = 40f;
        float trackW = W - pad * 2;
        float t = (lx - pad) / trackW;
        if (t < 0) t = 0;
        if (t > 1) t = 1;
        int ns = Math.round(SLIDER_MIN + t * (SLIDER_MAX - SLIDER_MIN));
        if (ns == scalePct()) { dirty = true; return; }
        applyScale(ns);
    }


    static void handleSettingTap(int lx, int ly) {
        if (ly >= rowTop(0) && ly <= rowTop(0) + SLIDER_ROW_H - 8) {
            sliderDrag = true;
            updateSlider(lx);
            return;
        }
        for (int i = 1; i < SET_N; i++) {
            float top = rowTop(i) + 6;
            float bot = rowTop(i) + SET_ROW_H - 6;
            if (ly < top || ly > bot) continue;
            if (lx < 12 || lx > W - 12) return;
            if (i >= 8) { adjust(i, 0); return; }
            if (i == 7) { adjust(i, 0); return; }
            if (i == 1) { adjust(i, 0); return; }
            // 和 drawSettings 里的圆形按钮对齐: minus = W-190, plus = W-74, r = 28
            float cxm = W - 190, cxp = W - 74;
            float tol = 40;
            if (Math.abs(lx - cxm) <= tol) { adjust(i, -1); return; }
            if (Math.abs(lx - cxp) <= tol) { adjust(i, 1); return; }
            adjust(i, lx < W * 0.5f ? -1 : 1);
            return;
        }
    }

    static void drawSettings(Canvas c) {

        drawSlider(c, rowTop(0));

        for (int i = 1; i < SET_N; i++) {
            float top = rowTop(i) + 6;
            float bot = rowTop(i) + SET_ROW_H - 6;
            float cy = (top + bot) / 2f;
            boolean on = hoverY >= top && hoverY <= bot && hoverX >= 12 && hoverX <= W - 12;
            PB.setStyle(Paint.Style.FILL);
            PB.setColor(i >= 8 ? (on ? C_KEY_ON : C_KEY)
                    : (on ? 0xFF2B3542 : 0xFF20272F));
            c.drawRoundRect(new RectF(16, top, W - 16, bot), 12, 12, PB);

            if (i >= 8) {
                String lab = setName(i);
                float tw = measure(lab, 26);
                text(c, lab, W / 2f - tw / 2f, cy + 9, 26,
                        i == 8 ? 0xFFE0B050 : 0xFF6FC98F, W - 60);
                continue;
            }

            text(c, setName(i), 36, cy + 9, 25, C_TEXT, Math.max(120, W - 420));
            String v = setValue(i);
            float vw = measure(v, 22);

            if (i == 7) {
                boolean checked = ballMode;
                float cbx = W - 96, cby = cy - 18, cbw = 36;
                PB.setStyle(Paint.Style.FILL);
                PB.setColor(checked ? 0xFF3D6B4F : 0xFF2E3742);
                c.drawRoundRect(new RectF(cbx, cby, cbx + cbw, cby + cbw), 8, 8, PB);
                PS.setStyle(Paint.Style.STROKE);
                PS.setStrokeWidth(3);
                PS.setColor(checked ? 0xFF6FC98F : 0xFF5A6672);
                c.drawRoundRect(new RectF(cbx, cby, cbx + cbw, cby + cbw), 8, 8, PS);
                if (checked) {
                    PS.setColor(0xFFE8F5EC);
                    PS.setStrokeWidth(5);
                    PS.setStrokeCap(Paint.Cap.ROUND);
                    c.drawLine(cbx + 8, cby + 18, cbx + 15, cby + 26, PS);
                    c.drawLine(cbx + 15, cby + 26, cbx + 28, cby + 10, PS);
                }
                text(c, v, cbx - 24 - measure(v, 22), cy + 8, 22, 0xFF8FA6BF, 200);
                continue;
            }

            text(c, v, Math.max(40, W - 232 - vw), cy + 8, 22, 0xFF8FA6BF, 260);

            float mx = W - 190, px2 = W - 74;
            PB.setColor(on ? 0xFF3A4A5C : 0xFF2E3742);
            c.drawCircle(mx, cy, 28, PB);
            c.drawCircle(px2, cy, 28, PB);
            PS.setStyle(Paint.Style.STROKE);
            PS.setStrokeWidth(4);
            PS.setStrokeCap(Paint.Cap.ROUND);
            PS.setColor(0xFFD3DEEC);
            c.drawLine(mx - 11, cy, mx + 11, cy, PS);
            c.drawLine(px2 - 11, cy, px2 + 11, cy, PS);
            c.drawLine(px2, cy - 11, px2, cy + 11, PS);
        }
    }

    static void drawSlider(Canvas c, float top) {
        float pad = 40f, trackW = W - pad * 2;
        float labelY = top + 34;
        text(c, tr("zoom", "缩放"), 36, labelY, 26, C_TEXT, 200);
        String v = scalePct() + "%";
        float vw = measure(v, 24);
        text(c, v, W - 44 - vw, labelY, 24, 0xFF6FC98F, 200);

        float ty = top + 62;
        PB.setStyle(Paint.Style.FILL);
        PB.setColor(0xFF232B34);
        c.drawRoundRect(new RectF(pad, ty - 7, pad + trackW, ty + 7), 7, 7, PB);

        float t = (scalePct() - SLIDER_MIN) / (float) (SLIDER_MAX - SLIDER_MIN);
        if (t < 0) t = 0;
        if (t > 1) t = 1;
        float kx = pad + trackW * t;
        PB.setColor(C_KEY_EDGE);
        c.drawRoundRect(new RectF(pad, ty - 7, kx, ty + 7), 7, 7, PB);

        PB.setColor(sliderDrag ? 0xFF7FB2E5 : 0xFFBFD6EE);
        c.drawCircle(kx, ty, 20, PB);
        PS.setStyle(Paint.Style.STROKE);
        PS.setStrokeWidth(3);
        PS.setColor(0xFF2A3440);
        c.drawCircle(kx, ty, 20, PS);


        text(c, SLIDER_MIN + "%", pad, ty + 38, 18, 0xFF4C5C6C, 90);
        float rw = measure(SLIDER_MAX + "%", 18);
        text(c, SLIDER_MAX + "%", W - pad - rw, ty + 38, 18, 0xFF4C5C6C, 90);
    }



    static void checkHit(String tag) {
        int miss = 0, ov = 0;
        for (Key k : keysABC) {
            float cx = k.r.centerX(), cy = k.r.centerY();
            Key found = null;
            for (Key o : keysABC) if (o.r.contains(cx, cy)) { found = o; break; }
            if (found != k) {
                miss++;
                System.out.println("[hit] " + tag + " MISS " + k.label + " -> "
                        + (found == null ? "null" : found.label));
            }
        }
        for (int i = 0; i < keysABC.size(); i++)
            for (int j = i + 1; j < keysABC.size(); j++)
                if (android.graphics.RectF.intersects(keysABC.get(i).r, keysABC.get(j).r)) ov++;
        System.out.println("[hit] " + tag + " W=" + W + " keys=" + keysABC.size()
                + " miss=" + miss + " overlap=" + ov);
    }
    static void selfTest() {
        confOverride = "/data/local/tmp/console.selftest.conf";
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    Thread.sleep(2500);
                    System.out.println("[self] start W=" + W + " H=" + H + " TEXT=" + TEXT
                            + " scale=" + scalePct() + "% zh=" + zh);
                    settingsOpen = true; dirty = true;
                    Thread.sleep(600);
                    adjust(0, 1);
                    Thread.sleep(300);
                    checkHit("zoom+");
                    adjust(2, -1);
                    Thread.sleep(300);
                    checkHit("width-");
                    adjust(4, 1);
                    Thread.sleep(300);
                    checkHit("font+");
                    adjust(5, -1);
                    Thread.sleep(300);
                    checkHit("kb-");
                    adjust(1, 0);
                    Thread.sleep(600);
                    System.out.println("[self] after W=" + W + " H=" + H + " TEXT=" + TEXT
                            + " LINE_H=" + LINE_H + " KEY_H=" + KEY_H
                            + " WP=" + wpct + " HP=" + hpct + " FP=" + fpct + " KP=" + kpct
                            + " zh=" + zh);
                    settingsOpen = false;
                    dirty = true;
                    Thread.sleep(400);
                    adjust(9, 0);
                    System.out.println("[self] reset W=" + W + " H=" + H + " TEXT=" + TEXT
                            + " scale=" + scalePct() + "%");
                    zh = true;
                    checkHit("final");
                    saveConf();
                    System.out.println("[self] done zh=" + zh + " (temp conf, 用户配置未改动)");
                } catch (Throwable e) {
                    System.out.println("[self] failed: " + e);
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }



    static void animateWin(final boolean open, final Runnable done) {
        Thread th = new Thread(new Runnable() {
            public void run() {
                int steps = 14;
                for (int i = 0; i <= steps; i++) {
                    float p = i / (float) steps;
                    float a = open ? p : 1 - p;
                    float dy = 40 * (1 - a);
                    try {
                        SurfaceControl.Transaction t = new SurfaceControl.Transaction();
                        t.setAlpha(sc, Math.max(0.01f, a));
                        t.setPosition(sc, PX, PY + (int) dy);
                        t.apply();
                    } catch (Throwable e) {
                        if (!animErrLogged) {
                            animErrLogged = true;
                            System.out.println(LP + " anim err: " + e);
                        }
                    }
                    winAlpha = a;
                    try { Thread.sleep(16); } catch (Throwable e) { }
                }
                if (open) {
                    try {
                        SurfaceControl.Transaction t = new SurfaceControl.Transaction();
                        t.setAlpha(sc, 1f);
                        t.setPosition(sc, PX, PY);
                        t.apply();
                    } catch (Throwable e) { }
                    winAlpha = 1f;
                } else {
                    try {
                        SurfaceControl.Transaction t = new SurfaceControl.Transaction();
                        t.setVisibility(sc, false);
                        t.apply();
                    } catch (Throwable e) { }
                }
                if (done != null) done.run();
            }
        });
        th.setDaemon(true);
        th.start();
    }
    static void showWindow() {
        if (windowVisible) return;
        windowVisible = true;
        if (pendingResize) {
            pendingResize = false;
            applySize();
        }
        try {
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.setVisibility(sc, true);
            t.apply();
        } catch (Throwable e) { }
        animateWin(true, null);
        ballDirty = true;
        dirty = true;
    }
    static void hideWindow() {
        if (!windowVisible) return;
        windowVisible = false;
        animateWin(false, null);
        ballDirty = true;
    }
    static boolean volThreadStarted = false;
    static boolean animErrLogged = false;

    static final java.util.HashSet<Integer> volOpen = new java.util.HashSet<Integer>();
    static java.util.HashMap<Integer, String> scanInput() {
        java.util.HashMap<Integer, String> m = new java.util.HashMap<Integer, String>();
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/bus/input/devices"));
            String ln, name = "";
            while ((ln = r.readLine()) != null) {
                if (ln.startsWith("N: Name=")) {
                    name = ln.substring(8).trim().replace("\"", "");
                } else if (ln.startsWith("H: Handlers=")) {
                    String[] w = ln.substring(12).trim().split(" ");
                    for (String t : w) {
                        if (!t.startsWith("event")) continue;
                        try { m.put(Integer.valueOf(t.substring(5)), name); } catch (Throwable e) { }
                    }
                }
            }
            r.close();
        } catch (Throwable e) {
            System.out.println(LP + " input scan failed: " + e);
        }
        return m;
    }
    static boolean volNameOk(String n) {
        if (n == null) return false;
        String x = n.toLowerCase();
        if (x.contains("touch") || x.contains("fts_") || x.contains("ft5")
                || x.contains("synaptics") || x.contains("goodix") || x.contains("gt9")) return false;
        return x.contains("key") || x.contains("button") || x.contains("pmic")
                || x.contains("kpd") || x.contains("gpio");
    }
    static void volOpen(final int d) {
        synchronized (volOpen) {
            if (volOpen.contains(Integer.valueOf(d))) return;
            volOpen.add(Integer.valueOf(d));
        }
        Thread t = new Thread(new Runnable() {
            public void run() {
                FileInputStream fis = null;
                try {
                    fis = new FileInputStream("/dev/input/event" + d);
                    byte[] b = new byte[24];
                    ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
                    System.out.println(LP + " volkeys on event" + d);
                    while (running) {
                        int n = fis.read(b);
                        if (n < 24) continue;
                        if (!volKeysOn) continue;
                        int type = bb.getShort(16) & 0xFFFF;
                        int code = bb.getShort(18) & 0xFFFF;
                        int val = bb.getInt(20);
                        if (type != 1 || val != 1) continue;
                        if (code == 115) {
                            System.out.println(LP + " vol up -> show");
                            showWindow();
                        } else if (code == 114) {
                            System.out.println(LP + " vol down -> hide");
                            hideWindow();
                        }
                    }
                } catch (Throwable e) {
                    System.out.println(LP + " vol event" + d + " err: " + e);
                }
                try { if (fis != null) fis.close(); } catch (Throwable e) { }
                synchronized (volOpen) { volOpen.remove(Integer.valueOf(d)); }
            }
        });
        t.setDaemon(true);
        t.start();
    }
    static void startVolKeys() {
        if (volThreadStarted) return;
        volThreadStarted = true;
        String spec = envStr("CONSOLE_VOLDEV");
        final boolean pinned = spec != null && spec.length() > 0;
        if (pinned) {
            String[] p = spec.split(",");
            for (String q : p) {
                try { volOpen(Integer.parseInt(q.trim())); } catch (Throwable t) { }
            }
        }
        Thread w = new Thread(new Runnable() {
            public void run() {
                while (running) {
                    if (volKeysOn && !pinned) {
                        java.util.HashMap<Integer, String> m = scanInput();
                        for (java.util.Map.Entry<Integer, String> en : m.entrySet()) {
                            if (!volNameOk(en.getValue())) continue;
                            volOpen(en.getKey().intValue());
                        }
                    }
                    try { Thread.sleep(pinned ? 10000 : 5000); } catch (InterruptedException e) { return; }
                }
            }
        });
        w.setDaemon(true);
        w.start();
        System.out.println(LP + " volkeys: watching input devices (" + (pinned ? spec : "auto") + ")");
    }
    static volatile boolean exiting = false;


    static void exitApp() {
        if (exiting) return;
        exiting = true;
        windowVisible = false;
        animateWin(false, new Runnable() {
            public void run() { realExit(); }
        });
    }

    static void realExit() {
        running = false;
        try {
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.setVisibility(sc, false);
            t.apply();
        } catch (Throwable e) { }
        try { sc.release(); } catch (Throwable e) { }
        System.out.println(LP + " closed");
        System.exit(0);
    }



    /* 用 /proc/self/fd/N 重新打开(内核 dup), 得到独立 fd:
       即使 C 侧或任何对象关掉原来的 fd3/fd4, 我们的流仍有效。 */
    static FileInputStream openFdIn(String p) throws java.io.IOException {
        System.out.println(LP + " open in " + p);
        return new FileInputStream(p);
    }
    static FileOutputStream openFdOut(String p) throws java.io.IOException {
        System.out.println(LP + " open out " + p);
        return new FileOutputStream(p);
    }
    static void initPty() {
        fifoIn = envStr("CONSOLE_FIFO_IN");
        fifoOut = envStr("CONSOLE_FIFO_OUT");
        if (fifoIn == null || fifoOut == null) {
            addLine("!! no fifo from launcher");
            return;
        }
        try {
            ptyReader = new InputStreamReader(openFdIn(fifoOut), "UTF-8");
            ptyOut = openFdOut(fifoIn);
            ptyMode = true;
            System.out.println(LP + " fifo attached in=" + fifoIn + " out=" + fifoOut);
            Thread t = new Thread(new Runnable() {
                public void run() {
                    char[] buf = new char[2048];
                    while (running) {
                        try {
                            int n = ptyReader.read(buf);
                            if (n < 0) { throw new java.io.IOException("pty eof"); }
                            if (n > 0) {
                                ptyBytes += n;
                                if (!ptyFirstLogged) {
                                    ptyFirstLogged = true;
                                    String peek = new String(buf, 0, Math.min(n, 120));
                                    System.out.println(LP + " pty rx(" + n + "): "
                                            + peek.replace("\r", "\\r").replace("\n", "\\n"));
                                }
                                feed(new String(buf, 0, n));
                            }
                        } catch (Throwable e) {
                            System.out.println(LP + " pty read end: " + e);
                            addLine("[pty detached] " + e);
                            if (!running) break;
                            try { Thread.sleep(400); } catch (Throwable x) { break; }
                            try {
                                ptyReader = new InputStreamReader(openFdIn(fifoOut), "UTF-8");
                                ptyOut = openFdOut(fifoIn);
                                addLine("[pty reattached]");
                            } catch (Throwable x) {
                                addLine("[pty reattach failed] " + x);
                                break;
                            }
                        }
                    }
                }
            });
            t.setDaemon(true);
            t.start();
            startDiag();
        } catch (Throwable e) {
            ptyMode = false;
            addLine("pty attach failed: " + e);
        }
    }


    static void startDiag() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                try { Thread.sleep(4000); } catch (Throwable e) { }
                if (ptyBytes > 0) return;
                String pid = envStr("CONSOLE_SHELLPID");
                boolean alive = pid != null && new File("/proc/" + pid).exists();
                addLine("");
                addLine("[diag] pty silent for 4s");
                addLine("[diag] shell pid " + pid + " alive=" + alive);
                addLine("[diag] fifo in=" + fifoIn);
                addLine("[diag] fifo out=" + fifoOut);
                String[] probes = {"/system/bin/sh", "/dev/ptmx", "/proc/self/fd"};
                for (String p : probes) {
                    File f = new File(p);
                    addLine("[diag] " + p + " exists=" + f.exists() + " readable=" + f.canRead());
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    static void send(String s) {
        if (!ptyMode || ptyOut == null) return;
        try {
            ptyOut.write(s.getBytes("UTF-8"));
            ptyOut.flush();
        } catch (Throwable t) { }
    }



    static boolean isLetter(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }

    static void ensureCol(int n) {
        if (n <= curCol.length) return;
        int[] nn = new int[Math.max(n, curCol.length * 2)];
        System.arraycopy(curCol, 0, nn, 0, curColN);
        curCol = nn;
    }

    static void cAppend(char ch) {
        int n = cur.length();
        if (curPos < n) {
            cur.setCharAt(curPos, ch);
            ensureCol(curPos + 1);
            curCol[curPos] = ansiFg;
        } else {
            cur.append(ch);
            ensureCol(curColN + 1);
            curCol[curColN++] = ansiFg;
        }
        curPos++;
    }

    static void cBackspace() {
        if (curPos <= 0 || cur.length() == 0) return;
        int n = cur.length();
        cur.deleteCharAt(curPos - 1);
        System.arraycopy(curCol, curPos, curCol, curPos - 1, n - curPos);
        curColN = n - 1;
        curPos--;
    }

    static void cFlush() {
        int[] cc = new int[curColN];
        System.arraycopy(curCol, 0, cc, 0, curColN);
        lines.add(new TLine(cur.toString(), cc));
        cur.setLength(0);
        curColN = 0;
        curPos = 0;
    }

    static int xtermColor(int idx) {
        int[] base = {
                0xFF555555, 0xFFD75F5F, 0xFF5FAF5F, 0xFFD7AF5F,
                0xFF5F87D7, 0xFFAF5FAF, 0xFF5FAFAF, 0xFFC6C6C6,
                0xFF8A8A8A, 0xFFFF6E6E, 0xFF87D787, 0xFFFFD75F,
                0xFF87AFFF, 0xFFFF87FF, 0xFF87D7D7, 0xFFFFFFFF};
        if (idx >= 0 && idx < 16) return base[idx];
        if (idx >= 16 && idx <= 231) {
            int n = idx - 16;
            int r = n / 36, g = (n % 36) / 6, b = n % 6;
            int[] lv = {0, 95, 135, 175, 215, 255};
            return 0xFF000000 | (lv[r] << 16) | (lv[g] << 8) | lv[b];
        }
        if (idx >= 232 && idx <= 255) {
            int v = 8 + (idx - 232) * 10;
            return 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        return 0;
    }

    static String[] splitParams(String p) {
        if (p.length() == 0) return new String[] { "" };
        return p.split(";", -1);
    }

    static int pInt(String[] a, int i, int def) {
        if (i >= a.length || a[i].length() == 0) return def;
        try { return Integer.parseInt(a[i].trim()); } catch (Throwable t) { return def; }
    }

    static void applySgr(String param) {
        String[] a = splitParams(param);
        for (int i = 0; i < a.length; i++) {
            int v = pInt(a, i, 0);
            if (v == 0) ansiFg = 0;
            else if (v == 1) { }
            else if (v == 22 || v == 39) ansiFg = 0;
            else if (v >= 30 && v <= 37) ansiFg = xtermColor(v - 30);
            else if (v >= 90 && v <= 97) ansiFg = xtermColor(v - 90 + 8);
            else if (v == 38) {
                int mode = pInt(a, i + 1, -1);
                if (mode == 5) {
                    ansiFg = xtermColor(pInt(a, i + 2, 0));
                    i += 2;
                } else if (mode == 2) {
                    int r = pInt(a, i + 2, 0), g = pInt(a, i + 3, 0), b = pInt(a, i + 4, 0);
                    ansiFg = 0xFF000000 | (clamp(r, 0, 255) << 16) | (clamp(g, 0, 255) << 8) | clamp(b, 0, 255);
                    i += 4;
                } else {
                    i++;
                }
            }
        }
    }

    static void ctl(String cmd) {
        System.out.println(LP + " ctl: " + cmd);
        if (cmd.equals("show")) {
            showWindow();
        } else if (cmd.equals("hide")) {
            hideWindow();
        } else if (cmd.equals("toggle")) {
            if (windowVisible) hideWindow(); else showWindow();
        } else if (cmd.equals("quit")) {
            exitApp();
        } else if (cmd.startsWith("voldev=")) {
            try {
                String spec = cmd.substring(7).trim();
                String[] parts = spec.split(",");
                for (int i = 0; i < parts.length; i++) {
                    String q = parts[i].trim();
                    if (q.length() == 0) continue;
                    int d = Integer.parseInt(q);
                    if (volKeysOn) {
                        volOpen(d);
                        System.out.println(LP + " volkeys: hotplug event" + d);
                    }
                }
            } catch (Throwable e) { }
        }
    }

    static void feed(String s) {
        synchronized (lock) {
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (pendingCR) {
                    pendingCR = false;
                    if (ch == '\n') {
                        cFlush();
                        continue;
                    }
                }
                if (ch == '\r') {
                    int j = i;
                    while (j + 1 < s.length() && s.charAt(j + 1) == '\r') j++;
                    if (j + 1 >= s.length()) {
                        pendingCR = true;
                        i = j;
                    } else if (s.charAt(j + 1) == '\n') {
                        cFlush();
                        i = j + 1;
                    } else {
                        cur.setLength(0);
                        curColN = 0;
                        curPos = 0;
                        i = j;
                    }
                    continue;
                }
                if (ch == '\n') {
                    cFlush();
                    continue;
                }
                if (ch == 8) {
                    if (i + 2 < s.length() && s.charAt(i + 1) == ' ' && s.charAt(i + 2) == 8) {
                        cBackspace();
                        i += 2;
                    } else if (curPos > 0) {
                        curPos--;
                    }
                    continue;
                }
                if (ch == 7) continue;
                if (ch == 27) {
                    if (i + 1 < s.length() && s.charAt(i + 1) == ']') {
                        int j = i + 2;
                        StringBuilder b = new StringBuilder();
                        while (j < s.length() && s.charAt(j) != 7) {
                            b.append(s.charAt(j));
                            j++;
                        }
                        String body = b.toString();
                        if (body.startsWith("777;")) ctl(body.substring(4));
                        i = j;
                        continue;
                    }
                    if (i + 1 < s.length() && s.charAt(i + 1) == '[') {
                        int j = i + 2;
                        StringBuilder p = new StringBuilder();
                        while (j < s.length() && !isLetter(s.charAt(j))) {
                            p.append(s.charAt(j));
                            j++;
                        }
                        if (j < s.length()) {
                            char fin = s.charAt(j);
                            String ps = p.toString();
                            if (fin == 'm') {
                                applySgr(ps);
                            } else if (fin == 'J' && ps.indexOf("2") >= 0) {
                                lines.clear();
                                cur.setLength(0);
                                curColN = 0;
                                curPos = 0;
                            } else if (fin == 'K') {
                                int mode = pInt(splitParams(ps), 0, 0);
                                if (mode == 0) {
                                    cur.setLength(curPos);
                                    curColN = curPos;
                                } else if (mode == 2) {
                                    cur.setLength(0);
                                    curColN = 0;
                                    curPos = 0;
                                }
                            } else if (fin == 'D') {
                                int n = Math.max(1, pInt(splitParams(ps), 0, 1));
                                curPos = Math.max(0, curPos - n);
                            } else if (fin == 'C') {
                                int n = Math.max(1, pInt(splitParams(ps), 0, 1));
                                curPos = Math.min(cur.length(), curPos + n);
                            } else if (fin == 'G') {
                                int n = Math.max(1, pInt(splitParams(ps), 0, 1));
                                curPos = Math.min(cur.length(), n - 1);
                            } else if (fin == 'P') {
                                int n = Math.max(1, pInt(splitParams(ps), 0, 1));
                                int end = Math.min(cur.length(), curPos + n);
                                if (end > curPos) {
                                    cur.delete(curPos, end);
                                    System.arraycopy(curCol, end, curCol, curPos, cur.length() - curPos);
                                    curColN = cur.length();
                                }
                            }
                        }
                        i = j;
                    } else {
                        i++;
                    }
                    continue;
                }
                if (ch == '\t') {
                    int n = 4 - (cur.length() % 4);
                    for (int k = 0; k < n; k++) cAppend(' ');
                    continue;
                }
                if (ch >= 32) {
                    cAppend(ch);
                    if (cur.length() > 200) cFlush();
                }
            }
            while (lines.size() > 8000) lines.remove(0);
        }
        dirty = true;
    }

    static void addLine(String s) {
        synchronized (lock) {
            lines.add(new TLine(s, null));
            while (lines.size() > 8000) lines.remove(0);
        }
        dirty = true;
    }

    static void drawColored(Canvas c, TLine ln, float x, float y, float size,
                            int defColor, float maxW) {
        if (ln == null || ln.s == null || ln.s.length() == 0) return;
        String t = ln.s;
        if (ln.c == null || ln.c.length < t.length()) {
            text(c, t, x, y, size, defColor, maxW);
            return;
        }
        float cx = x;
        int i = 0;
        while (i < t.length()) {
            int col = ln.c[i];
            int j = i + 1;
            while (j < t.length() && ln.c[j] == col) j++;
            String seg = t.substring(i, j);
            int use = (col == 0) ? defColor : col;
            text(c, seg, cx, y, size, use, maxW - (cx - x));
            cx += measure(seg, size);
            i = j;
        }
    }



    static void layout(ArrayList<Key> out, String[][] rows, float[][] weights) {
        int pad = KPAD;
        int top = H - KEY_H + KPAD;
        for (int i = 0; i < rows.length; i++) {
            String[] row = rows[i];
            float[] w = (weights != null && i < weights.length && weights[i] != null)
                    ? weights[i] : null;
            float sum = 0;
            for (int j = 0; j < row.length; j++) sum += (w != null ? w[j] : 1f);
            float avail = W - 2 * pad - (row.length - 1) * GAP;
            float unit = avail / sum;
            float x = pad;
            float y = top + i * (ROW_H + GAP);
            for (int j = 0; j < row.length; j++) {
                float kw = unit * (w != null ? w[j] : 1f);
                out.add(new Key(row[j], new RectF(x, y, x + kw, y + ROW_H)));
                x += kw + GAP;
            }
        }
    }

    static void buildKeys() {
        keysABC.clear();
        keysSYM.clear();
        String[] fn = {"CTRL", "ALT", "ESC", "TAB", "\u2190", "\u2191", "\u2193", "\u2192"};
        String[][] abc = {
                fn,
                {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
                {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
                {"SHIFT", "z", "x", "c", "v", "b", "n", "m", "DEL"},
                {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
                {"?123", "-", "_", "/", ".", "SPACE", "ENT"}
        };
        float[][] abcW = {null, null, null, {1.5f, 1, 1, 1, 1, 1, 1, 1, 1.5f}, null,
                {1.4f, 1, 1, 1, 1, 3, 2}};
        layout(keysABC, abc, abcW);

        String[][] sym = {
                fn,
                {"!", "@", "#", "$", "%", "^", "&", "*", "(", ")"},
                {"-", "_", "=", "+", "[", "]", "{", "}"},
                {";", ":", "'", "\"", "\\", "|", "<", ">"},
                {",", ".", "?", "~", "`", "/"},
                {"ABC", "SPACE", "ENT"}
        };
        float[][] symW = {null, null, null, null, null, {1.6f, 3, 2}};
        layout(keysSYM, sym, symW);
        curKeys = keysABC;
    }

    static void draw(boolean blink) {
        Canvas c = surface.lockCanvas(new Rect(0, 0, W, H));
        if (c == null) return;
        try {


            c.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);

            RectF all = new RectF(0, 0, W, H);
            PB.setStyle(Paint.Style.FILL);
            PB.setColor(C_WIN);
            PB.setAlpha(OPACITY);
            c.drawRoundRect(all, 26, 26, PB);
            PB.setAlpha(255);

            drawTitleBar(c);
            if (settingsOpen) {
                drawSettings(c);
                if (menuOpen) drawMenu(c);
                return;
            }

            float tr = TITLE_H / 96f;


            int padX = clamp(Math.round(TEXT * 0.9f), 8, 34);
            int padY = clamp(Math.round(TEXT * 0.85f), 6, 30);
            int top = TITLE_H + padY;
            int bottom = H - KEY_H - padY;
            int maxLines = Math.max(1, (bottom - top) / LINE_H);
            if (!geomLogged) {
                geomLogged = true;
                System.out.println(LP + " geom PX=" + PX + " PY=" + PY + " W=" + W + " H=" + H
                        + " TITLE_H=" + TITLE_H + " KEY_H=" + KEY_H + " ROW_H=" + ROW_H
                        + " TEXT=" + TEXT + " padX=" + padX + " padY=" + padY
                        + " lines=" + maxLines);
            }

            ArrayList<TLine> view = new ArrayList<TLine>();
            synchronized (lock) {
                int keep = Math.max(0, maxLines - 1);
                maxScroll = Math.max(0, lines.size() - keep);
                if (scrollOff > maxScroll) scrollOff = maxScroll;
                if (scrollOff < 0) scrollOff = 0;
                int end = lines.size() - scrollOff;
                int from = Math.max(0, end - keep);
                for (int i = from; i < end; i++) view.add(lines.get(i));
                if (scrollOff == 0) {
                    int[] cc = new int[curColN + 1];
                    System.arraycopy(curCol, 0, cc, 0, curColN);
                    cc[curColN] = 0;
                    view.add(new TLine(cur.toString(), cc));
                    curRow = view.size() - 1;
                }
            }
            int dropped = 0;
            while (view.size() > maxLines) {
                view.remove(0);
                dropped++;
            }
            curRow -= dropped;

            float y = top + Math.round(TEXT * 1.05f);
            float cw = measure("0", TEXT);
            for (int vi = 0; vi < view.size(); vi++) {
                TLine ln = view.get(vi);
                boolean hi = ln.s != null && (ln.s.startsWith("console") || ln.s.startsWith("$ ")
                        || ln.s.startsWith("# ") || ln.s.startsWith("[diag]") || ln.s.startsWith("!!"));
                drawColored(c, ln, padX, y, TEXT, hi ? 0xFF6FC98F : C_TEXT, W - 2 * padX);
                if (vi == curRow && ptyMode && blink) {
                    int linelen = ln.s == null ? 0 : ln.s.length();
                    int at = Math.min(curPos, linelen);
                    float cx = padX + cw * at;
                    float ctop = y - TEXT * 1.0f;
                    float cbot = y + TEXT * 0.28f;
                    PB.setStyle(Paint.Style.FILL);
                    PB.setColor(0xFFDDE6F0);
                    c.drawRect(cx, ctop, cx + cw, cbot, PB);
                    if (at < linelen) {
                        char cc2 = ln.s.charAt(at);
                        if (cc2 != ' ') text(c, String.valueOf(cc2), cx, y, TEXT, 0xFF101820, cw + 4);
                    }
                }
                y += LINE_H;
            }
            if (scrollOff > 0) {
                String ind = "\u2191" + scrollOff;
                float iw = measure(ind, 20);
                PB.setColor(0xCC1A222B);
                c.drawRoundRect(new RectF(W - padX - iw - 14, top, W - padX, top + 30), 8, 8, PB);
                text(c, ind, W - padX - iw - 7, top + 22, 20, 0xFF8FA6BF, iw + 10);
            }

            for (Key k : curKeys) {
                boolean on = hoverX >= k.r.left && hoverX <= k.r.right
                        && hoverY >= k.r.top && hoverY <= k.r.bottom;
                boolean active = on && !dragging;
                float rr = Math.max(6, Math.min(14, k.r.height() * 0.18f));
                PB.setStyle(Paint.Style.FILL);
                PB.setColor(active ? C_KEY_ON : C_KEY);
                c.drawRoundRect(k.r, rr, rr, PB);
                if (active) {
                    PS.setStyle(Paint.Style.STROKE);
                    PS.setStrokeWidth(3);
                    PS.setColor(C_KEY_EDGE);
                    c.drawRoundRect(k.r, rr, rr, PS);
                }
                String lab = keyLabel(k);
                boolean multi = lab.length() > 1;
                float sz = multi ? Math.max(11, k.r.height() * 0.32f)
                        : Math.max(13, Math.min(k.r.height() * 0.55f, k.r.width() * 0.62f));
                float tw = measure(lab, sz);
                float ty = k.r.centerY() + sz * 0.35f;
                text(c, lab, k.r.centerX() - tw / 2f, ty, sz, C_KEY_TEXT, k.r.width() - 6);
            }
            if (menuOpen) drawMenu(c);
        } finally {
            surface.unlockCanvasAndPost(c);
        }
    }

    static float measure(String s, float size) {
        if (s == null) return 0;
        /* 字体不可用时绝不能碰 native: hwui 会 Assertion failed
           (src == nullptr && gDefaultTypeface == nullptr) 直接 abort。 */
        if (PM.getTypeface() == null) return size * 0.6f * s.length();
        PM.setTextSize(size);
        float cw = PM.measureText("M");
        float w = 0;
        for (int i = 0; i < s.length(); i++) w += (s.charAt(i) < 128) ? cw : cw * 2;
        return w;
    }

    static String keyLabel(Key k) {
        if (k.label.equals("SHIFT")) return shift ? "SHIFT*" : "SHIFT";
        if (k.label.equals("CTRL")) return ctrlOn ? "CTRL*" : "CTRL";
        if (k.label.equals("ALT")) return altOn ? "ALT*" : "ALT";
        if (k.label.equals("ENT")) return "ENTER";
        if (k.label.equals("SPACE")) return "SPACE";
        if (k.label.equals("DEL")) return "DEL";
        if (k.label.equals("TAB")) return "TAB";
        return k.label;
    }

    static float dist(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2, dy = y1 - y2;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }



    static void startTouch() {
        String dev = envStr("CONSOLE_DEV");
        if (dev == null) dev = "/dev/input/event2";
        final String path = dev;
        final int absx = envInt("CONSOLE_ABSX", SW - 1);
        final int absy = envInt("CONSOLE_ABSY", SH - 1);
        final int sw = SW, sh = SH;

        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    FileInputStream fis = new FileInputStream(path);
                    byte[] buf = new byte[24];
                    ByteBuffer bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN);
                    int tid = -1, px = -1, py = -1;
                    boolean prev = false;
                    while (running) {
                        int n = fis.read(buf);
                        if (n < 24) continue;
                        int type = bb.getShort(16) & 0xFFFF;
                        int code = bb.getShort(18) & 0xFFFF;
                        int val = bb.getInt(20);
                        if (type == 3) {
                            if (code == 0x39) tid = val;
                            else if (code == 0x35) px = val;
                            else if (code == 0x36) py = val;
                        } else if (type == 0 && code == 0) {
                            if (px < 0 || py < 0) continue;
                            int[] mp = mapTouch(px, py);
                            int sx = mp[0], sy = mp[1];
                            boolean down = tid >= 0;
                            if (down && !prev) { prev = true; onDown(sx, sy); }
                            else if (down && prev) { onMove(sx, sy); }
                            else if (!down && prev) { prev = false; onUp(); }
                        }
                    }
                } catch (Throwable e) {
                    addLine("touch error: " + e);
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    /* ================= 标题栏 ================= */
    /* 设置按钮: 齿轮图标, 8 个齿 + 中心圆环 */
    static void drawGear(Canvas c, float cx, float cy, float r, int col) {
        PS.setStyle(Paint.Style.STROKE);
        PS.setStrokeCap(Paint.Cap.ROUND);
        PS.setColor(col);
        PS.setStrokeWidth(Math.max(2, r * 0.30f));
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8.0;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            c.drawLine(cx + ca * r * 0.42f, cy + sa * r * 0.42f,
                       cx + ca * r, cy + sa * r, PS);
        }
        PS.setStrokeWidth(Math.max(2, r * 0.34f));
        c.drawCircle(cx, cy, r * 0.52f, PS);
    }

    static void drawTitleBar(Canvas c) {
        float tr = TITLE_H / 96f;
        RectF all = new RectF(0, 0, W, H);
        Path clip = new Path();
        clip.addRoundRect(all, 26, 26, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        PB.setStyle(Paint.Style.FILL);
        PB.setColor(C_TITLE);
        PB.setAlpha(OPACITY);
        c.drawRect(0, 0, W, TITLE_H, PB);
        PB.setAlpha(255);
        PB.setColor(0xFF10151A);
        c.drawRect(0, TITLE_H - 2, W, TITLE_H, PB);
        c.restore();

        String appName = envStr("CONSOLE_NAME");
        if (appName == null || appName.length() == 0) appName = "console";
        text(c, appName, 32 * tr, 60 * tr, 34 * tr, C_TITLE_TEXT, 300 * tr);
        String sub = "arm64 · " + W + "x" + H;
        float appW = measure(appName, 34 * tr);
        text(c, sub, 32 * tr + appW + 14 * tr, 58 * tr, 24 * tr, C_TITLE_SUB, 520 * tr);

        float gx = W - 130 * tr, gy = TITLE_H / 2f;
        boolean hoverGear = hoverX > 0 && dist(hoverX, hoverY, gx, gy) < 52 * tr;
        PB.setStyle(Paint.Style.FILL);
        PB.setColor(settingsOpen ? C_KEY_ON : (hoverGear ? C_KEY_ON : 0xFF2E3742));
        c.drawCircle(gx, gy, 25 * tr, PB);
        drawGear(c, gx, gy, 13 * tr, settingsOpen ? 0xFFE0B050 : 0xFFD3DEEC);
        float bx = W - 54 * tr, by = TITLE_H / 2f;
        boolean hoverMenu = hoverX > 0 && dist(hoverX, hoverY, bx, by) < 52 * tr;
        PB.setColor(menuOpen ? C_KEY_ON : (hoverMenu ? C_KEY_ON : 0xFF2E3742));
        c.drawCircle(bx, by, 25 * tr, PB);
        PS.setStyle(Paint.Style.STROKE);
        PS.setStrokeWidth(Math.max(3, 5 * tr));
        PS.setStrokeCap(Paint.Cap.ROUND);
        PS.setColor(menuOpen ? 0xFFE0B050 : 0xFFD3DEEC);
        c.drawLine(bx - 11 * tr, by - 9 * tr, bx + 11 * tr, by - 9 * tr, PS);
        c.drawLine(bx - 11 * tr, by, bx + 11 * tr, by, PS);
        c.drawLine(bx - 11 * tr, by + 9 * tr, bx + 11 * tr, by + 9 * tr, PS);
    }

    /* ================= 快捷菜单 ================= */
    static final String[] MENU_EN = {"reboot edl", "reboot fastboot", "reboot bootloader",
            "reboot recovery", "reboot system", "restart tty", "restart window", "close window"};
    static final String[] MENU_ZH = {"重启 edl", "重启 fastboot", "重启 bootloader",
            "重启 recovery", "重启 system", "重启 tty", "重启窗口", "关闭窗口"};
    static final String[] MENU_CMD = {"reboot edl", "reboot fastboot", "reboot bootloader",
            "reboot recovery", "reboot", null, null, null};

    static float menuItemH() { return Math.max(44, 58 * (TITLE_H / 96f)); }

    static void menuRect(RectF out) {
        float tr = TITLE_H / 96f;
        float w = Math.min(W - 24 * tr, 430 * tr);
        float h = MENU_N * menuItemH() + 18 * tr;
        float left = W - w - 14 * tr;
        out.set(left, TITLE_H + 8 * tr, left + w, TITLE_H + 8 * tr + h);
    }

    static int menuHit(float lx, float ly) {
        RectF r = new RectF();
        menuRect(r);
        if (lx < r.left || lx > r.right || ly < r.top || ly > r.bottom) return -1;
        float tr = TITLE_H / 96f;
        int i = (int) ((ly - r.top - 9 * tr) / menuItemH());
        if (i < 0 || i >= MENU_N) return -1;
        return i;
    }

    static void menuAct(int i) {
        menuOpen = false;
        menuHover = -1;
        dirty = true;
        if (i == 5) { restartTty(); return; }
        if (i == 6) { reloadUi(); return; }
        if (i == 7) { exitApp(); return; }
        runCmd(MENU_CMD[i]);
    }

    static void drawMenu(Canvas c) {
        float tr = TITLE_H / 96f;
        RectF r = new RectF();
        menuRect(r);
        PB.setStyle(Paint.Style.FILL);
        PB.setColor(0xF7232B35);
        c.drawRoundRect(r, 18 * tr, 18 * tr, PB);
        PS.setStyle(Paint.Style.STROKE);
        PS.setStrokeWidth(Math.max(2, 2 * tr));
        PS.setColor(0xFF3A4A5C);
        c.drawRoundRect(r, 18 * tr, 18 * tr, PS);
        float ih = menuItemH();
        for (int i = 0; i < MENU_N; i++) {
            float top = r.top + 9 * tr + i * ih;
            if (menuHover == i) {
                PB.setStyle(Paint.Style.FILL);
                PB.setColor(0xFF23303C);
                c.drawRoundRect(new RectF(r.left + 6 * tr, top + 2, r.right - 6 * tr, top + ih - 2),
                        10 * tr, 10 * tr, PB);
            }
            int col = C_TEXT;
            if (i == 4) col = 0xFFE0B050;
            else if (i == 5) col = 0xFF6FC98F;
            else if (i == 6) col = 0xFF8FBFE6;
            else if (i == 7) col = 0xFFE07070;
            else if (i == 1) col = 0xFFD8C08A;
            String lab = zh ? MENU_ZH[i] : MENU_EN[i];
            text(c, lab, r.left + 22 * tr, top + ih / 2f + 9 * tr, 25 * tr, col, r.width() - 32 * tr);
        }
    }

    static void runCmd(final String cmd) {
        if (cmd == null) return;
        addLine(LP + " exec " + cmd);
        new Thread(new Runnable() {
            public void run() {
                try {
                    Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/sh", "-c", cmd});
                    int st = p.waitFor();
                    System.out.println(LP + " cmd [" + cmd + "] exit=" + st);
                } catch (Throwable e) {
                    addLine(LP + " cmd failed: " + e);
                }
            }
        }).start();
    }

    static String reloadMark() {
        String p = envStr("CONSOLE_RELOADMARK");
        return (p == null || p.length() == 0) ? "/data/local/tmp/console.reload" : p;
    }

    static String scrollPath() {
        String p = envStr("CONSOLE_SCROLL");
        return (p == null || p.length() == 0) ? "/data/local/tmp/console.scroll" : p;
    }

    /* 热重载: 只退出 Java 层, pty 与管道保留, ELF 重新 spawn app_process */
    static void reloadUi() {
        addLine(LP + " hot restart, pty kept");
        saveScroll();
        try {
            FileOutputStream fo = new FileOutputStream(reloadMark());
            fo.write('1');
            fo.close();
        } catch (Throwable e) {
            addLine(LP + " reload mark failed: " + e);
        }
        realExit();
    }

    /* 只换 tty: 写标记, console.c 侧 kill 旧 shell 再 forkpty, 窗口与 Java 不动 */
    static void restartTty() {
        String mk = envStr("CONSOLE_TTYMARK");
        if (mk == null || mk.length() == 0) {
            addLine(LP + " tty mark missing");
            return;
        }
        try {
            FileOutputStream fo = new FileOutputStream(mk);
            fo.write('1');
            fo.close();
        } catch (Throwable e) {
            addLine(LP + " tty mark failed: " + e);
            return;
        }
        synchronized (lock) {
            lines.clear();
            cur.setLength(0);
            curColN = 0;
        }
        curRow = -1;
        scrollOff = 0;
        addLine(LP + " tty restarted" + (zh ? "  新的 shell" : "  new shell"));
        dirty = true;
    }

    static void saveScroll() {
        try {
            java.io.PrintWriter w = new java.io.PrintWriter(new java.io.OutputStreamWriter(
                    new FileOutputStream(scrollPath()), "UTF-8"));
            int from = Math.max(0, lines.size() - 800);
            for (int i = from; i < lines.size(); i++) w.println(lines.get(i).s);
            w.close();
        } catch (Throwable e) { }
    }

    static void loadScroll() {
        try {
            File f = new File(scrollPath());
            if (!f.exists()) return;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                    new FileInputStream(f), "UTF-8"));
            String ln;
            while ((ln = r.readLine()) != null) addLine(ln);
            r.close();
            f.delete();
        } catch (Throwable e) { }
    }

    /* ================= 旋转适配 ================= */
    static int rotW = 0, rotH = 0;

    /* ================= 悬浮球 ================= */
    static boolean ballHit(int sx, int sy) {
        return bsc != null && sx >= BX - 12 && sx <= BX + BS + 12
                && sy >= BY - 12 && sy <= BY + BS + 12;
    }

    static void initBall() {
        if (!ballMode) return;
        destroyBall();
        try {
            BS = clamp(Math.round(150 * scalePct() / 100f), 96, 210);
            if (BX == 0 && BY == 0) {
                BX = Math.max(0, SW - BS - 6);
                BY = Math.max(0, SH / 2 - BS / 2);
            }
            BX = clamp(BX, 0, Math.max(0, SW - BS));
            BY = clamp(BY, 0, Math.max(0, SH - BS));
            SurfaceControl.Builder b = new SurfaceControl.Builder();
            b.setName("PointerView");
            b.setBufferSize(BS, BS);
            b.setFormat(PixelFormat.RGBA_8888);
            b.setHidden(false);
            bsc = b.build();
            bsurf = new Surface(bsc);
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            try { t.setLayer(bsc, 100002); } catch (Throwable e) { }
            t.setPosition(bsc, BX, BY);
            t.setVisibility(bsc, true);
            t.apply();
            ballDirty = true;
            System.out.println(LP + " ball   : " + BX + "," + BY + " size=" + BS);
        } catch (Throwable e) {
            System.out.println(LP + " ball create failed: " + e);
            destroyBall();
        }
    }

    static void destroyBall() {
        try { if (bsurf != null) bsurf.release(); } catch (Throwable e) { }
        try { if (bsc != null) bsc.release(); } catch (Throwable e) { }
        bsurf = null;
        bsc = null;
    }

    static void moveBall() {
        if (bsc == null) return;
        try {
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.setPosition(bsc, BX, BY);
            t.apply();
        } catch (Throwable e) { }
    }

    static void drawBall() {
        if (bsurf == null) return;
        Canvas c = null;
        try {
            c = bsurf.lockCanvas(new Rect(0, 0, BS, BS));
            if (c == null) return;
            c.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
            float r = BS * 0.34f;
            RectF rr = new RectF(BS * 0.05f, BS * 0.05f, BS * 0.95f, BS * 0.95f);
            PB.setStyle(Paint.Style.FILL);
            PB.setColor(0xF00E1216);
            c.drawRoundRect(rr, r, r, PB);
            PS.setStyle(Paint.Style.STROKE);
            PS.setStrokeWidth(Math.max(2, BS * 0.045f));
            PS.setColor(windowVisible ? 0xFF3D7FD6 : 0xFF2E3742);
            c.drawRoundRect(rr, r, r, PS);
            String logo = ">/C";
            float sz = BS * 0.32f;
            float lw = measure(logo, sz);
            text(c, logo, (BS - lw) / 2f, BS * 0.64f, sz, 0xFFFFFFFF, BS * 0.86f);
        } catch (Throwable e) {
        } finally {
            if (c != null) {
                try { bsurf.unlockCanvasAndPost(c); } catch (Throwable e) { }
            }
        }
    }

    static void startRotWatch() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                while (running) {
                    try {
                        int[] wh = displaySize();
                        if (wh != null) {
                            if (rotW != wh[0] || rotH != wh[1]) {
                                rotW = wh[0];
                                rotH = wh[1];
                                if (SW != wh[0] || SH != wh[1]) {
                                    SW = wh[0];
                                    SH = wh[1];
                                    applyLayout();
                                    if (windowVisible) {
                                        applySize();
                                        dirty = true;
                                    } else {
                                        pendingResize = true;
                                    }
                                    if (ballMode) initBall();
                                    System.out.println(LP + " rotate -> " + SW + "x" + SH);
                                }
                            }
                        }
                    } catch (Throwable e) { }
                    try { Thread.sleep(1200); } catch (InterruptedException e) { return; }
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    static int[] displaySize() {
        try {
            Class<?> dmg = Class.forName("android.hardware.display.DisplayManagerGlobal");
            Object g = dmg.getMethod("getInstance").invoke(null);
            Object info = dmg.getMethod("getDisplayInfo", int.class).invoke(g, 0);
            Class<?> ic = Class.forName("android.view.DisplayInfo");
            int w = ic.getField("logicalWidth").getInt(info);
            int h = ic.getField("logicalHeight").getInt(info);
            if (w > 0 && h > 0) return new int[]{w, h};
        } catch (Throwable e) {
            System.out.println(LP + " displayInfo failed: " + e);
        }
        return null;
    }

    /* 旋转后旧图层会带过期变换, 直接重建一次 */
    static volatile boolean pendingResize = false;
    static void applyWindowState() {
        try {
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.setAlpha(sc, windowVisible ? 1f : 0.01f);
            t.setVisibility(sc, windowVisible);
            t.apply();
        } catch (Throwable e) { }
        winAlpha = windowVisible ? 1f : 0.01f;
    }
    static void rebuildSurface() {
        try {
            running = true;
            try {
                SurfaceControl.Transaction t = new SurfaceControl.Transaction();
                t.setVisibility(sc, false);
                t.apply();
            } catch (Throwable e) { }
            try { surface.release(); } catch (Throwable e) { }
            try { sc.release(); } catch (Throwable e) { }
            createSurface();
            applyWindowState();
            dirty = true;
            ballDirty = true;
            if (windowVisible) draw(true);
        } catch (Throwable e) {
            System.out.println(LP + " rebuild surface failed: " + e);
        }
    }

    /* 旋转后的触摸坐标映射: 竖屏直读, 横屏交换轴 */
    static int[] mapTouch(int px, int py) {
        int absx = envInt("CONSOLE_ABSX", SW - 1);
        int absy = envInt("CONSOLE_ABSY", SH - 1);
        if (absx < 1) absx = SW - 1;
        if (absy < 1) absy = SH - 1;
        int sx, sy;
        if (SW > SH) {
            sx = (int) ((long) py * (SW - 1) / absy);
            sy = (int) ((long) (absx - px) * (SH - 1) / absx);
        } else {
            sx = (int) ((long) px * (SW - 1) / absx);
            sy = (int) ((long) py * (SH - 1) / absy);
        }
        return new int[]{clamp(sx, -4000, SW + 4000), clamp(sy, -4000, SH + 4000)};
    }

    static void onDown(int sx, int sy) {
        if (ballMode && ballHit(sx, sy)) {
            ballDrag = true;
            ballMoved = false;
            ballDX = sx - BX;
            ballDY = sy - BY;
            return;
        }
        if (!windowVisible) return;
        int lx = sx - PX, ly = sy - PY;
        /* 边界判断必须最先做: 否则窗口上方(ly 为负)也会满足下面的
           ly < TITLE_H, 被当成点了标题栏 -> 拖窗口上方的空白也能拖动窗口。 */
        if (lx < 0 || lx > W || ly < 0 || ly > H) return;
        hoverX = lx;
        hoverY = ly;
        dirty = true;
        float tr0 = TITLE_H / 96f;
        if (dist(lx, ly, W - 54 * tr0, TITLE_H / 2f) < 52 * tr0) {
            menuOpen = !menuOpen;
            menuHover = -1;
            dirty = true;
            return;
        }
        if (dist(lx, ly, W - 130 * tr0, TITLE_H / 2f) < 52 * tr0) {
            settingsOpen = !settingsOpen;
            menuOpen = false;
            dirty = true;
            return;
        }
        if (menuOpen) {
            int hit = menuHit(lx, ly);
            if (hit >= 0) { menuAct(hit); return; }
            menuOpen = false;
            dirty = true;
            return;
        }
        if (ly < TITLE_H) {
            dragging = true;
            dragDX = sx - PX;
            dragDY = sy - PY;
            return;
        }
        if (settingsOpen) { handleSettingTap(lx, ly); return; }
        if (ly < H - KEY_H) {
            scrollDrag = true;
            scrollStartY = sy;
            scrollStartOff = scrollOff;
            return;
        }
        for (Key k : curKeys) {
            if (k.r.contains(lx, ly)) { onKey(k.label); return; }
        }
    }

    static void onMove(int sx, int sy) {
        if (ballDrag) {
            int nx = sx - ballDX, ny = sy - ballDY;
            if (Math.abs(nx - BX) + Math.abs(ny - BY) > 6) ballMoved = true;
            BX = clamp(nx, 0, Math.max(0, SW - BS));
            BY = clamp(ny, 0, Math.max(0, SH - BS));
            moveBall();
            return;
        }
        if (menuOpen) {
            int mh = menuHit(sx - PX, sy - PY);
            if (mh != menuHover) { menuHover = mh; dirty = true; }
            return;
        }
        if (scrollDrag) {
            int d = (int) ((scrollStartY - sy) / Math.max(8, LINE_H));
            int nv = scrollStartOff + d;
            if (nv < 0) nv = 0;
            if (nv > maxScroll) nv = maxScroll;
            scrollOff = nv;
            dirty = true;
            return;
        }
        if (sliderDrag) {
            updateSlider(sx - PX);
            hoverX = sx - PX;
            hoverY = sy - PY;
            return;
        }
        if (dragging) {
            PX = Math.max(-W / 3, Math.min(Math.max(0, SW - W), sx - dragDX));
            PY = Math.max(0, Math.min(Math.max(0, SH - H), sy - dragDY));
            updatePosition();
        }
        hoverX = sx - PX;
        hoverY = sy - PY;
        dirty = true;
    }

    static void onUp() {
        if (ballDrag) {
            ballDrag = false;
            if (!ballMoved) {
                if (windowVisible) hideWindow();
                else showWindow();
            } else {
                ballDirty = true;
            }
            return;
        }
        if (sliderDrag) {
            sliderDrag = false;
            saveConf();
            dirty = true;
        }
        scrollDrag = false;
        dragging = false;
        hoverX = -1;
        hoverY = -1;
        dirty = true;
    }

    static void onKey(String label) {
        if (label.equals("SHIFT")) {
            shift = !shift;
            dirty = true;
            return;
        }
        if (label.equals("CTRL")) {
            ctrlOn = !ctrlOn;
            dirty = true;
            return;
        }
        if (label.equals("ALT")) {
            altOn = !altOn;
            dirty = true;
            return;
        }
        if (label.equals("?123")) {
            curKeys = keysSYM;
            dirty = true;
            return;
        }
        if (label.equals("ABC")) {
            curKeys = keysABC;
            dirty = true;
            return;
        }
        scrollOff = 0;
        if (label.equals("ESC")) { send("\u001b"); dirty = true; return; }
        if (label.equals("\u2190")) { send("\u001b[D"); dirty = true; return; }
        if (label.equals("\u2192")) { send("\u001b[C"); dirty = true; return; }
        if (label.equals("\u2191")) { send("\u001b[A"); dirty = true; return; }
        if (label.equals("\u2193")) { send("\u001b[B"); dirty = true; return; }

        String s;
        if (label.equals("ENT")) s = "\r";
        else if (label.equals("TAB")) s = "\t";
        else if (label.equals("DEL")) s = "\u007f";
        else if (label.equals("SPACE")) s = " ";
        else s = (shift && label.length() == 1) ? label.toUpperCase() : label;

        if (ctrlOn && s.length() == 1) {
            char ch = Character.toLowerCase(s.charAt(0));
            if (ch >= 'a' && ch <= 'z') s = String.valueOf((char) (ch - 'a' + 1));
            else if (ch == ' ') s = "\u0000";
            ctrlOn = false;
        }
        if (altOn) {
            s = "\u001b" + s;
            altOn = false;
        }
        send(s);
        dirty = true;
    }
}
