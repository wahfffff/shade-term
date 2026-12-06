
#define _GNU_SOURCE
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <signal.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <sys/stat.h>
#include <poll.h>
#include <limits.h>
#include <pty.h>
#include <linux/input.h>
#include <sched.h>
#include <sys/mount.h>
#include <pthread.h>
#include <sys/inotify.h>
#include <sys/prctl.h>

/* 程序名: 编译期写死 (-DAPP_NAME="console"), 用于日志前缀与 banner */
#ifndef APP_NAME
#define APP_NAME "console"
#endif
#define CPFX "[" APP_NAME "]"
#ifndef MAIN_CLASS
#define MAIN_CLASS "a.i"
#endif
static int write_all(int fd, const char *buf, size_t n);

/* 私有目录: /data/local/tmp/.console-<uid> */
static void priv_dir(char *out, size_t cap) {
    snprintf(out, cap, "/data/local/tmp/.%s-%d", APP_NAME, (int) getuid());
}

/* 伪装: comm 改成内核线程风格, 并把 argv 全部清零。
   argv 清零后 /proc/pid/cmdline 为空, ps/top 会把本进程显示成 [comm],
   与真实内核线程无法区分; pidof console 也随之失效。 */
static void disguise(int argc, char **argv) {
    char fake[32];
    snprintf(fake, sizeof fake, "kworker/u16:%d", (int) (getpid() % 16));
    prctl(PR_SET_NAME, fake, 0, 0, 0);
    for (int i = 0; i < argc; i++) {
        if (argv[i]) {
            size_t n = strlen(argv[i]);
            memset(argv[i], 0, n);
        }
    }
}

/* 写任意 pidfile: name 形如 ".pid" / ".cpid" / ".spid" */
static void write_pid_named(const char *name, int pid) {
    char d[PATH_MAX], p[PATH_MAX + 32];
    priv_dir(d, sizeof d);
    mkdir(d, 0700);
    snprintf(p, sizeof p, "%s/%s", d, name);
    int fd = open(p, O_WRONLY | O_CREAT | O_TRUNC, 0600);
    if (fd >= 0) {
        char b[32];
        int n = snprintf(b, sizeof b, "%d\n", pid);
        if (n > 0) { ssize_t w = write(fd, b, (size_t) n); (void) w; }
        close(fd);
    }
}

/* 把 pid 写到固定位置, 供 launcher 的 --stop / 存活检测使用 */
static void write_pidfile(void) {
    char d[PATH_MAX], p[PATH_MAX + 32];
    priv_dir(d, sizeof d);
    mkdir(d, 0700);
    snprintf(p, sizeof p, "%s/.pid", d);
    int fd = open(p, O_WRONLY | O_CREAT | O_TRUNC, 0600);
    if (fd >= 0) {
        char b[32];
        int n = snprintf(b, sizeof b, "%d\n", (int) getpid());
        if (n > 0) { ssize_t w = write(fd, b, (size_t) n); (void) w; }
        close(fd);
    }
}

static const char *conf_default(void)
{
    static char buf[PATH_MAX];
    if (!buf[0])
        snprintf(buf, sizeof buf, "/data/local/tmp/.%s-%d/console.conf", APP_NAME, (int) getuid());
    return buf;
}

static int conf_int(const char *key);
static void mkdirp(const char *path);
static int g_mode = 0;          /* 恒为 0: 外壳固定用系统 sh */

static char g_ndex[PATH_MAX + 32] = "";
static int g_java_in = -1;

static int g_master = -1;
static pid_t g_shell = -1;
static int g_tj0 = -1, g_tj1 = -1, g_fj0 = -1, g_fj1 = -1;
static char g_mark_tty[PATH_MAX] = "";

