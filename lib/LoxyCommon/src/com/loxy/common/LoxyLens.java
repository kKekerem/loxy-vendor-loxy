/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * The held knob of a switch or slider and the travelling piece of a segmented control are THE system's glass (the
 * framework's LoxyMaterial.Lens, the same piece android.widget.Switch and SeekBar use): it bends what the control
 * itself draws under it and has the razor-thin lit line. The class is hidden and LoxyCommon builds against the SDK,
 * hence reflection. On a system without it there is no imitation: {@link #available} is false and the knob stays solid.
 */
final class LoxyLens {

    /** Draws what lies under the glass, in the control's own coordinates. */
    interface Under {
        void draw(Canvas canvas);
    }

    private static boolean sLooked;
    private static Constructor<?> sNew;
    private static Method sDraw;
    private static Class<?> sBehind;

    private final Under mUnder;
    private final Path mCut = new Path();
    private Object mLens;
    private Object mBehind;

    LoxyLens(Under under) {
        mUnder = under;
    }

    static synchronized boolean available() {
        if (!sLooked) {
            sLooked = true;
            try {
                Class<?> lens = Class.forName("com.android.internal.loxy.LoxyMaterial$Lens");
                Class<?> behind = Class.forName("com.android.internal.loxy.LoxyMaterial$Lens$Behind");
                sDraw = lens.getMethod("draw", Canvas.class, Context.class, RectF.class, float.class, float.class,
                        String.class, behind);
                sNew = lens.getConstructor();
                sBehind = behind;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                sDraw = null;
            }
        }
        return sDraw != null;
    }

    /**
     * Draws what is under the glass and the glass over {@code box} (corners {@code radius}) at {@code amount} (0..1).
     *
     * @param magnify the line of the glass file that says how much larger things look through it
     * @return how solid the knob over it still is: 1 when there is no glass to give way to
     */
    float draw(Canvas c, Context context, RectF box, float radius, float amount, String magnify) {
        float t = Math.max(0f, Math.min(1f, amount));
        if (t <= 0.01f || !available()) {
            mUnder.draw(c);
            return 1f;
        }
        try {
            if (mLens == null) {
                mLens = sNew.newInstance();
                mBehind = Proxy.newProxyInstance(sBehind.getClassLoader(), new Class<?>[] {sBehind},
                        (proxy, method, args) -> {
                            if (args != null && args.length == 1 && args[0] instanceof Canvas) {
                                mUnder.draw((Canvas) args[0]);
                                return null;
                            }
                            switch (method.getName()) {
                                case "hashCode":
                                    return System.identityHashCode(proxy);
                                case "equals":
                                    return proxy == args[0];
                                default:
                                    return "LoxyLens";
                            }
                        });
            }
            // outside the glass what the control draws, inside it only what the glass lets through
            mCut.rewind();
            mCut.addRoundRect(box, radius, radius, Path.Direction.CW);
            int save = c.save();
            c.clipOutPath(mCut);
            mUnder.draw(c);
            c.restoreToCount(save);
            sDraw.invoke(mLens, c, context, box, radius, t, magnify, mBehind);
            return 1f - t;
        } catch (ReflectiveOperationException | RuntimeException e) {
            sDraw = null;
            mUnder.draw(c);
            return 1f;
        }
    }
}
