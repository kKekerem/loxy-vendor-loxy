/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include "loxy_kaynak.h"

#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

#include <algorithm>
#include <cmath>

namespace loxy {
namespace {

bool var(const unsigned long* b, int no) {
  constexpr int KAC = 8 * sizeof(unsigned long);
  return (b[no / KAC] >> (no % KAC) & 1) != 0;
}

std::string satir(const std::string& yol) {
  char d[128] = {};
  if (const int fd = open(yol.c_str(), O_RDONLY | O_CLOEXEC); fd >= 0) {
    const ssize_t n = TEMP_FAILURE_RETRY(read(fd, d, sizeof(d) - 1));
    close(fd);
    if (n > 0 && d[n - 1] == '\n') d[n - 1] = 0;
  }
  return d;
}

/** Every entry of a folder whose name begins with [bas]. */
std::vector<std::string> icindekiler(const char* klasor, const char* bas) {
  std::vector<std::string> c;
  if (DIR* d = opendir(klasor); d != nullptr) {
    while (const dirent* e = readdir(d)) {
      if (strncmp(e->d_name, bas, strlen(bas)) == 0) c.push_back(std::string(klasor) + "/" + e->d_name);
    }
    closedir(d);
  }
  return c;
}

}  // namespace

std::string zamanYaz(double sn, bool turkce) {
  char d[32];
  const int dk = static_cast<int>(sn) / 60;
  snprintf(d, sizeof(d), "%02d:%04.1f", dk, sn - 60. * dk);
  std::string s = d;
  if (turkce) std::replace(s.begin(), s.end(), '.', ',');
  return s;
}

DosyaKuyrugu::~DosyaKuyrugu() {
  if (fd_ >= 0) close(fd_);
}

void DosyaKuyrugu::oku(int enCok, const std::function<void(const std::string&)>& her) {
  if (fd_ < 0) fd_ = open(ad_.c_str(), O_RDONLY | O_CLOEXEC | O_NONBLOCK);
  if (fd_ < 0) return;
  while (enCok > 0) {
    const size_t son = yarim_.find('\n');
    if (son != std::string::npos) {
      const std::string s = yarim_.substr(0, son);
      yarim_.erase(0, son + 1);
      if (!s.empty()) {
        her(s);
        enCok--;
      }
      continue;
    }
    char d[4096];
    const ssize_t n = TEMP_FAILURE_RETRY(read(fd_, d, sizeof(d)));
    if (n <= 0) return;
    yarim_.append(d, static_cast<size_t>(n));
  }
}

// a fresh reader begins with the oldest line the kernel still has
CekirdekKaydi::CekirdekKaydi() : fd_(open("/dev/kmsg", O_RDONLY | O_CLOEXEC | O_NONBLOCK)) {}

CekirdekKaydi::~CekirdekKaydi() {
  if (fd_ >= 0) close(fd_);
}

void CekirdekKaydi::oku(int enCok, const std::function<void(Sahne::Onem, double, const std::string&)>& her) {
  while (fd_ >= 0 && enCok-- > 0) {
    char d[2048];
    const ssize_t n = TEMP_FAILURE_RETRY(read(fd_, d, sizeof(d) - 1));
    if (n < 0 && errno == EPIPE) continue;  // some lines were overwritten before they were read
    if (n <= 0) return;
    d[n] = 0;
    // "priority,number,microseconds,flags;words"
    unsigned oncelik = 0;
    unsigned long long no = 0, us = 0;
    const char* soz = strchr(d, ';');
    if (soz == nullptr || sscanf(d, "%u,%llu,%llu", &oncelik, &no, &us) != 3) continue;
    std::string s = soz + 1;
    if (const size_t son = s.find('\n'); son != std::string::npos) s.resize(son);
    const unsigned duzey = oncelik & 7;
    if (!s.empty()) her(duzey <= 3 ? Sahne::Onem::HATA : duzey == 4 ? Sahne::Onem::UYARI : Sahne::Onem::AZ, static_cast<double>(us) / 1e6, s);
  }
}

Dokunus::Dokunus(int en, int boy) : en_(en), boy_(boy) {
  for (const std::string& y : icindekiler("/dev/input", "event")) {
    const int fd = open(y.c_str(), O_RDONLY | O_CLOEXEC | O_NONBLOCK);
    if (fd < 0) continue;
    unsigned long mutlak[ABS_CNT / (8 * sizeof(unsigned long)) + 1] = {}, tus[KEY_CNT / (8 * sizeof(unsigned long)) + 1] = {};
    ioctl(fd, EVIOCGBIT(EV_ABS, sizeof(mutlak)), mutlak);
    ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(tus)), tus);
    input_absinfo x = {}, yy = {};
    const bool ekran = var(mutlak, ABS_MT_POSITION_X) && var(mutlak, ABS_MT_POSITION_Y) && ioctl(fd, EVIOCGABS(ABS_MT_POSITION_X), &x) == 0 &&
                       ioctl(fd, EVIOCGABS(ABS_MT_POSITION_Y), &yy) == 0 && x.maximum > x.minimum && yy.maximum > yy.minimum;
    if (!ekran && !var(tus, KEY_VOLUMEUP) && !var(tus, KEY_VOLUMEDOWN)) {
      close(fd);
      continue;
    }
    Aygit a;
    a.fd = fd;
    a.ekran = ekran;
    a.x0 = x.minimum;
    a.x1 = x.maximum;
    a.y0 = yy.minimum;
    a.y1 = yy.maximum;
    aygit_.push_back(a);
  }
}

