package com.lcronx.fvc;

import android.content.res.AssetManager;
import com.jcraft.jsch.*;
import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** The connection to one Force. Same start-up routes, add-in, names and order of messages as the PC program. */
final class Link {
    interface Ui {
        void status(String text, boolean error);           // shown until the next one; "" = connected
        void note(String text);                             // a short message over the panel
        boolean ask(String title, String text, String yes, String no);
        String askText(String title, String text);         // null = cancelled
        void frame(); void live(); void slider(int v);
        void saved();
    }
    static final String DIR = "/tmp/fvc", SO = DIR + "/mpc_remote_addin.so", INSTALL = "/data/mpc-addins/force-virtual-controller",
        INSIDE = "/data/mpc-addins/remote", STANDALONE = INSIDE + "/standalone", PKG = DIR + "/pkg", READER = DIR + "/usbmon_reader",
        HOOKED = "straight into MPC's input", CANT = "wasn't found",
        STOP_OLD = "for p in $(pidof ld-linux-armhf.so.3); do grep -aq standalone /proc/$p/cmdline && kill $p; done; sleep 1",
        RUNNING = "for p in $(pidof ld-linux-armhf.so.3); do grep -aq standalone /proc/$p/cmdline && md5sum < " + SO + " && exit 0; done; exit 1",
        PREPARE = "mkdir -p " + DIR + "; { grep -v port " + INSIDE + "/mpc_remote_addin.conf 2>/dev/null; echo port=6721; } > " + DIR + "/mpc_remote_addin.conf",
        START = "MPC_REMOTE_ADDIN_CONF=" + DIR + "/mpc_remote_addin.conf /lib/ld-linux-armhf.so.3 " + STANDALONE + " " + SO,
        LOADED = "for f in /proc/[0-9]*/maps; do grep -q -e '" + SO + "' -e '" + INSTALL + "/mpc_remote_addin.so' $f 2>/dev/null || continue; "
            + "case \"$(readlink ${f%maps}exe)\" in *ld-*) ;; *) exit 0 ;; esac; done; exit 1",
        OLD_OFF = "for s in acvs inmusic-mpc; do rm -f /run/systemd/system/$s.service.d/99-force-virtual-controller.conf; done",
        PROFILE_IN = "cd " + INSIDE + " && if [ -f buttons.conf.fvc-backup ] || [ -f buttons.conf.fvc-none ]; then :; elif [ -f buttons.conf ]; "
            + "then cp buttons.conf buttons.conf.fvc-backup; else : > buttons.conf.fvc-none; fi",
        PROFILE_OUT = "cd " + INSIDE + " && if [ -f buttons.conf.fvc-backup ]; then mv -f buttons.conf.fvc-backup buttons.conf; "
            + "elif [ -f buttons.conf.fvc-none ]; then rm -f buttons.conf buttons.conf.fvc-none; fi",
        USB = "for d in /sys/bus/usb/devices/*; do [ \"$(cat $d/idVendor 2>/dev/null)\" = 09e8 ] && [ \"$(cat $d/idProduct 2>/dev/null)\" = 0040 ] "
            + "&& echo $(cat $d/busnum) $(cat $d/devnum); done; true";

    static final class Stop extends IOException { Stop(String m) { super(m); } }     // no automatic retry

    final Panel panel = new Panel();
    private final AssetManager am; private final Store store; final Store.Force force; private final Ui ui;
    private volatile boolean closing;
    private volatile Ssh ssh; private volatile Screen screen;
    private volatile int port = 6721; private volatile String mode = "";
    private volatile boolean ownAddin; private volatile ChannelExec addin;
    volatile boolean ready, force2; volatile Set<String> names = new HashSet<>();
    private boolean asked;
    private final BlockingQueue<Runnable> work = new LinkedBlockingQueue<>();
    private final int[] turns = new int[9];
    private int slider = -1; private final Object sliderLock = new Object(); volatile long sliderUsed;

    Link(AssetManager am, Store store, Store.Force f, Ui ui) { this.am = am; this.store = store; force = f; this.ui = ui; mpe = new Mpe(this, store); }
    final Mpe mpe;
    boolean closed() { return closing; }
    void changed() { ui.frame(); }

