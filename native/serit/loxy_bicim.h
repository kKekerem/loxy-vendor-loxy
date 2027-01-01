/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <array>
#include <memory>

#include "loxy_tuval.h"
#include "loxy_yilan.h"

namespace loxy {

/** How the update ended. */
enum class Son { YOK, OLDU, OLMADI, YARIM };

/** What a look of the update screen has to know in every frame. */
struct Durum {
  int asama = 0;                     // 0: the new system is written, 1: it is read back, 2: the apps are compiled
  float oran = 0.f;                  // how much of this stage is done; the round fills from the bottom upwards
  std::array<Renk, 3> renk;          // the colour of each stage
  Son son = Son::YOK;
  float cx = 0.f, cy = 0.f, r = 0.f;  // where the round stands now
  float acik = 0.f;                  // 1: the part for the curious is open below it
  float oyun = 0.f;                  // 1: the snake is there
  std::array<Kutu, 3> yazi;          // where words and the button stand
  Kutu alan;                         // where the snake lives
  const Yilan* yilan = nullptr;

  Renk sonRengi() const {
    // the system's own green, red and orange (LoxyColors, dark)
    return son == Son::OLMADI ? Renk{255.f, 66.f, 69.f} : son == Son::YARIM ? Renk{255.f, 146.f, 48.f} : Renk{48.f, 209.f, 88.f};
  }
};

constexpr Renk YILAN_RENGI{48.f, 209.f, 88.f}, YEM_RENGI{255.f, 66.f, 69.f};

/** The line of the sign at the end, around its middle: one or two strokes, and the point of the exclamation mark. */
struct Isaret {
  struct Cizgi {
    float x0, y0, x1, y1;
  };
  Cizgi cizgi[2];
  float pay;  // how much of the whole way the first stroke is
};

inline const Isaret& isaret(Son s) {
  static constexpr Isaret TIK{{{-128.f, 8.f, -42.f, 92.f}, {-42.f, 92.f, 134.f, -86.f}}, 0.33f};
  static constexpr Isaret CARPI{{{-96.f, -96.f, 96.f, 96.f}, {96.f, -96.f, -96.f, 96.f}}, 0.5f};
  static constexpr Isaret UNLEM{{{0.f, -138.f, 0.f, 30.f}, {0.f, 126.f, 0.f, 126.5f}}, 0.8f};
  return s == Son::OLMADI ? CARPI : s == Son::YARIM ? UNLEM : TIK;
}

/** One of the looks: merging drops or thousands of points. */
class Bicim {
 public:
  virtual ~Bicim() = default;
  /** One more real piece of the system is through the stage. */
  virtual void vur() = 0;
  virtual void adim(float sn, const Durum& d) = 0;
  virtual void ciz(Tuval* t, const Durum& d) const = 0;
  /** True when the sign stands. */
  virtual bool bitti() const = 0;
};

std::unique_ptr<Bicim> damlaBicimi(int en, int boy, uint32_t tohum);
std::unique_ptr<Bicim> noktaBicimi(int en, int boy, uint32_t tohum);

/** xorshift: enough to scatter drops and points. */
class Zar {
 public:
  explicit Zar(uint32_t tohum) : s_(tohum | 1u) {}
  /** 0..1 */
  float operator()() {
    s_ ^= s_ << 13;
    s_ ^= s_ >> 17;
    s_ ^= s_ << 5;
    return static_cast<float>(s_ >> 8) / 16777216.f;
  }
  float arasi(float a, float b) { return ara(a, b, (*this)()); }

 private:
  uint32_t s_;
};

}  // namespace loxy
