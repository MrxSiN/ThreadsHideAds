package my.github.MrxSiN.threadshideads.settings;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;
import my.github.MrxSiN.threadshideads.core.ModuleRuntime;

/**
 * "Remove advertising ID" and "Disable analytics". The names, markers and
 * addresses come from the core (OP_FEATURE_STRING), which also judges every
 * shape (OP_AD_ID_RESULT, OP_ANALYTICS_*). Each hook asks its switch on every
 * call, so a change on the settings page applies to the next read or upload.
 */
public final class PrivacyHooks {

    private PrivacyHooks() {
    }

    /** Google's advertising ID result keeps its class name; its two fields are found by type. */
    public static void installAdId(Policy policy, ClassLoader classLoader) {
        try {
            Class<?> info = Class.forName(policy.featureString(BfAbi.FS_AD_ID_RESULT_CLASS), false, classLoader);
            if (!policy.adIdResult(info)) {
                ModuleLog.log("Advertising ID result has an unknown shape; not changed");
                return;
            }
            Field id = null;
            Field limited = null;
            for (Field field : info.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    if (field.getType() == String.class) {
                        id = field;
                    } else if (field.getType() == boolean.class) {
                        limited = field;
                    }
                }
            }
            id.setAccessible(true);
            limited.setAccessible(true);
            final Field idField = id;
            final Field limitedField = limited;
            final String zero = policy.featureString(BfAbi.FS_ZERO_AD_ID);
            for (Constructor<?> constructor : info.getDeclaredConstructors()) {
                ModuleRuntime.hook(constructor, constructor.toGenericString() + "#adId", chain -> {
                    Object result = chain.proceed();
                    if (FeatureSwitches.on(BfAbi.FEATURE_REMOVE_AD_ID)) {
                        Object self = chain.getThisObject();
                        idField.set(self, zero);
                        limitedField.setBoolean(self, true);
                    }
                    return result;
                });
            }
            ModuleLog.log("Advertising ID filter installed on " + info.getName());
        } catch (Throwable throwable) {
            ModuleLog.log("Advertising ID filter not installed: " + throwable);
        }
    }

    /** The Pigeon address builder and every getter that answers the default analytics address. */
    public static void installAnalytics(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        final String closed = policy.featureString(BfAbi.FS_CLOSED_ADDRESS);
        final String fallback = policy.featureString(BfAbi.FS_DEFAULT_ANALYTICS_ADDRESS);
        int hooked = 0;
        try {
            List<Method> builders = new ArrayList<>();
            for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .usingStrings(Arrays.asList(policy.featureString(BfAbi.FS_PIGEON_BATCH_MARKER),
                            policy.featureString(BfAbi.FS_PIGEON_EVENTS_MARKER)), StringMatchType.Equals, false)))) {
                Method method = resolve(data, classLoader);
                if (method != null && policy.analyticsBuilder(method)) {
                    builders.add(method);
                }
            }
            if (policy.analyticsDecision(builders.size())) {
                Method builder = builders.get(0);
                ModuleRuntime.hook(builder, builder.toGenericString() + "#analytics", chain -> {
                    Object address = chain.proceed();
                    return FeatureSwitches.on(BfAbi.FEATURE_DISABLE_ANALYTICS) ? closed : address;
                });
                hooked++;
            } else {
                ModuleLog.log("Analytics address builder not unique: " + builders.size());
            }
            for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .usingStrings(Collections.singletonList(fallback), StringMatchType.Equals, false)))) {
                Method method = resolve(data, classLoader);
                if (method == null || !policy.analyticsDefault(method)) {
                    continue;
                }
                ModuleRuntime.hook(method, method.toGenericString() + "#analyticsDefault", chain -> {
                    Object address = chain.proceed();
                    return fallback.equals(address) && FeatureSwitches.on(BfAbi.FEATURE_DISABLE_ANALYTICS)
                            ? closed : address;
                });
                hooked++;
            }
        } catch (Throwable throwable) {
            ModuleLog.log("Analytics filter discovery failed: " + throwable);
        }
        ModuleLog.log("Analytics address hooks installed: " + hooked);
    }

    private static Method resolve(MethodData data, ClassLoader classLoader) {
        try {
            return data.isMethod() ? data.getMethodInstance(classLoader) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