static int pty_open(void)
{
    struct winsize ws;
    memset(&ws, 0, sizeof ws);
    ws.ws_row = 40;
    ws.ws_col = 100;
    int m = -1;
    pid_t p = forkpty(&m, NULL, NULL, &ws);
    if (p < 0) return -1;
    if (p == 0) {
        if (g_tj0 >= 0) close(g_tj0);
        if (g_tj1 >= 0) close(g_tj1);
        if (g_fj0 >= 0) close(g_fj0);
        if (g_fj1 >= 0) close(g_fj1);
        setenv("TERM", "xterm-256color", 1);
        execl("/system/bin/sh", "sh", "-i", (char *)NULL);
        _exit(127);
    }
    fcntl(m, F_SETFL, fcntl(m, F_GETFL, 0) | O_NONBLOCK);
    g_master = m;
    g_shell = p;
    printf(CPFX " pty    : master=%d shell pid=%d\n", m, (int) p);
    {
        char linkp[64], tty[128];
        ssize_t ln = -1;
        for (int k = 0; k < 40; k++) {
            snprintf(linkp, sizeof linkp, "/proc/%d/fd/0", (int) p);
            ln = readlink(linkp, tty, sizeof tty - 1);
            if (ln > 0 && strstr(tty, "/dev/pts/")) break;
            usleep(5000);
        }
        if (ln > 0) {
            tty[ln] = 0;
            printf(CPFX " tty    : %s\n", tty);
        }
    }
    fflush(stdout);
    return 0;
}

static void pty_close(void)
{
    if (g_shell > 0) {
        kill(g_shell, SIGHUP);
        kill(g_shell, SIGTERM);
        usleep(120000);
        kill(g_shell, SIGKILL);
        for (int i = 0; i < 100; i++) {
            int st = 0;
            if (waitpid(g_shell, &st, WNOHANG) == g_shell) break;
            usleep(20000);
        }
        g_shell = -1;
    }
    if (g_master >= 0) {
        close(g_master);
        g_master = -1;
    }
}

static int conf_flag(const char *key)
{
    const char *cp = getenv("CONSOLE_CONF");
    const char *path = (cp && *cp) ? cp : conf_default();
    FILE *f = fopen(path, "r");
    if (!f) return 0;
    char line[512];
    int ret = 0;
    size_t kl = strlen(key);
    while (fgets(line, sizeof line, f)) {
        if (strncmp(line, key, kl) == 0 && line[kl] == '=') {
            const char *v = line + kl + 1;
            while (*v == ' ') v++;
            ret = (*v == '1');
            break;
        }
    }
    fclose(f);
    return ret;
}

static int conf_int(const char *key)
{
    const char *cp = getenv("CONSOLE_CONF");
    const char *path = (cp && *cp) ? cp : conf_default();
    FILE *f = fopen(path, "r");
    if (!f) return 0;
    char line[512];
    int ret = 0;
    size_t kl = strlen(key);
    while (fgets(line, sizeof line, f)) {
        if (strncmp(line, key, kl) == 0 && line[kl] == '=') {
            ret = atoi(line + kl + 1);
            break;
        }
    }
    fclose(f);
    return ret;
}

static const char *conf_file(void)
{
    const char *cp = getenv("CONSOLE_CONF");
    return (cp && *cp) ? cp : conf_default();
}

static int conf_has(const char *key)
{
    FILE *f = fopen(conf_file(), "r");
    if (!f) return 0;
    char line[512];
    int hit = 0;
    size_t kl = strlen(key);
    while (fgets(line, sizeof line, f)) {
        if (strncmp(line, key, kl) == 0 && line[kl] == '=') { hit = 1; break; }
    }
    fclose(f);
    return hit;
}

static void conf_set(const char *key, const char *val)
{
    const char *path = conf_file();
    {   char pd[PATH_MAX]; snprintf(pd, sizeof pd, "%s", path);
        char *sl = strrchr(pd, '/');
        if (sl) { *sl = 0; mkdirp(pd); chmod(pd, 0700); } }
    char tmp[PATH_MAX];
    snprintf(tmp, sizeof tmp, "%s.tmp", path);
    FILE *in = fopen(path, "r");
    FILE *out = fopen(tmp, "w");
    if (!out) { if (in) fclose(in); return; }
    size_t kl = strlen(key);
    int done = 0;
    if (in) {
        char line[512];
        while (fgets(line, sizeof line, in)) {
            if (!done && strncmp(line, key, kl) == 0 && line[kl] == '=') {
                fprintf(out, "%s=%s\n", key, val);
                done = 1;
            } else {
                fputs(line, out);
            }
        }
        fclose(in);
    }
    if (!done) fprintf(out, "%s=%s\n", key, val);
    fclose(out);
    rename(tmp, path);
    chmod(path, 0600);
}

