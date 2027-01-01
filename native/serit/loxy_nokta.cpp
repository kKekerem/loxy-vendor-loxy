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

constexpr int KOL = Yilan::EN * 4, SIR = Yilan::BOY * 4, N = KOL * SIR;  // four by four points in a cell of the game
constexpr float PI = 3.14159265f, ALTIN = 2.39996323f;                  // the golden angle
constexpr float EGIM = 0.34f;                                           // one looks a little from above into the globe
constexpr float DERIN = 0.20f;                                          // how much nearer things are larger
constexpr float BUYUK = 290.f;                                          // the globe the sizes of the points were chosen for
constexpr float KALIN = 36.f;                                           // half the stroke of the sign

/**
 * Item 406.8f: thousands of points and one round shape.
 *
 * While the new system is written they hang in the air, and with every real piece that is written some of them fly to their
 * place: the globe grows from the bottom upwards. While it is read back a wave climbs through the globe and leaves its colour
 * behind. While the apps are compiled the globe comes loose and every part of it that is done tightens again and turns faster.
 * At the end it turns fast, draws together and bursts: some of its points become the sign, the others fly out and fill the whole
 * screen. In the game every point is one lamp of the field.
 */
class NoktaBicimi : public Bicim {
 public:
  NoktaBicimi(int en, int boy, uint32_t tohum) : en_(static_cast<float>(en)), boy_(static_cast<float>(boy)), zar_(tohum), p_(N) {
    for (int i = 0; i < N; i++) {
      P& p = p_[static_cast<size_t>(i)];
      p.u = zar_();
      p.v = zar_();
      p.faz = zar_.arasi(0.f, 2.f * PI);
      p.kabuk = zar_();
      p.k = zar_.arasi(14.f, 44.f);
      p.yer = YOK;
    }
  }

  void vur() override { hizi_.it(0.12f); }

