/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;

/**
 * Spring presets from the constitution's Madde 24 matrix plus the Motion Studio
 * speed / bounce controls. Duration based animations are not allowed in Loxy;
 * every surface asks this class for a stiffness and damping ratio instead.
 */
public final class LoxySprings {
    private LoxySprings() {}

    /**
     * {stiffness, dampingRatio} pairs. BASELINE (fades, scrims: values that must not overshoot)
     * and PRESS stay near critical; everything that moves or changes size is underdamped so it
     * overshoots visibly and settles back ("yay" effect everywhere, user decision 10 Nov):
     * 0.6 overshoots ~9 %, 0.68 ~5 %.
     */
    public static final float[] BASELINE = {900f, 0.85f};
    public static final float[] APP_LAUNCH = {350f, 0.70f};
    public static final float[] RECENTS = {500f, 0.72f};
    public static final float[] SHADE = {400f, 0.68f};
    public static final float[] BACK = {750f, 0.66f};
    public static final float[] NOTIF_SNAP = {550f, 0.64f};
    public static final float[] NOTIF_REFLOW = {480f, 0.72f};
    public static final float[] CLOCK_MORPH = {600f, 0.72f};
    public static final float[] CHARGE_PILL = {700f, 0.66f};
    public static final float[] ISLAND = {420f, 0.60f};
    public static final float[] PRESS = {2800f, 0.88f};
    /**
     * Default Motion Studio speed in percent (user decision 10 Nov: animations must be very
     * fast). Stiffness scales with speed squared, so 140 is about twice as stiff as 100.
     */
    public static final int MOTION_SPEED_DEFAULT = 140;

    /** Small interactive scale / position changes (buttons, toggles, cards). */
    public static final float[] BOUNCY = {800f, 0.62f};

    /** Motion Studio app open/close variants (id -> stiffness, damping). */
    public static final float[][] APP_VARIANTS = {
        {480f, 0.75f}, // 0 squircle bloom from icon (default)
        {520f, 0.80f}, // 1 parabolic rise
        {420f, 0.62f}, // 2 spring overshoot
        {600f, 0.88f}, // 3 spatial depth push
        {550f, 0.78f}, // 4 magnetic centroid
        {460f, 0.70f}, // 5 fluid sheet unfold
        {500f, 0.72f}, // 6 horizontal sheet slide
        {700f, 0.85f}, // 7 digital grid bloom
        {650f, 1.00f}, // 8 clean critical
        {500f, 0.80f}, // 9 One UI solid zoom
    };

    /**
     * Apply the user's Motion Studio speed (stiffness scales with speed^2 so the
     * perceived duration scales linearly) and bounce (lowers damping).
     */
    public static float[] tuned(ContentResolver cr, float[] base) {
        float speed = LoxyKeys.getInt(cr, LoxyKeys.MOTION_SPEED, MOTION_SPEED_DEFAULT) / 100f;
        int bounce = LoxyKeys.getInt(cr, LoxyKeys.MOTION_BOUNCE, 50);
        float stiffness = base[0] * speed * speed;
        float damping = base[1] - (bounce - 50) / 250f;
        damping = Math.max(0.35f, Math.min(1.2f, damping));
        return new float[] {stiffness, damping};
    }

    public static float[] appVariant(ContentResolver cr, boolean open) {
        int id = LoxyKeys.getInt(cr, open ? LoxyKeys.MOTION_APP_OPEN : LoxyKeys.MOTION_APP_CLOSE, 0);
        if (id < 0 || id >= APP_VARIANTS.length) id = 0;
        return tuned(cr, APP_VARIANTS[id]);
    }
}
