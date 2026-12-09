package my.github.MrxSiN.threadshideads.settings;

import android.content.Context;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;
import my.github.MrxSiN.threadshideads.core.ModuleRuntime;
import my.github.MrxSiN.threadshideads.core.ModuleStats;

/**
 * Suggested accounts in the feed and suggested threads under replies; the replies response hook
 * also runs the comment spam filter ({@link CommentFilter}). Every suggested-accounts
 * unit Threads puts in a feed list is one class built from its suggested-users model; the related
 * threads come in the replies response as a list of related-thread entries. The core decides
 * (OP_FEATURE_RULE); this class finds the places and removes what the core says to.
 */
public final class SuggestionHooks {

    private static final String SUGGESTED_UNIT = "suggested_unit";

    private static volatile Policy policy;
    private static volatile Class<?> unit;
    private static volatile boolean repliesHooked;

    private SuggestionHooks() {
    }

    /** At attach: the unit class a previous start found for this build of Threads. */
    public static void installFound(Policy current, Context context, ClassLoader classLoader) {
        FoundCache.init(context);
        Class<?> found = FoundCache.type(FoundCache.get(SUGGESTED_UNIT), classLoader);
        if (current.featureRule(BfAbi.FR_FOUND_CACHE, FoundCache.current(), found != null ? 1 : 0)) {
            use(current, found);
        }
        installRelatedThreads(current, classLoader);
    }

    /** The suggested-users model (its constructor names the server type) and the one unit built from it. */
    public static void installSuggestedUnit(Policy current, DexKitBridge bridge, ClassLoader classLoader) {
        if (unit != null) {
            return;
        }
        try {
            Set<String> models = new LinkedHashSet<>();
            for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .name("<init>")
                    .usingStrings(Collections.singletonList(current.featureString(BfAbi.FS_SUGGESTED_USERS_MODEL)),
                            StringMatchType.Equals, false)))) {
                models.add(data.getClassName());
            }
            List<Class<?>> units = new ArrayList<>();
            if (models.size() == 1) {
                for (ClassData data : bridge.findClass(FindClass.create().matcher(ClassMatcher.create()
                        .addMethod(MethodMatcher.create().name("<init>")
                                .paramTypes(models.iterator().next()))))) {
                    units.add(data.getInstance(classLoader));
                }
            }
            if (!current.featureRule(BfAbi.FR_SUGGESTED_UNIT, models.size(), units.size())) {
                ModuleLog.log("Suggested accounts unit not unique: models=" + models.size() + ", units=" + units.size());
                return;
            }
            use(current, units.get(0));
            FoundCache.put(SUGGESTED_UNIT, units.get(0).getName());
        } catch (Throwable throwable) {
            ModuleLog.log("Suggested accounts filter not installed: " + throwable);
        }
    }

    private static void use(Policy current, Class<?> found) {
        policy = current;
        unit = found;
        ModuleLog.log("Suggested accounts unit: " + found.getName());
    }

    /** Whether the core takes this feed item out as a suggested-accounts unit. */
    public static boolean suggested(Object item) {
        Class<?> type = unit;
        Policy current = policy;
        return type != null && current != null && item != null
                && current.featureRule(BfAbi.FR_HIDE_SUGGESTED,
                        FeatureSwitches.on(BfAbi.FEATURE_HIDE_SUGGESTED_ACCOUNTS) ? 1 : 0,
                        type.isInstance(item) ? 1 : 0);
    }

    /**
     * Takes suggested-accounts units out of the list arguments of a feed list call, in place, or
     * through a copy when the list can't change. Items are asked only while a unit class is known.
     */
    public static void dropSuggested(Object[] args, String where) {
        if (unit == null || !FeatureSwitches.on(BfAbi.FEATURE_HIDE_SUGGESTED_ACCOUNTS)) {
            return;
        }
        for (int i = 0; i < args.length; i++) {
            if (!(args[i] instanceof List)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) args[i];
            List<Object> kept = new ArrayList<>(list.size());
            for (Object item : list) {
                if (!suggested(item)) {
                    kept.add(item);
                }
            }
            int removed = list.size() - kept.size();
            if (removed == 0) {
                continue;
            }
            try {
                list.clear();
                list.addAll(kept);
            } catch (UnsupportedOperationException readOnly) {
                args[i] = kept;
            }
            FeatureSwitches.acted("suggested accounts removed");
            ModuleStats.recordModelRemoval(removed, "suggested accounts in argument " + i + " of " + where);
        }
    }

    /** Suggested threads: the replies response's lists that hold only related threads are emptied. */
    private static void installRelatedThreads(Policy current, ClassLoader classLoader) {
        if (repliesHooked) {
            return;
        }
        try {
            Class<?> response = Class.forName(current.featureString(BfAbi.FS_REPLIES_RESPONSE), false, classLoader);
            Class<?> related = Class.forName(current.featureString(BfAbi.FS_RELATED_THREAD), false, classLoader);
            List<Field> lists = new ArrayList<>();
            for (Field field : response.getDeclaredFields()) {
                if (List.class.isAssignableFrom(field.getType()) && !Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    lists.add(field);
                }
            }
            repliesHooked = true;
            for (Constructor<?> constructor : response.getDeclaredConstructors()) {
                ModuleRuntime.hook(constructor, constructor.toGenericString() + "#relatedThreads", chain -> {
                    Object answer = chain.proceed();
                    emptyRelated(current, chain.getThisObject(), lists, related);
                    CommentFilter.filter(current, chain.getThisObject(), lists);
                    return answer;
                });
            }
            ModuleLog.log("Suggested threads filter installed on " + response.getName() + ", lists " + lists.size());
        } catch (Throwable throwable) {
            ModuleLog.log("Suggested threads filter not installed: " + throwable);
        }
    }

    private static void emptyRelated(Policy current, Object response, List<Field> lists, Class<?> related)
            throws IllegalAccessException {
        int on = FeatureSwitches.on(BfAbi.FEATURE_HIDE_SUGGESTED_THREADS) ? 1 : 0;
        for (Field field : lists) {
            List<?> list = (List<?>) field.get(response);
            if (list == null || list.isEmpty()) {
                continue;
            }
            int onlyRelated = 1;
            for (Object entry : list) {
                if (!related.isInstance(entry)) {
                    onlyRelated = 0;
                    break;
                }
            }
            if (current.featureRule(BfAbi.FR_HIDE_RELATED, on, onlyRelated)) {
                field.set(response, new ArrayList<>());
                FeatureSwitches.acted("suggested threads removed");
                ModuleStats.recordModelRemoval(list.size(), "suggested threads under replies");
            }
        }
    }
}
