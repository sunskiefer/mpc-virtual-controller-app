package com.lcronx.fvc;

import android.net.Network;
import java.io.IOException;
import java.net.*;
import java.util.*;

/** The only place that opens connections. Local addresses only, never over mobile data, and no name lookups. */
final class Net {
    static volatile Network wifi;                          // the Wi-Fi (or cable) network, set by MainActivity
    static final class NotLocal extends IOException { NotLocal(String s) { super(s); } }

    static byte[] ip(String s) {
        String[] p = s.split("\\.", -1); if (p.length != 4) return null;
        byte[] b = new byte[4];
        for (int i = 0; i < 4; i++) { if (!p[i].matches("\\d{1,3}")) return null; int v = Integer.parseInt(p[i]); if (v > 255) return null; b[i] = (byte) v; }
        return b;
    }
    /** 10.x, 172.16-31.x, 192.168.x and 169.254.x: the ranges that exist only inside a home network or hotspot. */
    static boolean local(String s) {
        byte[] b = ip(s); if (b == null) return false;
        int a = b[0] & 255, c = b[1] & 255;
        return a == 10 || a == 172 && c >= 16 && c <= 31 || a == 192 && c == 168 || a == 169 && c == 254;
    }
    static boolean mobile(String n) { return n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("tun") || n.startsWith("ppp") || n.startsWith("v4-") || n.startsWith("dummy") || n.startsWith("seth"); }

    /** This device's own addresses on Wi-Fi, cable or its own hotspot. */
    static List<InterfaceAddress> mine() {
        List<InterfaceAddress> r = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                if (n.isUp() && !n.isLoopback() && !mobile(n.getName()))
                    for (InterfaceAddress a : n.getInterfaceAddresses()) if (a.getAddress() instanceof Inet4Address) r.add(a);
        } catch (SocketException ignored) { }
        return r;
    }
    static int num(byte[] a) { return (a[0] & 255) << 24 | (a[1] & 255) << 16 | (a[2] & 255) << 8 | a[3] & 255; }

    static Socket connect(String host, int port, int ms) throws IOException {
        if (!local(host)) throw new NotLocal(host + " is not an address on a local network.");
        Network w = wifi; byte[] b = ip(host);
        if (w == null) {                                   // no Wi-Fi network: only a machine right next to us (our own hotspot)
            boolean near = false;
            for (InterfaceAddress a : mine()) { int m = a.getNetworkPrefixLength() == 0 ? 0 : -1 << 32 - a.getNetworkPrefixLength(); near |= (num(a.getAddress().getAddress()) & m) == (num(b) & m); }
            if (!near) throw new NotLocal("This tablet is not on Wi-Fi.");
        }
        Socket s = w == null ? new Socket() : w.getSocketFactory().createSocket();
        try { s.setTcpNoDelay(true); s.connect(new InetSocketAddress(InetAddress.getByAddress(b), port), ms); return s; }
        catch (IOException e) { try { s.close(); } catch (IOException ignored) { } throw e; }
    }
}
