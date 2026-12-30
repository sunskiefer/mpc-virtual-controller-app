package com.lcronx.fvc;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.*;
import org.json.*;

/** The saved Forces with their logins, kept in the app's own private storage (never backed up or sent anywhere). */
final class Store {
    static final class Force { String name = "Force", host = "", hostKey = "", screenPw = "", pw = ""; }
    final List<Force> list = new ArrayList<>();
    int last = -1;
    String passphrase = "";
    boolean mpe, rec; int bend = 2;                               // the pads' MPE: on, and how many semitones up/down reach
    private final SharedPreferences sp;
    final File key;

    Store(Context c) {
        sp = c.getSharedPreferences("fvc", Context.MODE_PRIVATE);
        key = new File(c.getFilesDir(), "ssh_key");
        try {
            JSONArray a = new JSONArray(sp.getString("forces", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i); Force f = new Force();
                f.name = o.optString("name"); f.host = o.optString("host"); f.hostKey = o.optString("hostKey"); f.screenPw = o.optString("screenPw"); f.pw = o.optString("pw");
                list.add(f);
            }
        } catch (JSONException ignored) { }
        last = sp.getInt("last", -1); passphrase = sp.getString("passphrase", ""); mpe = sp.getBoolean("mpe", false); bend = sp.getInt("bend", 2); rec = sp.getBoolean("rec", false);
    }
    synchronized void save() {
        JSONArray a = new JSONArray();
        try {
            for (Force f : list) a.put(new JSONObject().put("name", f.name).put("host", f.host).put("hostKey", f.hostKey).put("screenPw", f.screenPw).put("pw", f.pw));
        } catch (JSONException ignored) { }
        sp.edit().putString("forces", a.toString()).putInt("last", last).putString("passphrase", passphrase).putBoolean("mpe", mpe).putBoolean("rec", rec).putInt("bend", bend).apply();
    }
    /** The key file is only an extra: null when there is none. */
    String keyPath() { return key.length() > 0 ? key.getPath() : null; }
}