Dokunus::~Dokunus() {
  for (const Aygit& a : aygit_) close(a.fd);
}

void Dokunus::bitir(Aygit* a, Sahne* s) {
  const float x = (a->x - static_cast<float>(a->x0)) * static_cast<float>(en_) / static_cast<float>(a->x1 - a->x0 + 1);
  const float y = (a->y - static_cast<float>(a->y0)) * static_cast<float>(boy_) / static_cast<float>(a->y1 - a->y0 + 1);
  if (a->basili && !a->basiliydi) {
    s->dokun(Sahne::Dokunma::BASLADI, x, y);
  } else if (!a->basili && a->basiliydi) {
    s->dokun(Sahne::Dokunma::BITTI, x, y);
  } else if (a->basili && a->oynadi) {
    s->dokun(Sahne::Dokunma::OYNADI, x, y);
  }
  a->basiliydi = a->basili;
  a->oynadi = false;
}

void Dokunus::oku(Sahne* s) {
  for (Aygit& a : aygit_) {
    input_event e[32];
    for (ssize_t n; (n = TEMP_FAILURE_RETRY(read(a.fd, e, sizeof(e)))) > 0;) {
      for (const input_event* o = e; o < e + n / static_cast<ssize_t>(sizeof(input_event)); o++) {
        if (o->type == EV_KEY && o->value == 1 && (o->code == KEY_VOLUMEUP || o->code == KEY_VOLUMEDOWN)) s->tus(o->code == KEY_VOLUMEUP);
        if (!a.ekran) continue;
        if (o->type == EV_SYN && o->code == SYN_REPORT) bitir(&a, s);
        if (o->type != EV_ABS) continue;
        if (o->code == ABS_MT_SLOT) a.yuva = o->value;
        if (o->code == ABS_MT_TRACKING_ID) {
          // the first finger is the one that counts until it is lifted
          if (o->value >= 0 && !a.basili) {
            a.parmak = a.yuva;
            a.basili = true;
          } else if (o->value < 0 && a.yuva == a.parmak) {
            a.basili = false;
          }
        }
        if (a.yuva != a.parmak) continue;
        if (o->code == ABS_MT_POSITION_X) a.x = static_cast<float>(o->value), a.oynadi = true;
        if (o->code == ABS_MT_POSITION_Y) a.y = static_cast<float>(o->value), a.oynadi = true;
      }
    }
  }
}

Sicaklik::Sicaklik() {
  for (const std::string& y : icindekiler("/sys/class/thermal", "thermal_zone")) {
    const std::string tur = satir(y + "/type");
    if (tur.find("cpu") != std::string::npos || tur.find("soc") != std::string::npos) yol_.push_back(y + "/temp");
  }
}

float Sicaklik::oku() const {
  float en = -1.f;
  for (const std::string& y : yol_) {
    // thousandths of a degree; some sensors of this phone answer with a nonsense value while they sleep
    const float c = static_cast<float>(atoi(satir(y).c_str())) / 1000.f;
    if (c > 0.f && c < 125.f) en = std::max(en, c);
  }
  return en;
}

}  // namespace loxy
