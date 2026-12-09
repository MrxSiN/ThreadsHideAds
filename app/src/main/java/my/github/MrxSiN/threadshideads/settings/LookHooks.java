package my.github.MrxSiN.threadshideads.settings;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.format.DateFormat;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindField;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.FieldMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.FieldData;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;
import my.github.MrxSiN.threadshideads.core.ModuleRuntime;

/**
 * Exact post times, the largest photo size, pure black dark mode and the ghost post row. Threads
 * 458 keeps no Compose source notes, so each place is found by its shape; the core judges what
 * discovery found (OP_FEATURE_RULE) and gives the markers and values (OP_FEATURE_STRING). What was
 * found is kept ({@link FoundCache}), so on the next start these go in at attach, before the first
 * frame reads the theme or formats a post.
 */
public final class LookHooks {

    private static final String EXACT_TIME = "exact_time";
    private static final String IMAGE_CHOOSER = "image_chooser";
    private static final String COLOR_SCHEME = "color_scheme";
    private static final String GHOST_TRAY = "ghost_tray";
    private static final String VIDEO_START = "video_start";

    /** A Compose color holds its ARGB in the high 32 bits; sRGB colors have zero low bits. */
    private static final int COLOR_SHIFT = 32;
    private static final int SCHEME_LEAST_COLORS = 20;

    private static final Set<String> INSTALLED = ConcurrentHashMap.newKeySet();

    private LookHooks() {
    }

    /** At attach: the hooks whose places a previous start found, for this build of Threads. */
    public static void installFound(Policy policy, Context context, ClassLoader classLoader) {
        FoundCache.init(context);
        Method formatter = FoundCache.method(FoundCache.get(EXACT_TIME), classLoader);
        if (cached(policy, formatter != null)) {
            hookExactTimes(formatter, EXACT_TIME);
        }
        Method chooser = FoundCache.method(FoundCache.get(IMAGE_CHOOSER), classLoader);
        if (cached(policy, chooser != null)) {
            hookImageQuality(policy, chooser, IMAGE_CHOOSER);
        }
        Class<?> scheme = FoundCache.type(FoundCache.get(COLOR_SCHEME), classLoader);
        if (cached(policy, scheme != null)) {
            hookPureBlack(policy, scheme, COLOR_SCHEME);
        }
        Method adder = FoundCache.method(FoundCache.get(GHOST_TRAY), classLoader);
        if (cached(policy, adder != null)) {
            hookGhostTray(policy, adder, GHOST_TRAY);
        }
        Method start = FoundCache.method(FoundCache.get(VIDEO_START), classLoader);
        Field name = start == null ? null : onlyStringField(start.getDeclaringClass());
        if (cached(policy, name != null)) {
            hookVideoStart(policy, start, name, VIDEO_START);
        }
    }