static void mkdirp(const char *path)
{
    char buf[PATH_MAX];
    snprintf(buf, sizeof buf, "%s", path);
    for (char *q = buf + 1; *q; q++) {
        if (*q != '/') continue;
        *q = 0;
        mkdir(buf, 0755);
        *q = '/';
    }
    mkdir(buf, 0755);
}

static void mkdirp_join(char *out, size_t n, const char *base, const char *sub)
{
    snprintf(out, n, "%s/%s", base, sub);
    mkdirp(out);
}

static int read_cmd(const char *cmd, char *out, size_t n)
{
    int p[2];
    if (pipe(p) != 0) return -1;
    pid_t pid = fork();
    if (pid == 0) {
        close(p[0]);
        dup2(p[1], 1);
        dup2(p[1], 2);
        close(p[1]);
        execl("/system/bin/sh", "sh", "-c", cmd, (char *)NULL);
        _exit(127);
    }
    close(p[1]);
    size_t got = 0;
    ssize_t r;
    while ((r = read(p[0], out + got, n - 1 - got)) > 0) {
        got += (size_t)r;
        if (got >= n - 1) break;
    }
    out[got] = 0;
    close(p[0]);
    int st = 0;
    waitpid(pid, &st, 0);
    return 0;
}

static int name_has(const char *name, const char *const *keys)
{
    for (int i = 0; keys[i]; i++)
        if (strcasestr(name, keys[i])) return 1;
    return 0;
}
static int bit_test(const unsigned char *b, int n) { return (b[n >> 3] >> (n & 7)) & 1; }
static int find_touch(char *dev, size_t dn, int *maxx, int *maxy)
{
    static const char *const TOUCHW[] = {"touch", "fts_", "ft5", "synaptics",
                                        "goodix", "gt9", "atmel", "himax", "tp", "panel", NULL};
    static const char *const KEYW[] = {"gpio-keys", "gpio_keys", "pmic", "kpd",
                                       "button", "keypad", "keys", NULL};
    int best = -1, bestsc = -1000;
    char bestname[64] = {0};
    int bmaxx = 0, bmaxy = 0;
    for (int i = 0; i < 32; i++) {
        char path[64];
        snprintf(path, sizeof path, "/dev/input/event%d", i);
        int fd = open(path, O_RDONLY | O_NONBLOCK);
        if (fd < 0) continue;
        struct input_absinfo ax, ay;
        int hx = ioctl(fd, EVIOCGABS(ABS_MT_POSITION_X), &ax) == 0;
        int hy = ioctl(fd, EVIOCGABS(ABS_MT_POSITION_Y), &ay) == 0;
        char name[64] = {0};
        ioctl(fd, EVIOCGNAME(sizeof name - 1), name);
        close(fd);
        if (!(hx && hy) || ax.maximum <= 0 || ay.maximum <= 0) continue;
        int sc = ax.maximum * ay.maximum > 100000 ? 5 : 0;
        if (name_has(name, TOUCHW)) sc += 30;
        if (name_has(name, KEYW)) sc -= 40;
        if (sc > bestsc) { bestsc = sc; best = i; bmaxx = ax.maximum; bmaxy = ay.maximum;
                           snprintf(bestname, sizeof bestname, "%s", name); }
    }
    if (best < 0) return -1;
    snprintf(dev, dn, "/dev/input/event%d", best);
    *maxx = bmaxx;
    *maxy = bmaxy;
    printf(CPFX " touch  : %s (%s) raw=%dx%d\n", dev, bestname, bmaxx, bmaxy);
    return 0;
}
static int find_keydevs(char *out, size_t cap)
{
    /* 音量键在不同机型可能分散在多台设备上:
       K40(alioth): VOLUMEUP 在 gpio-keys(event5), VOLUMEDOWN 在 qpnp_pon(event1)。
       所以只要设备声明了 VOLUMEUP 或 VOLUMEDOWN 之一就纳入, 并排除触摸/耳机/指纹类。 */
    static const char *const BADW[] = {"touch", "fts_", "ft5", "synaptics",
                                       "goodix", "gt9", "atmel", "himax",
                                       "jack", "snd", "uinput", "haptic",
                                       "headset", "audio", NULL};
    size_t pos = 0;
    int cnt = 0;
    if (cap == 0) return 0;
    out[0] = 0;
    for (int i = 0; i < 32; i++) {
        char path[64];
        snprintf(path, sizeof path, "/dev/input/event%d", i);
        int fd = open(path, O_RDONLY | O_NONBLOCK);
        if (fd < 0) continue;
        unsigned char bits[(KEY_MAX + 8) / 8];
        memset(bits, 0, sizeof bits);
        int ok = ioctl(fd, EVIOCGBIT(EV_KEY, sizeof bits), bits) >= 0;
        char name[96] = {0};
        ioctl(fd, EVIOCGNAME(sizeof name - 1), name);
        close(fd);
        if (!ok) continue;
        if (!bit_test(bits, KEY_VOLUMEUP) && !bit_test(bits, KEY_VOLUMEDOWN)) continue;
        if (name_has(name, BADW)) continue;
        int L = snprintf(out + pos, cap - pos, "%s%d", cnt ? "," : "", i);
        if (L <= 0 || (size_t) L >= cap - pos) break;
        pos += (size_t) L;
        cnt++;
    }
    return cnt;
}

