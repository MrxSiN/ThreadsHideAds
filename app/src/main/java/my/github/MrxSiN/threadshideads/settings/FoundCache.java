package my.github.MrxSiN.threadshideads.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;

/**
 * What feature discovery found, kept for the next start so hooks that must act before the first
 * frame go in at attach. Each entry names a class, or a method by class, name and parameter types,
 * and the whole store is dropped when Threads' version or install time changes. The core decides
 * whether an entry is used (OP_FEATURE_RULE, FR_FOUND_CACHE).
 */
final class FoundCache {

    private static final String FILE = "threadshideads_found";
    private static final String STAMP = "stamp";
    private static final String SEPARATOR = "|";
    private static final String LIST = ",";

    private static volatile SharedPreferences store;
    private static volatile boolean current;

    private FoundCache() {
    }

    /** Opens the store and drops it when it was written for another build of Threads. */
    static synchronized void init(Context context) {
        if (store != null || context == null) {
            return;
        }
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            long version = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            String stamp = version + SEPARATOR + info.lastUpdateTime;
            SharedPreferences opened = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            if (!stamp.equals(opened.getString(STAMP, null))) {
                opened.edit().clear().putString(STAMP, stamp).apply();
            }
            current = true;
            store = opened;
        } catch (Throwable ignored) {
            // No stamp, no cache: discovery runs every start.
        }
    }

    /** 1 when the store belongs to this build of Threads. */
    static int current() {
        return current ? 1 : 0;
    }

    static String get(String key) {
        SharedPreferences opened = store;
        return opened == null ? null : opened.getString(key, null);
    }

    static void put(String key, String value) {
        SharedPreferences opened = store;
        if (opened != null) {
            opened.edit().putString(key, value).apply();
        }
    }

    static String describe(Method method) {
        StringBuilder text = new StringBuilder(method.getDeclaringClass().getName())
                .append(SEPARATOR).append(method.getName()).append(SEPARATOR);
        Class<?>[] types = method.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            text.append(i == 0 ? "" : LIST).append(types[i].getName());
        }
        return text.toString();
    }

    /** The method an entry names, or null when it no longer resolves. */
    static Method method(String entry, ClassLoader classLoader) {
        if (entry == null) {
            return null;
        }
        try {
            String[] parts = entry.split("\\" + SEPARATOR, -1);
            Class<?> owner = Class.forName(parts[0], false, classLoader);
            String[] names = parts[2].isEmpty() ? new String[0] : parts[2].split(LIST);
            for (Method method : owner.getDeclaredMethods()) {
                if (method.getName().equals(parts[1]) && sameTypes(method, names)) {
                    return method;
                }
            }
        } catch (Throwable ignored) {
            // A stale entry resolves to nothing; discovery runs instead.
        }
        return null;
    }

    static Class<?> type(String entry, ClassLoader classLoader) {
        if (entry == null) {
            return null;
        }
        try {
            return Class.forName(entry, false, classLoader);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean sameTypes(Executable executable, String[] names) {
        Class<?>[] types = executable.getParameterTypes();
        if (types.length != names.length) {
            return false;
        }
        for (int i = 0; i < types.length; i++) {
            if (!types[i].getName().equals(names[i])) {
                return false;
            }
        }
        return true;
    }
}
