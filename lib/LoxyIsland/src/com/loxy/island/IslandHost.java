/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.island;

/**
 * What the island asks of the process it lives in (SystemUI, item 186), and what it tells it. Everything is called on
 * the main thread, in the frame it happens in: nothing goes through a setting or a broadcast.
 */
public interface IslandHost {
    /**
     * Where the island is heading: how far it reaches from the middle of the camera to the left and to the right, in
     * pixels. Both zero: there is no island. The bars beside it leave that much free (items 108, 120, 359).
     */
    void onRoom(int left, int right);

    /** The island came on the screen or left it. */
    void onShown(boolean shown);

    /** A notification that the user's words light up ("highlight"): {@code color} is its app's, 0 when it has none. */
    void onHighlight(String pkg, String key, int color);

    /** Whether the notifications of this user belong on the screen now: the current user and their profiles. */
    boolean concerns(int userId);

    /**
     * Runs {@code start}, which opens an app, once nothing lies over the apps: the lock screen is opened first (with the
     * PIN when there is one) and the panel closes.
     */
    void open(Runnable start);
}