static void screen_size(int *w, int *h)
{
    char buf[256] = {0};
    *w = 1080;
    *h = 2400;
    read_cmd("wm size", buf, sizeof buf);
    char *p = strstr(buf, "Physical size:");
    if (!p) p = strstr(buf, "Override size:");
    if (p) {
        int a = 0, b = 0;
        if (sscanf(p, "%*[^0-9]%d%*c%d", &a, &b) == 2 && a > 0 && b > 0) {
            *w = a;
            *h = b;
        }
    }
    printf(CPFX " screen : %dx%d\n", *w, *h);
}

static int write_all(int fd, const char *buf, size_t n)
{
    size_t off = 0;
    while (off < n) {
        ssize_t w = write(fd, buf + off, n - off);
        if (w > 0) { off += (size_t)w; continue; }
        if (w < 0 && errno == EINTR) continue;
        if (w < 0 && errno == EAGAIN) { usleep(1000); continue; }
        return -1;
    }
    return 0;
}


static int relay(int fin, int fout, pid_t app)
{
    char buf[8192];
    int alive = 1;
    int ptydead = 0;
    while (alive) {
        if (g_mark_tty[0] && access(g_mark_tty, F_OK) == 0) {
            unlink(g_mark_tty);
            printf(CPFX " tty    : restart requested\n");
            fflush(stdout);
            pty_close();
            if (pty_open() != 0) {
                ptydead = 1;
                break;
            }
            continue;
        }
        struct pollfd pf[2];
        pf[0].fd = g_master; pf[0].events = POLLIN; pf[0].revents = 0;
        pf[1].fd = fin;      pf[1].events = POLLIN; pf[1].revents = 0;
        int r = poll(pf, 2, 100);
        if (r > 0) {
            size_t n = 0;
        if (pf[0].revents & (POLLIN | POLLHUP)) {
                ssize_t r2 = read(g_master, buf, sizeof buf);
                if (r2 > 0) {
                    n = (size_t) r2;
                    if (write_all(fout, buf, n) != 0) {
                        printf(CPFX " j-out blocked (%s), keep alive\n", strerror(errno));
                        fflush(stdout);
                    }
                } else if (r2 == 0) {
                    alive = 0;
                    ptydead = 1;
                } else if (errno != EAGAIN && errno != EINTR) {
                    alive = 0;
                    ptydead = 1;
                }
            }
            if (pf[1].revents & POLLIN) {
                ssize_t n = read(fin, buf, sizeof buf);
                if (n > 0) write_all(g_master, buf, (size_t)n);
            }
        } else if (r < 0 && errno != EINTR) {
            break;
        }
        int st = 0;
        if (waitpid(app, &st, WNOHANG) == app) {

            for (int i = 0; i < 60; i++) {
                ssize_t n = read(g_master, buf, sizeof buf);
                if (n <= 0) break;
                write_all(fout, buf, (size_t)n);
                usleep(2000);
            }
            alive = 0;
        }
    }
    return ptydead;
}

