package com.lcronx.fvc;

import java.io.ByteArrayOutputStream;
import java.util.*;

/** What the Force shows on its panel (button lights, pad colours, knob displays) and the MIDI it arrives as. */
final class Panel {
    interface Listener { void changed(int oled); }     // oled: 0-7, or -1 for lights
    final int[] cc = new int[128];                     // button light by note number, as in the button map
    final int[] rgb = new int[80];                     // 0-63 pads, 64-71 track assign, 72-79 track select
    final byte[][] oled = new byte[8][512];
    Listener listener;
    private final ByteArrayOutputStream sx = new ByteArrayOutputStream();

    synchronized void clear() {
        Arrays.fill(cc, 0); Arrays.fill(rgb, 0);
        for (byte[] o : oled) Arrays.fill(o, (byte) 0);
        sx.reset();
        fire(-1); for (int i = 0; i < 8; i++) fire(i);
    }
    private void fire(int i) { Listener l = listener; if (l != null) l.changed(i); }

    void light(int n, int v) { if (n >= 0 && n < 128 && cc[n] != v) { cc[n] = v; fire(-1); } }

    void colour(int id, int r, int g, int b) {
        if (id < 0 || id >= 80) return;
        int c = up(r) << 16 | up(g) << 8 | up(b);
        if (rgb[id] != c) { rgb[id] = c; fire(-1); }
    }
    private static int up(int v) { return Math.min(255, Math.round((v & 127) * 255 / 127f)); }

    /** The Force's brightness is information: shown at its own level, low levels lifted a little (as on the PC). */
    static int shown(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, top = Math.max(r, Math.max(g, b));
        if (top == 0) return 0;
        double k = Math.pow(top / 255.0, 0.6) * 255.0 / top;
        return 0xFF000000 | (int) Math.min(255, Math.round(r * k)) << 16 | (int) Math.min(255, Math.round(g * k)) << 8
                | (int) Math.min(255, Math.round(b * k));
    }

    /** USB-MIDI packets the Force sends its panel. */
    synchronized void usb(byte[] d) {
        for (int i = 0; i + 3 < d.length; i += 4) {
            int b0 = d[i] & 255, cin = b0 & 15;
            if (b0 >> 4 == 2) continue;                // the MIDI port, not the panel
            if (cin == 4) sx.write(d, i + 1, 3);
            else if (cin >= 5 && cin <= 7) { sx.write(d, i + 1, cin - 4); byte[] m = sx.toByteArray(); sx.reset(); midi(m); }
            else if (cin == 11 && (d[i + 1] & 255) == 0xB0) light(d[i + 2] & 127, d[i + 3] & 127);
        }
    }

    synchronized void midi(byte[] m) {
        if (m.length < 3) return;
        if ((m[0] & 255) == 0xB0) { light(m[1] & 127, m[2] & 127); return; }
        if (m.length < 12 || (m[0] & 255) != 0xF0 || m[1] != 0x47) return;
        int type = m[4], len = m[5] << 7 | m[6], end = Math.min(m.length, 7 + len);
        if (type == 0x65) {
            for (int i = 7; i + 3 < end; i += 4) colour(m[i], m[i + 1], m[i + 2], m[i + 3]);
            return;
        }
        if (m.length < 13 || type < 0x0A || type > 0x0C || len < 5 || end < 7 + len) return;
        int disp = m[7], p0 = m[8], p1 = m[9], c0 = m[10], c1 = m[11], o = 12, src = len - 5;
        if (disp < 0 || disp > 7 || p0 < 0 || p0 > p1 || p1 > 3 || c0 < 0 || c0 > c1) return;
        int n = (p1 - p0 + 1) * (c1 - c0 + 1);
        byte[] data = new byte[n];
        if (type == 0x0A) { if (src < 2) return; Arrays.fill(data, (byte) ((m[o] & 15) << 4 | m[o + 1] & 15)); }
        else if (type == 0x0C) {
            if (src < 2 * n) return;
            for (int i = 0; i < n; i++) data[i] = (byte) ((m[o + 2 * i] & 15) << 4 | m[o + 2 * i + 1] & 15);
        } else {
            int acc = 0, bits = 0, k = 0;
            for (int i = 0; i < src && k < n; i++) {
                acc = acc << 7 | m[o + i] & 127; bits += 7;
                if (bits >= 8) { bits -= 8; data[k++] = (byte) (acc >> bits); acc &= (1 << bits) - 1; }
            }
            if (k < n) return;
        }
        int k = 0;
        for (int p = p0; p <= p1; p++) for (int c = c0; c <= c1; c++) oled[disp][p * 128 + c] = data[k++];
        fire(disp);
    }

    synchronized void display(int i, byte[] d) {
        if (i < 0 || i > 7 || d.length != 512) return;
        System.arraycopy(d, 0, oled[i], 0, 512); fire(i);
    }

    static byte[] hex(String h) {
        int n = h.length() / 2; byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) (Character.digit(h.charAt(2 * i), 16) << 4 | Character.digit(h.charAt(2 * i + 1), 16));
        return b;
    }
}