    void start() {
        go("link", new Runnable() { public void run() { loop(); } });
        go("screen", new Runnable() { public void run() { screenLoop(); } });
        go("controls", new Runnable() { public void run() {
            while (!closing || !work.isEmpty()) {
                try { Runnable r = work.poll(500, TimeUnit.MILLISECONDS); if (r != null) r.run(); } catch (InterruptedException e) { return; }
            } } });
        go("slider", new Runnable() { public void run() { sliderLoop(); } });
    }
    static void go(String n, Runnable r) { Thread t = new Thread(r, n); t.setDaemon(true); t.start(); }

    void stop() {
        closing = true; ready = false;
        synchronized (sliderLock) { sliderLock.notifyAll(); }
        final Ssh s = ssh; final Screen sc = screen;
        go("stop", new Runnable() { public void run() {
            if (sc != null) sc.close();
            try { Thread.sleep(300); } catch (InterruptedException ignored) { }          // releases already queued go out first
            if (s != null) {
                try {
                    if (mode.equals("jacob-inside")) s.exec(PROFILE_OUT, null, 8000);
                    else if (mode.equals("beside") && ownAddin) s.exec(STOP_OLD, null, 8000);
                } catch (IOException ignored) { }
                s.close();
            } } });
    }

    // ------------------------------------------------------------------ connecting, and connecting again
    private void loop() {
        int fails = 0;
        while (!closing) {
            Ssh s = null;
            try {
                ui.status("Connecting to " + force.name + "...", false);
                s = login(fails);
                ssh = s;
                begin(s);
                loadNames(s);
                fails = 0; ready = true;
                ui.status("", false);
                final Ssh me = s;
                go("lights", new Runnable() { public void run() { lightsLoop(me); } });
                go("mpe", new Runnable() { public void run() { mpe.run(me); } });
                go("input", new Runnable() { public void run() { inputLoop(me); } });
                while (!closing && s.alive()) Thread.sleep(300);
                if (closing) return;
                ui.status("The connection to " + force.name + " dropped. Connecting again...", true);
            } catch (Stop e) {
                if (!closing) { ui.status(e.getMessage(), true); if (live()) ui.live(); }
                if (s != null) s.close();
                return;
            } catch (Exception e) {
                if (closing) return;
                fails++;
                ui.status(live() ? ONLY_SCREEN + "\n(" + e.getMessage().split("\n")[0] + ")" : e.getMessage() + "\nTrying again...", true);
                if (live()) ui.live();
            } finally {
                ready = false;
                if (!closing && s != null) s.close();
                work.clear(); synchronized (turns) { Arrays.fill(turns, 0); }
            }
            try { Thread.sleep(live() ? 15000 : Math.min(5000, 1000 + 1000 * fails)); } catch (InterruptedException e) { return; }
        }
    }

    private Ssh open(String host, String expect) throws IOException {
        String why = null, pw = force.pw;
        while (true) {
            try {
                Ssh s = new Ssh(host, store.keyPath(), store.passphrase, pw, expect, 7000);
                if (!pw.equals(force.pw)) { force.pw = pw; store.save(); }
                return s;
            } catch (Ssh.NeedsPassphrase e) {
                String p = prompt("SSH key", "Your SSH key has a passphrase. Type it once and the app keeps it on this tablet:");
                if (p == null) throw new Stop("The SSH key needs its passphrase.");
                store.passphrase = p; store.save();
            } catch (Ssh.WantsPassword e) {
                if (closing) throw e;
                if (expect.isEmpty()) expect = e.hostKey;      // from here on only this very machine gets the password
                String p = prompt(force.name + ": buttons and pads", (why == null ? "" : why + "\n") + "For the buttons, pads and knobs this machine wants its root password (not the Remote Screen one). Asked once; it stays on this tablet.\n\nCancel: use only the screen and touch.");
                if (p == null) throw new Stop(ONLY_SCREEN);
                pw = p; why = "That password was not right.";
            }
        }
    }

