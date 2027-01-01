/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <stdint.h>
#include <sys/types.h>

#include <string>
#include <vector>

/** What the su client and the Loxy Secure daemon say to each other, over a stream socket. */
namespace loxy {

#ifndef LOXY_SECURE_DIR
#define LOXY_SECURE_DIR "/data/misc/loxy_secure"
#endif

/** Only root and the system can enter this one. */
constexpr char kDir[] = LOXY_SECURE_DIR;
/** Laid over /system/xbin for an app that has root (Zygote); nobody else can reach it. */
constexpr char kTools[] = LOXY_SECURE_DIR "/xbin";
/** "on", then one line per app that has root: "uid package" (LoxyRoot.java). */
constexpr char kGrants[] = LOXY_SECURE_DIR "/roots";
/** "time uid": the last time each app used it. */
constexpr char kUses[] = LOXY_SECURE_DIR "/uses";
constexpr char kSocket[] = ".s";

constexpr uint32_t kMagic = 0x4c585331;
constexpr uint32_t kMaxBytes = 1 << 20;
constexpr int kMaxGroups = 32;

/** With the client's fds 0, 1 and 2; [bytes] of NUL ended strings follow: cwd, shell, args, env. */
struct Ask {
    uint32_t magic;
    uint32_t uid;
    uint32_t gid;
    uint32_t groupCount;
    uint32_t groups[kMaxGroups];
    uint8_t hasGid;
    uint8_t login;
    uint8_t keepEnv;
    uint8_t hasCommand;
    uint32_t argCount;
    uint32_t envCount;
    uint32_t bytes;
};

/** First answer, with the terminal's own end when [terminal]; the exit code (int32_t) follows when the command ends. */
struct Answer {
    uint32_t allowed;
    uint32_t terminal;
};

bool readFully(int fd, void* to, size_t size);
bool writeFully(int fd, const void* from, size_t size);
bool sendWithFds(int socket, const void* data, size_t size, const std::vector<int>& fds);
bool receiveWithFds(int socket, void* data, size_t size, std::vector<int>* fds);

int suMain(int argc, char** argv);

}  // namespace loxy
