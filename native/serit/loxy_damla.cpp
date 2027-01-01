/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include <array>
#include <cmath>
#include <vector>

#include "loxy_bicim.h"

namespace loxy {
namespace {

constexpr float BUYUK = 270.f;     // the round the sizes of the drops were chosen for
constexpr int KARO = 16;           // the picture is made in squares; most of them are empty or full
constexpr float KARO_YARI = 11.4f;
constexpr int SUTUN = 48;          // the surface of the liquid
constexpr size_t COK = 26;         // drops in the air at most

/** A drop or a stroke of the sign: a line with round ends. */
struct Hap {
  float x0, y0, x1, y1, r;
  float uzak(float x, float y) const {
    const float ux = x1 - x0, uy = y1 - y0, b = ux * ux + uy * uy, px = x - x0, py = y - y0;
    const float k = b > 0.f ? sinirla((px * ux + py * uy) / b) : 0.f, dx = px - ux * k, dy = py - uy * k;
    return std::sqrt(dx * dx + dy * dy) - r;
  }
};

/** Two shapes as one liquid: where they come within [k] of each other a neck grows between them. */
float birlesik(float a, float b, float k) {
  const float h = std::max(k - std::fabs(a - b), 0.f);
  return std::min(a, b) - h * h / (4.f * k);
}

/** How much light falls on the edge line: [egim] is how the distance grows one pixel further down. */
float isik(float egim) { return 0.12f + 0.52f * sinirla(0.5f - 0.5f * egim); }

/** What is in reach of a square. */
struct Secim {
  const Hap* h[24];
  int n = 0;
  float enAz = 1e9f;

  void sec(const std::vector<Hap>& hepsi, float x, float y, float k) {
    n = 0;
    enAz = 1e9f;
    for (const Hap& p : hepsi) {
      const float u = p.uzak(x, y);
      enAz = std::min(enAz, u);
      if (u < k + KARO_YARI && n < 24) h[n++] = &p;
    }
  }
  float uzak(float x, float y, float k) const {
    float d = 1e6f;
    for (int i = 0; i < n; i++) d = birlesik(d, h[i]->uzak(x, y), k);
    return d;
  }
};

/** A liquid of one colour made of [hepsi]. */
void sivi(Tuval* t, const std::vector<Hap>& hepsi, float k, const Renk& renk, float guc) {
  if (hepsi.empty() || guc <= 0.004f) return;
  Kutu s{1e9f, 1e9f, -1e9f, -1e9f};
  for (const Hap& h : hepsi) {
    s.x0 = std::min({s.x0, h.x0 - h.r, h.x1 - h.r});
    s.y0 = std::min({s.y0, h.y0 - h.r, h.y1 - h.r});
    s.x1 = std::max({s.x1, h.x0 + h.r, h.x1 + h.r});
    s.y1 = std::max({s.y1, h.y0 + h.r, h.y1 + h.r});
  }
  Secim sec;
  for (int ky = static_cast<int>(s.y0) - 4; static_cast<float>(ky) < s.y1 + 4.f; ky += KARO) {
    for (int kx = static_cast<int>(s.x0) - 4; static_cast<float>(kx) < s.x1 + 4.f; kx += KARO) {
      sec.sec(hepsi, static_cast<float>(kx) + 8.f, static_cast<float>(ky) + 8.f, k);
      if (sec.enAz > KARO_YARI + 1.f + k * 0.25f) continue;
      for (int y = ky; y < ky + KARO; y++) {
        for (int x = kx; x < kx + KARO; x++) {
          const float px = static_cast<float>(x) + 0.5f, py = static_cast<float>(y) + 0.5f;
          const float d = sec.uzak(px, py, k), ic = sinirla(0.5f - d);
          if (ic <= 0.f) continue;
          t->ustune(x, y, renk, ic * guc);
          if (d > -KENAR - 0.5f) t->ustune(x, y, BEYAZ, ic * sinirla(d + KENAR + 0.5f) * isik(sec.uzak(px, py + 1.f, k) - d) * guc);
        }
      }
    }
  }
}

/**
 * Item 406.8e: a round of glass and drops of liquid.
 *
 * The edges of the screen are black and empty. With every real piece of the system that is through a stage a drop swells out of
 * them from nothing, each time somewhere else, lets go, is a circle from then on, flies to the round, runs into it as liquid
 * does and falls into what is there already: the level rises from the bottom upwards and its surface swings. At the end drops
 * in the colour of how it went come out all round, rush to the middle and become the sign.
 */
class DamlaBicimi : public Bicim {
 public:
  DamlaBicimi(int en, int, uint32_t tohum) : en_(static_cast<float>(en)), zar_(tohum) {}

