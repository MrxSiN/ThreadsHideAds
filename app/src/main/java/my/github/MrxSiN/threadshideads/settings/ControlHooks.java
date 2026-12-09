package my.github.MrxSiN.threadshideads.settings;

import android.app.Activity;
import android.os.Build;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.UsingFieldData;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;
import my.github.MrxSiN.threadshideads.core.ModuleRuntime;

/**
 * Screenshot detection and swipe to Search. Names and markers come from the core (OP_FEATURE_STRING), which also
 * judges what discovery found (OP_FEATURE_RULE). Each hook asks its switch on
 * every call.
 */
public final class ControlHooks {

    private ControlHooks() {
    }

    /** Android 14's screenshot callback; needs no discovery. */
    public static void installScreenCaptureCallback() {
        if (Build.VERSION.SDK_INT < 34) {
            return;
        }
        try {
            Method register = Activity.class.getMethod("registerScreenCaptureCallback",
                    Executor.class, Activity.ScreenCaptureCallback.class);
            ModuleRuntime.hook(register, register.toGenericString() + "#screenshot", chain ->
                    skip(BfAbi.FEATURE_SCREENSHOT_DETECTION, "screen capture callback not registered") ? null
                            : chain.proceed());
        } catch (Throwable throwable) {
            ModuleLog.log("Screen capture callback hook not installed: " + throwable);
        }
    }

