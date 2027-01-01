/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

namespace loxy {

/** A value on its way to a target, moved by a spring and never by a clock: {stiffness, damping} as everywhere in Loxy. */
class Yay {
 public:
  Yay(float k, float z, float ilk = 0.f) : k_(k), z_(z), x_(ilk), hedef_(ilk) {}
  void hedef(float h) { hedef_ = h; }
  void koy(float x) {
    x_ = hedef_ = x;
    v_ = 0.f;
  }
  void adim(float sn);
  float deger() const { return x_; }
  float hedefi() const { return hedef_; }
  bool durdu() const;

 private:
  float k_, z_, x_, hedef_, v_ = 0.f;
};

/**
 * What stands under the crystal while the phone is at work on itself (item 406.6): a thin capsule that fills, a line that says
 * what is going on and the percentage. The update screen of recovery and the boot animation of the first start draw it with this
 * one class, on the same canvas as the crystal, so the three screens are one.
 *
 * The canvas is the boot animation's: 720 x 1280 pixels in the middle of the screen, not scaled.
 */
class Serit {
 public:
  enum class Hal { YOK, GUNCELLENIYOR, HAZIRLANIYOR, ACILIYOR, KURULAMADI, YARIM };
  /** Order of the bytes of a pixel: R G B X, B G R X or X R G B. */
  enum class Sira { RGBX, BGRX, XRGB };

  static constexpr int TUVAL_EN = 720, TUVAL_BOY = 1280;
  /** Where the crystal's frames lie on the canvas. */
  static constexpr int KRISTAL_X = 216, KRISTAL_Y = 392, KRISTAL_EN = 272, KRISTAL_BOY = 488;
  /** The piece of the canvas this class draws. */
  static constexpr int X = 0, Y = 930, EN = 720, BOY = 250;

  explicit Serit(bool turkce);

  void hal(Hal h);
  Hal hali() const { return hal_; }
  /** How much is done, 0..1; the capsule follows it with a spring and never goes back within one state. */
  void oran(float o);
  /** The crystal's frame that is on screen now, 0..1 of its circle of colours: its light falls on the capsule. */
  void isik(float yer) { isik_ = yer; }
  void adim(float sn);
  /** True when the next drawing would look like the last one (apart from the light). */
  bool durdu() const;
  /** True while there is anything to see. */
  bool gorunur() const;

  /** Draws the whole piece, EN x BOY, on black. */
  void ciz(uint8_t* piksel, size_t satirBayt, Sira sira) const;

 private:
  struct Yazi {
    int en = 0, boy = 0, ust = 0;
    std::vector<uint8_t> ortu;
  };
  struct Hedef;

  static Yazi ac(int no);
  const Yazi& yazi(int ad) const { return yazi_[ad]; }
  void yaz(const Hedef& h, const Yazi& y, float x, float taban, const float renk[3], float guc) const;
  void kapsul(const Hedef& h, const float isik[3], float guc) const;
  void yuzde(const Hedef& h, float guc) const;

  bool turkce_;
  Hal hal_ = Hal::YOK;
  float isik_ = 0.f;
  Yay oran_{70.f, 1.f};
  Yay serit_{180.f, 1.f};
  std::vector<Yay> var_;   // presence of every state's words
  std::vector<Yazi> yazi_, rakam_;
};

}  // namespace loxy
