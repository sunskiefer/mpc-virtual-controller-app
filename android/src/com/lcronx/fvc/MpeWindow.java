package com.lcronx.fvc;

import android.graphics.*;
import android.view.MotionEvent;

/** SHIFT + left arrow: MPE on or off, how far the pitch goes, and what the sides of a pad move. */
final class MpeWindow {
    boolean open;
    private final PanelView v; private final Paint tx, ln; private int side = 1; private boolean sliding;
    private static final int OR = 0xFFFF9228, GREEN = 0xFF3CFF6E, DARK = 0xFF141416, INK = 0xFF0F0F0F;
    private final RectF on = new RectF(90, 60, 440, 220), off = new RectF(460, 60, 810, 220), pad = new RectF(90, 560, 810, 980),
        less = new RectF(90, 1120, 290, 1280), more = new RectF(610, 1120, 810, 1280), box = new RectF(920, 60, 2500, 1540), track = new RectF(1290, 1190, 2180, 1230), done = new RectF(1974, 1420, 2454, 1520);
    MpeWindow(PanelView v, Paint tx, Paint ln) { this.v = v; this.tx = tx; this.ln = ln; }

    private RectF tile(int i) { float x = 966 + i % 3 * 504, y = 200 + i / 3 * 176; return new RectF(x, y, x + 480, y + 160); }
    private RectF way(int i) { float x = 966 + i * 504; return new RectF(x, 1270, x + 480, 1390); }
    private void box(Canvas c, RectF r, int fill, int edge) {
        ln.setStyle(Paint.Style.FILL); ln.setColor(fill); c.drawRoundRect(r, 18, 18, ln);
        ln.setStyle(Paint.Style.STROKE); ln.setStrokeWidth(3); ln.setColor(edge); c.drawRoundRect(r, 18, 18, ln);
    }
    private void text(Canvas c, String t, float x, float y, float s, int col, Paint.Align a) { tx.setTextAlign(a); tx.setTextSize(s); tx.setColor(col); c.drawText(t, x, y + s * .36f, tx); }
    private void button(Canvas c, RectF r, String t, boolean lit, int col, boolean can) { box(c, r, lit ? col : DARK, 0xFF505054); text(c, t, r.centerX(), r.centerY(), v.fit(t, r.width() - 40, 58), lit ? INK : can ? OR : 0xFF57504A, Paint.Align.CENTER); }