  void vur() override { bekler_++; }

  void adim(float sn, const Durum& d) override {
    zaman_ += sn;
    olcek_ = std::max(0.3f, d.r / BUYUK);
    renk_ = ilk_ ? d.renk[static_cast<size_t>(d.asama)]
                 : karis(renk_, d.son != Son::YOK ? d.sonRengi() : d.renk[static_cast<size_t>(d.asama)], 1.f - std::exp(-sn * (d.son != Son::YOK ? 9.f : 5.f)));
    ilk_ = false;
    dolgu_ = d.asama == 0 ? -1.f : 1.f;
    eski_ = d.asama == 0 ? SIYAH : d.renk[static_cast<size_t>(d.asama - 1)];
    if (d.son != Son::YOK) {
      bitis_ += (1.f - bitis_) * (1.f - std::exp(-sn * 7.f));
      eski_ = karis(eski_, renk_, bitis_);
    }
    kap_.adim(sn);
    ez_.adim(sn);
    yat_.adim(sn);
    seviye_ = d.son != Son::YOK ? ara(sinirla(d.oran), 1.3f, bitis_) : sinirla(d.oran);

    doganlar(sn, d);
    ucanlar(sn, d);
    yuzey(sn);
    if (d.son != Son::YOK) son(sn, d);
    oyun(sn, d);
  }

  void ciz(Tuval* t, const Durum& d) const override {
    kurulum(t, d);
    if (d.oyun > 0.004f && d.yilan != nullptr) alan(t, d);
  }

  bool bitti() const override { return cizgi2_.deger() > 0.97f; }

 private:
  /** A drop that swells out of the edge: where, which way is in, how large it will be and how much of it is there. */
  struct Dogan {
    float x, y, nx, ny, r;
    Yay var;
    float merkez() const { return r * (1.55f * var.deger() - 0.85f); }  // from behind the edge to just before it lets go
  };
  struct Ucan {
    float x, y, vx, vy, r, k, yas;
    bool icinde;
  };

  /** [yer] goes once round the three edges drops come from: up the left side, along the top, down the right side. */
  void dogur(float yer, float yan, float r, float k) {
    Dogan g{0.f, 0.f, 0.f, 0.f, r, Yay(k, 1.f)};
    const float boy = 2.f * yan + en_;
    yer *= boy;
    if (yer < yan) {
      g.y = 90.f + yan - yer;
      g.nx = 1.f;
    } else if (yer < yan + en_) {
      g.x = sinirla(yer - yan, 70.f, en_ - 70.f);
      g.ny = 1.f;
    } else {
      g.x = en_;
      g.y = 90.f + yer - yan - en_;
      g.nx = -1.f;
    }
    g.var.hedef(1.f);
    dogan_.push_back(g);
  }

