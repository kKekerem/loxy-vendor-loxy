/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <cstdint>
#include <deque>
#include <vector>

namespace loxy {

/** The snake one plays while the phone is updated (406.8i): the game itself, without a look. */
class Yilan {
 public:
  static constexpr int EN = 15, BOY = 18;
  enum class Yon { SAG, ALT, SOL, UST };
  struct Hucre {
    int x, y;
    bool operator==(const Hucre& o) const { return x == o.x && y == o.y; }
  };

  explicit Yilan(uint32_t tohum) : zar_(tohum | 1u) { basla(); }

  void basla();
  /** Turns at the next cell; two turns can wait, so a quick corner is not lost. */
  void don(Yon y);
  /** A quarter turn, for those who play with the two volume keys. */
  void cevir(bool saga);
  /** Turns towards the food when that is free: the snake plays by itself. */
  void oyna();
  void adim(float sn);

  const std::deque<Hucre>& govde() const { return govde_; }
  /** The cell the tail has just left: it is drawn on its way. */
  Hucre kuyruk() const { return kuyruk_; }
  Hucre yem() const { return yem_; }
  /** How far the head is on its way into its cell, 0..1. */
  float yol() const { return bitti_ ? 1.f : yol_; }
  int skor() const { return skor_; }
  int enIyi() const { return enIyi_; }
  bool bitti() const { return bitti_; }
  struct Yer {
    float x, y;
  };
  /** The line through the middle of the body as it is at this moment, from the head to the tail, in cells. */
  std::vector<Yer> cizgi() const {
    const auto orta = [](const Hucre& h) { return Yer{static_cast<float>(h.x) + 0.5f, static_cast<float>(h.y) + 0.5f}; };
    const auto arada = [](Yer a, Yer b, float k) { return Yer{a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k}; };
    std::vector<Yer> c;
    c.push_back(arada(orta(govde_[1]), orta(govde_[0]), yol()));
    for (size_t i = 1; i < govde_.size(); i++) c.push_back(orta(govde_[i]));
    c.push_back(arada(orta(kuyruk_), c.back(), yol()));
    return c;
  }
  /** Counts up with everything that is eaten. */
  int yenen() const { return yenen_; }

 private:
  uint32_t zar();
  void yemKoy();
  void ilerle();

  uint32_t zar_;
  std::deque<Hucre> govde_;
  Hucre kuyruk_{0, 0}, yem_{0, 0};
  Yon yon_ = Yon::SAG;
  std::deque<Yon> bekleyen_;
  float yol_ = 0.f;
  int skor_ = 0, enIyi_ = 0, yenen_ = 0;
  bool bitti_ = false;
};

}  // namespace loxy