  void adim(float sn, const Durum& d) override {
    zaman_ += sn;
    hizi_.hedef(d.son != Son::YOK ? 0.5f : d.asama == 0 ? 0.28f : d.asama == 1 ? 0.55f : 0.95f);
    hizi_.adim(sn);
    donus_ += hizi_.deger() * sn;
    if (d.son != Son::YOK) son(sn, d);

    const bool oyunda = d.oyun > 0.5f && d.son == Son::YOK && d.yilan != nullptr;
    if (oyunda) yilani(d);
    const float esik = static_cast<float>(N) * (1.f - sinirla(d.oran)), r = d.r * (1.f - 0.30f * sinirla(toplan_.deger()));
    const float olcek = std::max(0.5f, d.r / BUYUK), yakin = 1.f - std::exp(-sn * 9.f), cabuk = 1.f - std::exp(-sn * 16.f);
    const float ce = std::cos(EGIM), se = std::sin(EGIM);
    const float dalga = 1.f - 2.f * (1.f - sinirla(d.oran));  // the height of the level on the globe, -1 .. 1
    const Renk sonRengi = d.sonRengi();

    for (int i = 0; i < N; i++) {
      P& p = p_[static_cast<size_t>(i)];
      const bool dolu = static_cast<float>(i) + 0.5f >= esik;
      float hx, hy, boy, guc;
      Renk renk = d.renk[static_cast<size_t>(d.asama)];
      Yer yer;
      if (oyunda) {
        yer = OYUN;
        hx = d.alan.x0 + (static_cast<float>(i % KOL) + 0.5f) * (d.alan.x1 - d.alan.x0) / KOL;
        hy = d.alan.y0 + (static_cast<float>(i / KOL) + 0.5f) * (d.alan.y1 - d.alan.y0) / SIR;
        p.z = 1.f;
        boy = dolu ? 2.1f : 1.5f;
        guc = dolu ? 0.66f : 0.34f;
        if (!dolu) renk = d.asama == 0 ? BEYAZ : d.renk[static_cast<size_t>(d.asama - 1)];
        if (p.lamba > 0.f) {
          boy = ara(boy, 6.4f, p.lamba);
          guc = 1.f;
          renk = p.yem ? YEM_RENGI : d.yilan->bitti() ? GRI : YILAN_RENGI;
        }
      } else if (patladi_ && p.isaret && p.sira <= cizgi_.deger() * 1.06f) {
        yer = ISARET;
        // the sign is drawn from its beginning to its end: each of its points comes when it is its turn
        hx = d.cx + p.dx;
        hy = d.cy + p.dy;
        p.z = 1.f;
        renk = sonRengi;
        boy = 3.35f;
        guc = 1.f;
      } else if ((patladi_ && !p.isaret) || (d.asama == 0 && !dolu && d.son == Son::YOK)) {
        yer = HAVA;
        // in the air all over the screen, but never in front of the globe: one sees the empty round that fills
        hx = p.u * (en_ + 60.f) - 30.f + 26.f * std::sin(zaman_ * 0.31f + p.faz);
        hy = p.v * (boy_ + 60.f) - 30.f + 26.f * std::sin(zaman_ * 0.27f + 2.3f * p.faz);
        const float ux = hx - d.cx, uy = hy - d.cy, uz = std::sqrt(ux * ux + uy * uy) + 0.01f, dis = d.r * 2.1f, ic = d.r * 1.16f;
        if (uz < dis) {
          const float yeni = ic + (dis - ic) * uz / dis;
          hx = d.cx + ux / uz * yeni;
          hy = d.cy + uy / uz * yeni;
        }
        p.z = 0.f;
        // most of them small and far, a few near; and quiet where there is something to read
        const float yakinlik = p.kabuk * p.kabuk;
        boy = 1.1f + 1.3f * yakinlik;
        guc = (0.22f + 0.46f * yakinlik) * sessiz(d, hx, hy);
        if (patladi_) {
          renk = sonRengi;
          guc = std::min(1.f, guc * 1.5f);
        }
      } else {
        yer = KURE;
        const float y = 1.f - 2.f * (static_cast<float>(i) + 0.5f) / N, q = std::sqrt(std::max(0.f, 1.f - y * y));
        const float a = ALTIN * static_cast<float>(i) + donus_, x = q * std::cos(a), z0 = q * std::sin(a);
        p.gevsek += ((d.asama == 2 && !dolu && d.son == Son::YOK ? 1.f : 0.f) - p.gevsek) * yakin;
        // the wave at the level: what it passes is lifted off the globe for a moment
        const float u = (y - dalga) / 0.07f, kabar = d.asama > 0 && d.oran > 0.004f && d.oran < 0.996f ? std::exp(-u * u) : 0.f;
        const float rr = 1.f + 0.13f * kabar + p.gevsek * (0.03f + 0.20f * p.kabuk + 0.03f * std::sin(zaman_ * 2.1f + p.faz));
        const float yy = (y * ce - z0 * se) * rr, zz = (y * se + z0 * ce) * rr, b = 1.f / (1.f - DERIN * zz);
        hx = d.cx + x * rr * r * b;
        hy = d.cy - yy * r * b;
        p.z = zz;
        const float on = sinirla(zz * 0.9f + 0.55f);
        boy = (ara(1.5f, 2.75f, on) + 1.3f * kabar) * olcek;
        guc = ara(0.30f, 1.f, on);
        if (d.son != Son::YOK) {
          renk = sonRengi;
        } else if (!dolu) {
          renk = d.renk[static_cast<size_t>(std::max(0, d.asama - 1))];
          guc *= d.asama == 2 ? 0.55f : 0.72f;
        }
      }

      if (p.yer != yer) {
        // from where it is now to its new place, each on its own way
        const float ox = p.x - hx, oy = p.y - hy;
        if (p.yer == YOK) {
          p.ox = p.oy = 0.f;
          p.boy = 0.f;
        } else {
          p.ox = ox;
          p.oy = oy;
          const float don = yer == KURE && p.yer == HAVA ? 1.5f : 0.9f;
          p.vx += -oy * don;
          p.vy += ox * don;
        }
        p.yay = yer == KURE && p.yer == HAVA ? p.k : yer == HAVA ? 10.f + p.k * 0.5f : yer == ISARET ? 110.f + 2.f * p.k : 46.f + p.k;
        p.yer = yer;
      }
      const float c = 2.f * 0.86f * std::sqrt(p.yay);
      for (int j = 0; j < 2; j++) {
        const float dt = sn * 0.5f;
        p.vx += (-p.yay * p.ox - c * p.vx) * dt;
        p.vy += (-p.yay * p.oy - c * p.vy) * dt;
        p.ox += p.vx * dt;
        p.oy += p.vy * dt;
        p.vb += (320.f * (boy - p.boy) - 2.f * 0.6f * 17.9f * p.vb) * dt;
        p.boy += p.vb * dt;
      }
      p.x = hx + p.ox;
      p.y = hy + p.oy;
      p.guc += (guc - p.guc) * yakin;
      p.renk = karis(p.renk, renk, cabuk);
    }
  }

