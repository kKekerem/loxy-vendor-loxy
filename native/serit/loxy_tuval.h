/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <vector>

namespace loxy {

inline float sinirla(float v, float a = 0.f, float b = 1.f) { return std::min(b, std::max(a, v)); }
inline float ara(float a, float b, float k) { return a + (b - a) * k; }

/** A value on its way to a target, moved by a spring and never by a clock: {stiffness, damping} as everywhere in Loxy. */
class Yay {
 public:
  Yay(float k, float z, float ilk = 0.f) : k_(k), z_(z), x_(ilk), hedef_(ilk) {}
  void hedef(float h) { hedef_ = h; }
  void koy(float x) {
    x_ = hedef_ = x;
    v_ = 0.f;
  }
  /** A push: so much faster from now on. */
  void it(float v) { v_ += v; }
  void adim(float sn) {
    // small equal steps: a late frame makes the spring neither jump nor blow up
    const int n = std::max(1, static_cast<int>(std::ceil(sn * 240.f)));
    const float dt = sn / static_cast<float>(n), c = 2.f * z_ * std::sqrt(k_);
    for (int i = 0; i < n; i++) {
      v_ += (k_ * (hedef_ - x_) - c * v_) * dt;
      x_ += v_ * dt;
    }
  }
  float deger() const { return x_; }
  float hedefi() const { return hedef_; }
  float hizi() const { return v_; }

 private:
  float k_, z_, x_, hedef_, v_ = 0.f;
};

/** 0..255 each. */
struct Renk {
  float r = 0.f, g = 0.f, b = 0.f;
  float parlak() const { return (0.299f * r + 0.587f * g + 0.114f * b) / 255.f; }
};
inline Renk karis(const Renk& a, const Renk& b, float k) { return {ara(a.r, b.r, k), ara(a.g, b.g, k), ara(a.b, b.b, k)}; }

constexpr Renk BEYAZ{255.f, 255.f, 255.f}, SIYAH{0.f, 0.f, 0.f}, GRI{152.f, 152.f, 159.f};
constexpr float KENAR = 1.25f;  // half a dp: the razor-thin line of every Loxy part

struct Kutu {
  float x0 = 0.f, y0 = 0.f, x1 = 0.f, y1 = 0.f;
  bool icinde(float x, float y) const { return x >= x0 && x < x1 && y >= y0 && y < y1; }
  float ortaX() const { return (x0 + x1) / 2.f; }
  float ortaY() const { return (y0 + y1) / 2.f; }
};

/**
 * A picture of the whole screen on black. It remembers where something was drawn, so that the next frame clears only that.
 * The caller keeps the picture; nobody else may draw into it.
 */
class Tuval {
 public:
  /** Order of the bytes of a pixel: R G B X, B G R X or X R G B. */
  enum class Sira { RGBX, BGRX, XRGB };

  Tuval(int en, int boy, Sira sira) : en_(en), boy_(boy), kesAlt_(boy) {
    for (int i = 0; i < 3; i++) kanal_[i] = sira == Sira::BGRX ? 2 - i : sira == Sira::XRGB ? i + 1 : i;
    bos_[sira == Sira::XRGB ? 0 : 3] = 255;
    kirli_.assign(static_cast<size_t>(boy), {0, en});
  }

  int en() const { return en_; }
  int boy() const { return boy_; }

  void basla(uint8_t* piksel, size_t satirBayt) {
    p_ = piksel;
    satir_ = satirBayt;
    uint32_t bos;
    std::copy(bos_, bos_ + 4, reinterpret_cast<uint8_t*>(&bos));
    for (int y = 0; y < boy_; y++) {
      Aralik& a = kirli_[static_cast<size_t>(y)];
      if (a.x0 < a.x1) {
        uint32_t* q = reinterpret_cast<uint32_t*>(p_ + static_cast<size_t>(y) * satir_);
        std::fill(q + a.x0, q + a.x1, bos);
      }
      a = {en_, 0};
    }
    kes(0, boy_);
  }

  /** Nothing is drawn above [ust] and below [alt] from now on. */
  void kes(int ust, int alt) {
    kesUst_ = std::max(0, ust);
    kesAlt_ = std::min(boy_, alt);
  }
  int kesUst() const { return kesUst_; }
  int kesAlt() const { return kesAlt_; }

  /** Lays a colour over a pixel with the given strength. */
  void ustune(int x, int y, const Renk& c, float a) {
    if (x < 0 || x >= en_ || y < kesUst_ || y >= kesAlt_ || a <= 0.f) return;
    uint8_t* q = p_ + static_cast<size_t>(y) * satir_ + static_cast<size_t>(x) * 4;
    const int k = static_cast<int>(std::min(a, 1.f) * 256.f + 0.5f);
    karistir(&q[kanal_[0]], c.r, k);
    karistir(&q[kanal_[1]], c.g, k);
    karistir(&q[kanal_[2]], c.b, k);
    Aralik& s = kirli_[static_cast<size_t>(y)];
    if (x < s.x0) s.x0 = x;
    if (x >= s.x1) s.x1 = x + 1;
  }

