package com.lcronx.fvc;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.*;
import android.net.wifi.WifiManager;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity implements Link.Ui {
    private Store store; private PanelView panel; private Link link; private FrameLayout root; private View list;
    private final Handler h = new Handler(Looper.getMainLooper());
    private WifiManager.WifiLock wifi; private boolean picking; private volatile boolean searching; private int waiting = -1;
    private final Runnable leave = new Runnable() { public void run() { if (!picking) disconnect(); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) try {                 // draw beside a camera hole too
            WindowManager.LayoutParams p = getWindow().getAttributes(); p.getClass().getField("layoutInDisplayCutoutMode").setInt(p, 1); getWindow().setAttributes(p);
        } catch (Exception ignored) { }
        store = new Store(this);
        root = new FrameLayout(this); root.setBackgroundColor(Color.BLACK); setContentView(root);
        try { panel = new PanelView(this); } catch (Exception e) { throw new RuntimeException(e); }
        panel.store(store); root.addView(panel);
        useWifi();
        full();
        if (store.last >= 0 && store.last < store.list.size()) connect(store.last); else showList();
    }
    /** A phone's hotspot may have no internet; Android would then send this app over another connection. Net uses this one only. */
    private void useWifi() {
        final ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        for (int t : new int[]{NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_ETHERNET})
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(t).removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) { NetworkCapabilities c = cm.getNetworkCapabilities(n); if (Net.wifi == null || c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) Net.wifi = n; }
                @Override public void onLost(Network n) { if (n.equals(Net.wifi)) Net.wifi = null; }
            });
        wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(Build.VERSION.SDK_INT >= 29 ? 4 : WifiManager.WIFI_MODE_FULL_HIGH_PERF, "fvc");   // 4 = low latency
        wifi.setReferenceCounted(false);
    }
    @SuppressWarnings("deprecation") private void full() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) full(); else if (panel != null) panel.releaseAll(); }
    @Override protected void onStart() { super.onStart(); h.removeCallbacks(leave); wifi.acquire(); if (link == null && waiting >= 0) connect(waiting); }
    @Override protected void onStop() { super.onStop(); panel.releaseAll(); wifi.release(); h.postDelayed(leave, 60000); }
    @Override protected void onDestroy() { h.removeCallbacks(leave); if (link != null) link.stop(); super.onDestroy(); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {     // the volume buttons turn the page
        int c = e.getKeyCode();
        if ((c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN) && list == null) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) panel.flip();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed() {
        if (list == null && panel.closeMpe()) return;
        if (list != null) { if (link != null) hideList(); else super.onBackPressed(); return; }
        panel.releaseAll();
        List<String> it = new ArrayList<>(Arrays.asList("Back to the controller", "My Forces"));
        if (link != null && link.canRemove()) it.add("Remove the controller from the Force");
        it.add("Close the app");
        final String[] a = it.toArray(new String[0]);
        big(dlg().setTitle("Force Virtual Controller").setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, a) {
            @Override public View getView(int i, View v, ViewGroup g) { TextView t = (TextView) super.getView(i, v, g); t.setTextSize(28); t.setTextColor(WHITE); t.setPadding(dp(24), dp(16), dp(24), dp(16)); return t; }
        }, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) {
            if (a[i].equals("My Forces")) showList();
            else if (a[i].startsWith("Remove")) confirmRemove();
            else if (a[i].startsWith("Close")) finish();
        } }).create());
    }
    private void confirmRemove() {
        big(dlg().setTitle("Remove from the Force").setMessage("Take the controller off this Force?\n\nMPC restarts, so save your project first. The PC and Mac versions then need their one-time setup again too.")
            .setPositiveButton("Remove", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) { if (link != null) link.remove(); } }).setNegativeButton("Cancel", null).create());
    }
    private AlertDialog.Builder dlg() { return new AlertDialog.Builder(this, R.style.Dialog); }
    /** Every pop-up is shown with large text. */
    private AlertDialog big(AlertDialog d) {
        d.show();
        TextView m = (TextView) d.findViewById(android.R.id.message); if (m != null) { m.setTextSize(24); m.setTextColor(WHITE); }
        int t = getResources().getIdentifier("alertTitle", "id", "android"); TextView v = t == 0 ? null : (TextView) d.findViewById(t); if (v != null) v.setTextSize(28);
        for (int i = -3; i < 0; i++) { Button b = d.getButton(i); if (b != null) { b.setTextSize(24); b.setAllCaps(false); b.setPadding(dp(20), dp(12), dp(20), dp(12)); } }
        if (d.getWindow() != null) d.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels * 3 / 4, dp(900)), -2);
        return d;
    }

    // ---------------------------------------------------------------- the connection
    private void connect(int i) {
        disconnect();
        store.last = waiting = i; store.save();
        hideList();
        link = new Link(getAssets(), store, store.list.get(i), this);
        shown = false; link.panel.listener = panel; panel.link = link; link.panel.clear(); link.start();
    }
    private void disconnect() { if (link != null) { panel.releaseAll(); link.panel.listener = null; panel.link = null; link.stop(); link = null; panel.message = ""; panel.invalidate(); } }

    public void status(final String t, final boolean err) { h.post(new Runnable() { public void run() { panel.message = t; panel.messageError = err; panel.invalidate(); } }); }
    public void note(final String t) { h.post(new Runnable() { public void run() { panel.note(t); } }); }
    public void frame() { panel.frame(); }
    private boolean shown;                                      // no buttons on this machine: turn to the working screen, once
    public void live() { h.post(new Runnable() { public void run() { if (!shown && panel.page == 0) panel.flip(); shown = true; } }); }
    public void slider(final int v) { h.post(new Runnable() { public void run() { panel.slider(v); } }); }
    public void saved() { h.post(new Runnable() { public void run() { if (list != null) showList(); } }); }
    public boolean ask(final String title, final String text, final String yes, final String no) {
        final SynchronousQueue<Boolean> q = new SynchronousQueue<>();
        h.post(new Runnable() { public void run() {
            if (isFinishing()) { Link.go("no", new Runnable() { public void run() { try { q.put(false); } catch (InterruptedException ignored) { } } }); return; }
            final boolean[] r = {false};
            AlertDialog d = dlg().setTitle(title).setMessage(text).setCancelable(false).setNegativeButton(no, null)
                .setPositiveButton(yes, new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int i) { r[0] = true; } }).create();
            d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) { Link.go("answer", new Runnable() { public void run() { try { q.put(r[0]); } catch (InterruptedException ignored) { } } }); } });
            big(d);
        } });
        try { return q.take(); } catch (InterruptedException e) { return false; }
    }
    public String askText(final String title, final String text) {
        final BlockingQueue<String> q = new LinkedBlockingQueue<>();
        h.post(new Runnable() { public void run() {
            if (isFinishing()) { q.add("\0"); return; }
            final EditText e = edit("", ""); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            final String[] r = {"\0"};
            AlertDialog d = dlg().setTitle(title).setMessage(text).setView(pad(e)).setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int i) { r[0] = e.getText().toString(); } }).create();
            d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) { q.add(r[0]); } });
            big(d);
        } });
        try { String s = q.take(); return s.equals("\0") ? null : s; } catch (InterruptedException e) { return null; }
    }

    // ---------------------------------------------------------------- the list of Forces
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView label(String t, float sp, int col, boolean bold) { TextView v = new TextView(this); v.setText(t); v.setTextSize(sp); v.setTextColor(col); if (bold) v.setTypeface(Typeface.DEFAULT_BOLD); return v; }
    private EditText edit(String t, String hint) { EditText e = new EditText(this); e.setText(t); e.setHint(hint); e.setTextSize(22); e.setSingleLine(); e.setTextColor(Color.WHITE); e.setHintTextColor(0xFF8A8A90); return e; }
    private View pad(View v) { FrameLayout f = new FrameLayout(this); f.setPadding(dp(24), dp(8), dp(24), 0); f.addView(v); return f; }
    private Button button(String t, int ink, View.OnClickListener l) {
        Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setTextSize(22); b.setTextColor(ink); b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable g = new GradientDrawable(); g.setColor(0xFF161617); g.setCornerRadius(dp(8)); g.setStroke(dp(1), 0xFF000000); b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x40FFFFFF), g, null));
        b.setPadding(dp(22), dp(14), dp(22), dp(14)); b.setOnClickListener(l); return b;
    }
    private void hideList() { if (list != null) { root.removeView(list); list = null; full(); } }
    private static final int ORANGE = 0xFFFF9628, GREEN = 0xFF4BFF78, WHITE = 0xFFF0F0EC, GREY = 0xFFB9B9BE;

    private void showList() {
        if (list != null) root.removeView(list);
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); v.setPadding(dp(32), dp(24), dp(32), dp(24));
        v.addView(label("Force Virtual Controller", 32, WHITE, true));
        v.addView(label(store.list.isEmpty() ? "Turn the Force on, join the same Wi-Fi as this tablet (your phone's hotspot works too), then tap Find my Force." : "Tap a Force to connect. In the controller, the volume buttons turn the page and Back opens the menu.", 20, GREY, false));
        for (int n = 0; n < store.list.size(); n++) {
            final int i = n; final Store.Force f = store.list.get(i);
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
            Button b = button(f.name + (f.host.isEmpty() ? "" : "   " + f.host), GREEN, new View.OnClickListener() { public void onClick(View x) { connect(i); } });
            b.setTextSize(26); b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -1); p.leftMargin = dp(10);
            r.addView(button("Edit", ORANGE, new View.OnClickListener() { public void onClick(View x) { editForce(i); } }), p);
            LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-1, -2); q.topMargin = dp(14); v.addView(r, q);
        }
        LinearLayout r = new LinearLayout(this);
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-1, -2); q.topMargin = dp(26); v.addView(r, q);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.rightMargin = dp(12);
        r.addView(button("Find my Force", ORANGE, new View.OnClickListener() { public void onClick(View x) { find(); } }), p);
        r.addView(button("Add by address", ORANGE, new View.OnClickListener() { public void onClick(View x) { editForce(-1); } }), p);
        ScrollView s = new ScrollView(this); s.setBackgroundColor(0xFF28282A); s.setClickable(true); s.addView(v);
        root.addView(list = s, new FrameLayout.LayoutParams(-1, -1));
    }
    private void editForce(final int i) {
        final Store.Force f = i < 0 ? new Store.Force() : store.list.get(i);
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL);
        v.addView(label("Name", 20, GREY, false)); final EditText n = edit(f.name, "Force"); v.addView(n);
        v.addView(label("Address", 20, GREY, false)); final EditText a = edit(f.host, "for example the address in the Force's network settings"); v.addView(a);
        Button key = button(store.keyPath() == null ? "Use an SSH key file (not needed)" : "SSH key file: change", GREY, new View.OnClickListener() { public void onClick(View x) { pick(); } });
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(-2, -2); kp.topMargin = dp(18); v.addView(key, kp);
        AlertDialog.Builder d = dlg().setTitle(i < 0 ? "Add a Force" : "Edit").setView(pad(v)).setNegativeButton("Cancel", null)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                String host = a.getText().toString().trim();
                if (!host.isEmpty() && !Net.local(host)) { big(dlg().setTitle("That address").setMessage("\"" + host + "\" is not an address on your own network. It must look like four numbers with dots, starting with 192.168, 10 or 172.").setPositiveButton("OK", null).create()); return; }
                if (!host.equals(f.host)) { f.hostKey = ""; f.pw = ""; }
                f.host = host; f.name = n.getText().toString().trim().isEmpty() ? "Force" : n.getText().toString().trim();
                if (i < 0) store.list.add(f); store.save(); showList();
            } });
        if (i >= 0) d.setNeutralButton("Remove from list", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
            if (link != null && link.force == f) disconnect(); store.list.remove(f); store.last = waiting = -1; store.save(); showList(); } });
        big(d.create());
    }
    private void find() {
        if (searching) return; searching = true;
        final AlertDialog d = dlg().setTitle("Find my Force").setMessage("Looking on this Wi-Fi...").setCancelable(false)
            .setNegativeButton("Stop", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int i) { searching = false; } }).create();
        big(d);
        Link.go("find", new Runnable() { public void run() {
            final List<Finder.Hit> hits = Finder.find(store.keyPath(), store.passphrase, new Finder.Progress() {
                public void at(final int n, final int all) { if (n % 8 == 0) h.post(new Runnable() { public void run() { if (d.isShowing()) d.setMessage("Looking on this Wi-Fi...  " + n * 100 / Math.max(1, all) + "%"); } }); }
                public boolean stopped() { return !searching; } }, true);
            h.post(new Runnable() { public void run() { boolean stopped = !searching; searching = false; if (d.isShowing()) d.dismiss(); if (!stopped && !isFinishing()) found(hits); } });
        } });
    }
    private void found(List<Finder.Hit> hits) {
        int added = 0, known = 0;
        for (Finder.Hit x : hits) {
            Store.Force f = null;
            for (Store.Force g : store.list) if (!x.hostKey.isEmpty() && g.hostKey.equals(x.hostKey) || (g.hostKey.isEmpty() || x.hostKey.isEmpty()) && g.host.equals(x.host)) f = g;
            if (f == null) {
                f = new Store.Force(); f.name = x.kind; int n = 2;
                for (boolean again = true; again; ) { again = false; for (Store.Force g : store.list) if (g.name.equals(f.name)) { f.name = x.kind + " (" + n++ + ")"; again = true; break; } }
                store.list.add(f); added++;
            } else known++;
            f.host = x.host; if (!x.hostKey.isEmpty()) f.hostKey = x.hostKey;
        }
        store.save(); showList();
        String t = hits.isEmpty() ? "No Force or MPC answered on this Wi-Fi.\n\nCheck that it is on, on the same Wi-Fi as this tablet, and that Remote Screen is on (Preferences, Enhancements). If you know its address, use Add by address."
            : added + known + (added + known == 1 ? " Force found." : " Forces found.") + " Tap it in the list to connect.";
        big(dlg().setTitle("Find my Force").setMessage(t).setPositiveButton("OK", null).create());
    }
    private void pick() {
        picking = true;
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1); }
        catch (ActivityNotFoundException e) { picking = false; Toast.makeText(this, "This tablet has no file picker.", Toast.LENGTH_LONG).show(); }
    }
    private void keep(InputStream i) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096];
        for (int n; (n = i.read(b)) >= 0 && o.size() < 65536; ) o.write(b, 0, n);
        String t = o.toString("US-ASCII");
        if (!t.contains("PRIVATE KEY") && !t.startsWith("PuTTY-User-Key-File")) throw new IOException(t.startsWith("ssh-") || t.startsWith("ecdsa-") ? "That is the .pub file. Choose the one without .pub." : "That file is not an SSH key.");
        File tmp = new File(store.key.getPath() + ".new");
        try (FileOutputStream f = new FileOutputStream(tmp)) { f.write(o.toByteArray()); }
        if (!tmp.renameTo(store.key)) throw new IOException("The key could not be kept.");
        store.passphrase = ""; store.save();
    }
    @Override protected void onActivityResult(int q, int r, Intent d) {
        picking = false;
        if (r != RESULT_OK || d == null || d.getData() == null) return;
        String t = "SSH key kept on this tablet.";
        try (InputStream i = getContentResolver().openInputStream(d.getData())) { keep(i); } catch (Exception e) { t = String.valueOf(e.getMessage()); }
        showList(); big(dlg().setTitle("SSH key").setMessage(t).setPositiveButton("OK", null).create());
    }
}
