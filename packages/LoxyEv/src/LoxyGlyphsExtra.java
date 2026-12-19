/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * The second set of Loxy glyphs (items 159.0 / 161): the everyday interface symbols that toolbars, menus, sheets,
 * lists and the share sheet need (close, back, share, more, trash, compose, calendar...). Drawn by hand on the same
 * 24-unit grid and stroke weight (1.9) as {@link LoxyGlyphs}, so both sets match side by side. Filled "circle"
 * variants cut their inner mark out of the disc (real holes, the background shows through), never paint it white.
 *
 * <p>Called from {@link LoxyGlyphs#draw} for ids {@link LoxyGlyphs#CLOSE} and above.
 */
final class LoxyGlyphsExtra {

    private LoxyGlyphsExtra() { }

    /** Draws glyph [type]; returns false when the id is unknown. */
    static boolean draw(int type, Canvas c, Paint stroke, Paint fill, Path p, RectF oval) {
        switch (type) {
            case LoxyGlyphs.CLOSE:
                c.drawLine(6.5f, 6.5f, 17.5f, 17.5f, stroke);
                c.drawLine(17.5f, 6.5f, 6.5f, 17.5f, stroke);
                return true;
            case LoxyGlyphs.BACK:
                p.moveTo(15f, 5f);
                p.lineTo(8f, 12f);
                p.lineTo(15f, 19f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.CHEVRON_DOWN:
                p.moveTo(5.5f, 9f);
                p.lineTo(12f, 15.5f);
                p.lineTo(18.5f, 9f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.CHEVRON_UP:
                p.moveTo(5.5f, 15f);
                p.lineTo(12f, 8.5f);
                p.lineTo(18.5f, 15f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.UP_DOWN:
                p.moveTo(8f, 9.5f);
                p.lineTo(12f, 5.5f);
                p.lineTo(16f, 9.5f);
                p.moveTo(8f, 14.5f);
                p.lineTo(12f, 18.5f);
                p.lineTo(16f, 14.5f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.MORE:
                c.drawCircle(5.5f, 12f, 1.8f, fill);
                c.drawCircle(12f, 12f, 1.8f, fill);
                c.drawCircle(18.5f, 12f, 1.8f, fill);
                return true;
            case LoxyGlyphs.SHARE:
                p.moveTo(9f, 9.5f);
                p.lineTo(7.5f, 9.5f);
                p.cubicTo(6.4f, 9.5f, 5.5f, 10.4f, 5.5f, 11.5f);
                p.lineTo(5.5f, 19f);
                p.cubicTo(5.5f, 20.1f, 6.4f, 21f, 7.5f, 21f);
                p.lineTo(16.5f, 21f);
                p.cubicTo(17.6f, 21f, 18.5f, 20.1f, 18.5f, 19f);
                p.lineTo(18.5f, 11.5f);
                p.cubicTo(18.5f, 10.4f, 17.6f, 9.5f, 16.5f, 9.5f);
                p.lineTo(15f, 9.5f);
                p.moveTo(12f, 14.5f);
                p.lineTo(12f, 2.8f);
                p.moveTo(8.6f, 6.2f);
                p.lineTo(12f, 2.8f);
                p.lineTo(15.4f, 6.2f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.INFO:
                c.drawCircle(12f, 12f, 9f, stroke);
                c.drawCircle(12f, 7.7f, 1.25f, fill);
                c.drawLine(12f, 11f, 12f, 17f, stroke);
                return true;
            case LoxyGlyphs.MINUS:
                c.drawLine(5f, 12f, 19f, 12f, stroke);
                return true;
            case LoxyGlyphs.TRASH:
                c.drawLine(4f, 6.5f, 20f, 6.5f, stroke);
                p.moveTo(9.3f, 6.5f);
                p.lineTo(9.3f, 4.6f);
                p.cubicTo(9.3f, 4f, 9.8f, 3.5f, 10.4f, 3.5f);
                p.lineTo(13.6f, 3.5f);
                p.cubicTo(14.2f, 3.5f, 14.7f, 4f, 14.7f, 4.6f);
                p.lineTo(14.7f, 6.5f);
                p.moveTo(6f, 6.5f);
                p.lineTo(6.9f, 19.3f);
                p.cubicTo(7f, 20.3f, 7.8f, 21f, 8.8f, 21f);
                p.lineTo(15.2f, 21f);
                p.cubicTo(16.2f, 21f, 17f, 20.3f, 17.1f, 19.3f);
                p.lineTo(18f, 6.5f);
                p.moveTo(10f, 10f);
                p.lineTo(10.3f, 17.4f);
                p.moveTo(14f, 10f);
                p.lineTo(13.7f, 17.4f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.COMPOSE:
                p.moveTo(11f, 4.5f);
                p.lineTo(6.6f, 4.5f);
                p.cubicTo(5.4f, 4.5f, 4.5f, 5.4f, 4.5f, 6.6f);
                p.lineTo(4.5f, 17.4f);
                p.cubicTo(4.5f, 18.6f, 5.4f, 19.5f, 6.6f, 19.5f);
                p.lineTo(17.4f, 19.5f);
                p.cubicTo(18.6f, 19.5f, 19.5f, 18.6f, 19.5f, 17.4f);
                p.lineTo(19.5f, 13f);
                c.drawPath(p, stroke);
                p.reset();
                p.moveTo(9f, 15f);
                p.lineTo(9.5f, 12.3f);
                p.lineTo(17.3f, 4.5f);
                p.cubicTo(17.9f, 3.9f, 18.9f, 3.9f, 19.5f, 4.5f);
                p.cubicTo(20.1f, 5.1f, 20.1f, 6.1f, 19.5f, 6.7f);
                p.lineTo(11.7f, 14.5f);
                p.close();
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.FILTER:
                c.drawLine(4.5f, 7f, 19.5f, 7f, stroke);
                c.drawLine(7.5f, 12f, 16.5f, 12f, stroke);
                c.drawLine(10.5f, 17f, 13.5f, 17f, stroke);
                return true;
            case LoxyGlyphs.UNDO:
            case LoxyGlyphs.REDO:
                if (type == LoxyGlyphs.REDO) c.scale(-1f, 1f, 12f, 12f);
                p.moveTo(5f, 10f);
                p.lineTo(14.5f, 10f);
                p.cubicTo(17.6f, 10f, 20f, 12.4f, 20f, 15f);
                p.cubicTo(20f, 17.8f, 17.6f, 20f, 14.5f, 20f);
                p.lineTo(11f, 20f);
                p.moveTo(8.6f, 6.4f);
                p.lineTo(5f, 10f);
                p.lineTo(8.6f, 13.6f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.STAR:
            case LoxyGlyphs.STAR_FILL:
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + Math.PI / 5 * i;
                    float r = i % 2 == 0 ? 9.6f : 4.1f;
                    float x = 12f + (float) Math.cos(a) * r;
                    float y = 12.8f + (float) Math.sin(a) * r;
                    if (i == 0) p.moveTo(x, y);
                    else p.lineTo(x, y);
                }
                p.close();
                c.drawPath(p, type == LoxyGlyphs.STAR_FILL ? fill : stroke);
                if (type == LoxyGlyphs.STAR_FILL) c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.HEART:
                p.moveTo(12f, 20f);
                p.cubicTo(5f, 15.5f, 3f, 12f, 3f, 8.8f);
                p.cubicTo(3f, 6f, 5.2f, 4f, 7.7f, 4f);
                p.cubicTo(9.6f, 4f, 11.1f, 5f, 12f, 6.6f);
                p.cubicTo(12.9f, 5f, 14.4f, 4f, 16.3f, 4f);
                p.cubicTo(18.8f, 4f, 21f, 6f, 21f, 8.8f);
                p.cubicTo(21f, 12f, 19f, 15.5f, 12f, 20f);
                p.close();
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.FOLDER:
                p.moveTo(3f, 6.5f);
                p.cubicTo(3f, 5.4f, 3.9f, 4.5f, 5f, 4.5f);
                p.lineTo(9.2f, 4.5f);
                p.lineTo(11.2f, 6.8f);
                p.lineTo(19f, 6.8f);
                p.cubicTo(20.1f, 6.8f, 21f, 7.7f, 21f, 8.8f);
                p.lineTo(21f, 17.5f);
                p.cubicTo(21f, 18.6f, 20.1f, 19.5f, 19f, 19.5f);
                p.lineTo(5f, 19.5f);
                p.cubicTo(3.9f, 19.5f, 3f, 18.6f, 3f, 17.5f);
                p.close();
                c.drawPath(p, stroke);
                c.drawLine(3f, 9.8f, 21f, 9.8f, stroke);
                return true;
            case LoxyGlyphs.CALENDAR:
                rr(c, oval, 3.5f, 5f, 20.5f, 20.5f, 2.6f, stroke);
                c.drawLine(3.5f, 9.5f, 20.5f, 9.5f, stroke);
                c.drawLine(8f, 3f, 8f, 6.5f, stroke);
                c.drawLine(16f, 3f, 16f, 6.5f, stroke);
                for (int r = 0; r < 2; r++) {
                    for (int col = 0; col < 3; col++) c.drawCircle(8f + col * 4f, 13.2f + r * 3.6f, 1f, fill);
                }
                return true;
            case LoxyGlyphs.CLOCK:
                c.drawCircle(12f, 12f, 9f, stroke);
                p.moveTo(12f, 7f);
                p.lineTo(12f, 12f);
                p.lineTo(15.5f, 14f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.PERSON:
                c.drawCircle(12f, 8f, 3.9f, stroke);
                p.moveTo(4.5f, 20.5f);
                p.cubicTo(4.5f, 16.3f, 7.8f, 13.8f, 12f, 13.8f);
                p.cubicTo(16.2f, 13.8f, 19.5f, 16.3f, 19.5f, 20.5f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.MIC:
                rr(c, oval, 9f, 3f, 15f, 14f, 3f, fill);
                oval.set(6f, 4.5f, 18f, 16.5f);
                c.drawArc(oval, 0f, 180f, false, stroke);
                c.drawLine(12f, 16.5f, 12f, 20.5f, stroke);
                c.drawLine(9f, 20.5f, 15f, 20.5f, stroke);
                return true;
            case LoxyGlyphs.ARROW_UP:
                c.drawLine(12f, 19.5f, 12f, 5f, stroke);
                p.moveTo(6.5f, 10.5f);
                p.lineTo(12f, 5f);
                p.lineTo(17.5f, 10.5f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.LIST:
                for (int i = 0; i < 3; i++) {
                    float y = 7f + i * 5f;
                    c.drawCircle(5f, y, 1.3f, fill);
                    c.drawLine(9f, y, 20f, y, stroke);
                }
                return true;
            case LoxyGlyphs.PIN:
                rr(c, oval, 8.5f, 3f, 15.5f, 5.2f, 1f, fill);
                p.moveTo(9.6f, 5f);
                p.lineTo(9.1f, 10.4f);
                p.lineTo(6.5f, 13.5f);
                p.lineTo(17.5f, 13.5f);
                p.lineTo(14.9f, 10.4f);
                p.lineTo(14.4f, 5f);
                p.close();
                c.drawPath(p, fill);
                c.drawLine(12f, 13.5f, 12f, 21f, stroke);
                return true;
            case LoxyGlyphs.BOOKMARK:
                p.moveTo(6.5f, 5f);
                p.cubicTo(6.5f, 3.9f, 7.4f, 3f, 8.5f, 3f);
                p.lineTo(15.5f, 3f);
                p.cubicTo(16.6f, 3f, 17.5f, 3.9f, 17.5f, 5f);
                p.lineTo(17.5f, 21f);
                p.lineTo(12f, 16.8f);
                p.lineTo(6.5f, 21f);
                p.close();
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.COPY:
                rr(c, oval, 8f, 8f, 20f, 20f, 2.4f, stroke);
                p.moveTo(16f, 8f);
                p.lineTo(16f, 6f);
                p.cubicTo(16f, 4.9f, 15.1f, 4f, 14f, 4f);
                p.lineTo(6f, 4f);
                p.cubicTo(4.9f, 4f, 4f, 4.9f, 4f, 6f);
                p.lineTo(4f, 14f);
                p.cubicTo(4f, 15.1f, 4.9f, 16f, 6f, 16f);
                p.lineTo(8f, 16f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.LINK:
                c.save();
                c.rotate(-45f, 12f, 12f);
                rr(c, oval, 2.8f, 9f, 13.2f, 15f, 3f, stroke);
                rr(c, oval, 10.8f, 9f, 21.2f, 15f, 3f, stroke);
                c.restore();
                return true;
            case LoxyGlyphs.LOCATION:
                p.moveTo(20f, 4f);
                p.lineTo(13.2f, 20.5f);
                p.lineTo(11.2f, 12.8f);
                p.lineTo(3.5f, 10.8f);
                p.close();
                c.drawPath(p, fill);
                return true;
            case LoxyGlyphs.HOME:
                p.moveTo(3.5f, 11f);
                p.lineTo(12f, 3.8f);
                p.lineTo(20.5f, 11f);
                p.moveTo(6f, 9.5f);
                p.lineTo(6f, 19.2f);
                p.cubicTo(6f, 19.9f, 6.6f, 20.5f, 7.3f, 20.5f);
                p.lineTo(10f, 20.5f);
                p.lineTo(10f, 15f);
                p.lineTo(14f, 15f);
                p.lineTo(14f, 20.5f);
                p.lineTo(16.7f, 20.5f);
                p.cubicTo(17.4f, 20.5f, 18f, 19.9f, 18f, 19.2f);
                p.lineTo(18f, 9.5f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.PHOTO:
                rr(c, oval, 3f, 4.5f, 21f, 19.5f, 2.6f, stroke);
                c.drawCircle(8.5f, 9.5f, 1.6f, fill);
                p.moveTo(3.6f, 17.4f);
                p.lineTo(9f, 12.5f);
                p.lineTo(12.5f, 15.5f);
                p.lineTo(15.5f, 12f);
                p.lineTo(20.4f, 16.8f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.DOWNLOAD:
                c.drawLine(12f, 3.5f, 12f, 15f, stroke);
                p.moveTo(7.5f, 10.5f);
                p.lineTo(12f, 15f);
                p.lineTo(16.5f, 10.5f);
                p.moveTo(4f, 15f);
                p.lineTo(4f, 18.5f);
                p.cubicTo(4f, 19.6f, 4.9f, 20.5f, 6f, 20.5f);
                p.lineTo(18f, 20.5f);
                p.cubicTo(19.1f, 20.5f, 20f, 19.6f, 20f, 18.5f);
                p.lineTo(20f, 15f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.REFRESH:
                oval.set(4f, 4f, 20f, 20f);
                c.drawArc(oval, -30f, 300f, false, stroke);
                p.moveTo(9.4f, 1.4f);
                p.lineTo(12.4f, 4f);
                p.lineTo(9.4f, 6.8f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.FLAG:
                c.drawLine(5.5f, 21f, 5.5f, 3.5f, stroke);
                p.moveTo(5.5f, 4.6f);
                p.cubicTo(8f, 3.2f, 11f, 6f, 13.5f, 4.8f);
                p.cubicTo(15.6f, 3.8f, 17.5f, 3.8f, 19f, 4.5f);
                p.lineTo(19f, 13f);
                p.cubicTo(17.5f, 12.3f, 15.6f, 12.3f, 13.5f, 13.3f);
                p.cubicTo(11f, 14.5f, 8f, 11.6f, 5.5f, 13f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.ARCHIVE:
                rr(c, oval, 3f, 4f, 21f, 8.5f, 1.5f, stroke);
                p.moveTo(4.6f, 8.5f);
                p.lineTo(4.6f, 18.5f);
                p.cubicTo(4.6f, 19.6f, 5.5f, 20.5f, 6.6f, 20.5f);
                p.lineTo(17.4f, 20.5f);
                p.cubicTo(18.5f, 20.5f, 19.4f, 19.6f, 19.4f, 18.5f);
                p.lineTo(19.4f, 8.5f);
                c.drawPath(p, stroke);
                c.drawLine(9.5f, 12.5f, 14.5f, 12.5f, stroke);
                return true;
            case LoxyGlyphs.MAIL:
                rr(c, oval, 3f, 5.5f, 21f, 18.5f, 2.4f, stroke);
                p.moveTo(3.8f, 7f);
                p.lineTo(12f, 13f);
                p.lineTo(20.2f, 7f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.MESSAGE:
                p.moveTo(12f, 4f);
                p.cubicTo(17f, 4f, 21f, 7.2f, 21f, 11.2f);
                p.cubicTo(21f, 15.2f, 17f, 18.4f, 12f, 18.4f);
                p.cubicTo(10.9f, 18.4f, 9.9f, 18.25f, 8.95f, 18f);
                p.lineTo(4.5f, 20.3f);
                p.lineTo(5.6f, 16.4f);
                p.cubicTo(4f, 15f, 3f, 13.2f, 3f, 11.2f);
                p.cubicTo(3f, 7.2f, 7f, 4f, 12f, 4f);
                p.close();
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.PHONE:
                p.moveTo(7.2f, 3.5f);
                p.lineTo(9.6f, 3.5f);
                p.lineTo(11f, 7.8f);
                p.lineTo(9.2f, 9.6f);
                p.cubicTo(10.2f, 11.8f, 12.2f, 13.8f, 14.4f, 14.8f);
                p.lineTo(16.2f, 13f);
                p.lineTo(20.5f, 14.4f);
                p.lineTo(20.5f, 16.8f);
                p.cubicTo(20.5f, 18.8f, 19f, 20.5f, 17f, 20.5f);
                p.cubicTo(9.6f, 20.5f, 3.5f, 14.4f, 3.5f, 7f);
                p.cubicTo(3.5f, 5f, 5.2f, 3.5f, 7.2f, 3.5f);
                p.close();
                c.drawPath(p, fill);
                return true;
            case LoxyGlyphs.PAUSE:
                rr(c, oval, 6.5f, 4.5f, 10f, 19.5f, 1.2f, fill);
                rr(c, oval, 14f, 4.5f, 17.5f, 19.5f, 1.2f, fill);
                return true;
            case LoxyGlyphs.BELL_SLASH:
                bell(p);
                Path slash = new Path();
                slash.moveTo(4.5f, 3.5f);
                slash.lineTo(20f, 20.5f);
                Path slashOutline = new Path();
                Paint wide = new Paint(stroke);
                wide.setStrokeWidth(stroke.getStrokeWidth() * 2.6f);
                wide.getFillPath(slash, slashOutline);
                p.op(slashOutline, Path.Op.DIFFERENCE);
                c.drawPath(p, fill);
                c.drawPath(slash, stroke);
                return true;
            case LoxyGlyphs.EYE:
            case LoxyGlyphs.EYE_SLASH:
                p.moveTo(2.5f, 12f);
                p.cubicTo(5f, 7.5f, 8.3f, 5.5f, 12f, 5.5f);
                p.cubicTo(15.7f, 5.5f, 19f, 7.5f, 21.5f, 12f);
                p.cubicTo(19f, 16.5f, 15.7f, 18.5f, 12f, 18.5f);
                p.cubicTo(8.3f, 18.5f, 5f, 16.5f, 2.5f, 12f);
                p.close();
                c.drawPath(p, stroke);
                c.drawCircle(12f, 12f, 3.2f, fill);
                if (type == LoxyGlyphs.EYE_SLASH) c.drawLine(4.5f, 3.5f, 19.5f, 20.5f, stroke);
                return true;
            case LoxyGlyphs.PENCIL:
                p.moveTo(4.5f, 19.5f);
                p.lineTo(5.3f, 15.6f);
                p.lineTo(15.8f, 5.1f);
                p.cubicTo(16.6f, 4.3f, 17.9f, 4.3f, 18.7f, 5.1f);
                p.lineTo(18.9f, 5.3f);
                p.cubicTo(19.7f, 6.1f, 19.7f, 7.4f, 18.9f, 8.2f);
                p.lineTo(8.4f, 18.7f);
                p.close();
                c.drawPath(p, stroke);
                c.drawLine(14f, 6.9f, 17.1f, 10f, stroke);
                return true;
            case LoxyGlyphs.SCAN:
                p.moveTo(4f, 8.5f);
                p.lineTo(4f, 6f);
                p.cubicTo(4f, 4.9f, 4.9f, 4f, 6f, 4f);
                p.lineTo(8.5f, 4f);
                p.moveTo(15.5f, 4f);
                p.lineTo(18f, 4f);
                p.cubicTo(19.1f, 4f, 20f, 4.9f, 20f, 6f);
                p.lineTo(20f, 8.5f);
                p.moveTo(20f, 15.5f);
                p.lineTo(20f, 18f);
                p.cubicTo(20f, 19.1f, 19.1f, 20f, 18f, 20f);
                p.lineTo(15.5f, 20f);
                p.moveTo(8.5f, 20f);
                p.lineTo(6f, 20f);
                p.cubicTo(4.9f, 20f, 4f, 19.1f, 4f, 18f);
                p.lineTo(4f, 15.5f);
                p.moveTo(8f, 9.5f);
                p.lineTo(16f, 9.5f);
                p.moveTo(8f, 12.5f);
                p.lineTo(16f, 12.5f);
                p.moveTo(8f, 15.5f);
                p.lineTo(13f, 15.5f);
                c.drawPath(p, stroke);
                return true;
            case LoxyGlyphs.GRID:
                rr(c, oval, 4f, 4f, 11f, 11f, 2f, fill);
                rr(c, oval, 13f, 4f, 20f, 11f, 2f, fill);
                rr(c, oval, 4f, 13f, 11f, 20f, 2f, fill);
                rr(c, oval, 13f, 13f, 20f, 20f, 2f, fill);
                return true;
            case LoxyGlyphs.ELLIPSIS_CIRCLE:
                c.drawCircle(12f, 12f, 9f, stroke);
                c.drawCircle(8f, 12f, 1.3f, fill);
                c.drawCircle(12f, 12f, 1.3f, fill);
                c.drawCircle(16f, 12f, 1.3f, fill);
                return true;
            case LoxyGlyphs.FILTER_CIRCLE:
                c.drawCircle(12f, 12f, 9f, stroke);
                c.drawLine(7.5f, 9f, 16.5f, 9f, stroke);
                c.drawLine(9f, 12f, 15f, 12f, stroke);
                c.drawLine(10.5f, 15f, 13.5f, 15f, stroke);
                return true;
            case LoxyGlyphs.CHECK_CIRCLE:
            case LoxyGlyphs.XMARK_CIRCLE:
            case LoxyGlyphs.PLUS_CIRCLE:
            case LoxyGlyphs.MINUS_CIRCLE: {
                p.addCircle(12f, 12f, 9.6f, Path.Direction.CW);
                Path mark = new Path();
                if (type == LoxyGlyphs.CHECK_CIRCLE) {
                    mark.moveTo(7.6f, 12.4f);
                    mark.lineTo(10.6f, 15.3f);
                    mark.lineTo(16.4f, 8.9f);
                } else if (type == LoxyGlyphs.XMARK_CIRCLE) {
                    mark.moveTo(8.6f, 8.6f);
                    mark.lineTo(15.4f, 15.4f);
                    mark.moveTo(15.4f, 8.6f);
                    mark.lineTo(8.6f, 15.4f);
                } else {
                    mark.moveTo(7.5f, 12f);
                    mark.lineTo(16.5f, 12f);
                    if (type == LoxyGlyphs.PLUS_CIRCLE) {
                        mark.moveTo(12f, 7.5f);
                        mark.lineTo(12f, 16.5f);
                    }
                }
                Path outline = new Path();
                Paint cut = new Paint(stroke);
                cut.setStrokeWidth(2.1f);
                cut.getFillPath(mark, outline);
                p.op(outline, Path.Op.DIFFERENCE);
                c.drawPath(p, fill);
                return true;
            }
            case LoxyGlyphs.WARNING:
                p.moveTo(12f, 3.5f);
                p.lineTo(21f, 19.5f);
                p.lineTo(3f, 19.5f);
                p.close();
                c.drawPath(p, stroke);
                c.drawLine(12f, 9f, 12f, 14f, stroke);
                c.drawCircle(12f, 16.9f, 1.15f, fill);
                return true;
            case LoxyGlyphs.QUESTION:
                c.drawCircle(12f, 12f, 9f, stroke);
                p.moveTo(9.3f, 9.3f);
                p.cubicTo(9.3f, 7.8f, 10.5f, 6.8f, 12f, 6.8f);
                p.cubicTo(13.5f, 6.8f, 14.7f, 7.8f, 14.7f, 9.2f);
                p.cubicTo(14.7f, 11.2f, 12f, 11.4f, 12f, 13.6f);
                c.drawPath(p, stroke);
                c.drawCircle(12f, 16.8f, 1.15f, fill);
                return true;
            case LoxyGlyphs.LIGHTBULB:
                p.moveTo(9f, 17f);
                p.lineTo(9f, 15f);
                p.cubicTo(6.8f, 13.7f, 5.5f, 11.6f, 5.5f, 9.3f);
                p.cubicTo(5.5f, 5.6f, 8.4f, 2.8f, 12f, 2.8f);
                p.cubicTo(15.6f, 2.8f, 18.5f, 5.6f, 18.5f, 9.3f);
                p.cubicTo(18.5f, 11.6f, 17.2f, 13.7f, 15f, 15f);
                p.lineTo(15f, 17f);
                p.close();
                c.drawPath(p, stroke);
                c.drawLine(9.3f, 19.4f, 14.7f, 19.4f, stroke);
                c.drawLine(10.4f, 21.5f, 13.6f, 21.5f, stroke);
                return true;
            case LoxyGlyphs.MUSIC:
                p.moveTo(9f, 17.5f);
                p.lineTo(9f, 5.5f);
                p.lineTo(19f, 3.5f);
                p.lineTo(19f, 15.5f);
                c.drawPath(p, stroke);
                c.drawCircle(6.8f, 17.6f, 2.4f, fill);
                c.drawCircle(16.8f, 15.6f, 2.4f, fill);
                return true;
            case LoxyGlyphs.GLOBE:
                c.drawCircle(12f, 12f, 9f, stroke);
                oval.set(8f, 3f, 16f, 21f);
                c.drawOval(oval, stroke);
                c.drawLine(3f, 12f, 21f, 12f, stroke);
                c.drawLine(4.8f, 7.6f, 19.2f, 7.6f, stroke);
                c.drawLine(4.8f, 16.4f, 19.2f, 16.4f, stroke);
                return true;
            case LoxyGlyphs.KEYBOARD:
                rr(c, oval, 2.5f, 6f, 21.5f, 18f, 2.4f, stroke);
                for (int i = 0; i < 5; i++) c.drawCircle(6f + i * 3f, 9.6f, 0.9f, fill);
                for (int i = 0; i < 4; i++) c.drawCircle(7.5f + i * 3f, 12.3f, 0.9f, fill);
                c.drawLine(8f, 15.2f, 16f, 15.2f, stroke);
                return true;
            case LoxyGlyphs.SLIDERS:
                c.drawLine(4f, 7f, 20f, 7f, stroke);
                c.drawLine(4f, 12f, 20f, 12f, stroke);
                c.drawLine(4f, 17f, 20f, 17f, stroke);
                c.drawCircle(15f, 7f, 2.3f, fill);
                c.drawCircle(9f, 12f, 2.3f, fill);
                c.drawCircle(13.5f, 17f, 2.3f, fill);
                return true;
            case LoxyGlyphs.TAG:
                p.moveTo(3.5f, 5.5f);
                p.cubicTo(3.5f, 4.4f, 4.4f, 3.5f, 5.5f, 3.5f);
                p.lineTo(11.2f, 3.5f);
                p.lineTo(20.5f, 12.8f);
                p.lineTo(12.8f, 20.5f);
                p.lineTo(3.5f, 11.2f);
                p.close();
                c.drawPath(p, stroke);
                c.drawCircle(8f, 8f, 1.4f, fill);
                return true;
            case LoxyGlyphs.TEXT_FORMAT:
                p.moveTo(3f, 19f);
                p.lineTo(8.5f, 5f);
                p.lineTo(14f, 19f);
                p.moveTo(5f, 14.5f);
                p.lineTo(12f, 14.5f);
                c.drawPath(p, stroke);
                c.drawCircle(18f, 16f, 2.6f, stroke);
                c.drawLine(20.6f, 13f, 20.6f, 19f, stroke);
                return true;
            case LoxyGlyphs.SQUARE_DASHED: {
                Paint dash = new Paint(stroke);
                dash.setPathEffect(new android.graphics.DashPathEffect(new float[] {3.2f, 2.4f}, 0f));
                rr(c, oval, 4f, 4f, 20f, 20f, 4f, dash);
                return true;
            }
            case LoxyGlyphs.SIDEBAR:
                rr(c, oval, 2.5f, 4.5f, 21.5f, 19.5f, 2.6f, stroke);
                c.drawLine(9f, 4.5f, 9f, 19.5f, stroke);
                c.drawLine(4.6f, 8f, 6.9f, 8f, stroke);
                c.drawLine(4.6f, 11f, 6.9f, 11f, stroke);
                return true;
            case LoxyGlyphs.WAVEFORM:
                float[] hs = {3f, 7f, 12f, 8f, 15f, 6f, 10f, 4f};
                for (int i = 0; i < hs.length; i++) {
                    float x = 4.2f + i * 2.25f;
                    c.drawLine(x, 12f - hs[i] / 2f, x, 12f + hs[i] / 2f, stroke);
                }
                return true;
            case LoxyGlyphs.SPEAKER_0:
                p.moveTo(5.6f, 9.6f);
                p.cubicTo(5.6f, 9.0f, 6.0f, 8.6f, 6.6f, 8.6f);
                p.lineTo(9.4f, 8.6f);
                p.lineTo(13.6f, 5.0f);
                p.cubicTo(14.2f, 4.5f, 15.1f, 4.9f, 15.1f, 5.7f);
                p.lineTo(15.1f, 18.3f);
                p.cubicTo(15.1f, 19.1f, 14.2f, 19.5f, 13.6f, 19.0f);
                p.lineTo(9.4f, 15.4f);
                p.lineTo(6.6f, 15.4f);
                p.cubicTo(6.0f, 15.4f, 5.6f, 15.0f, 5.6f, 14.4f);
                p.close();
                c.drawPath(p, fill);
                return true;
            default:
                return false;
        }
    }

    /** Bell outline shared by the bell variants (same drawing as {@link LoxyGlyphs#BELL}). */
    private static void bell(Path p) {
        p.moveTo(6f, 16.5f);
        p.lineTo(6f, 11f);
        p.cubicTo(6f, 7.4f, 8.6f, 4.8f, 12f, 4.8f);
        p.cubicTo(15.4f, 4.8f, 18f, 7.4f, 18f, 11f);
        p.lineTo(18f, 16.5f);
        p.lineTo(19.5f, 18f);
        p.lineTo(4.5f, 18f);
        p.close();
        p.addCircle(12f, 20.2f, 1.6f, Path.Direction.CW);
    }

    private static void rr(Canvas c, RectF oval, float l, float t, float r, float b, float rad, Paint paint) {
        oval.set(l, t, r, b);
        LoxySquircle.draw(c, oval, rad, paint);
    }
}