    /** The photo library observer and the screenshot folder report. */
    public static void installScreenshots(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        try {
            Member[] kept = FoundCache.members(policy, FOUND_SCREENSHOTS, classLoader);
            if (kept != null) {
                hookScreenshots((Method) kept[0], (Method) kept[1]);
                return;
            }
            List<Method> observers = voids(bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .name("onChange")
                    .usingStrings(Collections.singletonList(policy.featureString(BfAbi.FS_SCREENSHOT_QUERY)),
                            StringMatchType.Equals, false))), classLoader);
            List<Method> reports = voids(bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .usingStrings(Arrays.asList(policy.featureString(BfAbi.FS_SCREENSHOT_REPORT),
                            policy.featureString(BfAbi.FS_SCREENSHOT_PARSE_FAIL)), StringMatchType.Equals, false))),
                    classLoader);
            if (!policy.featureRule(BfAbi.FR_SCREENSHOT, observers.size(), reports.size())) {
                ModuleLog.log("Screenshot watchers not unique: observers=" + observers.size()
                        + ", reports=" + reports.size());
                return;
            }
            hookScreenshots(observers.get(0), reports.get(0));
            FoundCache.put(FOUND_SCREENSHOTS, FoundCache.describe(observers.get(0), reports.get(0)));
        } catch (Throwable throwable) {
            ModuleLog.log("Screenshot detection hooks not installed: " + throwable);
        }
    }

    private static final String FOUND_SCREENSHOTS = "screenshots";
    private static final String FOUND_SWIPE = "swipe_search";

    private static void hookScreenshots(Method observer, Method report) {
        for (Method method : new Method[] {observer, report}) {
            ModuleRuntime.hook(method, method.toGenericString() + "#screenshot", chain ->
                    skip(BfAbi.FEATURE_SCREENSHOT_DETECTION, "screenshot watcher skipped") ? null
                            : chain.proceed());
        }
        ModuleLog.log("Screenshot detection hooks installed");
    }

    /** The home pager adds its Search page only when a boolean of its state is set; that flag is cleared. */
    public static void installSwipeSearch(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        try {
            Member[] kept = FoundCache.members(policy, FOUND_SWIPE, classLoader);
            if (kept != null) {
                hookSwipeSearch((Field) kept[0]);
                return;
            }
            String feed = policy.featureString(BfAbi.FS_PAGE_FEED);
            String search = policy.featureString(BfAbi.FS_PAGE_SEARCH);
            List<Class<?>> pages = new ArrayList<>();
            for (ClassData data : bridge.findClass(FindClass.create().matcher(ClassMatcher.create()
                    .superClass(Enum.class.getName(), StringMatchType.Equals, false)
                    .usingStrings(Arrays.asList(feed, search), StringMatchType.Equals, false)))) {
                pages.add(data.getInstance(classLoader));
            }
            Map<String, Field> flags = new LinkedHashMap<>();
            int sited = 0;
            for (Class<?> page : pages) {
                Field searchPage = constant(page, search);
                if (searchPage == null) {
                    continue;
                }
                int before = flags.size();
                for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                        .addUsingField(descriptor(searchPage))))) {
                    Field flag = readBefore(data, searchPage, classLoader);
                    if (flag != null) {
                        flags.put(flag.getDeclaringClass().getName() + "." + flag.getName(), flag);
                    }
                }
                if (flags.size() > before) {
                    sited++;
                }
            }
            Field flag = flags.size() == 1 ? flags.values().iterator().next() : null;
            if (!policy.featureRule(BfAbi.FR_SWIPE_SEARCH, sited, flags.size(),
                    flag != null && flag.getDeclaringClass().getDeclaredConstructors().length > 0 ? 1 : 0)) {
                ModuleLog.log("Swipe to Search flag not unique: pages=" + pages.size() + ", with a site=" + sited
                        + ", flags=" + flags.size());
                return;
            }
            flag.setAccessible(true);
            hookSwipeSearch(flag);
            FoundCache.put(FOUND_SWIPE, FoundCache.describe(new Member[] {flag}));
        } catch (Throwable throwable) {
            ModuleLog.log("Swipe to Search hook not installed: " + throwable);
        }
    }

    private static void hookSwipeSearch(Field flag) {
        for (Constructor<?> constructor : flag.getDeclaringClass().getDeclaredConstructors()) {
            ModuleRuntime.hook(constructor, constructor.toGenericString() + "#swipeSearch", chain -> {
                Object result = chain.proceed();
                if (FeatureSwitches.on(BfAbi.FEATURE_DISABLE_SWIPE_SEARCH) && flag.getBoolean(chain.getThisObject())) {
                    flag.setBoolean(chain.getThisObject(), false);
                    FeatureSwitches.acted("swipe to Search turned off");
                }
                return result;
            });
        }
        ModuleLog.log("Swipe to Search hook installed on " + flag);
    }

    private static boolean skip(int feature, String what) {
        if (!FeatureSwitches.on(feature)) {
            return false;
        }
        FeatureSwitches.acted(what);
        return true;
    }

    private static List<Method> voids(List<MethodData> found, ClassLoader classLoader) {
        List<Method> methods = new ArrayList<>();
        for (MethodData data : found) {
            Method method = PrivacyHooks.resolve(data, classLoader);
            if (method != null && method.getReturnType() == void.class) {
                methods.add(method);
            }
        }
        return methods;
    }

    private static Field constant(Class<?> type, String name) {
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == type) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(null);
                    if (value instanceof Enum && ((Enum<?>) value).name().equals(name)) {
                        return field;
                    }
                } catch (Throwable ignored) {
                    // not readable, not the constant
                }
            }
        }
        return null;
    }

    private static String descriptor(Field field) {
        return "L" + field.getDeclaringClass().getName().replace('.', '/') + ";->" + field.getName()
                + ":L" + field.getType().getName().replace('.', '/') + ";";
    }

    /** The instance boolean field the method reads right before it reads {@code page}. */
    private static Field readBefore(MethodData method, Field page, ClassLoader classLoader) {
        List<UsingFieldData> using = method.getUsingFields();
        for (int i = 1; i < using.size(); i++) {
            UsingFieldData at = using.get(i);
            UsingFieldData before = using.get(i - 1);
            if (!at.getUsingType().isRead() || !before.getUsingType().isRead()
                    || !page.getName().equals(at.getField().getName())
                    || !page.getDeclaringClass().getName().equals(at.getField().getDeclaredClassName())
                    || !"boolean".equals(before.getField().getTypeName())) {
                continue;
            }
            try {
                Field flag = before.getField().getFieldInstance(classLoader);
                if (!Modifier.isStatic(flag.getModifiers())) {
                    return flag;
                }
            } catch (Throwable ignored) {
                // a field this loader can't see is not the flag
            }
        }
        return null;
    }
}