  void ciz(Tuval* t, const Durum&) const override {
    // what is behind first
    for (const P& p : p_) {
      if (p.z < 0.f) t->nokta(p.x, p.y, p.boy, p.renk, p.guc);
    }
    for (const P& p : p_) {
      if (p.z >= 0.f) t->nokta(p.x, p.y, p.boy, p.renk, p.guc);
    }
  }

  bool bitti() const override { return cizgi_.deger() > 0.97f; }

 private:
  enum Yer : uint8_t { YOK, HAVA, KURE, ISARET, OYUN };
  struct P {
    float u, v, faz, kabuk, k;        // its own nature: a place in the air, a phase, how loose it gets, how quick it is
    bool isaret = false;              // one of those that become the sign
    float dx = 0.f, dy = 0.f;         // its place in the sign
    float sira = 0.f;                 // and how far along the strokes that is
    float x = 0.f, y = 0.f, z = 0.f;  // where it is
    float ox = 0.f, oy = 0.f, vx = 0.f, vy = 0.f, yay = 60.f;  // how far that is from where it belongs
    float boy = 0.f, vb = 0.f, guc = 0.f, gevsek = 0.f, lamba = 0.f;
    Renk renk = BEYAZ;
    Yer yer = YOK;
    bool yem = false;
  };

  /** How much of a point in the air is left at a place: little beside words, all of it further away. */
  static float sessiz(const Durum& d, float x, float y) {
    float uzak = 1e6f;
    for (const Kutu& k : d.yazi) uzak = std::min(uzak, std::hypot(std::max({k.x0 - x, 0.f, x - k.x1}), std::max({k.y0 - y, 0.f, y - k.y1})));
    return 0.10f + 0.90f * sinirla(uzak / 70.f);
  }

  /** The end, each part waits for what it needs to have happened, not for a clock. */
  void son(float sn, const Durum& d) {
    if (!basladi_) {
      basladi_ = true;
      hizi_.it(13.f);
      isaretKur(d.son);
      toplan_.hedef(1.f);
    }
    toplan_.adim(sn);
    // drawn together as far as it goes, the globe bursts
    if (!patladi_ && toplan_.deger() > 0.92f) {
      patladi_ = true;
      cizgi_.hedef(1.f);
      for (P& p : p_) {
        if (p.isaret) continue;
        const float ux = p.x - d.cx, uy = p.y - d.cy, uz = std::sqrt(ux * ux + uy * uy) + 1.f, v = 500.f + 900.f * p.kabuk;
        p.vx += ux / uz * v;
        p.vy += uy / uz * v;
      }
    }
    if (patladi_) cizgi_.adim(sn);
  }

