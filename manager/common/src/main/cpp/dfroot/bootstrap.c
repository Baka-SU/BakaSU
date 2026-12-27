#include <dirent.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>

#define BLKROSET   0x125d
#define KSUD       "/data/adb/ksud"
#define MODULES_DIR "/data/adb/modules"

static char g_ksud_stage[512] = "/data/user_de/0/org.bakasu.bakasu/ksud";
static char g_conf_path[512]  = "/data/user_de/0/org.bakasu.bakasu/dfroot.conf";

static void init_stage_paths(void)
{
    char exe[512];
    ssize_t n = readlink("/proc/self/exe", exe, sizeof(exe) - 1);
    if (n > 0) {
        exe[n] = '\0';
        char *slash = strrchr(exe, '/');
        if (slash) {
            *slash = '\0';
            snprintf(g_ksud_stage, sizeof(g_ksud_stage), "%s/ksud", exe);
            snprintf(g_conf_path, sizeof(g_conf_path), "%s/dfroot.conf", exe);
        }
    }
}

static int read_conf(char *su_manager, size_t su_manager_size,
                     int *selinux_enforcing, int *allow_shell)
{
    int fd = open(g_conf_path, O_RDONLY);
    if (fd < 0) return -1;

    char buf[4096];
    ssize_t n = read(fd, buf, sizeof(buf) - 1);
    close(fd);
    if (n <= 0) return -1;
    buf[n] = '\0';

    su_manager[0] = '\0';
    *selinux_enforcing = 1;
    *allow_shell = 0;

    char *line = buf;
    while (line && *line) {
        char *nl = strchr(line, '\n');
        if (nl) *nl = '\0';
        char *eq = strchr(line, '=');
        if (eq) {
            *eq = '\0';
            const char *k = line;
            const char *v = eq + 1;
            if (!strcmp(k, "su_manager")) {
                snprintf(su_manager, su_manager_size, "%s", v);
            } else if (!strcmp(k, "selinux_enforcing")) {
                *selinux_enforcing = atoi(v);
            } else if (!strcmp(k, "allow_shell")) {
                *allow_shell = atoi(v);
            }
        }
        line = nl ? (nl + 1) : NULL;
    }

    return su_manager[0] ? 0 : -1;
}

static int adopt_zygote_env(void)
{
    FILE *f = popen("pidof zygote64 zygote", "r");
    if (!f) return -1;
    int pid = 0;
    fscanf(f, "%d", &pid);
    pclose(f);
    if (!pid) return -1;

    char path[32];
    snprintf(path, sizeof(path), "/proc/%d/environ", pid);
    int fd = open(path, O_RDONLY);
    if (fd < 0) return -1;
    static char buf[16384];
    int n = read(fd, buf, sizeof(buf) - 1);
    close(fd);
    if (n <= 0) return -1;
    buf[n] = '\0';
    for (char *p = buf, *end = buf + n; p < end; p += strlen(p) + 1)
        putenv(p);
    return 0;
}

static int should_ro(const char *name)
{
    size_t len = strlen(name);
    if (!strcmp(name, "super"))  return 1;
    if (!strcmp(name, "misc"))   return 1;
    if (!strcmp(name, "steady")) return 1;
    if (len >= 2 && name[len - 2] == '_' &&
        (name[len - 1] == 'a' || name[len - 1] == 'b'))
        return 1;
    return 0;
}

static int set_partitions_ro(void)
{
    DIR *dir = opendir("/dev/block/by-name");
    if (!dir)
        return -1;

    struct dirent *ent;
    while ((ent = readdir(dir))) {
        if (!should_ro(ent->d_name))
            continue;

        char path[128];
        snprintf(path, sizeof(path), "/dev/block/by-name/%s", ent->d_name);

        int fd = open(path, O_RDONLY);
        if (fd < 0)
            continue;

        struct stat st;
        if (fstat(fd, &st) == 0 && S_ISBLK(st.st_mode)) {
            int on = 1;
            ioctl(fd, BLKROSET, &on);
        }
        close(fd);
    }

    closedir(dir);
    return 0;
}

static int late_load_running(void)
{
    DIR *d = opendir("/proc");
    if (!d)
        return 0;
    struct dirent *e;
    char path[64], buf[256];
    int found = 0;
    while ((e = readdir(d)) != NULL) {
        char *end;
        strtol(e->d_name, &end, 10);
        if (*end) continue;
        snprintf(path, sizeof(path), "/proc/%s/cmdline", e->d_name);
        int fd = open(path, O_RDONLY | O_CLOEXEC);
        if (fd < 0) continue;
        int n = read(fd, buf, sizeof(buf) - 1);
        close(fd);
        if (n <= 0) continue;
        buf[n] = '\0';
        for (int i = 0; i < n; i++)
            if (!buf[i]) buf[i] = ' ';
        if (strstr(buf, "ksud") && strstr(buf, "late-load")) {
            found = 1;
            break;
        }
    }
    closedir(d);
    return found;
}

static int run_ctx(const char *ctx, char *const argv[])
{
    pid_t pid = fork();
    if (pid < 0)
        return -1;
    if (pid == 0) {
        if (ctx) {
            int fd = open("/proc/self/attr/exec", O_WRONLY);
            if (fd >= 0) { write(fd, ctx, strlen(ctx)); close(fd); }
        }
        execv(argv[0], argv);
        _exit(127);
    }
    int status;
    waitpid(pid, &status, 0);
    return WIFEXITED(status) ? WEXITSTATUS(status) : -1;
}

static void touch(const char *path)
{
    int fd = open(path, O_CREAT | O_WRONLY, 0666);
    if (fd >= 0)
        close(fd);
}

static void set_selinux_enforce(int enforcing)
{
    int fd = open("/sys/fs/selinux/enforce", O_WRONLY);
    if (fd >= 0) {
        const char *val = enforcing ? "1" : "0";
        write(fd, val, 1);
        close(fd);
    }
}

int main(void)
{
    touch("/dev/dfm1");
    init_stage_paths();
    char su_manager[256];
    int selinux_enforcing = 1, allow_shell = 0;
    if (read_conf(su_manager, sizeof(su_manager), &selinux_enforcing, &allow_shell) != 0) {
        touch("/dev/dfme0");
        return 1;
    }

    touch("/dev/dfm2");
    if (adopt_zygote_env())
        touch("/dev/dfmw0");

    touch("/dev/dfm3");
    if (set_partitions_ro())
        touch("/dev/dfmw1");

    touch("/dev/dfm5");
    char *argv_shell[] = { g_ksud_stage, "late-load", "--package-name", su_manager, "--allow-shell", NULL };
    char *argv_plain[] = { g_ksud_stage, "late-load", "--package-name", su_manager, NULL };
    if (run_ctx(NULL, allow_shell ? argv_shell : argv_plain) == 0) {
        while (late_load_running()) sleep(1);
        if (selinux_enforcing) {
            set_selinux_enforce(1);
        }
        touch("/dev/dfm6");
    } else {
        touch("/dev/dfme2");
    }

    return 0;
}