    void draw(Canvas c, Link l, Store st) {
        Mpe m = l.mpe; int[] s = m.side[side];
        c.drawColor(0xD8000000);
        button(c, on, "MPE ON", st.mpe, GREEN, true); button(c, off, "OFF", !st.mpe, OR, true);
        String t = m.there ? "SURGEXXL: " + m.patch : l.ready ? "LOAD SURGEXXL ON A TRACK" : "WAITING FOR THE FORCE";
        text(c, t, 450, 310, v.fit(t, 720, 50), m.there ? GREEN : 0xFFFFFFFF, Paint.Align.CENTER);
        text(c, "TAP A SIDE TO MAP IT", 450, 490, 56, 0xFFFFFFFF, Paint.Align.CENTER);
        ln.setStyle(Paint.Style.FILL); ln.setColor(0xFFEBE723); c.drawRoundRect(pad, 44, 44, ln);
        float a = pad.left + pad.width() * .31f, b = pad.left + pad.width() * .69f, y = pad.top + pad.height() * .31f, z = pad.top + pad.height() * .69f;
        c.save(); Path p = new Path(); p.addRoundRect(pad, 44, 44, Path.Direction.CW); c.clipPath(p);
        ln.setColor(GREEN); c.drawRect(side == 1 ? new RectF(b, pad.top, pad.right, pad.bottom) : new RectF(pad.left, pad.top, a, pad.bottom), ln); c.restore();
        ln.setStrokeWidth(8); ln.setStrokeCap(Paint.Cap.BUTT); ln.setColor(0xFF14140A); c.drawLine(a, pad.top, a, pad.bottom, ln); c.drawLine(b, pad.top, b, pad.bottom, ln); c.drawLine(a, y, b, y, ln); c.drawLine(a, z, b, z, ln);
        text(c, "PITCH UP", 450, (pad.top + y) / 2, 48, INK, Paint.Align.CENTER); text(c, "NOTE", 450, pad.centerY(), 64, INK, Paint.Align.CENTER); text(c, "PITCH DN", 450, (z + pad.bottom) / 2, 48, INK, Paint.Align.CENTER);
        for (int i = 0; i < 2; i++) { String n = name(m.side[i][0]); String[] w = n.split(" "); float x = i == 0 ? (pad.left + a) / 2 : (b + pad.right) / 2;
            float q = 60; for (String k : w) q = Math.min(q, v.fit(k, a - pad.left - 24, 60)); for (int k = 0; k < w.length; k++) text(c, w[k], x, pad.centerY() + (k - (w.length - 1) / 2f) * q * 1.15f, q, INK, Paint.Align.CENTER); }
        text(c, "PITCH BEND", 450, 1070, 50, 0xFFFFFFFF, Paint.Align.CENTER); button(c, less, "\u2212", false, OR, true); button(c, more, "+", false, OR, true); text(c, "\u00b1 " + st.bend, 450, 1200, 90, 0xFFFFFFFF, Paint.Align.CENTER);
        text(c, "MIDDLE: NOTE AND AFTERTOUCH", 450, 1390, v.fit("MIDDLE: NOTE AND AFTERTOUCH", 720, 50), 0xFFB9B8B2, Paint.Align.CENTER);
        text(c, "A DIAGONAL DOES BOTH", 450, 1460, v.fit("MIDDLE: NOTE AND AFTERTOUCH", 720, 50), 0xFFB9B8B2, Paint.Align.CENTER);
        box(c, box, 0xFF2C2C2F, OR);
        text(c, side == 1 ? "RIGHT SIDE MOVES" : "LEFT SIDE MOVES", 976, 130, 68, 0xFFFFFFFF, Paint.Align.LEFT);
        for (int i = 0; i < Mpe.SHOWN.length; i++) { int n = Mpe.SHOWN[i]; button(c, tile(i), Mpe.NAME[n], s[0] == n, GREEN, n == 0 || m.can[n]); }
        boolean far = s[0] != 0 && s[0] != Mpe.OFF;
        text(c, "HOW FAR", 976, 1210, 56, far ? 0xFFFFFFFF : 0xFF6A6A6C, Paint.Align.LEFT);
        ln.setStyle(Paint.Style.FILL); ln.setColor(0xFF121214); c.drawRoundRect(track, 20, 20, ln);
        float x = track.left + track.width() * s[1] / 100f; ln.setColor(far ? OR : 0xFF6A6A6C); c.drawRoundRect(new RectF(track.left, track.top, x, track.bottom), 20, 20, ln); ln.setColor(0xFFE6E6E8); c.drawCircle(x, track.centerY(), 42, ln);
        text(c, s[1] + "%", 2450, 1210, 58, far ? 0xFFFFFFFF : 0xFF6A6A6C, Paint.Align.RIGHT);
        button(c, way(0), "GOES UP", far && s[2] == 0, OR, far); button(c, way(1), "GOES DOWN", far && s[2] == 1, OR, far); button(c, way(2), "OFF", s[0] == Mpe.OFF, OR, true);
        text(c, "DONE", 2440, 1466, 66, OR, Paint.Align.RIGHT);
    }
    private static String name(int t) { return t == 0 ? "AS PATCH" : t == Mpe.OFF ? "OFF" : t < Mpe.NAME.length && Mpe.NAME[t] != null ? Mpe.NAME[t].equals("RESONANCE") ? "RESO" : Mpe.NAME[t] : "?"; }

    /** One finger at a time is enough here. True: the window has taken the touch. */
    boolean touch(int a, float x, float y, Link l, Store st) {
        Mpe m = l.mpe; int[] s = m.side[side];
        if (sliding) {
            if (a == MotionEvent.ACTION_MOVE) { int p = Math.max(0, Math.min(100, Math.round((x - track.left) / track.width() * 100))); if (p != s[1]) { s[1] = p; m.map(side); } }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) sliding = false;
            return true;
        }
        if (a != MotionEvent.ACTION_DOWN && a != MotionEvent.ACTION_POINTER_DOWN) return a == MotionEvent.ACTION_MOVE && !v.touching();
        if (on.contains(x, y)) m.set(true);
        else if (off.contains(x, y)) m.set(false);
        else if (pad.contains(x, y)) { if (x < pad.left + pad.width() * .31f) side = 0; else if (x > pad.left + pad.width() * .69f) side = 1; }
        else if (less.contains(x, y) || more.contains(x, y)) {
            int i = 0; while (i < Mpe.BENDS.length - 1 && Mpe.BENDS[i] < st.bend) i++;
            st.bend = Mpe.BENDS[Math.max(0, Math.min(Mpe.BENDS.length - 1, i + (more.contains(x, y) ? 1 : -1)))]; st.save();
        } else if (done.contains(x, y)) open = false;
        else if (new RectF(track.left - 50, track.top - 50, track.right + 50, track.bottom + 38).contains(x, y) && s[0] != 0 && s[0] != Mpe.OFF) { sliding = true; return touch(MotionEvent.ACTION_MOVE, x, y, l, st); }
        else {
            for (int i = 0; i < Mpe.SHOWN.length; i++) if (tile(i).contains(x, y) && (i == 0 || m.can[Mpe.SHOWN[i]])) { s[0] = Mpe.SHOWN[i]; m.map(side); }
            for (int i = 0; i < 3; i++) if (way(i).contains(x, y)) { if (i == 2) s[0] = Mpe.OFF; else if (s[0] != 0 && s[0] != Mpe.OFF) s[2] = i; else continue; m.map(side); }
        }
        return true;
    }
}
