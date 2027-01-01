/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import java.text.Normalizer;

/**
 * Letters the way a hurried thumb types them (detail 31): "sarj" is meant for "Şarj", "Instagram" is found by
 * "instagram" in Turkish too, where the small letter of I is ı.
 */
public final class LoxyHarf {

    private LoxyHarf() {
    }

    /** Small, without the marks of the Latin letters. As long as [s]: letter n of the answer is letter n of [s]. */
    public static String sade(CharSequence s) {
        char[] b = new char[s.length()];
        for (int i = 0; i < b.length; i++) b[i] = sade(s.charAt(i));
        return new String(b);
    }

    private static char sade(char c) {
        if (c < 0x80) return c >= 'A' && c <= 'Z' ? (char) (c + 32) : c;
        switch (c) {
            case 'ı':
            case 'İ':
                return 'i';
            case 'ø':
            case 'Ø':
                return 'o';
            case 'ł':
            case 'Ł':
                return 'l';
            case 'đ':
            case 'Đ':
                return 'd';
            default:
                break;
        }
        if (c >= 0xC0 && c <= 0x24F || c >= 0x1E00 && c <= 0x1EFF) {
            return Character.toLowerCase(Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).charAt(0));
        }
        return Character.toLowerCase(c);
    }
}