static int g_to_java0 = -1, g_from_java1 = -1;
static char g_last_keydev[64] = {0};
static void *input_watch(void *arg)
{
    (void) arg;
    int fd = inotify_init1(IN_NONBLOCK | IN_CLOEXEC);
    if (fd < 0) return NULL;
    if (inotify_add_watch(fd, "/dev/input", IN_CREATE | IN_MOVED_TO | IN_ATTRIB) < 0) {
        close(fd);
        return NULL;
    }
    char buf[4096];
    for (;;) {
        struct pollfd pf;
        pf.fd = fd;
        pf.events = POLLIN;
        pf.revents = 0;
        int r = poll(&pf, 1, 5000);
        if (r <= 0) continue;
        if (read(fd, buf, sizeof buf) <= 0) continue;
        usleep(250000);
        char kbs[64];
        int nk = find_keydevs(kbs, sizeof kbs);
        if (nk > 0 && strcmp(kbs, g_last_keydev) != 0) {
            snprintf(g_last_keydev, sizeof g_last_keydev, "%s", kbs);
            char m[64];
            int L = snprintf(m, sizeof m, "\033]777;voldev=%s\007", kbs);
            if (g_java_in >= 0 && L > 0) write_all(g_java_in, m, (size_t) L);
            printf(CPFX " keydev : hotplug -> event%s\n", kbs);
            fflush(stdout);
        }
    }
    return NULL;
}
static char g_reload[PATH_MAX], g_reloadfull[PATH_MAX];

static pid_t spawn_app(void)
{
    pid_t app;
    fflush(stdout);
    app = fork();
    if (app == 0) {
        int h1 = fcntl(g_to_java0, F_DUPFD, 100);
        int h2 = fcntl(g_from_java1, F_DUPFD, 100);
        dup2(h1, 3);
        dup2(h2, 4);
        close(h1); close(h2);
        /* argv[0] 用系统进程名, 使 ps 里看起来就是普通 app_process;
           Java 侧会再把 comm 改掉并尝试清空 cmdline。 */
        execl("/system/bin/app_process", "app_process",
              "/system/bin", MAIN_CLASS, (char *)NULL);
        _exit(127);
    }
    return app;
}