    private Ssh login(int fails) throws IOException {
        IOException first = null;
        if (!force.host.isEmpty()) {
            try { Ssh s = open(force.host, force.hostKey); remember(s.hostKey, null); return s; }
            catch (Stop e) { throw e; }
            catch (Net.NotLocal e) { throw e; }
            catch (IOException e) { first = e; }
        }
        if (first != null && (live() || fails % 3 != 0 || Finder.open(force.host, 7447, 1500))) throw first;   // it is there, only without a login
                // the whole network is searched every third time only
        // the address changed (another network, a phone's hotspot): look for the same machine here
        ui.status("Looking for " + force.name + " on this network...", false);
        List<Finder.Hit> hits = Finder.find(store.keyPath(), store.passphrase, new Finder.Progress() {
            public void at(int d, int n) { } public boolean stopped() { return closing || live(); } }, false);
        if (live() && first != null) throw first;
        for (Finder.Hit h : hits)
            if (!force.hostKey.isEmpty() && h.hostKey.equals(force.hostKey)) { Ssh s = open(h.host, h.hostKey); remember(h.hostKey, h.host); return s; }
        if (hits.size() == 1 && force.hostKey.isEmpty()) { Finder.Hit h = hits.get(0); Ssh s = open(h.host, h.hostKey); remember(h.hostKey, h.host); return s; }
        for (Finder.Hit h : hits) if (h.host.equals(force.host)
                && ui.ask("Is this " + force.name + "?", "The machine at its address is an MPC OS machine, but not the one this app met before. This happens after a firmware update.\n\nUse it as " + force.name + "?", "Use it", "No")) {
            Ssh s = open(h.host, h.hostKey); remember(h.hostKey, null); return s;
        }
        throw new IOException((first == null ? "No address yet for " + force.name + "." : first.getMessage())
            + "\nIs the Force on, and on the same Wi-Fi as this tablet?");
    }
    private void remember(String key, String host) {
        if (key.equals(force.hostKey) && (host == null || host.equals(force.host))) return;
        force.hostKey = key; if (host != null) force.host = host; store.save(); ui.saved();
    }

    /** The PC program's start-up, in the same order. */
    private void begin(Ssh s) throws IOException {
        // 1. our add-in is inside MPC already
        Ssh.Result r = s.exec("[ -f " + INSTALL + "/uninstall.sh ] && cat " + INSTALL + "/mpc_remote_addin.so | md5sum", null, 20000);
        Boolean here = r.code != 0 || r.out.trim().isEmpty() ? null : (Boolean) r.out.trim().split("\\s+")[0].equals(md5(asset("inside/mpc_remote_addin.so")));
        boolean loaded = s.exec(LOADED, null, 20000).code == 0;
        port = 6721;
        if ((loaded || here != null) && hooked(s, 30)) {
            mode = "ours-inside";
            if (here == null) {
                if (!asked && ui.ask("Keep the controller on this Force?", "It will then start with the Force, and MPC never has to be restarted for it again. MPC is not restarted now.", "Keep it", "Not now"))
                    install(s, false);
                asked = true;
            }
            // another version of our add-in works with this app too, so it is left as the PC program put it
            return;
        }
        // 2. jacob-sabella's MPC Remote inside MPC
        if (s.exec("grep -qi ':1A40 ' /proc/net/tcp /proc/net/tcp6", null, 15000).code == 0) {
            port = 6720;
            if (status(s, 6).contains(HOOKED)) {
                ok(s.exec(PROFILE_IN, null, 20000)); put(s, INSIDE + "/buttons.conf", profile());
                mode = "jacob-inside"; return;
            }
            port = 6721;
        }
        // 3. beside MPC (MockbaMod, Force 2 on the R1)
        boolean beside = s.exec("[ -f " + STANDALONE + " ]", null, 20000).code == 0;
        if (beside) {
            r = s.exec(RUNNING, null, 20000);
            if (r.code == 0 && r.out.startsWith(md5(asset("beside/mpc_remote_addin.so"))) && good(status(s, 0))) { mode = "beside"; ownAddin = false; return; }
            startBeside(s, true);
            if (!CANT.isEmpty() && !status(s, 12).contains(CANT)) { mode = "beside"; ownAddin = true; return; }
            s.exec(STOP_OLD, null, 15000);
        }
        // 4. a stock Force: installed inside MPC, once
        if (asked) throw new Stop("The controller has to be installed on this Force before it can press buttons.\nGo back to the list and connect again to do it.");
        asked = true;
        boolean yes = here == null
            ? ui.ask("First-time setup on this Force", "The controller is installed on the Force once and then starts with it. MPC restarts now, so save your project first.\n\nAfter this you won't be asked again. It can be removed from this app's menu.", "Install and restart MPC", "Cancel")
            : ui.ask("Restart MPC?", "The controller is installed on this Force, but MPC started without it. MPC has to restart to load it, so save your project first.", "Restart MPC", "Cancel");
        if (!yes) throw new Stop("The controller has to be installed on this Force before it can press buttons.\nGo back to the list and connect again to do it.");
        boolean stays = install(s, true);
        ui.status("Waiting for MPC to start again...", false);
        if (!hooked(s, 120)) throw new Stop("The controller is installed, but MPC did not load it after the restart.");
        if (!stays) ui.note("This Force does not keep add-ins after it is switched off: MPC restarts once each time it is switched on.");
        mode = "ours-inside";
    }
    private static boolean good(String st) { return !st.isEmpty() && !st.contains(CANT); }

