/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

// The su an app that has root finds in /system/xbin. It has no power of its own: the daemon runs the command.

#include <errno.h>
#include <fcntl.h>
#include <getopt.h>
#include <limits.h>
#include <poll.h>
#include <pwd.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <termios.h>
#include <unistd.h>

#include "wire.h"

extern char** environ;

namespace loxy {
namespace {

int gTerminal = -1;  // our own side of the terminal
int gMaster = -1;    // the terminal the command runs in
termios gBefore;
volatile sig_atomic_t gResized = 0;

void usage(FILE* to) {
    fputs("Kullanım: su [seçenekler] [-] [kullanıcı [argümanlar...]]\n"
          "  -c, --command KOMUT       KOMUT'u çalıştır\n"
          "  -g, --group GRUP          birincil grup\n"
          "  -G, --supp-group GRUP     ek grup\n"
          "  -l, --login               oturum kabuğu\n"
          "  -p, --preserve-environment ortamı koru\n"
          "  -s, --shell KABUK         kabuk (/system/bin/sh)\n"
          "  -v, --version             sürüm\n"
          "  -V                        sürüm numarası\n"
          "  -h, --help                bu yardım\n",
          to);
}

/** The path name of our socket, next to the program itself. */
bool address(sockaddr_un* a, int* dir) {
    char self[PATH_MAX];
    ssize_t n = readlink("/proc/self/exe", self, sizeof(self) - 1);
    if (n <= 0) return false;
    self[n] = 0;
    char* slash = strrchr(self, '/');
    if (slash == nullptr) return false;
    *slash = 0;
    *dir = open(self, O_PATH | O_DIRECTORY | O_CLOEXEC);
    a->sun_family = AF_UNIX;
    return *dir >= 0 && snprintf(a->sun_path, sizeof(a->sun_path), "%s/%s", self, kSocket) < static_cast<int>(sizeof(a->sun_path));
}

bool number(const char* s, uint32_t* out) {
    char* end;
    errno = 0;
    unsigned long v = strtoul(s, &end, 10);
    if (errno != 0 || end == s || *end != 0 || v > INT_MAX) return false;
    *out = v;
    return true;
}

uint32_t id(const char* s) {
    uint32_t v;
    if (number(s, &v)) return v;
    if (passwd* p = getpwnam(s)) return p->pw_uid;
    fprintf(stderr, "su: bilinmeyen kullanıcı: %s\n", s);
    exit(1);
}

void giveBack() {
    if (gTerminal >= 0) tcsetattr(gTerminal, TCSAFLUSH, &gBefore);
}

void copySize() {
    winsize w;
    if (ioctl(gTerminal, TIOCGWINSZ, &w) == 0) ioctl(gMaster, TIOCSWINSZ, &w);
}

/** Everything the command's terminal still holds. */
bool drain(int to) {
    char b[4096];
    ssize_t n = TEMP_FAILURE_RETRY(read(gMaster, b, sizeof(b)));
    return n > 0 && writeFully(to, b, n);
}

int carry(int conn, int out) {
    pollfd p[3] = {{conn, POLLIN, 0}, {gMaster, POLLIN, 0}, {isatty(STDIN_FILENO) ? STDIN_FILENO : -1, POLLIN, 0}};
    while (true) {
        if (gResized) {
            gResized = 0;
            copySize();
        }
        if (poll(p, 3, -1) < 0) {
            if (errno == EINTR) continue;
            return 1;
        }
        if (p[1].revents != 0 && !drain(out)) p[1].fd = -1;
        if (p[2].revents != 0) {
            char b[4096];
            ssize_t n = TEMP_FAILURE_RETRY(read(STDIN_FILENO, b, sizeof(b)));
            if (n <= 0 || !writeFully(gMaster, b, n)) p[2].fd = -1;
        }
        if (p[0].revents != 0) {
            int32_t code;
            const bool known = readFully(conn, &code, sizeof(code));
            pollfd left{gMaster, POLLIN, 0};
            while (poll(&left, 1, 0) > 0 && (left.revents & POLLIN) != 0 && drain(out)) {}
            return known ? code : 1;
        }
    }
}

}  // namespace

int suMain(int argc, char** argv) {
    Ask ask{};
    ask.magic = kMagic;
    std::string shell = "/system/bin/sh";
    std::string command;
    bool hasCommand = false;

    const option options[] = {
            {"command", required_argument, nullptr, 'c'}, {"group", required_argument, nullptr, 'g'},
            {"supp-group", required_argument, nullptr, 'G'}, {"help", no_argument, nullptr, 'h'},
            {"login", no_argument, nullptr, 'l'}, {"mount-master", no_argument, nullptr, 'M'},
            {"preserve-environment", no_argument, nullptr, 'p'}, {"shell", required_argument, nullptr, 's'},
            {"version", no_argument, nullptr, 'v'}, {"context", required_argument, nullptr, 'Z'},
            {"target", required_argument, nullptr, 't'}, {nullptr, 0, nullptr, 0},
    };
    // the old spelling of --mount-master; every command already sees all of the storage
    for (int i = 1; i < argc; i++) {
        if (strcmp(argv[i], "-mm") == 0) strcpy(argv[i], "-M");
        if (strcmp(argv[i], "-cn") == 0) strcpy(argv[i], "-z");
    }
    for (int o; (o = getopt_long(argc, argv, "+c:g:G:hlMmps:VvzZ:t:", options, nullptr)) != -1;) {
        switch (o) {
            case 'c':
                // what follows the option belongs to the command
                command = optarg;
                for (; optind < argc; optind++) command = command + " " + argv[optind];
                hasCommand = true;
                break;
            case 'g':
                ask.gid = id(optarg);
                ask.hasGid = 1;
                break;
            case 'G':
                if (ask.groupCount < kMaxGroups) ask.groups[ask.groupCount++] = id(optarg);
                break;
            case 'h':
                usage(stdout);
                return 0;
            case 'l':
                ask.login = 1;
                break;
            case 'm':
            case 'p':
                ask.keepEnv = 1;
                break;
            case 's':
                shell = optarg;
                break;
            case 'V':
                puts("1");
                return 0;
            case 'v':
                puts("1:LOXY");
                return 0;
            case 'M':
            case 'z':
            case 'Z':
            case 't':
                break;
            default:
                usage(stderr);
                return 2;
        }
    }
    if (optind < argc && strcmp(argv[optind], "-") == 0) {
        ask.login = 1;
        optind++;
    }
    if (optind < argc) ask.uid = id(argv[optind++]);
    // "su 0 -c ls" is as usual as "su -c ls"
    if (!hasCommand && optind + 1 < argc && strcmp(argv[optind], "-c") == 0) {
        command = argv[optind + 1];
        for (int i = optind + 2; i < argc; i++) command = command + " " + argv[i];
        hasCommand = true;
        optind = argc;
    }

    std::string data;
    auto add = [&data](const std::string& s) { data.append(s.c_str(), s.size() + 1); };
    char cwd[PATH_MAX];
    add(getcwd(cwd, sizeof(cwd)) != nullptr ? cwd : "/");
    add(shell);
    if (hasCommand) {
        ask.hasCommand = 1;
        ask.argCount = 1;
        add(command);
    } else {
        for (; optind < argc; optind++, ask.argCount++) add(argv[optind]);
    }
    for (char** e = environ; *e != nullptr; e++) {
        if (ask.keepEnv || strncmp(*e, "TERM=", 5) == 0) {
            add(*e);
            ask.envCount++;
        }
    }
    ask.bytes = data.size();
    if (data.size() > kMaxBytes) {
        fputs("su: komut çok uzun\n", stderr);
        return 1;
    }

    // a command started without them must not get somebody else's file in their place
    for (int fd = 0; fd < 3; fd++) {
        if (fcntl(fd, F_GETFD) < 0) open("/dev/null", O_RDWR);
    }
    sockaddr_un a{};
    int dir = -1;
    int conn = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (conn < 0 || !address(&a, &dir) || connect(conn, reinterpret_cast<sockaddr*>(&a), sizeof(a)) != 0) {
        fprintf(stderr, "su: %s\n", strerror(errno));
        return 1;
    }
    Answer answer{};
    std::vector<int> fds;
    if (!sendWithFds(conn, &ask, sizeof(ask), {0, 1, 2}) || !writeFully(conn, data.data(), data.size()) ||
        !receiveWithFds(conn, &answer, sizeof(answer), &fds) || !answer.allowed) {
        fputs("su: izin yok\n", stderr);
        return 1;
    }
    if (!answer.terminal || fds.empty()) {
        int32_t code;
        return readFully(conn, &code, sizeof(code)) ? code : 1;
    }

    gMaster = fds[0];
    for (int fd = 0; fd < 3 && gTerminal < 0; fd++) {
        if (isatty(fd)) gTerminal = fd;
    }
    if (tcgetattr(gTerminal, &gBefore) == 0) {
        termios raw = gBefore;
        cfmakeraw(&raw);
        tcsetattr(gTerminal, TCSAFLUSH, &raw);
        atexit(giveBack);
    }
    struct sigaction act{};
    act.sa_handler = [](int) { gResized = 1; };
    sigaction(SIGWINCH, &act, nullptr);
    act.sa_handler = [](int s) {
        giveBack();
        _exit(128 + s);
    };
    for (int s : {SIGHUP, SIGINT, SIGQUIT, SIGTERM}) sigaction(s, &act, nullptr);
    copySize();
    return carry(conn, isatty(STDOUT_FILENO) ? STDOUT_FILENO : gTerminal);
}

}  // namespace loxy