  void doganlar(float sn, const Durum& d) {
    const bool bitis = d.son != Son::YOK;
    if (bitis && !basladi_) {
      constexpr int KAC = 20;
      for (int i = 0; i < KAC; i++) dogur((static_cast<float>(i) + zar_.arasi(0.1f, 0.9f)) / KAC, 1650.f, zar_.arasi(26.f, 58.f), zar_.arasi(150.f, 420.f));
      for (Ucan& u : ucan_) u.k = std::max(u.k, 50.f);
      bekler_ = 0;
    }
    // one after the other: one sees every drop let go
    ara_ = std::max(0.f, ara_ - sn);
    if (!bitis && bekler_ > 0 && ara_ <= 0.f && ucan_.size() + dogan_.size() < COK) {
      bekler_ = std::min(bekler_ - 1, 2);
      ara_ = 0.09f;
      // never where the last ones came from; and beside the part for the curious none comes out while it is open
      float yer = zar_();
      for (int kez = 0; kez < 8 && std::fabs(yer - sonYer_) < 0.16f; kez++) yer = zar_();
      sonYer_ = yer;
      dogur(yer, d.acik > 0.3f ? 380.f : 1500.f, zar_.arasi(19.f, 40.f) * ara(1.f, olcek_, 0.8f), 62.f);
    }
    for (size_t i = 0; i < dogan_.size();) {
      Dogan& g = dogan_[i];
      g.var.adim(sn);
      if (g.var.deger() < 0.94f) {
        i++;
        continue;
      }
      // it lets go, and is thrown a little to one side
      const float m = g.merkez();
      Ucan u{g.x + g.nx * m, g.y + g.ny * m, 0.f, 0.f, g.r, bitis ? zar_.arasi(40.f, 95.f) : zar_.arasi(11.f, 19.f), 0.f, false};
      const float ux = d.cx - u.x, uy = d.cy - u.y, yana = bitis ? zar_.arasi(-0.5f, 0.5f) : zar_.arasi(-0.9f, 0.9f);
      u.vx = -uy * yana * 0.5f + g.nx * 120.f;
      u.vy = ux * yana * 0.5f + g.ny * 120.f;
      ucan_.push_back(u);
      g = dogan_.back();
      dogan_.pop_back();
    }
  }

  void ucanlar(float sn, const Durum& d) {
    const float R = d.r * kap_.deger();
    for (size_t i = 0; i < ucan_.size();) {
      Ucan& u = ucan_[i];
      const float r = u.r;
      const float ux = u.x - d.cx, uy = u.y - d.cy, uz = std::sqrt(ux * ux + uy * uy) + 0.01f;
      bool gitti = false;
      // the edge lets go of it little by little
      u.yas += sn;
      const float cek = u.k * sinirla(0.15f + u.yas * (d.son != Son::YOK ? 7.f : 2.2f));
      if (d.son != Son::YOK) {
        const float c = 2.f * 0.8f * std::sqrt(u.k);
        u.vx += (-cek * ux - c * u.vx) * sn;
        u.vy += (-cek * uy - c * u.vy) * sn;
        gitti = uz < std::max(R * 0.6f, 26.f);
        if (gitti) {
          gelen_++;
          ez_.it((ux * ux - uy * uy) / (uz * uz) * 1.6f);
          yat_.it(2.f * ux * uy / (uz * uz) * 1.6f);
        }
      } else if (!u.icinde) {
        const float c = 2.f * 0.62f * std::sqrt(u.k);
        u.vx += (-cek * ux - c * u.vx) * sn;
        u.vy += (-cek * uy - c * u.vy) * sn;
        if (uz < R - r * 0.4f) {
          u.icinde = true;
          // the round gives way where the drop came in
          ez_.it((ux * ux - uy * uy) / (uz * uz) * 0.34f * u.r / 30.f);
          yat_.it(2.f * ux * uy / (uz * uz) * 0.34f * u.r / 30.f);
        }
      } else {
        u.vy += 2500.f * olcek_ * sn;
        u.vx *= std::exp(-3.2f * sn);
        if (uz > R - r) {
          const float ic = (R - r) / uz;
          u.x = d.cx + ux * ic;
          u.y = d.cy + uy * ic;
          const float nx = ux / uz, ny = uy / uz, v = std::max(0.f, u.vx * nx + u.vy * ny);
          u.vx -= v * nx;
          u.vy -= v * ny;
        }
        const float dip = d.cy + R;
        if (u.y > std::min(su(u.x, d), dip) - r * 0.1f) {
          gitti = true;
          carp((u.x - d.cx) / R, u.r, u.vy / olcek_);
        }
      }
      if (gitti) {
        u = ucan_.back();
        ucan_.pop_back();
        continue;
      }
      u.x += u.vx * sn;
      u.y += u.vy * sn;
      i++;
    }
  }

