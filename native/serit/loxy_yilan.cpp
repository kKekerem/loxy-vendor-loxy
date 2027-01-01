/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include "loxy_yilan.h"

#include <algorithm>
#include <cstdlib>
#include <vector>

namespace loxy {
namespace {
constexpr int DX[] = {1, 0, -1, 0}, DY[] = {0, 1, 0, -1};
}

uint32_t Yilan::zar() {
  zar_ ^= zar_ << 13;
  zar_ ^= zar_ >> 17;
  zar_ ^= zar_ << 5;
  return zar_;
}

void Yilan::basla() {
  govde_ = {{6, 9}, {5, 9}, {4, 9}, {3, 9}};
  kuyruk_ = {2, 9};
  yon_ = Yon::SAG;
  bekleyen_.clear();
  yol_ = 0.f;
  skor_ = 0;
  bitti_ = false;
  yemKoy();
}

void Yilan::yemKoy() {
  std::vector<Hucre> bos;
  for (int y = 0; y < BOY; y++) {
    for (int x = 0; x < EN; x++) {
      if (std::find(govde_.begin(), govde_.end(), Hucre{x, y}) == govde_.end()) bos.push_back({x, y});
    }
  }
  if (bos.empty()) {
    bitti_ = true;
    return;
  }
  yem_ = bos[zar() % bos.size()];
}

void Yilan::don(Yon y) {
  const Yon once = bekleyen_.empty() ? yon_ : bekleyen_.back();
  // neither the way it goes nor straight back
  if (static_cast<int>(once) % 2 == static_cast<int>(y) % 2 || bekleyen_.size() >= 2) return;
  bekleyen_.push_back(y);
}

void Yilan::cevir(bool saga) {
  const Yon once = bekleyen_.empty() ? yon_ : bekleyen_.back();
  don(static_cast<Yon>((static_cast<int>(once) + (saga ? 1 : 3)) % 4));
}

void Yilan::oyna() {
  if (bitti_ || !bekleyen_.empty()) return;
  int iyi = -1, enAz = 1 << 20;
  for (int y = 0; y < 4; y++) {
    if (y == (static_cast<int>(yon_) + 2) % 4) continue;
    const Hucre h{govde_.front().x + DX[y], govde_.front().y + DY[y]};
    if (h.x < 0 || h.y < 0 || h.x >= EN || h.y >= BOY || std::find(govde_.begin(), govde_.end(), h) != govde_.end()) continue;
    const int uzak = std::abs(h.x - yem_.x) + std::abs(h.y - yem_.y);
    if (uzak < enAz || (uzak == enAz && y == static_cast<int>(yon_))) {
      enAz = uzak;
      iyi = y;
    }
  }
  if (iyi >= 0 && iyi != static_cast<int>(yon_)) don(static_cast<Yon>(iyi));
}

void Yilan::ilerle() {
  if (!bekleyen_.empty()) {
    yon_ = bekleyen_.front();
    bekleyen_.pop_front();
  }
  const int y = static_cast<int>(yon_);
  const Hucre bas{govde_.front().x + DX[y], govde_.front().y + DY[y]};
  const bool yedi = bas == yem_;
  // the tail leaves its cell in the same step, so the head may follow right behind it
  const auto son = yedi ? govde_.end() : govde_.end() - 1;
  if (bas.x < 0 || bas.y < 0 || bas.x >= EN || bas.y >= BOY || std::find(govde_.begin(), son, bas) != son) {
    bitti_ = true;
    enIyi_ = std::max(enIyi_, skor_);
    return;
  }
  govde_.push_front(bas);
  if (yedi) {
    kuyruk_ = govde_.back();
    skor_++;
    yenen_++;
    enIyi_ = std::max(enIyi_, skor_);
    yemKoy();
  } else {
    kuyruk_ = govde_.back();
    govde_.pop_back();
  }
}

void Yilan::adim(float sn) {
  if (bitti_) return;
  // it gets faster with every bite, from five and a half to ten cells a second
  yol_ += sn * std::min(10.f, 5.5f + 0.18f * static_cast<float>(skor_));
  while (yol_ >= 1.f && !bitti_) {
    yol_ -= 1.f;
    ilerle();
  }
}

}  // namespace loxy