    private void startBeside(Ssh s, boolean copy) throws IOException {
        ui.status("Starting the controller on " + force.name + "...", false);
        s.exec(STOP_OLD, null, 20000);
        ok(s.exec(PREPARE, null, 20000));
        put(s, SO, asset("beside/mpc_remote_addin.so"));
        put(s, DIR + "/buttons.conf", asset("buttons_force.conf"));
        final ChannelExec ch = s.stream(START);
        try { ch.connect(8000); Thread.sleep(4000); } catch (JSchException e) { throw new IOException(e.getMessage(), e); } catch (InterruptedException e) { throw new InterruptedIOException(); }
        if (ch.isClosed()) throw new IOException("The add-in stopped right after starting.");
        addin = ch;
    }

    private boolean install(Ssh s, boolean restart) throws IOException {
        ui.status(restart ? "Installing the controller on the Force. MPC restarts (only this once)..." : "Keeping the controller on the Force...", false);
        ok(s.exec("rm -rf " + PKG + " && mkdir -p " + PKG, null, 20000));
        for (String n : new String[]{"install.sh", "uninstall.sh", "addin-lib.sh", "addin.manifest", "mpc-plugin.json", "mpc_remote_addin.conf", "mpc_remote_addin.so"})
            put(s, PKG + "/" + n, asset("inside/" + n));
        put(s, PKG + "/buttons.conf", profile());
        Ssh.Result r = s.exec(OLD_OFF + "; sh " + PKG + "/install.sh -y -t " + INSTALL + (restart ? "" : " -n"), null, 180000);
        if (r.code != 0) throw new Stop("Could not install the controller on the Force.\n" + tail(r.out + r.err));
        return !(r.out + r.err).contains("not persistent");
    }
    static String tail(String t) { t = t.trim(); return t.length() > 300 ? t.substring(t.length() - 300) : t; }

    boolean canRemove() { return mode.equals("ours-inside"); }
    void remove() {
        final Ssh s = ssh;
        go("remove", new Runnable() { public void run() {
            try {
                Ssh.Result r = s.exec(OLD_OFF + "; sh " + INSTALL + "/uninstall.sh -y -t " + INSTALL, null, 180000);
                closing = true; ready = false;
                ui.status(r.code == 0 ? "The controller is removed from " + force.name + "." : "Could not remove it: " + tail(r.out + r.err), r.code != 0);
                s.close();
            } catch (IOException e) { ui.note("Could not remove it: " + e.getMessage()); }
        } });
    }