  /** A drop falls into the liquid at [x], -1 .. 1. */
  void carp(float x, float r, float hiz) {
    const float s = (x + 1.f) * 0.5f * (SUTUN - 1), guc = r / 30.f * sinirla(hiz / 1100.f, 0.35f, 1.3f);
    for (int i = 0; i < SUTUN; i++) {
      const float u = static_cast<float>(i) - s;
      // down in the middle and up on both sides: nothing is added and nothing is lost
      hizlar_[static_cast<size_t>(i)] += guc * 260.f * (1.f - u * u / 18.f) * std::exp(-u * u / 36.f);
    }
  }

  void yuzey(float sn) {
    constexpr int KEZ = 4;
    const float dt = sn / KEZ;
    for (int k = 0; k < KEZ; k++) {
      for (size_t i = 0; i < SUTUN; i++) {
        const float a = su_[i > 0 ? i - 1 : 0], b = su_[i + 1 < SUTUN ? i + 1 : SUTUN - 1];
        hizlar_[i] += (2200.f * (a + b - 2.f * su_[i]) - 30.f * su_[i] - 2.4f * hizlar_[i]) * dt;
      }
      for (size_t i = 0; i < SUTUN; i++) su_[i] += hizlar_[i] * dt;
    }
  }

  /** Where the liquid's surface is over [x] (larger is lower). */
  float su(float x, const Durum& d) const {
    const float R = d.r * std::max(0.05f, kap_.deger()), s = sinirla((x - d.cx) / R * 0.5f + 0.5f) * (SUTUN - 1);
    const int i = std::min(SUTUN - 2, static_cast<int>(s));
    const auto h = [&](int k) { return su_[static_cast<size_t>(std::clamp(k, 0, SUTUN - 1))]; };
    const float k = s - static_cast<float>(i), a = h(i - 1), b = h(i), c = h(i + 1), e = h(i + 2);
    const float dalga = b + 0.5f * k * (c - a + k * (2.f * a - 5.f * b + 4.f * c - e + k * (3.f * (b - c) + e - a)));
    const float durgun = 4.5f * std::sin(s * 0.24f + zaman_ * 1.9f) + 2.5f * std::sin(s * 0.41f - zaman_ * 2.7f);
    // the surface is calm where there is no room for it to swing
    const float yer = sinirla(std::min(seviye_, 1.f - seviye_) * 9.f);
    return d.cy + R + 6.f - (2.f * R + 12.f) * seviye_ + (sinirla(dalga, -46.f, 46.f) + durgun) * olcek_ * yer;
  }

  void son(float sn, const Durum& d) {
    if (!basladi_) {
      basladi_ = true;
      bekleneni_ = static_cast<int>(ucan_.size() + dogan_.size());
      kap_.hedef(0.40f);
    }
    if (!isaret_ && gelen_ >= (bekleneni_ * 6 + 9) / 10 && kap_.deger() < 0.62f) {
      isaret_ = true;
      kap_.hedef(-0.05f);
      kalin_.hedef(1.f);
      cizgi1_.hedef(1.f);
    }
    if (isaret_ && cizgi1_.deger() > 0.72f) cizgi2_.hedef(1.f);
    for (Yay* y : {&kalin_, &cizgi1_, &cizgi2_}) y->adim(sn);
    (void)d;
  }

