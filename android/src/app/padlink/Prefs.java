package app.padlink;

import android.content.Context;
import android.content.SharedPreferences;

/** Saved choices. Reads are cached in fields; writes go to disk in the background. */
final class Prefs {
    private final SharedPreferences sp;

    String host, code, themeId, layoutId, recent;
    float scale, opacity;
    boolean haptics, mirror, showPing, tilt, wheel, autoConnect, rumble, slotAuto, analogPedals, telemHaptics;
    int slot, tiltSens, rumbleStrength, bgDim, keyTrans;

    Prefs(Context c) {
        sp = c.getSharedPreferences("padlink", Context.MODE_PRIVATE);
        host = sp.getString("host", "");
        code = sp.getString("code", "");
        themeId = Theme.byId(sp.getString("theme", "onyx")).id;
        layoutId = sp.getString("layout", "football");
        recent = sp.getString("recent", "");
        scale = sp.getFloat("scale", 1f);
        opacity = sp.getFloat("opacity", 1f);
        haptics = sp.getBoolean("haptics", true);
        mirror = sp.getBoolean("mirror", false);
        showPing = sp.getBoolean("showPing", true);
        slot = sp.getInt("slot", 0);
        tilt = sp.getBoolean("tilt", false);
        wheel = sp.getBoolean("wheel", true);
        slotAuto = sp.getBoolean("slotAuto", true);
        analogPedals = sp.getBoolean("analogPedals", true);
        telemHaptics = sp.getBoolean("telemHaptics", true);
        autoConnect = sp.getBoolean("autoConnect", true);
        rumble = sp.getBoolean("rumble", true);
        rumbleStrength = sp.getInt("rumbleStrength", 100);
        keyTrans = sp.getInt("keyTrans", 20);
        bgDim = sp.getInt("bgDim", 40);
        tiltSens = sp.getInt("tiltSens", 55);
    }

    void save() {
        sp.edit().putString("host", host).putString("code", code).putString("theme", themeId)
                .putString("layout", layoutId).putString("recent", recent).putFloat("scale", scale)
                .putFloat("opacity", opacity).putBoolean("haptics", haptics).putBoolean("mirror", mirror)
                .putBoolean("showPing", showPing).putInt("slot", slot).putBoolean("tilt", tilt).putBoolean("wheel", wheel).putBoolean("slotAuto", slotAuto).putBoolean("analogPedals", analogPedals).putBoolean("telemHaptics", telemHaptics).putBoolean("autoConnect", autoConnect).putBoolean("rumble", rumble).putInt("rumbleStrength", rumbleStrength).putInt("bgDim", bgDim).putInt("keyTrans", keyTrans).putInt("tiltSens", tiltSens).apply();
    }

    /** PCs this phone has paired with, by receiver id: the code that worked, remembered for next time. */
    String pcCode(String id) { return sp.getString("pc_" + id, null); }

    void putPc(String id, String code) { sp.edit().putString("pc_" + id, code).apply(); }

    String getEdit(String key) { return sp.getString("edit_" + key, ""); }

    void putEdit(String key, String v) {
        if (v.isEmpty()) sp.edit().remove("edit_" + key).apply();
        else sp.edit().putString("edit_" + key, v).apply();
    }

    /** Remembers an address, most recent first, at most four. */
    void rememberHost(String h) {
        StringBuilder sb = new StringBuilder(h);
        int n = 1;
        for (String r : recent.split(",")) {
            if (r.isEmpty() || r.equals(h) || n >= 4) continue;
            sb.append(',').append(r);
            n++;
        }
        recent = sb.toString();
    }
}
