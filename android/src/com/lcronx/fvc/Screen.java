package com.lcronx.fvc;

import android.graphics.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** The Force's own screen: Akai Remote Screen, protocol version 2, TCP 7447 (as akai_screen.py on the PC). */
final class Screen {
    static final class PasswordNeeded extends IOException { PasswordNeeded(String s) { super(s); } }
    interface Out { void frame(); }

    final Object lock = new Object();
    volatile Bitmap bmp; volatile int rotation;            // drawn turned by 90 * rotation degrees clockwise
    volatile int caps, w, h;                                // upright size
    private Socket sock; private DataInputStream in; private OutputStream out;
    private int bpp; private final int[] fmt = new int[6];
    private volatile boolean closing;
    private final Out cb;
    private final ExecutorService touches = Executors.newSingleThreadExecutor(new ThreadFactory() {
        public Thread newThread(Runnable r) { Thread t = new Thread(r, "touches"); t.setDaemon(true); return t; } });
    Screen(Out cb) { this.cb = cb; }

    private byte[] msg; private int type;
    private void recv() throws IOException {
        type = in.readUnsignedByte();
        int len = Integer.reverseBytes(in.readInt());
        if (type < 1 || type > 15 || len < 0 || len > 64 << 20) throw new IOException("bad message from the Remote Screen");
        msg = new byte[len]; in.readFully(msg);
    }
    private synchronized void send(int t, byte[] p) throws IOException {
        byte[] b = new byte[5 + p.length];
        b[0] = (byte) t; b[1] = (byte) p.length; b[2] = (byte) (p.length >> 8); b[3] = (byte) (p.length >> 16); b[4] = (byte) (p.length >> 24);
        System.arraycopy(p, 0, b, 5, p.length);
        OutputStream o = out; if (o == null) throw new IOException("closed");
        o.write(b); o.flush();
    }

