package com.lcronx.fvc;

import android.graphics.*;
import java.util.*;

/** Draws a knob display large: the name in a smooth font, the value bar under it (as the PC's Expander view). */
final class Oled {
    // Adafruit GFX glcdfont (BSD licence), characters 33-126, column bytes, bit 0 = top row
    private static final String FONT = "00005f00000007000700147f147f14242a7f2a12231308646236495620500008070300001c2241000041221c002a1c7f1c2a08083e080800807030000808080808000060600020100804023e5149453e00427f400072494949462141494d331814127f1027454545393c4a49493141211109073649494936464949291e0000140000004034000000081422411414141414004122140802015909063e415d594e7c1211127c7f494949363e414141227f4141413e7f494949417f090909013e414151737f0808087f00417f41002040413f017f081422417f404040407f021c027f7f0408107f3e4141413e7f090909063e4151215e7f09192946264949493203017f01033f4040403f1f2040201f3f4038403f631408146303047804036159494d43007f4141410204081020004141417f04020102044040404040000307080020545478407f284444383844444428384444287f385454541800087e090218a4a49c787f0804047800447d40002040403d007f1028440000417f40007c047804787c080404783844444438fc1824241818242418fc7c08040408485454542404043f44243c4040207c1c2040201c3c4030403c44281028444c9090907c4464544c440008364100000077000000413608000201020402";
    private static final class Shape { final char c; final byte[] g; Shape(char c, String h) { this.c = c; g = trim(Panel.hex(h)); } }
    private static final List<Shape> SHAPES = new ArrayList<>();
    static {
        String[] own = {"A7e0909097e", "T01017f0101", "V0f3040300f", "24261514946", "G3e4149497a", "32141454b31"};
        for (String o : own) SHAPES.add(new Shape(o.charAt(0), o.substring(1)));
        for (int c = 33; c < 127; c++) SHAPES.add(new Shape((char) c, FONT.substring((c - 33) * 10, (c - 33) * 10 + 10)));
    }
    private static byte[] trim(byte[] g) {
        int a = 0, b = g.length - 1;
        while (a < g.length && (g[a] & 127) == 0) a++;
        while (b > a && (g[b] & 127) == 0) b--;
        return a >= g.length ? new byte[0] : Arrays.copyOfRange(g, a, b + 1);
    }
    /** One line of 5x7 letters as text, or null when it does not read cleanly. */
    static String read(int[] col) {
        int a = 0, b = col.length - 1;
        while (a <= b && col[a] == 0) a++;
        while (b > a && col[b] == 0) b--;
        if (a > b) return null;
        StringBuilder out = new StringBuilder();
        for (int x = a; x <= b; ) {
            int e = x; while (e <= b && col[e] != 0) e++;
            for (int p = x; p < e; p += 6) {
                int w = Math.min(5, e - p), best = 99; char bc = 0;
                for (Shape s : SHAPES) {
                    if (s.g.length != w) continue;
                    int d = 0; for (int i = 0; i < w; i++) d += Integer.bitCount((s.g[i] ^ col[p + i]) & 127);
                    if (d < best || d == best && Character.isLetterOrDigit(s.c) && !Character.isLetterOrDigit(bc)) { best = d; bc = s.c; if (d == 0) break; }
                }
                if (best > 1) return null;
                out.append(bc);
            }
            int g = e; while (g <= b && col[g] == 0) g++;
            if (g <= b) for (int i = 0; i < (g - e + 1) / 6; i++) out.append(' ');
            x = g;
        }
        String t = out.toString().trim();
        return t.isEmpty() ? null : t;
    }

    static final int INK = 0xFFDCE8FF;
    static void draw(byte[] buf, Bitmap bmp, Typeface font) {
        int tw = bmp.getWidth(), th = bmp.getHeight();
        bmp.eraseColor(0);
        boolean[][] px = new boolean[32][128]; boolean[] lit = new boolean[32];
        for (int y = 0; y < 32; y++) for (int x = 0; x < 128; x++) if ((buf[(y >> 3) * 128 + x] >> (y & 7) & 1) != 0) px[y][x] = lit[y] = true;
        List<Object> parts = new ArrayList<>(); List<float[]> size = new ArrayList<>();
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG); tp.setTypeface(font); tp.setColor(INK); tp.setTextSize(100);
        for (int y = 0; y < 32; y++) {
            if (!lit[y]) continue;
            int y0 = y; while (y < 32 && lit[y]) y++;
            String t = null;
            if (y - y0 <= 8) { int[] c = new int[128]; for (int x = 0; x < 128; x++) for (int r = y0; r < y; r++) if (px[r][x]) c[x] |= 1 << r - y0; t = read(c); }
            if (t != null) { Rect b = new Rect(); tp.getTextBounds(t, 0, t.length(), b); parts.add(t); size.add(new float[]{b.width() + 4, b.height() + 4, 1, b.left, b.top}); continue; }
            int a = 127, b = 0; for (int r = y0; r < y; r++) for (int x = 0; x < 128; x++) if (px[r][x]) { a = Math.min(a, x); b = Math.max(b, x); }
            a = Math.max(0, a - 1); b = Math.min(128, b + 2);
            int[] c = new int[(b - a) * (y - y0)];
            for (int r = y0; r < y; r++) for (int x = a; x < b; x++) if (px[r][x]) c[(r - y0) * (b - a) + x - a] = INK;
            parts.add(Bitmap.createBitmap(c, b - a, y - y0, Bitmap.Config.ARGB_8888)); size.add(new float[]{b - a, y - y0, 0});
        }
        if (parts.isEmpty()) return;
        float gap = Math.max(1, th / 12f), sum = 0; float[] h = new float[parts.size()];
        for (int i = 0; i < h.length; i++) { float[] s = size.get(i); h[i] = Math.min(s[1] * tw / s[0], s[2] == 1 || s[1] > 3 ? th * .62f : th * .22f); sum += h[i]; }
        float room = th - gap * (h.length - 1);
        if (sum > room) { for (int i = 0; i < h.length; i++) h[i] *= room / sum; sum = room; }
        float y = (th - sum - gap * (h.length - 1)) / 2;
        Canvas c = new Canvas(bmp); Paint bp = new Paint();
        for (int i = 0; i < h.length; i++) {
            float[] s = size.get(i); float k = h[i] / s[1], w = Math.min(tw, s[0] * k), x = (tw - w) / 2;
            if (s[2] == 1) { tp.setTextSize(100 * k); c.drawText((String) parts.get(i), x + (2 - s[3]) * k, y + (2 - s[4]) * k, tp); }
            else c.drawBitmap((Bitmap) parts.get(i), null, new RectF(x, y, x + w, y + h[i]), bp);
            y += h[i] + gap;
        }
    }
}
