/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Color;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Universal One UI 7 Collapsible Header Helper for Loxy OS.
 * Public SDK only - no external dependencies.
 *
 * Implements:
 * 1. Viewing Area on top (~38% of display, 34sp large title, subtitle, breathing space).
 * 2. Interaction Area on bottom (~62% of display, reachable by thumb).
 * 3. Grouped squircle card drawables with 22-24dp corner radii.
 */
public final class OneUICollapsingHeaderHelper {
    private OneUICollapsingHeaderHelper() {}

    /**
     * Calculates the optimal One UI Viewing Area height for current display (in pixels).
     * Typically ~38% of screen height, clamped between MIN (160dp) and MAX (280dp).
     */
    public static int getViewingAreaHeight(Context context) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int screenHeight = dm.heightPixels;
        int ideal = Math.round(screenHeight * LoxyDesign.VIEWING_AREA_RATIO);
        int minPx = LoxyDesign.dpi(context, LoxyDesign.VIEWING_AREA_MIN_HEIGHT);
        int maxPx = LoxyDesign.dpi(context, LoxyDesign.VIEWING_AREA_MAX_HEIGHT);
        return Math.max(minPx, Math.min(maxPx, ideal));
    }

    /**
     * Configures the Viewing Area views (title, subtitle, height) with standard SDK views.
     */
    public static void setupViewingArea(View viewingAreaContainer, TextView titleView, TextView subtitleView,
                                       String titleText, String subtitleText) {
        if (viewingAreaContainer == null) return;
        Context c = viewingAreaContainer.getContext();

        int viewingHeight = getViewingAreaHeight(c);
        ViewGroup.LayoutParams lp = viewingAreaContainer.getLayoutParams();
        if (lp != null) {
            lp.height = viewingHeight;
            viewingAreaContainer.setLayoutParams(lp);
        }

        if (titleView != null && titleText != null) {
            titleView.setText(titleText);
            titleView.setTextColor(LoxyDesign.textPrimary(c));
        }
        if (subtitleView != null) {
            if (subtitleText != null && !subtitleText.isEmpty()) {
                subtitleView.setText(subtitleText);
                subtitleView.setTextColor(LoxyDesign.textSecondary(c));
                subtitleView.setVisibility(View.VISIBLE);
            } else {
                subtitleView.setVisibility(View.GONE);
            }
        }
    }

    /**
     * Attaches a smooth scroll fade listener to any standard ScrollView or NestedScrollView.
     */
    public static void attachScrollListener(View scrollView, final View largeTitle, final View subtitle,
                                            final View compactToolbarTitle) {
        if (scrollView == null) return;
        final int viewingHeight = getViewingAreaHeight(scrollView.getContext());

        scrollView.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                float progress = Math.min(1f, Math.max(0f, (float) scrollY / (float) viewingHeight));

                // Fade large title out over first 60%
                float titleAlpha = Math.max(0f, 1f - (progress / 0.6f));
                if (largeTitle != null) largeTitle.setAlpha(titleAlpha);
                if (subtitle != null) subtitle.setAlpha(titleAlpha);

                // Fade compact toolbar title in over last 40%
                if (compactToolbarTitle != null) {
                    float toolbarAlpha = Math.min(1f, Math.max(0f, (progress - 0.4f) / 0.6f));
                    compactToolbarTitle.setAlpha(toolbarAlpha);
                }
            }
        });
    }

    /**
     * Reflection-based setup for apps using com.google.android.material.appbar.AppBarLayout.
     */
    public static void setupMaterialAppBar(final Object appBar, final Object collapsingToolbar,
                                          final TextView largeTitle, final TextView subtitle,
                                          final String titleText, final String subtitleText) {
        if (appBar == null || !(appBar instanceof View)) return;
        final View appBarView = (View) appBar;
        Context c = appBarView.getContext();

        int viewingHeight = getViewingAreaHeight(c);
        ViewGroup.LayoutParams lp = appBarView.getLayoutParams();
        if (lp != null) {
            lp.height = viewingHeight;
            appBarView.setLayoutParams(lp);
        }

        if (largeTitle != null && titleText != null) {
            largeTitle.setText(titleText);
            largeTitle.setTextColor(LoxyDesign.textPrimary(c));
        }
        if (subtitle != null) {
            if (subtitleText != null && !subtitleText.isEmpty()) {
                subtitle.setText(subtitleText);
                subtitle.setTextColor(LoxyDesign.textSecondary(c));
                subtitle.setVisibility(View.VISIBLE);
            } else {
                subtitle.setVisibility(View.GONE);
            }
        }

        try {
            if (collapsingToolbar != null && titleText != null) {
                Method setTitle = collapsingToolbar.getClass().getMethod("setTitle", CharSequence.class);
                setTitle.invoke(collapsingToolbar, titleText);

                Method setExpColor = collapsingToolbar.getClass().getMethod("setExpandedTitleColor", int.class);
                setExpColor.invoke(collapsingToolbar, Color.TRANSPARENT);

                Method setColColor = collapsingToolbar.getClass().getMethod("setCollapsedTitleTextColor", int.class);
                setColColor.invoke(collapsingToolbar, LoxyDesign.textPrimary(c));
            }

            // Find OnOffsetChangedListener interface on AppBarLayout
            Class<?> listenerClass = null;
            for (Class<?> inner : appBar.getClass().getClasses()) {
                if ("OnOffsetChangedListener".equals(inner.getSimpleName())) {
                    listenerClass = inner;
                    break;
                }
            }
            if (listenerClass == null) {
                Class<?> superApp = appBar.getClass().getSuperclass();
                if (superApp != null) {
                    for (Class<?> inner : superApp.getClasses()) {
                        if ("OnOffsetChangedListener".equals(inner.getSimpleName())) {
                            listenerClass = inner;
                            break;
                        }
                    }
                }
            }

            if (listenerClass != null) {
                Object proxy = Proxy.newProxyInstance(
                    listenerClass.getClassLoader(),
                    new Class<?>[]{listenerClass},
                    new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                            if ("onOffsetChanged".equals(method.getName()) && args != null && args.length >= 2) {
                                int offset = (Integer) args[1];
                                Method getRange = appBar.getClass().getMethod("getTotalScrollRange");
                                int totalRange = (Integer) getRange.invoke(appBar);
                                if (totalRange > 0) {
                                    float progress = (float) Math.abs(offset) / (float) totalRange;
                                    float alpha = Math.max(0f, 1f - (progress / 0.6f));
                                    if (largeTitle != null) largeTitle.setAlpha(alpha);
                                    if (subtitle != null) subtitle.setAlpha(alpha);
                                }
                            }
                            return null;
                        }
                    }
                );

                Method addListener = appBar.getClass().getMethod("addOnOffsetChangedListener", listenerClass);
                addListener.invoke(appBar, proxy);
            }
        } catch (Exception ignored) {
            // Fallback gracefully without crash if Material isn't present
        }
    }

    /**
     * Creates a reusable LoxySquircleDrawable for grouped list items (One UI 24dp cards).
     *
     * @param context Android context
     * @param position 0-indexed position within the group
     * @param totalCount Total items in this group
     * @return LoxySquircleDrawable with 24dp corner radii masked appropriately.
     */
    public static LoxySquircleDrawable createGroupedCardDrawable(Context context, int position, int totalCount) {
        float radiusPx = LoxyDesign.dp(context, LoxyDesign.RADIUS_M);
        int cardColor = LoxyDesign.card(context);
        int cornerMask;

        if (totalCount <= 1) {
            cornerMask = LoxySquircle.CORNER_ALL;
        } else if (position == 0) {
            cornerMask = LoxySquircle.CORNER_TOP;
        } else if (position == totalCount - 1) {
            cornerMask = LoxySquircle.CORNER_BOTTOM;
        } else {
            cornerMask = LoxySquircle.CORNER_NONE;
        }

        return new LoxySquircleDrawable(cardColor, radiusPx, cornerMask);
    }
}
