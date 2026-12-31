package com.lcronx.fvc;

import com.jcraft.jsch.Channel;
import java.io.*;
import java.util.*;

/** The fingers' movements on the pads, to SurgeXXL inside MPC. The pads themselves press the Force's pads as ever, so
 *  the Force keeps its scale, octave and track; this adds pitch, slide and pressure to the very note a pad made.
 *  It goes through the SSH login that is there anyway, to a port that exists only inside the Force. */
final class Mpe {
    static final int PORT = 6761;
    /** The MAP list: number as SurgeXXL knows it. */
    static final String[] NAME = {"AS THE PATCH", "CUTOFF", "RESONANCE", "DRIVE", "DETUNE", "WAVE", "FM LEVEL", "VIBRATO", "VOLUME", "NOISE", "FILTER ENV", "FEEDBACK", "BALANCE", null, "RING", "RELEASE"};
    static final int[] SHOWN = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 14, 15};
    static final int OFF = 127;
    static final int[] BENDS = {1, 2, 3, 5, 7, 12, 24};

    static final float DEAD_X = 34, DEAD_Y = 24, FULL_X = 200, FULL_Y = 190;
    /** Where a finger is from where it landed (right, up, and how hard it was pressing in the middle 0..1) to
     *  {pitch -1..1, slide 0..1, pressure 0..1}. Nothing in it may jump or drop: in many patches pressure is the
     *  loudness, so what the middle felt is held while the finger is out, and the left side only adds to it. */
    static float[] shape(float dx, float dy, float at) {
        float up = ease((Math.abs(dy) - DEAD_Y) / FULL_Y), over = ease((Math.abs(dx) - DEAD_X) / FULL_X);
        return new float[]{Math.signum(dy) * up, dx > 0 ? over : 0, dx < 0 ? at + (1 - at) * over : at};
    }
    /** Well inside the middle: only here is the pressure read, further out a finger rolls and its size means nothing. */
    static boolean inside(float dx, float dy) { return Math.abs(dx) < DEAD_X * .6f && Math.abs(dy) < DEAD_Y * .6f; }
    private static float ease(float u) {                    // a soft start, then straight, ending at 1
        final float k = .3f; if (u <= 0) return 0; if (u >= 1) return 1;
        return (u < k ? u * u / (2 * k) : u - k / 2) / (1 - k / 2);
    }

    private final Link link; private final Store store;
    volatile boolean there; volatile String patch = "";
    final boolean[] can = new boolean[16]; final int[][] side = {{0, 75, 0}, {0, 75, 0}};       // 0 left, 1 right: target, how far, down
    private final Object lock = new Object();
    private final ArrayDeque<byte[]> out = new ArrayDeque<>();      // pads and settings, in order
    private final int[][] move = new int[64][3], sent = new int[64][3]; private boolean moved;

    Mpe(Link l, Store s) { link = l; store = s; Arrays.fill(can, true); }

    boolean on() { return store.mpe; }
    /** Movement counts only while SurgeXXL is there to hear it. */
    boolean live() { return store.mpe && there; }

    private void put(int... b) { byte[] d = new byte[b.length]; for (int i = 0; i < d.length; i++) d[i] = (byte) b[i]; synchronized (lock) { out.add(d); lock.notifyAll(); } }
    void pad(int n, boolean down) {
        if (!live()) return;
        synchronized (lock) {
            if (!down) for (int k = 0; k < 3; k++) if (move[n][k] != sent[n][k]) moveOut(out, n, k);     // the last position before the lift
            move[n][0] = sent[n][0] = 8192; move[n][1] = sent[n][1] = 64; move[n][2] = sent[n][2] = 0;
        }
        put(0xF0, 0x7D, 2, n, down ? 1 : 0, 0, 0, 0xF7);
    }
    private void moveOut(ArrayDeque<byte[]> q, int n, int k) { int v = sent[n][k] = move[n][k]; q.add(new byte[]{(byte) 0xF0, 0x7D, 3, (byte) n, (byte) k, (byte) (v >> 7), (byte) (v & 127), (byte) 0xF7}); }
    /** kind 0 pitch (14 bit), 1 slide, 2 pressure. Only the newest position waits, so a fast finger never lags. */
    void move(int n, int kind, int v) { synchronized (lock) { if (move[n][kind] == v) return; move[n][kind] = v; moved = true; lock.notifyAll(); } }
    void set(boolean on) { store.mpe = on; store.save(); mode(); }
    /** The pads' notes and movements also go to MPC as the MIDI input "MPE Pads", to be recorded on a MIDI track. */
    void rec(boolean on) { store.rec = on; store.save(); mode(); }
    private void mode() { put(0xF0, 0x7D, 4, store.rec ? 1 : 0, 0, 0, 0, 0xF7); put(0xB0, 101, 0, 0xB0, 100, 6, 0xB0, 6, store.mpe ? 15 : 0); }
    void map(int s) { int[] m = side[s]; put(0xF0, 0x7D, 1, s, m[0], m[1], m[2], 0xF7); }

    void run(Ssh s) {                                       // one per login; ends with it
        while (s.alive() && !link.closed()) {
            Channel ch = null;
            try {
                InputStream[] in = {null}; OutputStream[] o = {null};
                ch = s.open(PORT, in, o);
                final BufferedReader r = new BufferedReader(new InputStreamReader(in[0], "UTF-8"));
                if (!"SURGEXXL MPE 1".equals(r.readLine())) throw new IOException("something else");
                synchronized (lock) { out.clear(); moved = false; }
                final Channel c = ch;
                Link.go("mpe-in", new Runnable() { public void run() { try { for (String l; (l = r.readLine()) != null; ) told(l); } catch (IOException ignored) { } c.disconnect(); synchronized (lock) { lock.notifyAll(); } } });
                there = true; mode(); link.changed();
                ByteArrayOutputStream b = new ByteArrayOutputStream(); long said = 0;
                while (!ch.isClosed() && ch.isConnected() && s.alive() && !link.closed()) {
                    b.reset();
                    synchronized (lock) {
                        if (out.isEmpty() && !moved) try { lock.wait(800); } catch (InterruptedException e) { return; }
                        while (!out.isEmpty()) b.write(out.poll());
                        if (moved) for (int n = 0; n < 64; n++) for (int k = 0; k < 3; k++) if (move[n][k] != sent[n][k]) { moveOut(out, n, k); b.write(out.poll()); }
                        moved = false;
                    }
                    long t = System.nanoTime();
                    if (b.size() == 0 && t - said < 700000000L) continue;
                    if (b.size() == 0) b.write(0xFE);            // still here
                    said = t; o[0].write(b.toByteArray()); o[0].flush();
                }
            } catch (Exception ignored) {                       // no SurgeXXL in the project (yet)
            } finally { if (there) { there = false; link.changed(); } if (ch != null) ch.disconnect(); }
            for (int i = 0; i < 20 && s.alive() && !link.closed(); i++) try { Thread.sleep(100); } catch (InterruptedException e) { return; }
        }
    }
    private void told(String l) {                           // T <which targets this patch has> <left: 3 numbers> <right: 3> <patch name>
        String[] p = l.split(" ", 9); if (p.length < 8 || !p[0].equals("T")) return;
        try {
            for (int i = 0; i < p[1].length() && i < 15; i++) can[i + 1] = p[1].charAt(i) == '1';
            for (int i = 0; i < 6; i++) side[i / 3][i % 3] = Integer.parseInt(p[2 + i]);
        } catch (NumberFormatException e) { return; }
        patch = p.length > 8 ? p[8] : ""; link.changed();
    }
}
