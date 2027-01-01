/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

// Loxy Secure's part that runs as root (item 291). An app the user gave root to finds "su" in its own view of /system/xbin
// (Zygote lays kTools there) and that su asks this daemon to run the command. Every other app has no way to it: the
// folder with the program and the socket can only be entered by root and the system.

#define LOG_TAG "loxy_secured"

#include <errno.h>
#include <fcntl.h>
#include <grp.h>
#include <limits.h>
#include <poll.h>
#include <pwd.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/signalfd.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>

#include <fstream>
#include <map>
#include <sstream>

#ifdef __ANDROID__
#include <log/log.h>
#include <selinux/selinux.h>
#else
#define ALOGE(...) (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr))
#define ALOGI(...) ALOGE(__VA_ARGS__)
#endif

#include "wire.h"

extern char** environ;

namespace loxy {
namespace {

#ifndef LOXY_PACKAGES
#define LOXY_PACKAGES "/data/system/packages.list"
#endif
constexpr char kPackages[] = LOXY_PACKAGES;
constexpr char kRootContext[] = "u:r:su:s0";
constexpr uint32_t kPerUser = 100000;
/** After its su is gone a command has this long to end by itself. */
constexpr int kGraceMs = 1500;

/** The app id Android gave to [name] now; an id is given to another app once its owner is removed. */
bool stillOwns(uint32_t uid, const std::string& name) {
    std::ifstream in(kPackages);
    std::string line;
    while (std::getline(in, line)) {
        std::istringstream words(line);
        std::string package;
        uint32_t id;
        if (words >> package >> id && package == name) return id % kPerUser == uid % kPerUser;
    }
    return false;
}

/** Whether the user gave root to the app with this [uid]; root itself has it. */
bool allowed(uint32_t uid) {
    if (uid == 0) return true;
    std::ifstream in(kGrants);
    std::string line;
    if (!std::getline(in, line) || line != "on") return false;
    while (std::getline(in, line)) {
        std::istringstream words(line);
        uint32_t id;
        std::string package;
        if (words >> id >> package && id == uid && stillOwns(uid, package)) return true;
    }
    return false;
}

/** The time each app last used it, for the page in the settings. */
void note(uint32_t uid) {
    if (uid == 0) return;
    std::map<uint32_t, long long> all;
    {
        std::ifstream in(kUses);
        uint32_t id;
        long long when;
        while (in >> id >> when) all[id] = when;
    }
    all[uid] = time(nullptr);
    const std::string temp = std::string(kUses) + "." + std::to_string(getpid());
    {
        std::ofstream out(temp);
        for (const auto& [id, when] : all) out << id << ' ' << when << '\n';
        if (!out.flush()) return;
    }
    struct stat s;
    if (stat(kDir, &s) == 0 && chown(temp.c_str(), s.st_uid, s.st_gid) == 0) chmod(temp.c_str(), 0600);
    rename(temp.c_str(), kUses);
}

struct Command {
    Ask ask;
    std::string cwd;
    std::string shell;
    std::vector<std::string> args;
    std::vector<std::string> env;
};

bool readCommand(int conn, Command* c, std::vector<int>* fds) {
    if (!receiveWithFds(conn, &c->ask, sizeof(c->ask), fds)) return false;
    const Ask& a = c->ask;
    if (a.magic != kMagic || fds->size() != 3 || a.bytes > kMaxBytes || a.groupCount > kMaxGroups) return false;
    std::string data(a.bytes, 0);
    if (!readFully(conn, data.data(), data.size()) || data.empty() || data.back() != 0) return false;
    std::vector<std::string> all;
    for (size_t at = 0; at < data.size(); at += all.back().size() + 1) all.emplace_back(data.c_str() + at);
    if (all.size() != 2ull + a.argCount + a.envCount) return false;
    c->cwd = all[0];
    c->shell = all[1];
    c->args.assign(all.begin() + 2, all.begin() + 2 + a.argCount);
    c->env.assign(all.begin() + 2 + a.argCount, all.end());
    return true;
}

/** A terminal of its own for the command, the size and the keys of the one [like]. */
int terminal(int like, std::string* name) {
    int master = posix_openpt(O_RDWR | O_NOCTTY | O_CLOEXEC);
    char path[PATH_MAX];
    if (master < 0 || grantpt(master) != 0 || unlockpt(master) != 0 || ptsname_r(master, path, sizeof(path)) != 0) {
        if (master >= 0) close(master);
        return -1;
    }
    winsize w;
    if (ioctl(like, TIOCGWINSZ, &w) == 0) ioctl(master, TIOCSWINSZ, &w);
    termios t;
    if (tcgetattr(like, &t) == 0) tcsetattr(master, TCSANOW, &t);
    *name = path;
    return master;
}

void put(const char* file, const char* text) {
    int fd = open(file, O_WRONLY | O_CLOEXEC);
    if (fd < 0) return;
    writeFully(fd, text, strlen(text));
    close(fd);
}

[[noreturn]] void run(const Command& c, const std::vector<int>& fds, const std::string& tty) {
    sigset_t none;
    sigemptyset(&none);
    sigprocmask(SIG_SETMASK, &none, nullptr);
    signal(SIGCHLD, SIG_DFL);
    signal(SIGPIPE, SIG_DFL);
    setsid();
    // not as hard to kill as the daemon
    put("/proc/self/oom_score_adj", "0");

    int slave = -1;
    if (!tty.empty()) {
        slave = open(tty.c_str(), O_RDWR | O_CLOEXEC);
        if (slave >= 0) ioctl(slave, TIOCSCTTY, 0);
    }
    // away from 0..2 first, so that none is overwritten before it was used
    int own[3];
    for (int i = 0; i < 3; i++) own[i] = fcntl(slave >= 0 && isatty(fds[i]) ? slave : fds[i], F_DUPFD_CLOEXEC, 3);
    for (int i = 0; i < 3; i++) dup2(own[i], i);

    const Ask& a = c.ask;
    if (a.keepEnv) clearenv();
    for (const std::string& e : c.env) {
        const size_t at = e.find('=');
        if (at != std::string::npos) setenv(e.substr(0, at).c_str(), e.c_str() + at + 1, 1);
    }
    const passwd* who = getpwuid(a.uid);
    if (!a.keepEnv) {
        setenv("HOME", who != nullptr && who->pw_dir != nullptr ? who->pw_dir : "/", 1);
        setenv("SHELL", c.shell.c_str(), 1);
        if (who != nullptr) {
            setenv("USER", who->pw_name, 1);
            setenv("LOGNAME", who->pw_name, 1);
        }
    }
    const char* path = getenv("PATH");
    setenv("PATH", (std::string(kTools) + ":" + (path != nullptr ? path : "/system/bin")).c_str(), 1);
    if (chdir(a.login ? getenv("HOME") != nullptr ? getenv("HOME") : "/" : c.cwd.c_str()) != 0 && chdir("/") != 0) _exit(1);

    std::vector<gid_t> groups(a.groups, a.groups + a.groupCount);
    const gid_t gid = a.hasGid ? a.gid : a.groupCount > 0 ? a.groups[0] : a.uid;
    if (setgroups(groups.size(), groups.data()) != 0 || setresgid(gid, gid, gid) != 0 || setresuid(a.uid, a.uid, a.uid) != 0) {
        dprintf(2, "su: %s\n", strerror(errno));
        _exit(1);
    }
#ifdef __ANDROID__
    if (security_check_context(kRootContext) == 0) setexeccon(kRootContext);
#endif

    const size_t slash = c.shell.rfind('/');
    std::string name = c.shell.substr(slash == std::string::npos ? 0 : slash + 1);
    if (a.login) name = "-" + name;
    std::vector<char*> argv{name.data()};
    char command[] = "-c";
    if (a.hasCommand) argv.push_back(command);
    for (const std::string& s : c.args) argv.push_back(const_cast<char*>(s.c_str()));
    argv.push_back(nullptr);
    execvp(c.shell.c_str(), argv.data());
    dprintf(2, "su: %s: %s\n", c.shell.c_str(), strerror(errno));
    _exit(errno == ENOENT ? 127 : 126);
}

/** One su from its question to the end of its command, in a process of its own. */
void serve(int conn) {
    ucred peer{};
    socklen_t size = sizeof(peer);
    if (getsockopt(conn, SOL_SOCKET, SO_PEERCRED, &peer, &size) != 0) return;
    if (!allowed(peer.uid)) {
        ALOGI("uid %u has no root", peer.uid);
        return;
    }
    Command c;
    std::vector<int> fds;
    if (!readCommand(conn, &c, &fds)) return;

    std::string tty;
    int master = -1;
    for (int fd : fds) {
        if (master < 0 && isatty(fd)) master = terminal(fd, &tty);
    }

    sigset_t child;
    sigemptyset(&child);
    sigaddset(&child, SIGCHLD);
    sigprocmask(SIG_BLOCK, &child, nullptr);
    signal(SIGCHLD, SIG_DFL);
    const int ended = signalfd(-1, &child, SFD_CLOEXEC);
    const pid_t pid = fork();
    if (pid == 0) run(c, fds, tty);
    for (int fd : fds) close(fd);
    const Answer answer{pid > 0, master >= 0};
    const bool told = sendWithFds(conn, &answer, sizeof(answer), master >= 0 ? std::vector<int>{master} : std::vector<int>{});
    if (master >= 0) close(master);
    if (pid < 0) return;
    note(peer.uid);

    int status = 0;
    bool gone = !told;
    if (gone) kill(-pid, SIGHUP);
    pollfd p[2] = {{ended, POLLIN, 0}, {gone ? -1 : conn, POLLIN | POLLRDHUP, 0}};
    while (waitpid(pid, &status, WNOHANG) == 0) {
        const int n = poll(p, 2, gone ? kGraceMs : -1);
        if (n == 0) {
            kill(-pid, SIGKILL);
            kill(pid, SIGKILL);
        } else if (n > 0 && p[0].revents != 0) {
            signalfd_siginfo info;
            if (read(ended, &info, sizeof(info)) < 0) break;
        }
        if (n > 0 && p[1].revents != 0) {
            // the su, or the app it runs in, is gone
            gone = true;
            p[1].fd = -1;
            kill(-pid, SIGHUP);
            kill(-pid, SIGCONT);
        }
    }
    const int32_t code = WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status);
    if (!gone) writeFully(conn, &code, sizeof(code));
}

/** The folder a granted app sees as /system/xbin: this very program under the name su, and the socket. */
int prepare() {
    if (mkdir(kTools, 0755) != 0 && errno != EEXIST) return -1;
    chmod(kTools, 0755);
    if (chdir(kTools) != 0) return -1;
    {
        std::ifstream from("/proc/self/exe", std::ios::binary);
        std::ofstream to("su.new", std::ios::binary | std::ios::trunc);
        to << from.rdbuf();
        if (!from || !to.flush()) return -1;
    }
    if (chmod("su.new", 0755) != 0 || rename("su.new", "su") != 0) return -1;

    unlink(kSocket);
    int s = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    sockaddr_un a{};
    a.sun_family = AF_UNIX;
    // by its short name: the full one would be in /proc/net/unix
    strcpy(a.sun_path, kSocket);
    if (s < 0 || bind(s, reinterpret_cast<sockaddr*>(&a), sizeof(a)) != 0 || chmod(kSocket, 0666) != 0 || listen(s, 16) != 0) return -1;
    return chdir("/") == 0 ? s : -1;
}

int daemonMain() {
    umask(022);
    signal(SIGPIPE, SIG_IGN);
    // the processes that serve end on their own
    signal(SIGCHLD, SIG_IGN);
    const int s = prepare();
    if (s < 0) {
        ALOGE("not started: %s", strerror(errno));
        return 1;
    }
    while (true) {
        const int conn = accept4(s, nullptr, nullptr, SOCK_CLOEXEC);
        if (conn < 0) {
            if (errno != EINTR && errno != ECONNABORTED) usleep(100000);
            continue;
        }
        if (fork() == 0) {
            close(s);
            serve(conn);
            _exit(0);
        }
        close(conn);
    }
}

}  // namespace
}  // namespace loxy

int main(int argc, char** argv) {
    const char* slash = strrchr(argv[0], '/');
    if (strcmp(slash != nullptr ? slash + 1 : argv[0], "su") == 0) return loxy::suMain(argc, argv);
    return loxy::daemonMain();
}