    private String status(Ssh s, int wait) {
        long end = System.nanoTime() + wait * 1000000000L;
        while (true) {
            try {
                String t = s.http(port, "/mcp", "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"list_buttons\",\"arguments\":{}}}", 8000);
                JSONArray c = new JSONObject(t).getJSONObject("result").getJSONArray("content");
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < c.length(); i++) b.append(c.getJSONObject(i).optString("text")).append('\n');
                return b.toString();
            } catch (Exception e) {
                if (closing || !s.alive() || System.nanoTime() > end) return "";
                try { Thread.sleep(1000); } catch (InterruptedException x) { return ""; }
            }
        }
    }
    private boolean hooked(Ssh s, int wait) {
        long end = System.nanoTime() + wait * 1000000000L;
        while (!closing && s.alive()) {
            if (status(s, 0).contains(HOOKED)) return true;
            if (System.nanoTime() > end) return false;
            try { Thread.sleep(2000); } catch (InterruptedException e) { return false; }
        }
        return false;
    }
    private void loadNames(Ssh s) throws IOException {
        Exception last = null;
        for (int i = 0; i < 20 && !closing && s.alive(); i++) {
            try {
                String v = new JSONObject(s.http(port, "/info", null, 3000)).optString("version");
                JSONArray a = new JSONArray(s.http(port, "/buttons", null, 5000));
                Set<String> n = new HashSet<>();
                for (int k = 0; k < a.length(); k++) n.add(a.getString(k));
                names = n; force2 = v.startsWith("fvc-r1");
                return;
            } catch (Exception e) { last = e; try { Thread.sleep(300); } catch (InterruptedException x) { throw new InterruptedIOException(); } }
        }
        throw new IOException("The controller's add-in on the Force did not answer" + (last == null ? "." : ": " + last.getMessage()));
    }

    // ------------------------------------------------------------------ files
    byte[] asset(String n) throws IOException {
        try (InputStream in = am.open("force/" + n)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384];
            for (int k; (k = in.read(b)) >= 0; ) o.write(b, 0, k);
            return o.toByteArray();
        }
    }
    private byte[] profile() throws IOException {             // the PC's button map, plus the slider by name
        String t = new String(asset("buttons_force.conf"), StandardCharsets.US_ASCII);
        return (t.contains("CROSSFADER=") ? t : t.trim() + "\nCROSSFADER=cc32 1\n").getBytes(StandardCharsets.US_ASCII);
    }
    private static void put(Ssh s, String path, byte[] data) throws IOException {
        ok(s.exec("cat > " + path + ".new && mv -f " + path + ".new " + path, data, 60000));
    }
    private static void ok(Ssh.Result r) throws IOException { if (r.code != 0) throw new IOException("The Force refused a file: " + tail(r.err + r.out)); }
    static String md5(byte[] d) {
        try { StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("MD5").digest(d)) b.append(String.format("%02x", x)); return b.toString(); }
        catch (Exception e) { return ""; }
    }

    // ------------------------------------------------------------------ controls (one queue, in order)
    private static String q(String v) { try { return URLEncoder.encode(v, "UTF-8"); } catch (UnsupportedEncodingException e) { return v; } }
    private void send(final String what, final String path) {
        if (!ready) return;
        work.add(new Runnable() { public void run() { now(what, path); } });
    }
    private void now(String what, String path) {
        Ssh s = ssh; if (s == null || !s.alive()) return;
        try { s.http(port, path, null, 5000); } catch (IOException e) { if (!closing && s.alive()) ui.note(what + ": " + e.getMessage()); }
    }
    void button(String n, boolean down) {
        if (!names.isEmpty() && !names.contains(n)) { if (down && ready) ui.note(n + " is not in the Force's button map"); return; }
        send(n, "/button?name=" + q(n) + "&action=" + (down ? "down" : "up"));
    }
    /** Force 2: SHIFT + CLIP opens the plugin view (EDIT held + the track's select button), as on the PC. */
    void pluginView(final int track) {
        if (!ready) return;
        work.add(new Runnable() { public void run() {
            now("EDIT", "/button?name=EDIT&action=down"); nap(150);
            now("TRACK", "/button?name=TRACK-SELECT-" + track + "&hold=150"); nap(150);
            now("EDIT", "/button?name=EDIT&action=up");
        } });
    }
    private static void nap(int ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }
    /** i: 0-7 Q-Links, 8 the data knob. Steps waiting to go out are added together, so a fast turn never lags. */
    void turn(final int i, int steps) {
        if (!ready || steps == 0) return;
        synchronized (turns) { boolean waiting = turns[i] != 0; turns[i] += steps; if (waiting && turns[i] != 0) return; if (turns[i] == 0) return; }
        work.add(new Runnable() { public void run() {
            int n; synchronized (turns) { n = turns[i]; int cap = i == 8 ? 63 : 64; n = Math.max(-cap, Math.min(cap, n)); turns[i] = 0; }
            if (n == 0) return;
            if (i == 8) now("Data knob", "/dial?delta=" + n); else now("Q-Link " + (i + 1), "/turn?name=QLINK" + (i + 1) + "&steps=" + n);
        } });
    }
    void slide(int v) { sliderUsed = System.nanoTime(); synchronized (sliderLock) { slider = v; sliderLock.notifyAll(); } }
    private void sliderLoop() {
        boolean noCc = false;
        while (!closing) {
            int v;
            synchronized (sliderLock) {
                while (slider < 0 && !closing) try { sliderLock.wait(1000); } catch (InterruptedException e) { return; }
                v = slider; slider = -1;
            }
            Ssh s = ssh; if (v < 0 || s == null || !ready) continue;
            try {
                if (!noCc) try { s.http(port, "/cc?n=32&v=" + v + "&ch=1", null, 5000); continue; }
                    catch (Ssh.HttpError e) { if (e.code != 404) throw e; noCc = true; }
                s.http(port, "/set?name=CROSSFADER&value=" + v, null, 5000);
            } catch (IOException e) { if (!closing && s.alive()) ui.note("Slider: " + e.getMessage()); }
        }
    }

    // ------------------------------------------------------------------ the Force's own slider
    private void inputLoop(Ssh s) {
        long since = 0, seen = 0;
        while (!closing && s.alive() && s == ssh) {
            try {
                JSONObject d = new JSONObject(s.http(port, "/input?since=" + since, null, 5000));
                long pos = d.getLong("pos");
                if (pos < since) { since = 0; continue; }
                since = pos; int v = -1; JSONArray ev = d.getJSONArray("events");
                for (int i = 0; i < ev.length(); i++) { JSONArray e = ev.getJSONArray(i); if (e.getInt(0) == 0xB0 && e.getInt(1) == 32) v = e.getInt(2); }
                if (v >= 0) { seen = System.nanoTime(); if (seen - sliderUsed > 400000000L) ui.slider(v); }
            } catch (Ssh.HttpError e) { if (e.code == 404) return; nap(2000); }
            catch (Exception e) { nap(2000); }
            nap(seen != 0 && System.nanoTime() - seen < 2000000000L ? 40 : 150);
        }
    }

    // ------------------------------------------------------------------ lights, pad colours, knob displays
    private void snapshot(Ssh s) {
        try {
            JSONObject d = new JSONObject(s.http(port, "/leds", null, 5000)), c = d.optJSONObject("cc"), g = d.optJSONObject("rgb");
            if (c != null) for (Iterator<String> i = c.keys(); i.hasNext(); ) { String k = i.next(); if (k.startsWith("1:")) panel.light(Integer.parseInt(k.substring(2)), c.getInt(k)); }
            if (g != null) for (Iterator<String> i = g.keys(); i.hasNext(); ) { String k = i.next(); JSONArray v = g.getJSONArray(k); panel.colour(Integer.parseInt(k), v.getInt(0), v.getInt(1), v.getInt(2)); }
        } catch (Exception ignored) { }
        try {
            JSONArray p = new JSONObject(s.http(port, "/oleds", null, 5000)).getJSONArray("pages");
            for (int i = 0; i < p.length(); i++) { byte[] d = Panel.hex(p.getString(i)); boolean any = false; for (byte b : d) any |= b != 0; if (any) panel.display(i, d); }
        } catch (Exception ignored) { }
    }
    private static String usbDev(String bus) {
        return "D=/dev/usbmon" + bus + "; [ -e $D ] || { M=$(sed -n 's/^ *\\([0-9]*\\) usbmon$/\\1/p' /proc/devices); mkdir -p /tmp/fvc; D=/tmp/fvc/usbmon" + bus
            + "; [ -e $D ] || mknod $D c $M " + bus + "; }; ";
    }
    private void lightsLoop(Ssh ctl) {
        Ssh s = null;
        while (!closing && ctl.alive()) {
            try {
                if (s == null || !s.alive()) s = new Ssh(force.host, store.keyPath(), store.passphrase, force.pw, force.hostKey, 8000);
                snapshot(s);
                String[] u = null;
                for (String l : s.exec(USB, null, 15000).out.split("\n")) if (l.trim().matches("\\d+ \\d+")) { u = l.trim().split(" "); break; }
                if (u == null) {
                    if (!helper(s, ctl)) { ui.note("The Force's panel was not found: lights and knob displays are not shown"); return; }
                    continue;
                }
                byte[] reader = asset("usbmon_reader");
                if (!s.exec("stat -c %s " + READER + " 2>/dev/null || echo 0", null, 15000).out.trim().equals("" + reader.length)) {
                    s.exec("kill $(cat /tmp/mpc_ctrl_state.pid) 2>/dev/null; rm -f /tmp/mpc_ctrl_state.pid /tmp/mpc_ctrl_state; mkdir -p " + DIR, null, 15000);
                    put(s, READER, reader); ok(s.exec("chmod +x " + READER, null, 10000));
                }
                String st = "/tmp/mpc_ctrl_state";
                for (String l : s.exec(usbDev(u[0]) + "S=" + st + "; P=$S.pid; if [ ! -f $P ] || ! kill -0 $(cat $P) 2>/dev/null; then nohup " + READER
                        + " --dev $D --devnum " + u[1] + " --skip-cable 2 --daemon $S </dev/null >/dev/null 2>&1 & echo $! > $P; sleep 0.3; fi; " + READER + " --dump $S 2>/dev/null", null, 15000).out.split("\n")) {
                    String[] p = l.trim().split(" ");
                    try {
                        if (p.length == 3 && p[0].equals("L")) panel.light(Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                        else if (p.length == 5 && p[0].equals("P")) panel.colour(Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]));
                        else if (p.length == 3 && p[0].equals("O") && p[2].length() == 1024) panel.display(Integer.parseInt(p[1]), Panel.hex(p[2]));
                    } catch (NumberFormatException ignored) { }
                }
                snapshot(s);
                ChannelExec ch = s.stream(usbDev(u[0]) + "exec " + READER + " --dev $D");
                BufferedReader r = new BufferedReader(new InputStreamReader(ch.getInputStream(), StandardCharsets.US_ASCII), 1 << 16);
                ch.connect(8000);
                for (String l; !closing && (l = r.readLine()) != null; ) {
                    String[] p = l.split(" ");
                    if (p.length < 7 || !p[0].equals("S") || !p[3].equals(u[1])) continue;
                    try { if ((Integer.parseInt(p[2]) & 0x80) == 0) panel.usb(Panel.hex(p[6])); } catch (NumberFormatException ignored) { }
                }
                ch.disconnect();
            } catch (Exception e) { if (closing) break; }
            nap(1000);
        }
        if (s != null) s.close();
    }
    /** Force 2 on the R1: its helper passes on what MPC sends its panel. */
    private boolean helper(Ssh s, Ssh ctl) throws IOException {
        String t;
        try { t = s.http(port, "/panel?since=0", null, 8000); } catch (Ssh.HttpError e) { return false; }
        if (!t.startsWith("seq ")) return false;
        force2 = true;
        String since = "0";
        while (!closing && ctl.alive() && s.alive()) {
            String[] ls = t.split("\n");
            if (ls[0].startsWith("seq ")) since = ls[0].trim().split(" ")[1];
            for (int i = 1; i < ls.length; i++) { String[] p = ls[i].trim().split("\\s+"); if (p.length == 2) panel.midi(Panel.hex(p[1])); }
            nap(50);
            try { t = s.http(port, "/panel?since=" + since, null, 5000); } catch (IOException e) { t = ""; nap(1000); }
        }
        return true;
    }

    // ------------------------------------------------------------------ the Force's screen
    static final String ONLY_SCREEN = "The screen and touch work: the volume buttons turn to that page. The buttons and pads on this page do not reach this machine.";
    boolean live() { Screen s = screen; return s != null && s.bmp != null; }
    private final Object prompts = new Object();
    private String prompt(String title, String text) { synchronized (prompts) { return closing ? null : ui.askText(title, text); } }

    /** As Akai's viewer: the address and the Remote Screen password, nothing else. Does not wait for the buttons. */
    private void screenLoop() {
        int fails = 0; String pw = force.screenPw, why = "", last = ""; boolean refused = false;
        while (!closing) {
            String host = force.host; Ssh s = ssh;
            if (!host.equals(last)) { last = host; fails = 0; }
            if (host.isEmpty() || refused && !ready) { nap(500); continue; }
            if (refused || fails >= 3 && ready) { picture(s); fails = 0; nap(1000); continue; }
            Screen sc = new Screen(new Screen.Out() { public void frame() { ui.frame(); } });
            try {
                sc.connect(host, pw); if (!pw.equals(force.screenPw)) { force.screenPw = pw; store.save(); }
                plain = null; screen = sc; fails = 0; sc.run();
            } catch (Screen.PasswordNeeded e) {
                String p = prompt("Remote Screen password", why + "The password " + force.name + " shows under Preferences, Remote Screen (the same as in Akai's viewer). Asked once.");
                if (p == null) refused = true; else pw = p;
                why = "That password was not right.\n";
                if (closing) return;
                continue;
            } catch (Exception e) { if (ready) fails++; } finally { screen = null; sc.close(); ui.frame(); }
            nap(1500);
        }
    }
    volatile android.graphics.Bitmap plain;                    // the add-in's own picture, when Remote Screen is not there
    Screen screen() { return screen; }
    private void picture(Ssh s) {
        screen = null;
        ui.note("Remote Screen is off on the Force: using the slower picture. Turn it on under Preferences.");
        while (!closing && s.alive() && s == ssh) {
            Channel ch = null; final boolean[] back = {false}; TimerTask look = null;
            try {
                InputStream[] in = {null}; OutputStream[] out = {null};
                ch = s.open(port, in, out);
                final Channel c = ch;
                look = new TimerTask() { public void run() { if (!back[0] && Finder.open(force.host, 7447, 800)) { back[0] = true; c.disconnect(); } } };
                Ssh.TIMER.schedule(look, 15000, 15000);           // Remote Screen switched on meanwhile: back to it
                out[0].write(("GET /stream?half=0&fps=8 HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").getBytes("US-ASCII")); out[0].flush();
                DataInputStream d = new DataInputStream(new BufferedInputStream(in[0], 1 << 16));
                while (!closing) {
                    int len = -1;
                    for (String l; ; ) { l = Ssh.line(d); if (l.toLowerCase(Locale.ROOT).startsWith("content-length:")) len = Integer.parseInt(l.substring(15).trim()); if (l.isEmpty() && len > 0) break; }
                    byte[] b = new byte[len]; d.readFully(b);
                    android.graphics.Bitmap m = android.graphics.BitmapFactory.decodeByteArray(b, 0, len);
                    if (m != null) { plain = m; ui.frame(); }
                }
            } catch (Exception ignored) { } finally { if (look != null) look.cancel(); if (ch != null) ch.disconnect(); }
            if (back[0]) { plain = null; return; }
            nap(1000);
        }
    }
    private long lastMove; private int oneFinger = -1;
    /** kind 0 down, 1 move, 2 up; fx, fy 0..1 across the Force's screen. */
    void touch(int kind, int finger, float fx, float fy) {
        Screen sc = screen;
        if (sc != null && sc.touch(kind, finger, fx, fy)) return;
        int x = Math.max(0, Math.min(1279, Math.round(fx * 1280))), y = Math.max(0, Math.min(799, Math.round(fy * 800)));
        if (kind == 0) { if (oneFinger >= 0) return; oneFinger = finger; send("Screen", "/down?x=" + x + "&y=" + y); }
        else if (finger != oneFinger) return;
        else if (kind == 1) { long t = System.nanoTime(); if (t - lastMove > 30000000L) { lastMove = t; send("Screen", "/move?x=" + x + "&y=" + y); } }
        else { oneFinger = -1; send("Screen", "/up"); }
    }
}
