/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

#include "loxy_tuval.h"

namespace loxy {

/** Rubik, letter by letter, for places where there is no font engine: recovery and the boot animation. */
class Yazi {
 public:
  /** The order of TAKIM in tools/bootanim/yazi_uret.py. */
  enum Boy { SAYI, BASLIK, DUGME, SATIR, GUNLUK };

  Yazi();

  float en(Boy b, std::string_view s) const;
  /** How high a capital stands over the base line. */
  float buyuk(Boy b) const;
  void yaz(Tuval* t, Boy b, std::string_view s, float x, float taban, const Renk& renk, float guc) const;
  void ortala(Tuval* t, Boy b, std::string_view s, float x, float taban, const Renk& renk, float guc) const;
  /** A line in the middle of a height instead of on a base line. */
  void ortasina(Tuval* t, Boy b, std::string_view s, float x, float y, const Renk& renk, float guc) const;
  /** The large number, in any size, its middle at (x, y): white, and black where it lies on something bright. */
  void sayi(Tuval* t, std::string_view s, float x, float y, float olcek, float guc) const;

  /** Cuts [s] into lines not wider than [en]; the lines after the first are [girinti] narrower. */
  std::vector<std::string> bol(Boy b, const std::string& s, float en, float girinti) const;
  /** [s] shortened with "…" so that it is not wider than [en]. */
  std::string sigdir(Boy b, const std::string& s, float en) const;

 private:
  template <typename F>
  float gez(Boy b, std::string_view s, F&& her) const;

  std::vector<uint8_t> ortu_;
};

}  // namespace loxy
