/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include "wire.h"

#include <errno.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

namespace loxy {

bool readFully(int fd, void* to, size_t size) {
    char* p = static_cast<char*>(to);
    while (size > 0) {
        ssize_t n = TEMP_FAILURE_RETRY(read(fd, p, size));
        if (n <= 0) return false;
        p += n;
        size -= n;
    }
    return true;
}

bool writeFully(int fd, const void* from, size_t size) {
    const char* p = static_cast<const char*>(from);
    while (size > 0) {
        ssize_t n = TEMP_FAILURE_RETRY(write(fd, p, size));
        if (n <= 0) return false;
        p += n;
        size -= n;
    }
    return true;
}

bool sendWithFds(int socket, const void* data, size_t size, const std::vector<int>& fds) {
    iovec io{const_cast<void*>(data), size};
    alignas(cmsghdr) char control[CMSG_SPACE(3 * sizeof(int))] = {};
    msghdr m{};
    m.msg_iov = &io;
    m.msg_iovlen = 1;
    if (!fds.empty()) {
        const size_t bytes = fds.size() * sizeof(int);
        m.msg_control = control;
        m.msg_controllen = CMSG_SPACE(bytes);
        cmsghdr* h = CMSG_FIRSTHDR(&m);
        h->cmsg_level = SOL_SOCKET;
        h->cmsg_type = SCM_RIGHTS;
        h->cmsg_len = CMSG_LEN(bytes);
        memcpy(CMSG_DATA(h), fds.data(), bytes);
    }
    ssize_t n = TEMP_FAILURE_RETRY(sendmsg(socket, &m, MSG_NOSIGNAL));
    return n > 0 && writeFully(socket, static_cast<const char*>(data) + n, size - n);
}

bool receiveWithFds(int socket, void* data, size_t size, std::vector<int>* fds) {
    iovec io{data, size};
    alignas(cmsghdr) char control[CMSG_SPACE(3 * sizeof(int))];
    msghdr m{};
    m.msg_iov = &io;
    m.msg_iovlen = 1;
    m.msg_control = control;
    m.msg_controllen = sizeof(control);
    ssize_t n = TEMP_FAILURE_RETRY(recvmsg(socket, &m, MSG_CMSG_CLOEXEC));
    if (n <= 0) return false;
    for (cmsghdr* h = CMSG_FIRSTHDR(&m); h != nullptr; h = CMSG_NXTHDR(&m, h)) {
        if (h->cmsg_level != SOL_SOCKET || h->cmsg_type != SCM_RIGHTS) continue;
        const size_t count = (h->cmsg_len - CMSG_LEN(0)) / sizeof(int);
        const size_t old = fds->size();
        fds->resize(old + count);
        memcpy(fds->data() + old, CMSG_DATA(h), count * sizeof(int));
    }
    return readFully(socket, static_cast<char*>(data) + n, size - n);
}

}  // namespace loxy
