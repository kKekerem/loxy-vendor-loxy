/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

// Items 406.8d and 406.9: the update screen itself (native/serit), drawn into a bitmap. Software update shows it as the live
// preview of its choice, as a try on the whole screen, and its sign after an update. What is seen there is what recovery and
// the boot animation draw, from the same code. SahneGorunumu.java is the other side; it calls from one thread at a time.
#include <android/bitmap.h>
#include <jni.h>

#include <algorithm>
#include <string>

#include "loxy_sahne.h"

using loxy::Sahne;

namespace {

Sahne* sahne(jlong k) { return reinterpret_cast<Sahne*>(k); }

std::string soz(JNIEnv* env, jstring s) {
  if (s == nullptr) return "";
  const char* c = env->GetStringUTFChars(s, nullptr);
  std::string r = c == nullptr ? "" : c;
  if (c != nullptr) env->ReleaseStringUTFChars(s, c);
  return r;
}

jlong ac(JNIEnv* env, jclass, jint en, jint boy, jstring ayar, jboolean turkce) {
  return reinterpret_cast<jlong>(new Sahne(en, boy, loxy::Tuval::Sira::RGBX, Sahne::Ayar::oku(soz(env, ayar).c_str(), turkce)));
}

void kapat(JNIEnv*, jclass, jlong k) { delete sahne(k); }

void ilerle(JNIEnv*, jclass, jlong k, jint asama, jfloat oran, jboolean vur) {
  sahne(k)->asama(asama);
  sahne(k)->oran(oran);
  if (vur) sahne(k)->vur();
}

void is(JNIEnv* env, jclass, jlong k, jstring ne) { sahne(k)->is(soz(env, ne)); }

void olcu(JNIEnv* env, jclass, jlong k, jint i, jstring ad, jstring deger) { sahne(k)->olcu(std::clamp(i, 0, 3), soz(env, ad), soz(env, deger)); }

void gunluk(JNIEnv* env, jclass, jlong k, jint onem, jstring zaman, jstring satir) {
  sahne(k)->gunluk(static_cast<Sahne::Onem>(std::clamp(onem, 0, 3)), soz(env, zaman), soz(env, satir));
}

void son(JNIEnv*, jclass, jlong k, jint s) { sahne(k)->son(static_cast<loxy::Son>(std::clamp(s, 0, 3))); }

jboolean bitti(JNIEnv*, jclass, jlong k) { return sahne(k)->bitti(); }

void dokun(JNIEnv*, jclass, jlong k, jint ne, jfloat x, jfloat y) {
  sahne(k)->dokun(static_cast<Sahne::Dokunma>(std::clamp(ne, 0, 2)), x, y);
}

/** Moves on by [sn] seconds and draws into [resim], which must be the picture of the last frame. */
jboolean ciz(JNIEnv* env, jclass, jlong k, jobject resim, jfloat sn) {
  AndroidBitmapInfo b;
  void* p = nullptr;
  if (AndroidBitmap_getInfo(env, resim, &b) != 0 || b.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return false;
  if (AndroidBitmap_lockPixels(env, resim, &p) != 0) return false;
  sahne(k)->adim(sn);
  sahne(k)->ciz(static_cast<uint8_t*>(p), b.stride);
  AndroidBitmap_unlockPixels(env, resim);
  return true;
}

const JNINativeMethod YONTEMLER[] = {
    {"ac", "(IILjava/lang/String;Z)J", reinterpret_cast<void*>(ac)},
    {"kapat", "(J)V", reinterpret_cast<void*>(kapat)},
    {"ilerle", "(JIFZ)V", reinterpret_cast<void*>(ilerle)},
    {"is", "(JLjava/lang/String;)V", reinterpret_cast<void*>(is)},
    {"olcu", "(JILjava/lang/String;Ljava/lang/String;)V", reinterpret_cast<void*>(olcu)},
    {"gunluk", "(JILjava/lang/String;Ljava/lang/String;)V", reinterpret_cast<void*>(gunluk)},
    {"son", "(JI)V", reinterpret_cast<void*>(son)},
    {"bitti", "(J)Z", reinterpret_cast<void*>(bitti)},
    {"dokun", "(JIFF)V", reinterpret_cast<void*>(dokun)},
    {"ciz", "(JLandroid/graphics/Bitmap;F)Z", reinterpret_cast<void*>(ciz)},
};

}  // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*) {
  JNIEnv* env = nullptr;
  if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
  jclass c = env->FindClass("com/loxy/services/guncelleme/SahneGorunumu");
  if (c == nullptr || env->RegisterNatives(c, YONTEMLER, std::size(YONTEMLER)) != 0) return JNI_ERR;
  return JNI_VERSION_1_6;
}
