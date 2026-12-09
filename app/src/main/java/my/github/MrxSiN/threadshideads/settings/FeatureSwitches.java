package my.github.MrxSiN.threadshideads.settings;

import android.content.Context;
import android.content.SharedPreferences;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.Core;

/**
 * The stored feature switches, kept in Threads' own data directory. Whether a
 * feature runs, defaults included, is the core's answer (OP_FEATURE); this
 * class stores what the user picked and caches the answers for hook threads.
 */
public final class FeatureSwitches {

    private static final String FILE = "threadshideads_settings";
    private static final String KEY = "feature_";

    private static volatile SharedPreferences preferences;
    private static volatile boolean[] answers;

    private FeatureSwitches() {
    }

    /** Opens the store once the application context exists. */
    public static synchronized void init(Context context) {
        if (preferences == null && context != null) {
            preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            answers = null;
        }
    }

    /** Whether feature {@code id} ({@code BfAbi.FEATURE_*}) runs. */
    public static boolean on(int id) {
        boolean[] current = answers;
        if (current == null) {
            current = refresh();
        }
        return id >= 0 && id < current.length && current[id];
    }

    /** Stores the user's pick and asks the core again. */
    public static void set(int id, boolean on) {
        SharedPreferences store = preferences;
        if (store != null) {
            store.edit().putInt(KEY + id, on ? Policy.SWITCH_ON : Policy.SWITCH_OFF).apply();
        }
        refresh();
    }

    private static synchronized boolean[] refresh() {
        Policy policy = Core.policy();
        SharedPreferences store = preferences;
        boolean[] fresh = new boolean[BfAbi.FEATURE_COUNT];
        for (int id = 0; id < fresh.length; id++) {
            int stored = store == null ? Policy.SWITCH_UNSET : store.getInt(KEY + id, Policy.SWITCH_UNSET);
            fresh[id] = policy != null && policy.feature(id, stored);
        }
        if (policy != null) {
            answers = fresh;
        }
        return fresh;
    }

    /** A text setting, such as the comment filter's words; empty when unset. */
    public static String text(String key) {
        SharedPreferences store = preferences;
        return store == null ? "" : store.getString(key, "");
    }

    public static void setText(String key, String value) {
        SharedPreferences store = preferences;
        if (store != null) {
            store.edit().putString(key, value).apply();
        }
    }

    private static final java.util.Set<String> ACTED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Logs the first time a feature hook changes what Threads does, once per process. */
    public static void acted(String what) {
        if (ACTED.add(what)) {
            my.github.MrxSiN.threadshideads.core.ModuleLog.log("Feature acted: " + what);
        }
    }
}