int main(int argc, char **argv)
{
    char self[PATH_MAX];
    ssize_t n = readlink("/proc/self/exe", self, sizeof self - 1);
    if (n <= 0) {
        fprintf(stderr, CPFX " cannot resolve /proc/self/exe\n");
        return 1;
    }
    self[n] = 0;

    char dir[PATH_MAX];
    snprintf(dir, sizeof dir, "%s", self);
    char *slash = strrchr(dir, '/');
    if (slash) *slash = 0;
    else snprintf(dir, sizeof dir, "/data/local/tmp");

    char dex[PATH_MAX + 32];
    snprintf(dex, sizeof dex, "%s/.d", dir);
    if (access(dex, R_OK) != 0) {
        fprintf(stderr, CPFX " missing %s\n", dex);
        return 2;
    }
    snprintf(g_ndex, sizeof g_ndex, "%s", dex);

    /* 先把伪装和 pidfile 做了, 后面任何 printf 都用不上 argv 了 */
    disguise(argc, argv);
    write_pidfile();

    printf("\n"
           "  +------------------------------------------+\n"
           "  |  " APP_NAME " - arm64 ELF + pty relay         |\n"
           "  |  forkpty(sh) <-> fifo <-> app_process    |\n"
           "  +------------------------------------------+\n\n");

    signal(SIGPIPE, SIG_IGN);
    setenv("TERM", "xterm-256color", 1);
    {
        const char *xe = getenv("CONSOLE_EXEC");
        if (xe && *xe) printf(CPFX " exec   : %s\n", xe);
    }

    char dev[64] = "/dev/input/event2";
    int maxx = 8639, maxy = 19199;
    find_touch(dev, sizeof dev, &maxx, &maxy);
    {
        char kbs[64];
        if (find_keydevs(kbs, sizeof kbs) > 0) {
            snprintf(g_last_keydev, sizeof g_last_keydev, "%s", kbs);
            setenv("CONSOLE_VOLDEV", kbs, 1);
            printf(CPFX " keydev : event%s\n", kbs);
        } else {
            printf(CPFX " keydev : none found\n");
        }
    }

    int sw, sh;
    screen_size(&sw, &sh);


    int to_java[2], from_java[2];
    if (pipe(to_java) != 0 || pipe(from_java) != 0) {
        fprintf(stderr, CPFX " pipe failed: %s\n", strerror(errno));
        return 3;
    }
    int fin = from_java[0];
    int fout = to_java[1];
    g_java_in = fout;
    /* 只把 C 侧的读端设为非阻塞; fout 保持阻塞,
       否则 Java 侧 dup 继承 O_NONBLOCK 会导致 read 返回 EAGAIN。 */
    fcntl(fin, F_SETFL, fcntl(fin, F_GETFL, 0) | O_NONBLOCK);
    printf(CPFX " pipes  : java reads fd3, writes fd4\n");

    struct winsize ws;
    memset(&ws, 0, sizeof ws);
    ws.ws_row = 40;
    ws.ws_col = 100;
    g_tj0 = to_java[0];
    g_tj1 = to_java[1];
    g_fj0 = from_java[0];
    g_fj1 = from_java[1];
    if (pty_open() != 0)
        fprintf(stderr, CPFX " forkpty failed: %s\n", strerror(errno));

    char tmp[32];
    setenv("CONSOLE_DEV", dev, 1);
    snprintf(tmp, sizeof tmp, "%d", maxx);        setenv("CONSOLE_ABSX", tmp, 1);
    snprintf(tmp, sizeof tmp, "%d", maxy);        setenv("CONSOLE_ABSY", tmp, 1);
    snprintf(tmp, sizeof tmp, "%d", sw);          setenv("CONSOLE_SW", tmp, 1);
    snprintf(tmp, sizeof tmp, "%d", sh);          setenv("CONSOLE_SH", tmp, 1);
    snprintf(tmp, sizeof tmp, "%d", (int)g_shell); setenv("CONSOLE_SHELLPID", tmp, 1);
    setenv("CONSOLE_FIFO_IN", "/proc/self/fd/4", 1);
    setenv("CONSOLE_FIFO_OUT", "/proc/self/fd/3", 1);
    setenv("CLASSPATH", dex, 1);


    g_to_java0 = to_java[0];
    g_from_java1 = from_java[1];
    snprintf(g_reload, sizeof g_reload, "%s/%s.reload", dir, APP_NAME);
    snprintf(g_reloadfull, sizeof g_reloadfull, "%s/%s.reloadfull", dir, APP_NAME);
    snprintf(g_mark_tty, sizeof g_mark_tty, "%s/%s.newtty", dir, APP_NAME);
    setenv("CONSOLE_TTYMARK", g_mark_tty, 1);
    unlink(g_mark_tty);
    {
        char sp[PATH_MAX + 16];
        snprintf(sp, sizeof sp, "%s/%s.scroll", dir, APP_NAME);
        setenv("CONSOLE_SCROLL", sp, 1);
    }
    setenv("CONSOLE_RELOADMARK", g_reload, 1);
    unlink(g_reload);
    unlink(g_reloadfull);
    {
        pthread_t wt;
        if (pthread_create(&wt, NULL, input_watch, NULL) == 0) pthread_detach(wt);
    }
    for (;;) {
        pid_t app = spawn_app();
        if (app < 0) {
            fprintf(stderr, CPFX " fork app_process failed: %s\n", strerror(errno));
            break;
        }
        printf(CPFX " spawn  : app_process pid=%d\n\n", (int) app);
        write_pid_named(".cpid", (int) app);
        fflush(stdout);
        int ptydead = relay(fin, fout, app);
        if (ptydead) break;
        int hot = access(g_reload, F_OK) == 0;
        int full = access(g_reloadfull, F_OK) == 0;
        if (!hot && !full) break;
        unlink(g_reload);
        unlink(g_reloadfull);
        if (full) {
            pty_close();
            if (pty_open() != 0) break;
        }
        printf(CPFX " respawn: hot=%d full=%d ptykept=%d\n", hot, full, !full);
        fflush(stdout);
    }


    pty_close();
    close(fin);
    close(fout);
    close(to_java[0]); close(from_java[1]);
    printf(CPFX " relay stopped, pty + pipes cleaned\n");
    return 0;
}