    static byte[] key(String pw) throws Exception {        // PBKDF2-HMAC-SHA256, 10000 rounds (an empty password is allowed)
        Mac m = Mac.getInstance("HmacSHA256");
        byte[] k = pw.getBytes(StandardCharsets.UTF_8);
        m.init(new SecretKeySpec(k.length == 0 ? new byte[1] : k, "HmacSHA256"));
        m.update("remote-screen/v1".getBytes("US-ASCII")); m.update(new byte[]{0, 0, 0, 1});
        byte[] u = m.doFinal(), r = u.clone();
        for (int i = 1; i < 10000; i++) { u = m.doFinal(u); for (int j = 0; j < 32; j++) r[j] ^= u[j]; }
        return r;
    }
    private static byte[] mac(byte[] key, String tag, byte[] a, byte[] b) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(key, "HmacSHA256"));
        m.update(tag.getBytes("US-ASCII")); m.update(a); return m.doFinal(b);
    }

    void connect(String host, String pw) throws Exception {
        sock = Net.connect(host, 7447, 6000);
        sock.setSoTimeout(25000);
        in = new DataInputStream(new BufferedInputStream(sock.getInputStream(), 1 << 16)); out = sock.getOutputStream();
        recv();
        ByteBuffer b = ByteBuffer.wrap(msg).order(ByteOrder.LITTLE_ENDIAN);
        if (type != 1 || msg.length < 24 || b.getInt(0) != 0x52435352 || b.getShort(4) != 2) throw new IOException("not a Remote Screen this app knows");
        boolean pwd = (b.getShort(6) & 1) != 0;
        if (pwd && pw.isEmpty()) throw new PasswordNeeded("The Force's Remote Screen asks for its password.");
        byte[] sn = Arrays.copyOfRange(msg, 8, 24), cn = new byte[16]; new SecureRandom().nextBytes(cn);
        byte[] key = key(pw), a = new byte[49];
        System.arraycopy(cn, 0, a, 0, 16); System.arraycopy(mac(key, "RSCR-client", sn, cn), 0, a, 16, 32);
        a[48] = 1 | 1 << 1 | 1 << 3 | 1 << 4;              // raw, LZ4, solid, JPEG
        send(2, a);
        recv();
        if (type == 11) throw new IOException("Remote Screen: " + text(msg, 0));
        if (type != 3 || msg.length < 1) throw new IOException("unexpected answer to the login");
        if (msg[0] == 0) throw new PasswordNeeded("The Force refused the Remote Screen password.");
        if (pwd && !Arrays.equals(mac(key, "RSCR-server", sn, cn), Arrays.copyOfRange(msg, 1, 33))) throw new IOException("Remote Screen did not prove it knows the password");
    }
    private static String text(byte[] p, int o) { int n = p.length > o ? p[o] & 255 : 0; return new String(p, Math.min(o + 1, p.length), Math.min(n, Math.max(0, p.length - o - 1)), StandardCharsets.UTF_8); }

    void run() throws IOException {
        boolean settle = false, own = false;
        sock.setSoTimeout(12000);                              // the Force says something every 5 seconds
        while (!closing) {
            if (settle && in.available() == 0) {
                // some tiles keep old content after partial updates: once still, ask for the whole picture once
                sock.setSoTimeout(350); in.mark(1);
                int c = -1; boolean quiet = false;
                try { c = in.read(); } catch (SocketTimeoutException e) { quiet = true; }
                sock.setSoTimeout(12000);
                if (quiet) { settle = false; own = true; send(7, new byte[0]); continue; }
                if (c < 0) throw new EOFException("The Force closed the screen connection.");
                in.reset();
            }
            recv();
            if (type == 4) init();
            else if (type == 5 && bmp != null) {
                int seq = frame();
                send(6, new byte[]{(byte) seq, (byte) (seq >> 8), (byte) (seq >> 16), (byte) (seq >> 24)});
                settle = !own; own = false; cb.frame();
            } else if (type == 9) send(10, msg);
            else if (type == 11) throw new IOException("Remote Screen: " + text(msg, 0));
        }
    }

    private void init() throws IOException {
        ByteBuffer b = ByteBuffer.wrap(msg).order(ByteOrder.LITTLE_ENDIAN);
        int fw = b.getShort(0) & 0xFFFF, fh = b.getShort(2) & 0xFFFF; bpp = msg[4] & 255;
        for (int i = 0; i < 6; i++) fmt[i] = msg[5 + i];
        int n = msg[11] & 255, rot = msg[12 + n];
        if (fw == 0 || fh == 0 || rot < 0 || rot > 3 || (bpp != 16 && bpp != 24 && bpp != 32)) throw new IOException("a picture format this app does not know");
        synchronized (lock) { bmp = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888); rotation = rot; w = rot % 2 == 1 ? fh : fw; h = rot % 2 == 1 ? fw : fh; }
        caps = msg[13 + n];
    }

    private int frame() throws IOException {
        ByteBuffer b = ByteBuffer.wrap(msg).order(ByteOrder.LITTLE_ENDIAN);
        int seq = b.getInt(0), count = b.getShort(5) & 0xFFFF, o = 7, bp = bpp / 8;
        for (int i = 0; i < count; i++) {
            int x = b.getShort(o) & 0xFFFF, y = b.getShort(o + 2) & 0xFFFF, rw = b.getShort(o + 4) & 0xFFFF, rh = b.getShort(o + 6) & 0xFFFF;
            int codec = msg[o + 8], q = msg[o + 9], size = b.getInt(o + 10); o += 14;
            if (size < 0 || o + size > msg.length || rw == 0 || rh == 0 || x + rw > bmp.getWidth() || y + rh > bmp.getHeight()) throw new IOException("bad picture part");
            if (codec == 4) {
                Bitmap t = BitmapFactory.decodeByteArray(msg, o, size);
                if (t == null || t.getWidth() != rw || t.getHeight() != rh) throw new IOException("bad picture part");
                int[] px = new int[rw * rh]; t.getPixels(px, 0, rw, 0, 0, rw, rh);
                synchronized (lock) { bmp.setPixels(px, 0, rw, x, y, rw, rh); }
                t.recycle();
            } else {
                byte[] d; int p = 0;
                if (codec == 0) { d = msg; p = o; if (size != rw * rh * bp) throw new IOException("bad picture part"); }
                else if (codec == 3) { d = msg; p = o; }
                else if (codec == 1) d = lz4(msg, o, size, rw * rh * bp);
                else throw new IOException("the Force used a picture code that was not offered");
                int[] px = new int[rw * rh];
                if (codec == 3) Arrays.fill(px, pixel(d, p, bp, 0)); else for (int k = 0; k < px.length; k++) px[k] = pixel(d, p + k * bp, bp, q);
                synchronized (lock) { bmp.setPixels(px, 0, rw, x, y, rw, rh); }
            }
            o += size;
        }
        return seq;
    }
    private int pixel(byte[] d, int p, int bp, int q) {
        int v = 0; for (int i = 0; i < bp; i++) v |= (d[p + i] & 255) << 8 * i;
        return 0xFF000000 | part(v, 0, q) << 16 | part(v, 2, q) << 8 | part(v, 4, q);
    }
    private int part(int v, int i, int q) {
        int bits = fmt[i + 1], c = v >>> fmt[i] & (1 << bits) - 1;
        if (bits < 8) c = c << 8 - bits | c >> Math.max(0, 2 * bits - 8);
        if (q > 0) { int m = (1 << q) - 1; c = (c & ~m | c >> 8 - q) & 255; }
        return c;
    }

    static byte[] lz4(byte[] s, int i, int n, int want) throws IOException {
        byte[] d = new byte[want]; int end = i + n, o = 0;
        try {
            while (i < end) {
                int t = s[i++] & 255, l = t >> 4;
                if (l == 15) for (int c = 255; c == 255; l += c) c = s[i++] & 255;
                System.arraycopy(s, i, d, o, l); i += l; o += l;
                if (i >= end) break;
                int off = s[i] & 255 | (s[i + 1] & 255) << 8; i += 2;
                l = t & 15; if (l == 15) for (int c = 255; c == 255; l += c) c = s[i++] & 255;
                for (l += 4; l > 0; l--, o++) d[o] = d[o - off];
            }
        } catch (IndexOutOfBoundsException e) { throw new IOException("bad picture part"); }
        if (o != want) throw new IOException("bad picture part");
        return d;
    }

    /** kind 0 down, 1 move, 2 up; position in pixels of the upright picture. False: the Force takes no touches here. */
    boolean touch(int kind, int finger, float fx, float fy) {
        if (bmp == null || (caps & 1) == 0 || closing) return false;
        int x = Math.max(0, Math.min(w - 1, (int) (fx * w))), y = Math.max(0, Math.min(h - 1, (int) (fy * h)));
        final byte[] p = {1, (byte) kind, (byte) finger, (byte) x, (byte) (x >> 8), (byte) y, (byte) (y >> 8), 0, 0};
        try { touches.execute(new Runnable() { public void run() { try { send(12, p); } catch (IOException ignored) { } } }); }
        catch (RejectedExecutionException e) { return false; }
        return true;
    }
    void close() { closing = true; touches.shutdown(); try { if (sock != null) sock.close(); } catch (IOException ignored) { } out = null; }
}
