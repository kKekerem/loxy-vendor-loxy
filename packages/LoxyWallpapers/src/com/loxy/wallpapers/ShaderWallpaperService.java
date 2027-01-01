/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.provider.Settings;
import android.service.wallpaper.WallpaperService;
import android.view.Choreographer;
import android.view.SurfaceHolder;

/**
 * Animated Loxy wallpapers rendered with AGSL on the GPU: "crystal" (prismatic
 * caustics over obsidian) and "aurora" (flowing emerald/cobalt ribbons). Pauses
 * when not visible; renders a still frame when the quality governor is at
 * Balanced/Performance.
 */
public class ShaderWallpaperService extends WallpaperService {

    static final String CRYSTAL = ""
            + "uniform float2 iResolution;\n"
            + "uniform float iTime;\n"
            + "half4 main(float2 fragCoord) {\n"
            + "  float2 uv = fragCoord / iResolution.y;\n"
            + "  float t = iTime * 0.12;\n"
            + "  float3 col = float3(0.0);\n"
            + "  for (int i = 0; i < 3; i++) {\n"
            + "    float fi = float(i);\n"
            + "    float2 p = uv * (2.2 + fi * 0.7) + float2(t * (0.6 + fi * 0.2), -t * 0.4);\n"
            + "    float c = sin(p.x * 3.1 + sin(p.y * 2.3 + t)) * cos(p.y * 2.7 - sin(p.x * 1.7 - t));\n"
            + "    float caustic = pow(clamp(1.0 - abs(c), 0.0, 1.0), 6.0);\n"
            + "    float3 tint = fi < 0.5 ? float3(0.22, 0.74, 0.97) : fi < 1.5 ? float3(0.55, 0.36, 0.96) : float3(0.06, 0.73, 0.51);\n"
            + "    col += caustic * tint * 0.55;\n"
            + "  }\n"
            + "  float vign = smoothstep(1.3, 0.2, length(fragCoord / iResolution - 0.5));\n"
            + "  return half4(col * vign, 1.0);\n"
            + "}\n";

    static final String AURORA = ""
            + "uniform float2 iResolution;\n"
            + "uniform float iTime;\n"
            + "half4 main(float2 fragCoord) {\n"
            + "  float2 uv = fragCoord / iResolution;\n"
            + "  float t = iTime * 0.08;\n"
            + "  float3 col = float3(0.0);\n"
            + "  for (int i = 0; i < 4; i++) {\n"
            + "    float fi = float(i);\n"
            + "    float y = 0.25 + 0.12 * fi + 0.06 * sin(uv.x * (5.0 + fi) + t * (2.0 + fi) + fi);\n"
            + "    float band = exp(-pow((uv.y - y) * (18.0 - fi * 2.0), 2.0));\n"
            + "    float3 tint = mix(float3(0.06, 0.73, 0.51), float3(0.15, 0.39, 0.92), fi / 3.0);\n"
            + "    col += band * tint * 0.6;\n"
            + "  }\n"
            + "  col += float3(0.01, 0.015, 0.03) * (1.0 - uv.y);\n"
            + "  return half4(col, 1.0);\n"
            + "}\n";

    /** A phone that chose the aurora while both were one wallpaper keeps it. */
    String kind() {
        return Wallpapers.prefs(this).getString(Wallpapers.SHADER, "crystal");
    }

    @Override
    public Engine onCreateEngine() {
        return new ShaderEngine();
    }

    private class ShaderEngine extends Engine implements Choreographer.FrameCallback {
        private RuntimeShader mShader;
        private final Paint mPaint = new Paint();
        private boolean mVisible;
        private long mStart;
        private int mWidth, mHeight;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            mShader = new RuntimeShader("aurora".equals(kind()) ? AURORA : CRYSTAL);
            mPaint.setShader(mShader);
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            mWidth = width;
            mHeight = height;
            drawFrame(System.nanoTime());
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            mVisible = visible;
            if (visible) {
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                Choreographer.getInstance().removeFrameCallback(this);
            }
        }

        @Override
        public void onDestroy() {
            Choreographer.getInstance().removeFrameCallback(this);
            super.onDestroy();
        }

        private boolean animate() {
            int tier = Settings.Secure.getInt(getContentResolver(), "loxy_quality_tier", 0);
            return tier < 2;
        }

        @Override
        public void doFrame(long now) {
            if (!mVisible) return;
            drawFrame(now);
            if (animate()) Choreographer.getInstance().postFrameCallback(this);
        }

        private void drawFrame(long now) {
            if (mWidth <= 0 || mHeight <= 0) return;
            if (mStart == 0) mStart = now;
            SurfaceHolder h = getSurfaceHolder();
            Canvas c = null;
            try {
                c = h.getSurface().lockHardwareCanvas();
                mShader.setFloatUniform("iResolution", mWidth, mHeight);
                mShader.setFloatUniform("iTime", (now - mStart) / 1e9f);
                c.drawRect(0, 0, mWidth, mHeight, mPaint);
            } catch (RuntimeException e) {
                // surface not ready
            } finally {
                if (c != null) h.getSurface().unlockCanvasAndPost(c);
            }
        }
    }
}