  /** Everything that is liquid in the scene, without the round. */
  std::vector<Hap> damlalar(const Durum& d) const {
    std::vector<Hap> h;
    for (const Dogan& g : dogan_) {
      const float m = g.merkez(), x = g.x + g.nx * m, y = g.y + g.ny * m;
      h.push_back({x, y, x, y, g.r * sinirla(g.var.deger(), 0.f, 1.1f)});
    }
    for (const Ucan& u : ucan_) h.push_back({u.x, u.y, u.x, u.y, u.r});
    if (isaret_) {
      const Isaret& s = isaret(d.son);
      const float r = 37.f * std::max(0.f, kalin_.deger());
      const auto ekle = [&](const Isaret::Cizgi& c, float k, float kalin) {
        if (k > 0.01f) h.push_back({d.cx + c.x0, d.cy + c.y0, d.cx + ara(c.x0, c.x1, k), d.cy + ara(c.y0, c.y1, k), kalin});
      };
      ekle(s.cizgi[0], cizgi1_.deger(), r);
      ekle(s.cizgi[1], cizgi2_.deger(), d.son == Son::YARIM ? r * 1.15f * sinirla(cizgi2_.deger(), 0.f, 1.3f) : r);
    }
    return h;
  }

  void kurulum(Tuval* t, const Durum& d) const {
    const std::vector<Hap> h = damlalar(d);
    // at the end round and liquid are one and the same
    const float R = std::max(0.f, d.r * kap_.deger()), kisa = ara(1.f, olcek_, 0.6f), KS = ara(34.f, 46.f, bitis_) * kisa, K = ara(56.f, 46.f, bitis_) * kisa;
    const bool kapVar = R > 2.f;
    const float ez = ez_.deger(), yat = yat_.deger();
    const auto kabi = [&](float x, float y) {
      const float dx = x - d.cx, dy = y - d.cy, q2 = dx * dx + dy * dy + 0.01f;
      return std::sqrt(q2) - R * (1.f + (ez * (dx * dx - dy * dy) + yat * 2.f * dx * dy) / q2);
    };
    // the surface once for every column
    std::vector<float> yuz(static_cast<size_t>(t->en()) + KARO);
    for (int x = std::max(0, static_cast<int>(d.cx - R) - 60); kapVar && x < std::min(t->en(), static_cast<int>(d.cx + R) + 60); x++) {
      yuz[static_cast<size_t>(x)] = su(static_cast<float>(x) + 0.5f, d);
    }

    float ust = d.cy - R, alt = d.cy + R;
    for (const Hap& p : h) {
      ust = std::min({ust, p.y0 - p.r, p.y1 - p.r});
      alt = std::max({alt, p.y0 + p.r, p.y1 + p.r});
    }
    Secim s;
    for (int ky = std::max(0, static_cast<int>(ust) - 30); ky < std::min(t->boy(), static_cast<int>(alt) + 30); ky += KARO) {
      for (int kx = 0; kx < t->en(); kx += KARO) {
        const float ox = static_cast<float>(kx) + 8.f, oy = static_cast<float>(ky) + 8.f;
        s.sec(h, ox, oy, K);
        const float kap = kapVar ? kabi(ox, oy) : 1e6f, kenar = std::min({ox, en_ - ox, oy}) + 9.f;
        if (std::min(kap, s.enAz) > KARO_YARI + 1.f + K * 0.25f) continue;
        const bool duz = kap < -KARO_YARI - 2.f - K && s.enAz > K;
        for (int y = ky; y < ky + KARO; y++) {
          for (int x = kx; x < std::min(kx + KARO, t->en()); x++) {
            const float px = static_cast<float>(x) + 0.5f, py = static_cast<float>(y) + 0.5f;
            const float yy = yuz[static_cast<size_t>(x)] - py;
            if (duz && std::fabs(yy) > 3.f + KS) {
              if (yy < 0.f) {
                t->ustune(x, y, renk_, 1.f);
              } else {
                zemin(t, x, y, 1.f);
              }
              continue;
            }
            const auto alanlar = [&](float ax, float ay, float* dis, float* siv) {
              float dd = s.uzak(ax, ay, 26.f);
              // the drops cling to the edge of the screen
              if (kenar < 90.f) dd = birlesik(dd, std::min({ax, en_ - ax, ay}) + 9.f, KS);
              const float kk = kapVar ? kabi(ax, ay) : 1e6f;
              *dis = birlesik(kk, dd, K);
              *siv = birlesik(std::max(kk, yuz[static_cast<size_t>(x)] - ay), dd, KS);
              return kk;
            };
            float dis, siv;
            const float kk = alanlar(px, py, &dis, &siv);
            const float id = sinirla(0.5f - dis), is = sinirla(0.5f - siv), ik = sinirla(0.5f - kk);
            if (id <= 0.f && is <= 0.f) continue;
            zemin(t, x, y, ik);
            if (id > ik) t->ustune(x, y, BEYAZ, 0.06f * (id - ik));
            t->ustune(x, y, renk_, is);
            if (dis > -2.f || (siv > -2.f && siv < 1.f)) {
              float dis2, siv2;
              alanlar(px, py + 1.f, &dis2, &siv2);
              const float a = id * sinirla(dis + KENAR + 0.5f) * isik(dis2 - dis);
              const float b = is * sinirla(siv + KENAR + 0.5f) * isik(siv2 - siv) * 0.8f;
              t->ustune(x, y, BEYAZ, std::max(a, b));
            }
          }
        }
      }
    }
  }