  float parlak(int x, int y) const {
    if (x < 0 || x >= en_ || y < 0 || y >= boy_) return 0.f;
    const uint8_t* q = p_ + static_cast<size_t>(y) * satir_ + static_cast<size_t>(x) * 4;
    return Renk{static_cast<float>(q[kanal_[0]]), static_cast<float>(q[kanal_[1]]), static_cast<float>(q[kanal_[2]])}.parlak();
  }

  void nokta(float x, float y, float r, const Renk& c, float a) {
    if (r <= 0.f || a <= 0.f) return;
    const int x0 = static_cast<int>(std::floor(x - r - 0.5f)), x1 = static_cast<int>(std::ceil(x + r + 0.5f));
    const int y0 = static_cast<int>(std::floor(y - r - 0.5f)), y1 = static_cast<int>(std::ceil(y + r + 0.5f));
    for (int j = y0; j < y1; j++) {
      const float dy = static_cast<float>(j) + 0.5f - y;
      for (int i = x0; i < x1; i++) {
        const float dx = static_cast<float>(i) + 0.5f - x;
        const float d = r + 0.5f - std::sqrt(dx * dx + dy * dy);
        if (d > 0.f) ustune(i, j, c, a * std::min(1.f, d));
      }
    }
  }

  /** Signed distance to a box with round corners. Large corners run into the sides without a kink; a capsule stays a capsule. */
  static float uzaklik(const Kutu& k, float r, float x, float y) {
    const float yx = (k.x1 - k.x0) / 2.f, yy = (k.y1 - k.y0) / 2.f;
    const float qx = std::fabs(x - k.ortaX()) - yx + r, qy = std::fabs(y - k.ortaY()) - yy + r;
    if (qx <= 0.f || qy <= 0.f) return std::max(qx, qy) - r;
    const float a = qx * qx, b = qy * qy, daire = std::sqrt(a + b);
    if (r >= std::min(yx, yy) - 0.5f) return daire - r;
    return (daire + std::sqrt(std::sqrt(a * a + b * b))) * 0.5f - r;  // between the circle and the squircle
  }

  void dolu(const Kutu& k, float r, const Renk& c, float a) { kutu(k, r, c, a, 0.f, 1.f); }

  /** A part of Loxy: one flat tone and the edge line, lit from above, half transparent where no light comes (419). */
  void parca(const Kutu& k, float r, const Renk& c, float a, float guc) { kutu(k, r, c, a * guc, guc, 1.f); }

 private:
  struct Aralik {
    int x0, x1;
  };

  static void karistir(uint8_t* h, float c, int k) {
    *h = static_cast<uint8_t>((static_cast<int>(*h) * (256 - k) + static_cast<int>(c) * k + 128) >> 8);
  }

  void kutu(const Kutu& k, float r, const Renk& c, float a, float kenar, float) {
    r = std::min({r, (k.x1 - k.x0) / 2.f, (k.y1 - k.y0) / 2.f});
    if (r < 0.f) return;
    const int y0 = std::max(kesUst_, static_cast<int>(std::floor(k.y0)) - 1), y1 = std::min(kesAlt_, static_cast<int>(std::ceil(k.y1)) + 1);
    const int x0 = std::max(0, static_cast<int>(std::floor(k.x0)) - 1), x1 = std::min(en_, static_cast<int>(std::ceil(k.x1)) + 1);
    for (int y = y0; y < y1; y++) {
      const float py = static_cast<float>(y) + 0.5f;
      const bool orta = py > k.y0 + r + 2.f && py < k.y1 - r - 2.f;
      const float isik = 0.10f + 0.42f * sinirla(1.f - (py - k.y0) / std::min(k.y1 - k.y0, 2.f * r + 1.f));
      for (int x = x0; x < x1; x++) {
        const float px = static_cast<float>(x) + 0.5f;
        if (orta && px > k.x0 + 2.5f && px < k.x1 - 2.5f) {
          ustune(x, y, c, a);
          continue;
        }
        const float d = uzaklik(k, r, px, py), ic = sinirla(0.5f - d);
        if (ic <= 0.f) continue;
        ustune(x, y, c, a * ic);
        if (kenar > 0.f) ustune(x, y, BEYAZ, ic * sinirla(d + KENAR + 0.5f) * isik * kenar);
      }
    }
  }

  int en_, boy_, kesUst_ = 0, kesAlt_;
  int kanal_[3];
  uint8_t bos_[4] = {0, 0, 0, 0};
  uint8_t* p_ = nullptr;
  size_t satir_ = 0;
  std::vector<Aralik> kirli_;
};

}  // namespace loxy
