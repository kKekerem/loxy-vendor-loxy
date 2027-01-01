/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

/** The aurora: a wallpaper of its own, so that Android can change from the crystal to it and back. */
public class AuroraWallpaperService extends ShaderWallpaperService {
    @Override
    String kind() {
        return "aurora";
    }
}