  /** What is in the round above the liquid: glass, or the colour of the stage before. */
  void zemin(Tuval* t, int x, int y, float guc) const {
    if (dolgu_ > 0.f) {
      t->ustune(x, y, eski_, guc);
    } else {
      t->ustune(x, y, BEYAZ, 0.06f * guc);
    }
  }

  void oyun(float sn, const Durum& d) {
    if (d.yilan == nullptr) return;
    if (d.yilan->yenen() != yenen_) {
      yenen_ = d.yilan->yenen();
      if (d.oyun > 0.5f) lokma_.push_back(0.f);
      yem_.koy(0.f);
      yem_.hedef(1.f);
    }
    yem_.adim(sn);
    for (float& l : lokma_) l += sn * 20.f;
    while (!lokma_.empty() && lokma_.front() > static_cast<float>(d.yilan->govde().size()) + 3.f) lokma_.erase(lokma_.begin());
  }

  void alan(Tuval* t, const Durum& d) const {
    const float guc = sinirla(d.oyun), H = (d.alan.x1 - d.alan.x0) / Yilan::EN;
    const Kutu k{d.alan.x0 - 12.f, d.alan.y0 - 12.f, d.alan.x1 + 12.f, d.alan.y1 + 12.f};
    constexpr float KOSE = 62.f;
    // the whole field fills from the bottom upwards too
    for (int y = static_cast<int>(k.y0); y < static_cast<int>(k.y1); y++) {
      for (int x = static_cast<int>(k.x0); x < static_cast<int>(k.x1); x++) {
        const float px = static_cast<float>(x) + 0.5f, py = static_cast<float>(y) + 0.5f;
        const float ic = sinirla(0.5f - Tuval::uzaklik(k, KOSE, px, py));
        if (ic <= 0.f) continue;
        const float yuz = k.y1 - (k.y1 - k.y0) * sinirla(d.oran) + 5.f * std::sin(px * 0.011f + zaman_ * 1.9f) + 3.f * std::sin(px * 0.019f - zaman_ * 2.7f);
        const float dolu = sinirla(py - yuz + 0.5f);
        if (dolu < 1.f) t->ustune(x, y, d.asama == 0 ? BEYAZ : eski_, (d.asama == 0 ? 0.05f : 0.13f) * (1.f - dolu) * ic * guc);
        if (dolu > 0.f) t->ustune(x, y, renk_, (d.asama == 0 ? 0.15f : 0.26f) * dolu * ic * guc);
      }
    }
    t->parca(k, KOSE, SIYAH, 0.f, guc);

    const Yilan& y = *d.yilan;
    const std::vector<Yilan::Yer> c = y.cizgi();
    const auto X = [&](float v) { return d.alan.x0 + v * H; };
    const auto Y = [&](float v) { return d.alan.y0 + v * H; };
    std::vector<Hap> h;
    for (size_t i = 0; i + 1 < c.size(); i++) {
      for (int p = 0; p < 4; p++) {
        const float a = static_cast<float>(p) * 0.25f, b = a + 0.25f, yer = static_cast<float>(i) + a;
        float r = 20.f + 5.f * std::exp(-yer * yer * 1.3f);  // a little thicker towards the head
        for (const float l : lokma_) r += 8.f * std::exp(-(yer - l) * (yer - l) * 0.9f);
        h.push_back({X(ara(c[i].x, c[i + 1].x, a)), Y(ara(c[i].y, c[i + 1].y, a)), X(ara(c[i].x, c[i + 1].x, b)), Y(ara(c[i].y, c[i + 1].y, b)), r});
      }
    }
    const float bx = X(c[0].x), by = Y(c[0].y);
    h.push_back({bx, by, bx, by, 26.f});
    const Yilan::Hucre ye = y.yem();
    float yx = X(static_cast<float>(ye.x) + 0.5f), yy = Y(static_cast<float>(ye.y) + 0.5f);
    const float ux = bx - yx, uy = by - yy, uz = std::sqrt(ux * ux + uy * uy) + 0.01f;
    // it feels the snake coming and leans towards it
    const float cek = 15.f * sinirla(1.f - (uz - H) / (1.6f * H)), yr = 19.f * std::max(0.f, yem_.deger());
    sivi(t, {{yx, yy, yx + ux / uz * cek, yy + uy / uz * cek, yr + 1.2f * std::sin(zaman_ * 4.f)}}, 12.f, YEM_RENGI, guc);
    sivi(t, h, 2.f, y.bitti() ? GRI : YILAN_RENGI, guc);
    // two eyes: it looks where it goes
    const float gx = c[0].x - c[1].x, gy = c[0].y - c[1].y, g = std::sqrt(gx * gx + gy * gy);
    const float nx = g > 0.01f ? gx / g : 1.f, ny = g > 0.01f ? gy / g : 0.f;
    for (const float yan : {-10.f, 10.f}) t->nokta(bx + nx * 7.f - ny * yan, by + ny * 7.f + nx * yan, 4.2f, SIYAH, guc);
  }

