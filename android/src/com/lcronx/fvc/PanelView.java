package com.lcronx.fvc;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** The three pages. 0: buttons and pads (with MPE under the pads). 1: the Force's screen, Q-Links, data knob and slider.
 *  2: the screen with the buttons round it. The volume buttons turn 0 and 1; the corner key opens and leaves 2. */
final class PanelView extends View implements Panel.Listener {
    static final class Ctl { String name; RectF r; int light = -1, rgb = -1; Rect src; String num, sub; boolean pad; int held; float px; }
    private static final class Finger { int kind; Ctl c; int i; float x, y, acc, off, sx, sy, p0, m0; long t0; boolean mpe; float bend; int slide = 64, press; }
    private static final int BTN = 1, QL = 2, DIAL = 3, SLIDER = 4, SCREEN = 5;
    static final float STEP_Q = 16, STEP_D = 14;               // drag per step, in panel units (2560 across)

    volatile Link link;
    int page = 0;
    String message = ""; boolean messageError; private String note = ""; private long noteTill;
    private List<Ctl> ctls; private Map<String, Ctl> byName;                  // the page that shows
    private final List<List<Ctl>> lists = new ArrayList<>(); private final List<Map<String, Ctl>> maps = new ArrayList<>(); private final RectF[] key = new RectF[3]; private int from; private RectF scr2, scr3;
    private MpeWindow window;
    private final float[][] ql = new float[8][], oledR = new float[8][]; private float[] dial; private RectF scr, slot; private float capW, capH;
    private Bitmap p1, p1lit, p2, p3, p3lit, padTex, cap; private final Bitmap[] oled = new Bitmap[8]; private final boolean[] dirty = new boolean[8];
    private final float[] angle = new float[8]; private float dialAngle; private int xf = 64, xfSent = -1; private int lastTrack;
    private final Map<Integer, Finger> fingers = new HashMap<>();
    private final Typeface font;
    private final Paint pt = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), tint = new Paint(Paint.FILTER_BITMAP_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG), ln = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float k = 1, ox, oy;
    private final Matrix m = new Matrix();

    PanelView(Context c) throws Exception {
        super(c);
        font = Typeface.createFromAsset(c.getAssets(), "Inter-Bold.otf");
        tx.setTypeface(font); setBackgroundColor(Color.BLACK); setKeepScreenOn(true);
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inScaled = false;
        p1 = bmp("page1.png", o); p1lit = bmp("page1_lit.png", o); p2 = bmp("page2.png", o); p3 = bmp("page3.png", o); p3lit = bmp("page3_lit.png", o); padTex = bmp("pad.png", o); cap = bmp("xcap.png", o);
        Map<String, Integer> note = new HashMap<>();
        for (String l : text("force/buttons_force.conf").split("\n")) {     // the PC's button map: light numbers = button numbers
            l = l.trim(); int e = l.indexOf('='); if (l.startsWith("#") || e < 0) continue;
            String[] p = l.substring(e + 1).trim().split("\\s+");
            if (p.length == 2 && p[1].equals("1") && !p[0].startsWith("cc")) note.put(l.substring(0, e).trim(), Integer.parseInt(p[0]));
        }
        String[] sel = {"NONE", "8 BARS", "4 BARS", "2 BARS", "1 BAR", "1/4", "1/8", "1/16"}, asg = {"QUANTIZE", "LENGTH", "DOUBLE", "CLEAR AUTO", "METRONOME", "TC", "OCT\u2212", "OCT+"};
        for (int g = 0; g < 3; g++) {
          ctls = new ArrayList<>(); byName = new HashMap<>(); lists.add(ctls); maps.add(byName);
          JSONObject pg = new JSONObject(text("page" + (g + 1) + ".json")); key[g] = rect(pg.getJSONArray("key"));
          if (g == 1) continue;
          if (g == 2) scr3 = rect(pg.getJSONArray("screen"));
          JSONArray a = pg.getJSONArray("controls");
        for (int i = 0; i < a.length(); i++) {
            JSONArray r = a.getJSONArray(i); Ctl t = new Ctl(); t.name = r.getString(0);
            t.r = new RectF(r.getInt(1), r.getInt(2), r.getInt(1) + r.getInt(3), r.getInt(2) + r.getInt(4));
            t.src = new Rect((int) t.r.left - 6, (int) t.r.top - 6, (int) t.r.right + 6, (int) t.r.bottom + 6);
            if (t.name.startsWith("PAD-")) { t.pad = true; t.rgb = Integer.parseInt(t.name.substring(4)) - 1; }
            else if (t.name.startsWith("TRACK-SELECT-")) { int n = t.name.charAt(13) - '1'; t.rgb = 72 + n; t.num = "" + (n + 1); t.sub = sel[n]; }
            else if (t.name.startsWith("TRACK-ASSIGN-")) { int n = t.name.charAt(13) - '1'; t.rgb = 64 + n; t.sub = asg[n]; t.px = fit("METRONOME", t.r.width() - 24, 40); }
            else if (note.containsKey(t.name)) t.light = note.get(t.name);
            ctls.add(t); byName.put(t.name, t);
        }
        }
        ctls = lists.get(0); byName = maps.get(0);
        JSONObject j = new JSONObject(text("page2.json"));
        scr = scr2 = rect(j.getJSONArray("screen")); slot = rect(j.getJSONArray("slot"));
        capW = j.getJSONArray("cap").getInt(0); capH = j.getJSONArray("cap").getInt(1);
        for (int i = 0; i < 8; i++) { ql[i] = fl(j.getJSONArray("qlinks").getJSONArray(i)); oledR[i] = fl(j.getJSONArray("oleds").getJSONArray(i)); }
        dial = fl(j.getJSONArray("dial"));
        window = new MpeWindow(this, tx, ln);
    }
    float fit(String t, float w, float cap) { tx.setTextSize(200); return Math.min(cap, w / tx.measureText(t) * 200); }
    private static float[] fl(JSONArray a) throws JSONException { float[] f = new float[a.length()]; for (int i = 0; i < f.length; i++) f[i] = (float) a.getDouble(i); return f; }
    private static RectF rect(JSONArray a) throws JSONException { float[] f = fl(a); return new RectF(f[0], f[1], f[0] + f[2], f[1] + f[3]); }
    private Bitmap bmp(String n, BitmapFactory.Options o) throws IOException { try (InputStream i = getContext().getAssets().open(n)) { return BitmapFactory.decodeStream(i, null, o); } }
    private String text(String n) throws IOException { try (InputStream i = getContext().getAssets().open(n)) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; for (int c; (c = i.read(b)) >= 0; ) o.write(b, 0, c); return new String(o.toByteArray(), StandardCharsets.UTF_8); } }

    @Override public void changed(int i) { if (i >= 0) synchronized (dirty) { dirty[i] = true; } postInvalidate(); }
    void frame() { postInvalidate(); }
    void slider(int v) { for (Finger f : fingers.values()) if (f.kind == SLIDER) return; xf = xfSent = v; invalidate(); }
    void note(String t) { note = t; noteTill = System.currentTimeMillis() + 6000; invalidate(); postDelayed(new Runnable() { public void run() { invalidate(); } }, 6100); }
    void flip() { show(page == 0 ? 1 : 0); }                    // the volume buttons: pads and screen + knobs only
    private void show(int p) { page = p; ctls = lists.get(p); byName = maps.get(p); scr = p == 2 ? scr3 : scr2; window.open = false; invalidate(); }
    private void corner() { if (page == 2) show(from); else { from = page; show(2); } }
    boolean closeMpe() { boolean o = window.open; window.open = false; invalidate(); return o; }
    void openMpe() { window.open = !window.open; invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        k = Math.min(w / 2560f, h / 1600f); ox = (w - 2560 * k) / 2; oy = (h - 1600 * k) / 2;
        for (int i = 0; i < 8; i++) { oled[i] = Bitmap.createBitmap(Math.max(8, Math.round((oledR[i][2] - 14) * k)), Math.max(4, Math.round((oledR[i][3] - 8) * k)), Bitmap.Config.ARGB_8888); dirty[i] = true; }
        if (android.os.Build.VERSION.SDK_INT >= 29) try {      // sliders and knobs near the edges, not Android's back swipe
            View.class.getMethod("setSystemGestureExclusionRects", List.class).invoke(this, Collections.singletonList(new Rect(0, 0, w, h)));
        } catch (Exception ignored) { }
    }

    // ---------------------------------------------------------------- drawing
    private final RectF full = new RectF(0, 0, 2560, 1600);
    @Override protected void onDraw(Canvas c) {
        c.save(); c.translate(ox, oy); c.scale(k, k);
        Link l = link; Panel p = l == null ? null : l.panel;
        if (page == 0) { drawKeys(c, p, p1, p1lit); if (l != null && l.mpe.on()) drawMpe(c, l); }
        else if (page == 1) drawScreen(c, l, p);
        else {
            c.drawBitmap(p3, null, full, pt); drawForce(c, l); drawKeys(c, p, null, p3lit);
            tx.setTextAlign(Paint.Align.CENTER); tx.setTextSize(38); tx.setColor(0xFFA9A8A2); c.drawText(from == 1 ? "KNOBS" : "PADS", key[2].centerX(), key[2].centerY() + 14, tx);
        }
        if (window.open && l != null) window.draw(c, l, store());
        String msg = page != 0 && l != null && l.live() ? "" : message;      // what the buttons are doing never covers a working screen
        String t = !msg.isEmpty() ? msg : System.currentTimeMillis() < noteTill ? note : "";
        if (!t.isEmpty()) banner(c, t, msg.isEmpty() || messageError);
        c.restore();
    }
    private Store st; void store(Store s) { st = s; } private Store store() { return st; }
    private void drawKeys(Canvas c, Panel p, Bitmap base, Bitmap lit) {
        if (base != null) c.drawBitmap(base, null, full, pt);
        for (Ctl t : ctls) {
            if (t.rgb >= 0 && p != null) {
                int col = Panel.shown(p.rgb[t.rgb]);
                if (col != 0) {
                    tint.setColorFilter(new LightingColorFilter(col & 0xFFFFFF, 0)); c.drawBitmap(padTex, null, t.r, tint);
                    if (!t.pad) {
                        double lum = .3 * (col >> 16 & 255) + .59 * (col >> 8 & 255) + .11 * (col & 255);
                        tx.setColor(lum > 110 ? 0xFF101012 : 0xFFF2F2EE);
                        if (t.num != null) { boolean tall = t.r.height() > 95; tx.setTextAlign(Paint.Align.LEFT); tx.setTextSize(44); c.drawText(t.num, t.r.left + 15, t.r.top + (tall ? 30 : 27) + 16, tx); tx.setTextSize(tall ? 34 : 31); c.drawText(t.sub, t.r.left + 15, t.r.bottom - (tall ? 24 : 20) + 12, tx); }
                        else { tx.setTextAlign(Paint.Align.CENTER); tx.setTextSize(t.px); c.drawText(t.sub, t.r.centerX(), t.r.centerY() + t.px * .36f, tx); }
                    }
                }
            } else if (t.light >= 0 && p != null && p.cc[t.light] >= 3)
                c.drawBitmap(lit, t.src, new RectF(t.src), pt);     // 0 off, 1-2 available, 3-4 lit
            if (t.held > 0) { ln.setStyle(Paint.Style.FILL); ln.setColor(0x40FFFFFF); c.drawRoundRect(t.r, 12, 12, ln); }
        }
    }
    /** The split of each pad, and where every finger is pulling its note. */
    private void drawMpe(Canvas c, Link l) {
        ln.setStyle(Paint.Style.STROKE); ln.setStrokeCap(Paint.Cap.BUTT); ln.setStrokeWidth(3); ln.setColor(l.mpe.there ? 0x78000000 : 0x38000000);
        for (Ctl t : ctls) if (t.pad) {
            float a = t.r.left + t.r.width() * .31f, b = t.r.left + t.r.width() * .69f, y = t.r.top + t.r.height() * .31f, z = t.r.top + t.r.height() * .69f;
            c.drawLine(a, t.r.top + 5, a, t.r.bottom - 5, ln); c.drawLine(b, t.r.top + 5, b, t.r.bottom - 5, ln); c.drawLine(a, y, b, y, ln); c.drawLine(a, z, b, z, ln);
        }
        for (Finger f : fingers.values()) if (f.mpe) {
            ln.setStyle(Paint.Style.STROKE); ln.setStrokeWidth(9); ln.setColor(0xFF3CFF6E); c.drawRoundRect(f.c.r, 14, 14, ln);
            ln.setStrokeCap(Paint.Cap.ROUND); ln.setStrokeWidth(16); ln.setColor(0xFF147832); c.drawLine(f.sx, f.sy, f.x, f.y, ln);
            ln.setStyle(Paint.Style.FILL); ln.setColor(0xFF3CFF6E); c.drawCircle(f.x, f.y, 34, ln);
            String t = "";
            if (f.bend != 0) t = String.format(Locale.ROOT, "PITCH %+.1f", f.bend);
            if (f.slide != 64) t += (t.isEmpty() ? "" : "   ") + side(l, 1) + " " + Math.round((f.slide - 64) / .63f) + "%";
            if (f.press > 0) t += (t.isEmpty() ? "" : "   ") + side(l, 0) + " " + Math.round(f.press / 1.27f) + "%";
            if (t.isEmpty()) continue;
            tx.setTextSize(44); tx.setTextAlign(Paint.Align.CENTER); float w = tx.measureText(t) / 2 + 24, x = Math.max(w + 10, Math.min(2550 - w, f.x)), y = f.y > 260 ? f.y - 150 : f.y + 150;
            ln.setColor(0xF00C0C0E); c.drawRoundRect(new RectF(x - w, y - 36, x + w, y + 36), 16, 16, ln); tx.setColor(Color.WHITE); c.drawText(t, x, y + 16, tx);
        }
    }
    private static String side(Link l, int s) { int t = l.mpe.side[s][0]; return t == 0 || t >= Mpe.NAME.length || Mpe.NAME[t] == null ? s == 1 ? "SLIDE" : "PRESSURE" : Mpe.NAME[t]; }
    private void drawForce(Canvas c, Link l) {
        Screen s = l == null ? null : l.screen(); Bitmap plain = l == null ? null : l.plain;
        if (s != null && s.bmp != null) synchronized (s.lock) {
            Bitmap b = s.bmp; int r = s.rotation; float w = b.getWidth(), h = b.getHeight();
            m.setTranslate(-w / 2, -h / 2); m.postRotate(90 * r);
            m.postScale(scr.width() / (r % 2 == 1 ? h : w), scr.height() / (r % 2 == 1 ? w : h)); m.postTranslate(scr.centerX(), scr.centerY());
            c.drawBitmap(b, m, pt);
        } else if (plain != null) c.drawBitmap(plain, null, scr, pt);
    }
    private void drawScreen(Canvas c, Link l, Panel p) {
        c.drawBitmap(p2, null, full, pt); drawForce(c, l);
        for (int i = 0; i < 8; i++) {
            if (p != null && oled[i] != null) {
                boolean d; synchronized (dirty) { d = dirty[i]; dirty[i] = false; }
                if (d) { byte[] b; synchronized (p) { b = p.oled[i].clone(); } Oled.draw(b, oled[i], font); }
                float[] o = oledR[i]; c.drawBitmap(oled[i], null, new RectF(o[0] + 7, o[1] + 4, o[0] + o[2] - 7, o[1] + o[3] - 4), pt);
            }
            double a = Math.toRadians(angle[i]); float R = ql[i][2] * .265f, sn = (float) Math.sin(a), cs = (float) Math.cos(a);
            ln.setStyle(Paint.Style.STROKE); ln.setStrokeCap(Paint.Cap.ROUND); ln.setStrokeWidth(6); ln.setColor(0xFF0A0A0A);
            c.drawLine(ql[i][0] + sn * R * .3f, ql[i][1] - cs * R * .3f, ql[i][0] + sn * R * .95f, ql[i][1] - cs * R * .95f, ln);
        }
        double a = Math.toRadians(dialAngle); float R = dial[2] * .265f * .62f;
        ln.setStyle(Paint.Style.FILL); ln.setColor(0xFF2D2D30);
        c.drawCircle(dial[0] + (float) Math.sin(a) * R, dial[1] - (float) Math.cos(a) * R, 9, ln);
        float x = capX(); c.drawBitmap(cap, null, new RectF(x - capW / 2, slot.centerY() - capH / 2, x + capW / 2, slot.centerY() + capH / 2), pt);
    }
    private void banner(Canvas c, String t, boolean err) {
        String[] ls = t.split("\n"); tx.setTextSize(44); tx.setTextAlign(Paint.Align.CENTER);
        List<String> w = new ArrayList<>();
        for (String s : ls) while (true) {
            int n = tx.breakText(s, true, 2300, null);
            if (n < s.length()) { int sp = s.lastIndexOf(' ', n); if (sp > 0) n = sp; }
            w.add(s.substring(0, n).trim()); if (n >= s.length()) break; s = s.substring(n).trim();
        }
        float h = w.size() * 58 + 40; ln.setStyle(Paint.Style.FILL); ln.setColor(err ? 0xF08C1D18 : 0xF02D2D30);
        c.drawRoundRect(new RectF(60, 30, 2500, 30 + h), 18, 18, ln); tx.setColor(Color.WHITE);
        for (int i = 0; i < w.size(); i++) c.drawText(w.get(i), 1280, 30 + 62 + i * 58, tx);
    }

    // ---------------------------------------------------------------- fingers
    private float capX() { float half = capW / 2 - 8; return slot.left + half + (slot.width() - 2 * half) * xf / 127f; }
    private void slide(float x) {
        float half = capW / 2 - 8; int v = Math.max(0, Math.min(127, Math.round((x - slot.left - half) / (slot.width() - 2 * half) * 127)));
        xf = v; if (v == xfSent) return; xfSent = v; Link l = link; if (l != null) l.slide(v);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked(), n = e.getActionIndex();
        if (window.open && link != null && window.touch(a, (e.getX(n) - ox) / k, (e.getY(n) - oy) / k, link, st)) { invalidate(); return true; }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) down(e.getPointerId(n), (e.getX(n) - ox) / k, (e.getY(n) - oy) / k);
        else if (a == MotionEvent.ACTION_MOVE) for (int i = 0; i < e.getPointerCount(); i++) move(e.getPointerId(i), (e.getX(i) - ox) / k, (e.getY(i) - oy) / k);
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) { move(e.getPointerId(n), (e.getX(n) - ox) / k, (e.getY(n) - oy) / k); Finger f = fingers.get(e.getPointerId(n)); if (f != null && f.mpe) feel(f, 0, 0); up(e.getPointerId(n)); }
        else if (a == MotionEvent.ACTION_CANCEL) releaseAll();
        if (a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN)
            for (int i = 0; i < e.getPointerCount(); i++) { Finger f = fingers.get(e.getPointerId(i)); if (f != null && f.mpe) feel(f, e.getPressure(i), e.getTouchMajor(i)); }
        invalidate();
        return true;
    }
    /** What a finger on a pad does to its own note. Middle: only the note, and aftertouch where the tablet can feel it.
     *  Up / down: pitch. Right: slide. Left: pressure. Each follows its own direction, so a diagonal does both. */
    static final float DEAD_X = 34, DEAD_Y = 24, FULL_X = 120, FULL_Y = 125;
    private void feel(Finger f, float p, float major) {
        Link l = link; if (l == null) return;
        float dx = f.x - f.sx, dy = f.sy - f.y;
        float up = Math.max(0, Math.min(1, (Math.abs(dy) - DEAD_Y) / FULL_Y)), over = Math.max(0, Math.min(1, (Math.abs(dx) - DEAD_X) / FULL_X));
        f.bend = Math.signum(dy) * up * st.bend;
        f.slide = 64 + (dx > 0 ? Math.round(over * 63) : 0);
        float at = 0; long t = System.nanoTime();
        if (t - f.t0 < 90000000L) { f.p0 = Math.max(f.p0, p); f.m0 = Math.max(f.m0, major); }       // how it landed
        else if (up == 0 && over == 0) {
            if (f.m0 > 0) at = (major / f.m0 - 1.15f) / .7f;
            if (f.p0 > 0 && f.p0 < .95f) at = Math.max(at, (p - f.p0 - .06f) / Math.max(.2f, .9f - f.p0));
        }
        f.press = dx < 0 && over > 0 ? Math.round(over * 127) : Math.round(Math.max(0, Math.min(1, at)) * 127);
        int n = f.c.rgb;
        l.mpe.move(n, 0, Math.max(0, Math.min(16383, 8192 + Math.round(f.bend / 48 * 8192)))); l.mpe.move(n, 1, f.slide); l.mpe.move(n, 2, f.press);
    }
    private void down(int id, float x, float y) {
        up(id);
        Link l = link; Finger f = new Finger(); f.x = x; f.y = y;
        if (key[page].contains(x, y)) { corner(); return; }
        if (page != 1 && !(page == 2 && scr.contains(x, y))) {
            Ctl hit = null;                                    // the gap between two buttons belongs to the nearer one
            for (Ctl t : ctls) if (x >= t.r.left - 6 && x <= t.r.right + 6 && y >= t.r.top - 6 && y <= t.r.bottom + 6) hit = t;
            if (hit == null) return;
            f.kind = BTN; f.c = hit; fingers.put(id, f);
            if (hit.name.startsWith("TRACK-SELECT-")) lastTrack = hit.name.charAt(13) - '0';
            Ctl sh = byName.get("SHIFT");
            if (l != null && hit.name.equals("CLIP") && sh.held > 0 && l.force2) {
                l.button("SHIFT", false); sh.held = 0; f.c = null; l.pluginView(track(l)); return;
            }
            if (hit.name.equals("LEFT") && sh.held > 0) {        // SHIFT + left arrow: the MPE window
                if (l != null) l.button("SHIFT", false); sh.held = 0; f.c = null; openMpe(); return;
            }
            if (hit.pad && l != null && l.mpe.live()) { f.mpe = true; f.sx = x; f.sy = y; f.t0 = System.nanoTime(); if (hit.held == 0) l.mpe.pad(hit.rgb, true); }
            if (hit.held++ == 0 && l != null) l.button(hit.name, true);
            return;
        }
        if (scr.contains(x, y)) {
            for (int i = 0; i < 10; i++) { boolean used = false; for (Finger g : fingers.values()) used |= g.kind == SCREEN && g.i == i; if (!used) { f.i = i; break; } }
            f.kind = SCREEN; fingers.put(id, f); if (l != null) l.touch(0, f.i, (x - scr.left) / scr.width(), (y - scr.top) / scr.height());
            return;
        }
        if (page != 1) return;
        if (Math.hypot(x - dial[0], y - dial[1]) <= dial[2] / 2 + 8) { f.kind = DIAL; fingers.put(id, f); return; }
        if (x >= slot.left - 60 && y >= slot.top - 70 && y <= slot.bottom + 70) {
            f.kind = SLIDER; f.off = Math.abs(x - capX()) <= capW / 2 ? x - capX() : 0; fingers.put(id, f); slide(x - f.off); return;
        }
        for (int i = 0; i < 8; i++) if (Math.abs(x - ql[i][0]) <= 108 && y > scr.bottom) {
            for (Finger g : fingers.values()) if (g.kind == QL && g.i == i) return;
            f.kind = QL; f.i = i; fingers.put(id, f); if (l != null) l.button("QLINK" + (i + 1) + "-TOUCH", true); return;
        }
    }
    private int track(Link l) {
        if (lastTrack > 0) return lastTrack;
        int best = 1, v = 0;
        for (int i = 1; i <= 8; i++) { int x = l.panel.cc[95 + i]; if (x > v) { v = x; best = i; } }
        return best;
    }
    private void move(int id, float x, float y) {
        Finger f = fingers.get(id); if (f == null) return;
        Link l = link;
        if (f.kind == SCREEN) { if ((x != f.x || y != f.y) && l != null) l.touch(1, f.i, cl((x - scr.left) / scr.width()), cl((y - scr.top) / scr.height())); }
        else if (f.kind == SLIDER) slide(x - f.off);
        else if (f.kind == QL || f.kind == DIAL) {
            float st = f.kind == QL ? STEP_Q : STEP_D;         // up or right = more, down or left = less
            f.acc += x - f.x + f.y - y; int n = (int) (f.acc / st);
            if (n != 0) {
                f.acc -= n * st;
                if (f.kind == QL) { angle[f.i] = (angle[f.i] + n * 5) % 360; if (l != null) l.turn(f.i, n); }
                else { dialAngle = (dialAngle + n * 12) % 360; if (l != null) l.turn(8, n); }
            }
        }
        f.x = x; f.y = y;
    }
    private static float cl(float v) { return Math.max(0, Math.min(1, v)); }
    private void up(int id) {
        Finger f = fingers.remove(id); if (f == null) return;
        Link l = link;
        if (f.kind == BTN && f.c != null) { if (f.c.held > 0 && --f.c.held == 0 && l != null) { if (f.mpe) l.mpe.pad(f.c.rgb, false); l.button(f.c.name, false); } }
        else if (f.kind == QL && l != null) l.button("QLINK" + (f.i + 1) + "-TOUCH", false);
        else if (f.kind == SCREEN && l != null) l.touch(2, f.i, cl((f.x - scr.left) / scr.width()), cl((f.y - scr.top) / scr.height()));
    }
    boolean touching() { return !fingers.isEmpty(); }
    void releaseAll() { for (Integer i : new ArrayList<>(fingers.keySet())) up(i); invalidate(); }
}