    /**
     * Video autoplay: a post video's player state starts through one (play, ...) method that hands
     * the player its source. Each state carries the name of the screen it plays on; with the switch
     * on, a start is held unless it is the full-screen viewer's, which a tap opens.
     */
    public static void installVideoStart(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        if (INSTALLED.contains(VIDEO_START)) {
            return;
        }
        try {
            List<Method> starts = new ArrayList<>();
            for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .paramTypes("boolean", "boolean")
                    .returnType("void")
                    .addInvoke(MethodMatcher.create().name(policy.featureString(BfAbi.FS_PLAYER_SOURCE)))))) {
                Method method = PrivacyHooks.resolve(data, classLoader);
                if (method != null) {
                    starts.add(method);
                }
            }
            Field name = starts.size() == 1 ? onlyStringField(starts.get(0).getDeclaringClass()) : null;
            if (!policy.featureRule(BfAbi.FR_VIDEO_START, starts.size(), name != null ? 1 : 0)) {
                ModuleLog.log("Video start not unique: " + starts.size() + ", name field " + (name != null));
                return;
            }
            hookVideoStart(policy, starts.get(0), name, VIDEO_START);
            FoundCache.put(VIDEO_START, FoundCache.describe(starts.get(0)));
        } catch (Throwable throwable) {
            ModuleLog.log("Video start hook not installed: " + throwable);
        }
    }

    private static void hookVideoStart(Policy policy, Method start, Field name, String key) {
        if (!INSTALLED.add(key)) {
            return;
        }
        final String viewer = policy.featureString(BfAbi.FS_MEDIA_VIEWER);
        ModuleRuntime.hook(start, start.toGenericString() + "#videoStart", chain -> {
            if (!FeatureSwitches.on(BfAbi.FEATURE_DISABLE_AUTOPLAY)) {
                return chain.proceed();
            }
            if (policy.featureRule(BfAbi.FR_HOLD_VIDEO, 1,
                    (Boolean) chain.getArgs().get(0) ? 1 : 0,
                    viewer.equals(name.get(chain.getThisObject())) ? 1 : 0)) {
                Object[] args = chain.getArgs().toArray();
                args[0] = false;
                FeatureSwitches.acted("video held");
                return chain.proceed(args);
            }
            return chain.proceed();
        });
        ModuleLog.log("Video start hook installed on " + start);
    }

    /** The one instance String field of a class, or null when it has none or several. */
    private static Field onlyStringField(Class<?> type) {
        Field found = null;
        for (Field field : type.getDeclaredFields()) {
            if (field.getType() == String.class && !Modifier.isStatic(field.getModifiers())) {
                if (found != null) {
                    return null;
                }
                found = field;
            }
        }
        if (found != null) {
            found.setAccessible(true);
        }
        return found;
    }

    private static boolean cached(Policy policy, boolean resolved) {
        return policy.featureRule(BfAbi.FR_FOUND_CACHE, FoundCache.current(), resolved ? 1 : 0);
    }

    /** The post header's time: a static (Context, seconds) formatter that builds a Date. */
    public static void installExactTimes(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        if (INSTALLED.contains(EXACT_TIME)) {
            return;
        }
        try {
            List<Method> formatters = new ArrayList<>();
            for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .paramTypes(Context.class.getName(), "double")
                    .returnType(String.class.getName())
                    .addInvoke(policy.featureString(BfAbi.FS_DATE_FROM_MILLIS))))) {
                Method method = PrivacyHooks.resolve(data, classLoader);
                if (method != null) {
                    formatters.add(method);
                }
            }
            if (!policy.featureRule(BfAbi.FR_EXACT_TIME, formatters.size(),
                    formatters.size() == 1 && Modifier.isStatic(formatters.get(0).getModifiers()) ? 1 : 0)) {
                ModuleLog.log("Post time formatter not unique: " + formatters.size());
                return;
            }
            hookExactTimes(formatters.get(0), EXACT_TIME);
            FoundCache.put(EXACT_TIME, FoundCache.describe(formatters.get(0)));
        } catch (Throwable throwable) {
            ModuleLog.log("Exact post time hook not installed: " + throwable);
        }
    }

    private static void hookExactTimes(Method formatter, String key) {
        if (!INSTALLED.add(key)) {
            return;
        }
        ModuleRuntime.hook(formatter, formatter.toGenericString() + "#exactTime", chain -> {
            if (!FeatureSwitches.on(BfAbi.FEATURE_EXACT_TIMESTAMPS)) {
                return chain.proceed();
            }
            Context context = (Context) chain.getArgs().get(0);
            Date date = new Date((long) ((Double) chain.getArgs().get(1) * 1000));
            FeatureSwitches.acted("exact post time");
            return DateFormat.getMediumDateFormat(context).format(date) + " "
                    + DateFormat.getTimeFormat(context).format(date);
        });
        ModuleLog.log("Exact post time hook installed on " + formatter);
    }

    /** The photo chooser: static (shape, sizes, width) answering an ImageUrl; aiming past every photo picks the widest. */
    public static void installImageQuality(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        if (INSTALLED.contains(IMAGE_CHOOSER)) {
            return;
        }
        try {
            List<Method> choosers = new ArrayList<>();
            for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .paramTypes(Integer.class.getName(), List.class.getName(), "int")
                    .returnType(policy.featureString(BfAbi.FS_IMAGE_URL))))) {
                Method method = PrivacyHooks.resolve(data, classLoader);
                if (method != null) {
                    choosers.add(method);
                }
            }
            if (!policy.featureRule(BfAbi.FR_IMAGE_CHOOSER, choosers.size(),
                    choosers.size() == 1 && Modifier.isStatic(choosers.get(0).getModifiers()) ? 1 : 0)) {
                ModuleLog.log("Photo chooser not unique: " + choosers.size());
                return;
            }
            hookImageQuality(policy, choosers.get(0), IMAGE_CHOOSER);
            FoundCache.put(IMAGE_CHOOSER, FoundCache.describe(choosers.get(0)));
        } catch (Throwable throwable) {
            ModuleLog.log("Photo size hook not installed: " + throwable);
        }
    }

    private static void hookImageQuality(Policy policy, Method chooser, String key) {
        if (!INSTALLED.add(key)) {
            return;
        }
        final int width = Integer.parseInt(policy.featureString(BfAbi.FS_IMAGE_TARGET_WIDTH));
        ModuleRuntime.hook(chooser, chooser.toGenericString() + "#imageQuality", chain -> {
            if (!FeatureSwitches.on(BfAbi.FEATURE_MAX_IMAGE_QUALITY)) {
                return chain.proceed();
            }
            if ((Integer) chain.getArgs().get(2) >= width) {
                return chain.proceed();
            }
            Object[] args = chain.getArgs().toArray();
            args[2] = width;
            FeatureSwitches.acted("largest photo size picked");
            return chain.proceed(args);
        });
        ModuleLog.log("Photo size hook installed on " + chooser);
    }

    /**
     * The color scheme: one class whose constructor takes only colors, 20 or more. After each scheme is
     * built, and on the ones already kept in static fields, a dark scheme's #101010 becomes black.
     */
    public static void installPureBlack(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        if (INSTALLED.contains(COLOR_SCHEME)) {
            return;
        }
        try {
            List<Class<?>> schemes = new ArrayList<>();
            for (ClassData data : bridge.findClass(FindClass.create().matcher(ClassMatcher.create()
                    .addMethod(MethodMatcher.create().name("<init>").paramCount(SCHEME_LEAST_COLORS, 255))))) {
                Class<?> type = data.getInstance(classLoader);
                if (colorConstructor(type) != null) {
                    schemes.add(type);
                }
            }
            if (!policy.featureRule(BfAbi.FR_PURE_BLACK_SCHEME, schemes.size())) {
                ModuleLog.log("Color scheme not unique: " + schemes.size());
                return;
            }
            Class<?> scheme = schemes.get(0);
            List<Field> colors = hookPureBlack(policy, scheme, COLOR_SCHEME);
            FoundCache.put(COLOR_SCHEME, scheme.getName());
            // This start built its schemes before the hook; the ones kept in static fields change in place.
            for (FieldData data : bridge.findField(FindField.create().matcher(FieldMatcher.create()
                    .type(scheme.getName()).modifiers(Modifier.STATIC)))) {
                Field field = data.getFieldInstance(classLoader);
                field.setAccessible(true);
                blacken(policy, field.get(null), colors);
            }
        } catch (Throwable throwable) {
            ModuleLog.log("Pure black hook not installed: " + throwable);
        }
    }

    private static List<Field> hookPureBlack(Policy policy, Class<?> scheme, String key) {
        List<Field> colors = new ArrayList<>();
        for (Field field : scheme.getDeclaredFields()) {
            if (field.getType() == long.class && !Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                colors.add(field);
            }
        }
        Constructor<?> constructor = colorConstructor(scheme);
        if (constructor == null || !INSTALLED.add(key)) {
            return colors;
        }
        ModuleRuntime.hook(constructor, constructor.toGenericString() + "#pureBlack", chain -> {
            Object answer = chain.proceed();
            blacken(policy, chain.getThisObject(), colors);
            return answer;
        });
        ModuleLog.log("Pure black hook installed on " + scheme.getName());
        return colors;
    }

    /**
     * The window behind Threads' screens: the feed draws on it, and its night color is the same
     * #101010. Set as each activity is created, before the first frame.
     */
    public static void installPureBlackWindow(Policy policy) {
        try {
            final int black = (int) Long.parseLong(policy.featureString(BfAbi.FS_PURE_BLACK), 16);
            Method create = Activity.class.getDeclaredMethod("onCreate", Bundle.class);
            ModuleRuntime.hook(create, create.toGenericString() + "#pureBlack", chain -> {
                Object answer = chain.proceed();
                Activity activity = (Activity) chain.getThisObject();
                int night = (activity.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES ? 1 : 0;
                if (policy.featureRule(BfAbi.FR_PURE_BLACK_COLOR,
                        FeatureSwitches.on(BfAbi.FEATURE_PURE_BLACK) ? 1 : 0, 1, night)) {
                    activity.getWindow().setBackgroundDrawable(new ColorDrawable(black));
                    FeatureSwitches.acted("window made black");
                }
                return answer;
            });
        } catch (Throwable throwable) {
            ModuleLog.log("Pure black window not installed: " + throwable);
        }
    }

    /** The feed's ghost post row: the one call that adds a feed item under its key; the row is left out. */
    public static void installGhostTray(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        if (INSTALLED.contains(GHOST_TRAY)) {
            return;
        }
        try {
            String key = policy.featureString(BfAbi.FS_GHOST_TRAY_KEY);
            List<MethodData> holders = bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .usingStrings(Collections.singletonList(key), StringMatchType.Equals, false)
                    .returnType(Object.class.getName())));
            Map<String, Method> adders = new LinkedHashMap<>();
            for (MethodData holder : holders) {
                for (MethodData invoked : holder.getInvokes()) {
                    if (invoked.getParamTypeNames().equals(Arrays.asList(Object.class.getName(),
                            String.class.getName(), String.class.getName(), "kotlin.jvm.functions.Function3"))
                            && "void".equals(invoked.getReturnTypeName())) {
                        Method method = PrivacyHooks.resolve(invoked, classLoader);
                        if (method != null) {
                            adders.put(method.toGenericString(), method);
                        }
                    }
                }
            }
            if (!policy.featureRule(BfAbi.FR_GHOST_TRAY, holders.size(), adders.size())) {
                ModuleLog.log("Ghost post row not unique: holders=" + holders.size() + ", adders=" + adders.size());
                return;
            }
            Method adder = adders.values().iterator().next();
            hookGhostTray(policy, adder, GHOST_TRAY);
            FoundCache.put(GHOST_TRAY, FoundCache.describe(adder));
        } catch (Throwable throwable) {
            ModuleLog.log("Ghost post row hook not installed: " + throwable);
        }
    }

    private static void hookGhostTray(Policy policy, Method adder, String installKey) {
        if (!INSTALLED.add(installKey)) {
            return;
        }
        final String key = policy.featureString(BfAbi.FS_GHOST_TRAY_KEY);
        ModuleRuntime.hook(adder, adder.toGenericString() + "#ghostTray", chain -> {
            if (key.equals(chain.getArgs().get(0)) && FeatureSwitches.on(BfAbi.FEATURE_HIDE_GHOST_BUBBLES)) {
                FeatureSwitches.acted("ghost post row left out");
                return null;
            }
            return chain.proceed();
        });
        ModuleLog.log("Ghost post row hook installed on " + adder);
    }

    private static Constructor<?> colorConstructor(Class<?> type) {
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            Class<?>[] types = constructor.getParameterTypes();
            boolean colors = types.length >= SCHEME_LEAST_COLORS;
            for (Class<?> parameter : types) {
                colors &= parameter == long.class;
            }
            if (colors) {
                return constructor;
            }
        }
        return null;
    }

    /**
     * A dark scheme's #101010 colors become black: a scheme is dark when most of its opaque colors are.
     * The core is asked once per scheme, for a color that is the dark background; the colors that are
     * not answer no without asking.
     */
    private static void blacken(Policy policy, Object scheme, List<Field> colors) throws IllegalAccessException {
        if (scheme == null || !FeatureSwitches.on(BfAbi.FEATURE_PURE_BLACK)) {
            return;
        }
        long dark = darkColor;
        long black = blackColor;
        if (dark == 0) {
            dark = darkColor = Long.parseLong(policy.featureString(BfAbi.FS_DARK_BACKGROUND), 16) << COLOR_SHIFT;
            black = blackColor = Long.parseLong(policy.featureString(BfAbi.FS_PURE_BLACK), 16) << COLOR_SHIFT;
        }
        int darker = 0;
        int lighter = 0;
        boolean hasDark = false;
        for (Field field : colors) {
            long color = field.getLong(scheme);
            hasDark |= color == dark;
            long argb = color >>> COLOR_SHIFT;
            if ((argb >>> 24) == 0xff) {
                int sum = (int) ((argb >> 16) & 0xff) + (int) ((argb >> 8) & 0xff) + (int) (argb & 0xff);
                if (sum < 3 * 128) {
                    darker++;
                } else {
                    lighter++;
                }
            }
        }
        if (!hasDark || !policy.featureRule(BfAbi.FR_PURE_BLACK_COLOR, 1, 1, darker > lighter ? 1 : 0)) {
            return;
        }
        for (Field field : colors) {
            if (field.getLong(scheme) == dark) {
                field.setLong(scheme, black);
            }
        }
        FeatureSwitches.acted("dark background made black");
    }

    /** The dark background and pure black as scheme colors; 0 until the first scheme is seen. */
    private static volatile long darkColor;
    private static volatile long blackColor;
}