  float en_;
  Zar zar_;
  std::vector<Dogan> dogan_;
  std::vector<Ucan> ucan_;
  float sonYer_ = -1.f;
  std::array<float, SUTUN> su_{}, hizlar_{};
  std::vector<float> lokma_;  // what was eaten, on its way through the snake
  Yay yem_{300.f, 0.5f, 1.f};
  int yenen_ = 0;
  int bekler_ = 0;
  float ara_ = 0.f, zaman_ = 0.f, olcek_ = 1.f, seviye_ = 0.f, dolgu_ = -1.f, bitis_ = 0.f;
  Renk renk_, eski_;
  bool ilk_ = true;
  Yay ez_{130.f, 0.24f}, yat_{130.f, 0.24f};  // how the round is squeezed: along its axes, and across them
  Yay kap_{60.f, 0.8f, 1.f};
  Yay kalin_{150.f, 0.6f};
  Yay cizgi1_{120.f, 0.8f}, cizgi2_{120.f, 0.62f};
  int gelen_ = 0, bekleneni_ = 0;
  bool basladi_ = false, isaret_ = false;
};

}  // namespace

std::unique_ptr<Bicim> damlaBicimi(int en, int boy, uint32_t tohum) {
  return std::make_unique<DamlaBicimi>(en, boy, tohum);
}

}  // namespace loxy
