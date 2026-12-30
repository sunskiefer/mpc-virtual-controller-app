package com.lcronx.fvc;

import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Finds Forces on the network this tablet is on (a router's or a phone's hotspot): who answers on SSH, takes the
 *  key and is an MPC OS machine. */
final class Finder {
    static final class Hit { String host, hostKey, kind; boolean locked; }
    interface Progress { void at(int done, int total); boolean stopped(); }
    static final String IS_FORCE = "if [ -x /usr/bin/MPC ] || [ -d /data/mpc-addins ] || [ -d /usr/share/Akai ]; then uname -m; tr -d '\\0' < /proc/device-tree/model 2>/dev/null; fi";

    static List<String> addresses() {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (InterfaceAddress ia : Net.mine()) {
            int ip = Net.num(ia.getAddress().getAddress());
            int bits = Math.max(24, Math.min(30, ia.getNetworkPrefixLength()));
            int mask = -1 << 32 - bits, net = ip & mask, end = net | ~mask;
            for (int i = net + 1; i != end; i++) {
                String h = (i >>> 24) + "." + (i >> 16 & 255) + "." + (i >> 8 & 255) + "." + (i & 255);
                if (i != ip && Net.local(h)) out.add(h);
            }
        }
        return new ArrayList<>(out);
    }

    /** A quick look at every address, then, if nothing was found, a slower one (hotspots drop a burst of knocks). */
    static List<Hit> find(String keyFile, String pass, Progress p, boolean twice) {
        List<String> all = addresses();
        List<Hit> hits = look(all, keyFile, pass, p, 32, 1200, 0, all.size() * 2);
        if (twice && hits.isEmpty() && !p.stopped()) hits = look(all, keyFile, pass, p, 12, 1800, all.size(), all.size() * 2);
        return hits;
    }

    private static List<Hit> look(List<String> all, final String keyFile, final String pass, final Progress p, int width, final int ms, int base, final int total) {
        final List<Hit> hits = Collections.synchronizedList(new ArrayList<Hit>());
        final AtomicInteger done = new AtomicInteger(base);
        ExecutorService ex = Executors.newFixedThreadPool(width);
        for (final String h : all) ex.execute(new Runnable() { public void run() {
            try {
                if (p.stopped()) return;
                boolean ssh = open(h, 22, ms);
                if (!ssh && !open(h, 7447, ms)) return;
                Hit hit = ssh ? check(h, keyFile, pass) : viewer(h);
                if (hit != null) hits.add(hit);
            } finally { p.at(done.incrementAndGet(), total); }
        } });
        ex.shutdown();
        try { ex.awaitTermination(90, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        ex.shutdownNow();
        return new ArrayList<>(hits);
    }

    static boolean open(String h, int port, int ms) { try (Socket s = Net.connect(h, port, ms)) { return true; } catch (java.io.IOException e) { return false; } }
    /** A machine that only shares its screen (Akai's Remote Screen): a stock MPC or Force. */
    private static Hit viewer(String host) { Hit h = new Hit(); h.host = host; h.hostKey = ""; h.kind = "MPC or Force"; h.locked = true; return h; }

    /** Only the login without a password (and the key file, if there is one) is tried here, never a saved password. */
    static Hit check(String host, String keyFile, String pass) {
        Ssh s = null; Hit h = new Hit(); h.host = host;
        try {
            s = new Ssh(host, keyFile, pass, "", "", 8000);
            String t = s.exec(IS_FORCE, null, 8000).out.trim();
            if (t.isEmpty()) return null;
            h.hostKey = s.hostKey; h.kind = t.startsWith("aarch64") ? "Force 2" : "Force";
            return h;
        } catch (Ssh.WantsPassword e) {                    // a Force with a password shows itself by its Remote Screen
            if (!open(host, 7447, 1500)) return null;
            h.hostKey = e.hostKey; h.kind = "Force"; h.locked = true;
            return h;
        } catch (Exception e) { return null; } finally { if (s != null) s.close(); }
    }
}