  /** Lays places side by side into the strokes of the sign, as bees do, and gives each of them to one of the points. */
  void isaretKur(Son ne) {
    constexpr float ARA = 7.9f;
    const Isaret& s = isaret(ne);
    const float pay[2] = {s.pay, 1.f - s.pay};
    struct Yuva {
      float x, y, sira;
    };
    std::vector<Yuva> yuva;
    for (int j = -30; j <= 30; j++) {
      for (int i = -30; i <= 30; i++) {
        const float x = (static_cast<float>(i) + (j & 1 ? 0.5f : 0.f)) * ARA, y = static_cast<float>(j) * ARA * 0.866f;
        float uzak = 1e9f, sira = 0.f;
        for (int c = 0; c < 2; c++) {
          const Isaret::Cizgi& z = s.cizgi[c];
          const float ux = z.x1 - z.x0, uy = z.y1 - z.y0, vx = x - z.x0, vy = y - z.y0, k = sinirla((vx * ux + vy * uy) / (ux * ux + uy * uy));
          // the point of the exclamation mark is a little thicker than its stroke
          const float uz = std::hypot(vx - ux * k, vy - uy * k) - (ne == Son::YARIM && c == 1 ? KALIN * 0.2f : 0.f);
          if (uz < uzak) {
            uzak = uz;
            sira = (c == 0 ? 0.f : pay[0]) + pay[c] * k;
          }
        }
        if (uzak <= KALIN) yuva.push_back({x, y, sira});
      }
    }
    // taken from all over the globe, so that no hole is left in it
    for (size_t i = 0; i < yuva.size(); i++) {
      P& p = p_[(i * 7919) % p_.size()];
      p.isaret = true;
      p.dx = yuva[i].x;
      p.dy = yuva[i].y;
      p.sira = yuva[i].sira;
    }
  }

  void yilani(const Durum& d) {
    const Yilan& y = *d.yilan;
    for (P& p : p_) p.lamba = 0.f;
    const auto yak = [&](float cx, float cy, float r, bool yem) {
      // in points: a cell is four of them wide
      const int x0 = std::max(0, static_cast<int>((cx - r) * 4.f)), x1 = std::min(KOL - 1, static_cast<int>((cx + r) * 4.f));
      const int y0 = std::max(0, static_cast<int>((cy - r) * 4.f)), y1 = std::min(SIR - 1, static_cast<int>((cy + r) * 4.f));
      for (int j = y0; j <= y1; j++) {
        for (int i = x0; i <= x1; i++) {
          const float uz = std::hypot((static_cast<float>(i) + 0.5f) / 4.f - cx, (static_cast<float>(j) + 0.5f) / 4.f - cy);
          P& p = p_[static_cast<size_t>(j * KOL + i)];
          const float k = sinirla((r - uz) * 9.f);
          if (k > p.lamba) {
            p.lamba = k;
            p.yem = yem;
          }
        }
      }
    };
    const Yilan::Hucre h = y.yem();
    yak(static_cast<float>(h.x) + 0.5f, static_cast<float>(h.y) + 0.5f, 0.50f + 0.06f * std::sin(zaman_ * 5.f), true);
    const std::vector<Yilan::Yer> c = y.cizgi();
    for (size_t i = 0; i + 1 < c.size(); i++) {
      for (int k = 0; k < 4; k++) {
        const float a = static_cast<float>(k) / 4.f;
        yak(ara(c[i].x, c[i + 1].x, a), ara(c[i].y, c[i + 1].y, a), i == 0 ? 0.56f : 0.48f, false);
      }
    }
    // when it is over, the snake falls apart
    if (y.bitti() && !olmustu_) {
      for (P& p : p_) {
        if (p.lamba > 0.f && !p.yem) {
          p.vx += zar_.arasi(-900.f, 900.f);
          p.vy += zar_.arasi(-900.f, 900.f);
        }
      }
    }
    olmustu_ = y.bitti();
  }

  float en_, boy_;
  Zar zar_;
  std::vector<P> p_;
  float zaman_ = 0.f, donus_ = 0.f;
  Yay hizi_{14.f, 1.f, 0.28f};
  Yay toplan_{110.f, 0.9f};
  Yay cizgi_{58.f, 0.95f};
  bool basladi_ = false, patladi_ = false, olmustu_ = false;
};

}  // namespace

std::unique_ptr<Bicim> noktaBicimi(int en, int boy, uint32_t tohum) {
  return std::make_unique<NoktaBicimi>(en, boy, tohum);
}

}  // namespace loxy
