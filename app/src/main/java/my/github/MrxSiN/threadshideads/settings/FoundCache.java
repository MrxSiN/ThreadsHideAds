package my.github.MrxSiN.threadshideads.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;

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

    private static final String MEMBERS = ";";
    private static final String FIELD = "F";
    private static final String CONSTRUCTOR = "C";
    private static final String METHOD = "M";

    /** Methods, constructors and fields as one entry, in order. */
    static String describe(Member... members) {
        StringBuilder text = new StringBuilder();
        for (Member member : members) {
            if (text.length() > 0) {
                text.append(MEMBERS);
            }
            String kind = member instanceof Field ? FIELD : member instanceof Constructor ? CONSTRUCTOR : METHOD;
            text.append(kind).append(SEPARATOR).append(member.getDeclaringClass().getName())
                    .append(SEPARATOR).append(member.getName()).append(SEPARATOR);
            if (member instanceof Executable) {
                Class<?>[] types = ((Executable) member).getParameterTypes();
                for (int i = 0; i < types.length; i++) {
                    text.append(i == 0 ? "" : LIST).append(types[i].getName());
                }
            }
        }
        return text.toString();
    }

    /**
     * The members kept under {@code key} for this build of Threads, accessible, when every one still
     * resolves and the core takes them (FR_FOUND_CACHE); null otherwise, and discovery runs.
     */
    static Member[] members(Policy policy, String key, ClassLoader classLoader) {
        String entry = get(key);
        Member[] members = entry == null ? null : resolveAll(entry, classLoader);
        return policy.featureRule(BfAbi.FR_FOUND_CACHE, current(), members != null ? 1 : 0) ? members : null;
    }

    private static Member[] resolveAll(String entry, ClassLoader classLoader) {
        try {
            String[] parts = entry.split(MEMBERS);
            Member[] members = new Member[parts.length];
            for (int i = 0; i < parts.length; i++) {
                String[] p = parts[i].split("\\" + SEPARATOR, -1);
                Class<?> owner = Class.forName(p[1], false, classLoader);
                String[] names = p[3].isEmpty() ? new String[0] : p[3].split(LIST);
                if (FIELD.equals(p[0])) {
                    members[i] = owner.getDeclaredField(p[2]);
                } else if (CONSTRUCTOR.equals(p[0])) {
                    for (Constructor<?> constructor : owner.getDeclaredConstructors()) {
                        if (sameTypes(constructor, names)) {
                            members[i] = constructor;
                        }
                    }
                } else {
                    for (Method method : owner.getDeclaredMethods()) {
                        if (method.getName().equals(p[2]) && sameTypes(method, names)) {
                            members[i] = method;
                        }
                    }
                }
                if (members[i] == null) {
                    return null;
                }
                ((AccessibleObject) members[i]).setAccessible(true);
            }
            return members;
        } catch (Throwable ignored) {
            // A stale entry resolves to nothing; discovery runs instead.
            return null;
        }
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
