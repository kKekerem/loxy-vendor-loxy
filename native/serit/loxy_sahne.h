/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <array>
#include <deque>
#include <memory>
#include <string>
#include <vector>

#include "loxy_bicim.h"
#include "loxy_soru.h"
#include "loxy_tuval.h"
#include "loxy_yazi.h"
#include "loxy_yilan.h"

namespace loxy {

/**
 * Item 406.8: the screen of an update, from the first piece to the last app. Recovery shows the first two stages (the new
 * system is written, then read back), the boot animation the third (the apps are compiled) and the sign at the end.
 *
 * A round in the middle fills from the bottom upwards, once for every stage and each time in the stage's colour: white, blue,
 * the phone's own main colour. It is made of merging drops or of thousands of points ({@link Mod}). Under it stand the
 * percentage, the stage and what is being done at this very moment. "For the curious" opens the real log below it, and a snake
 * to play while one waits. Nothing here is invented: every number and every line comes from the caller.
 *
 * It knows nothing of where it runs: the caller gives it touches and time and takes the picture. Not thread safe.
 */
class Sahne {
 public:
  enum class Mod { DAMLA, NOKTA };
  /** How much a line of the log matters. */
  enum class Onem { AZ, DUZ, UYARI, HATA };
  using Dokunma = loxy::Dokunma;

  struct Ayar {
    Mod mod = Mod::NOKTA;
    bool turkce = true;
    Renk ana{0.f, 145.f, 255.f};  // the main colour chosen in Loxy UI
    uint32_t tohum = 20270101;

    /** What Settings wrote into persist.loxy.guncelleme.sahne: "nokta:0091ff", "damla:…"; anything else leaves the defaults. */
    static Ayar oku(const char* s, bool turkce);
  };

  Sahne(int en, int boy, Tuval::Sira sira, const Ayar& ayar);

  /** 0, 1 or 2; a stage that is skipped or gone back to is no stage. The last one is seen to fill up before the next begins. */
  void asama(int a);
  /** How much of this stage is done, 0..1; never goes back within a stage. */
  void oran(float o);
  /** One more real piece is through the stage. */
  void vur() { vurus_++; }
  /** What is being done right now, in one line. */
  void is(const std::string& ne) { is_ = ne; }
  /** One of the four figures over the log: what it is called and what it is. */
  void olcu(int i, const std::string& ad, const std::string& deger);
  /** A line of the log: when, and what. */
  void gunluk(Onem o, const std::string& zaman, const std::string& satir);
  void son(Son s);
  Son sonu() const { return son_; }
  /** True when the sign stands and has been seen for a moment. */
  bool bitti() const { return durus_ > 1.2f; }

  /** Before the last stage: what would be compiled, and whether it should be. The stage goes on once {@link #soru} has an answer. */
  void sor(const DerlemeSorusu& d);
  /** The question that was asked last, with its answer; null before the first. */
  const Soru* soru() const { return soru_.get(); }

  void dokun(Dokunma d, float x, float y);
  /** The volume keys do what a finger does: they open the log and turn the snake. */
  void tus(bool yukari);

  void adim(float sn);
  /** [piksel] is the picture of the last frame, the whole screen; only what changed is drawn anew. */
  void ciz(uint8_t* piksel, size_t satirBayt);

  /** Lets the snake look for its food by itself, for films and tests. */
  void oyna() { yilan_.oyna(); }

  bool acik() const { return acik_; }
  bool oyunda() const { return acik_ && oyun_; }

 private:
  struct Satir {
    Onem onem;
    std::string zaman, soz;
  };
  struct Basilan {
    Yay y{700.f, 0.56f, 1.f};
  };
  enum Yer { HICBIR, DUGME, SOL, SAG, GUNLUK, OYUN };

  const char* dil(const char* tr, const char* en) const { return turkce_ ? tr : en; }
  const char* baslik() const;
  const char* altSoz() const;
  /** 1 when something lies open under the round: the part for the curious, or the question. */
  float yukarida() const { return std::max(acilis_.deger(), soruYayi_.deger()); }
  float y(float kapali, float acikken) const { return ara(kapali, acikken, yukarida()); }
  Kutu dugme() const;
  Kutu secici() const;
  Kutu kart() const;
  Kutu alan() const;
  Yer nerede(float x, float y) const;
  void secim(bool oyun);
  float gunlukBoyu() const;
  void gunlukCiz();
  void yazilar();

  Tuval t_;
  Yazi yazi_;
  bool turkce_;
  float en_, boy_, sol_;
  Mod mod_;
  std::unique_ptr<Bicim> bicim_;
  Yilan yilan_;
  Durum d_;

  int asamaIstenen_ = 0;
  float oranIstenen_ = 0.f;
  Yay oran_{38.f, 1.f};
  int vurus_ = 0;
  Son son_ = Son::YOK;
  float durus_ = 0.f;

  std::string is_, isGorunen_, baslikGorunen_, altGorunen_;
  float isArasi_ = 0.f;
  Yay baslikVar_{240.f, 1.f};
  Yay sayiVar_{120.f, 1.f, 1.f}, kapsulVar_{120.f, 1.f, 1.f};
  std::array<std::pair<std::string, std::string>, 4> olcu_;

  bool acik_ = false, oyun_ = false;
  Yay acilis_{130.f, 0.86f};
  Yay oyunYayi_{130.f, 0.9f};
  Yay seciciYayi_{380.f, 0.66f};
  Basilan dugmeBas_, seciciBas_;

  std::unique_ptr<Soru> soru_;
  bool soruda_ = false;
  Yay soruYayi_{130.f, 0.86f};

  std::deque<Satir> gunluk_;
  size_t gunlukNo_ = 0;
  float kay_ = 0.f, kayHiz_ = 0.f;  // how far the log is scrolled back from its end
  bool sona_ = false;               // on its way back to the end
  Yay yeniSatir_{260.f, 1.f};       // the newest line pushes the others up

  Yer basili_ = HICBIR;
  float bx_ = 0.f, by_ = 0.f, sonY_ = 0.f;
  bool suruklendi_ = false;
};

}  // namespace loxy
