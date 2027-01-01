/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <functional>
#include <string>
#include <vector>

#include "loxy_sahne.h"

namespace loxy {

/** Where the update screen gets its lines, its touches and its temperature from: the phone itself, without Android above it. */

/** mm:ss,s since the phone was switched on, as the log shows it. */
std::string zamanYaz(double sn, bool turkce);

/** A text file that grows, line by line. */
class DosyaKuyrugu {
 public:
  explicit DosyaKuyrugu(std::string ad) : ad_(std::move(ad)) {}
  ~DosyaKuyrugu();
  /** What has come since the last call, at most [enCok] lines at once. */
  void oku(int enCok, const std::function<void(const std::string&)>& her);

 private:
  std::string ad_, yarim_;
  int fd_ = -1;
};

/** The kernel's whole log, from its first line on. */
class CekirdekKaydi {
 public:
  CekirdekKaydi();
  ~CekirdekKaydi();
  void oku(int enCok, const std::function<void(Sahne::Onem, double sn, const std::string&)>& her);

 private:
  int fd_;
};

/** The touch screen and the volume keys, read where the kernel puts them. */
class Dokunus {
 public:
  Dokunus(int en, int boy);
  ~Dokunus();
  Dokunus(const Dokunus&) = delete;
  Dokunus& operator=(const Dokunus&) = delete;
  /** Everything that happened since the last call. */
  void oku(Sahne* s);

 private:
  struct Aygit {
    int fd;
    bool ekran;
    int x0, x1, y0, y1;
    float x = 0.f, y = 0.f;
    int yuva = 0, parmak = -1;  // the slot that is spoken of, and the one of the finger that came first
    bool basili = false, basiliydi = false, oynadi = false;
  };
  void bitir(Aygit* a, Sahne* s);

  int en_, boy_;
  std::vector<Aygit> aygit_;
};

/** The warmest processor sensor in degrees, or below zero when there is none. */
class Sicaklik {
 public:
  Sicaklik();
  float oku() const;

 private:
  std::vector<std::string> yol_;
};

}  // namespace loxy
