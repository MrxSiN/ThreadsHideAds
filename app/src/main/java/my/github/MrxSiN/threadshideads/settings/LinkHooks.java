package my.github.MrxSiN.threadshideads.settings;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.UsingFieldData;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;
import my.github.MrxSiN.threadshideads.core.ModuleRuntime;

/**
 * "Remove link tracking" and "Open links externally". The host lists, keys and
 * markers come from the core (OP_FEATURE_STRING); the core decides every
 * shape and every link (OP_FEATURE_RULE). This class only parses links and
 * carries out the answer.
 */
public final class LinkHooks {

    private LinkHooks() {
    }

    /** Threads' browser launcher: a static method taking its own launcher, which holds the context and the link. */
    public static void installLauncher(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        try {
            Member[] kept = FoundCache.members(policy, FOUND_LAUNCHER, classLoader);
            if (kept != null) {
                hookLauncher(policy, (Method) kept[0], (Field) kept[1], (Field) kept[2]);
                return;
            }
            List<MethodData> found = bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .usingStrings(Collections.singletonList(policy.featureString(BfAbi.FS_BROWSER_LAUNCHER_LOG)),
                            StringMatchType.Equals, false)));
            Method launcher = found.size() == 1 ? PrivacyHooks.resolve(found.get(0), classLoader) : null;
            Class<?> owner = launcher == null ? null : launcher.getDeclaringClass();
            Field context = null;
            int contexts = 0;
            if (owner != null) {
                for (Field field : owner.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers()) && Context.class.isAssignableFrom(field.getType())) {
                        context = field;
                        contexts++;
                    }
                }
            }
            Field link = owner == null ? null : firstRead(found.get(0), owner, String.class, classLoader);
            boolean shape = launcher != null && policy.featureRule(BfAbi.FR_LINK_LAUNCHER,
                    Modifier.isStatic(launcher.getModifiers()) ? 1 : 0,
                    launcher.getParameterTypes().length > 0 && launcher.getParameterTypes()[0] == owner ? 1 : 0,
                    contexts,
                    link != null ? 1 : 0);
            if (!shape) {
                ModuleLog.log("Browser launcher not found or unknown shape: " + found.size());
                return;
            }
            context.setAccessible(true);
            link.setAccessible(true);
            hookLauncher(policy, launcher, context, link);
            FoundCache.put(FOUND_LAUNCHER, FoundCache.describe(launcher, context, link));
        } catch (Throwable throwable) {
            ModuleLog.log("Browser launcher hook not installed: " + throwable);
        }
    }

    private static final String FOUND_LAUNCHER = "browser_launcher";
    private static final String FOUND_POST_LINK = "post_link_parser";

    private static void hookLauncher(Policy policy, Method launcher, Field contextField, Field linkField) {
        final Cleaner cleaner = new Cleaner(policy);
        ModuleRuntime.hook(launcher, launcher.toGenericString() + "#links", chain -> {
            Object self = chain.getArgs().get(0);
            if (self != null) {
                String url = (String) linkField.get(self);
                String cleaned = cleaner.clean(url);
                if (cleaned != null && !cleaned.equals(url)) {
                    linkField.set(self, cleaned);
                    FeatureSwitches.acted("tapped link cleaned");
                }
                if (cleaner.outside(cleaned) && open((Context) contextField.get(self), cleaned)) {
                    FeatureSwitches.acted("link opened in the browser");
                    return null;
                }
            }
            return chain.proceed();
        });
        ModuleLog.log("Link hooks installed on the browser launcher: " + launcher);
    }

    /** The parser of the server's post link: its answer's link fields lose their tracking keys. */
    public static void installPostLinks(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        try {
            Member[] kept = FoundCache.members(policy, FOUND_POST_LINK, classLoader);
            if (kept != null) {
                hookPostLinks(policy, (Method) kept[0]);
                return;
            }
            List<Method> parsers = new ArrayList<>();
            for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .name(policy.featureString(BfAbi.FS_POST_LINK_PARSER))
                    .usingStrings(Arrays.asList(policy.featureString(BfAbi.FS_POST_LINK_TYPE),
                            policy.featureString(BfAbi.FS_POST_LINK_FIELD)), StringMatchType.Equals, false)))) {
                Method method = PrivacyHooks.resolve(data, classLoader);
                if (method != null) {
                    parsers.add(method);
                }
            }
            if (!policy.featureRule(BfAbi.FR_POST_LINK_PARSER, parsers.size(),
                    parsers.size() == 1 && parsers.get(0).getReturnType() == Object.class ? 1 : 0)) {
                ModuleLog.log("Post link parser not unique: " + parsers.size());
                return;
            }
            hookPostLinks(policy, parsers.get(0));
            FoundCache.put(FOUND_POST_LINK, FoundCache.describe(new Member[] {parsers.get(0)}));
        } catch (Throwable throwable) {
            ModuleLog.log("Post link cleaner not installed: " + throwable);
        }
    }

    private static void hookPostLinks(Policy policy, Method parser) {
        final Cleaner cleaner = new Cleaner(policy);
        ModuleRuntime.hook(parser, parser.toGenericString() + "#postLink", chain -> {
            Object answer = chain.proceed();
            if (answer != null && FeatureSwitches.on(BfAbi.FEATURE_REMOVE_LINK_TRACKING)) {
                for (Field field : stringFields(answer.getClass())) {
                    String url = (String) field.get(answer);
                    String cleaned = cleaner.clean(url);
                    if (cleaned != null && !cleaned.equals(url)) {
                        field.set(answer, cleaned);
                        FeatureSwitches.acted("shared post link cleaned");
                    }
                }
            }
            return answer;
        });
        ModuleLog.log("Post link cleaner installed: " + parser);
    }

    private static final java.util.Map<Class<?>, Field[]> STRING_FIELDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The instance String fields of a parsed link's class, accessible; looked up once per class. */
    private static Field[] stringFields(Class<?> type) {
        Field[] fields = STRING_FIELDS.get(type);
        if (fields == null) {
            List<Field> found = new ArrayList<>();
            for (Field field : type.getDeclaredFields()) {
                if (field.getType() == String.class && !Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    found.add(field);
                }
            }
            fields = found.toArray(new Field[0]);
            STRING_FIELDS.put(type, fields);
        }
        return fields;
    }

    /** The first field of {@code owner} typed {@code type} that the method reads, in code order. */
    static Field firstRead(MethodData method, Class<?> owner, Class<?> type, ClassLoader classLoader) {
        for (UsingFieldData using : method.getUsingFields()) {
            if (!using.getUsingType().isRead() || !owner.getName().equals(using.getField().getDeclaredClassName())) {
                continue;
            }
            try {
                Field field = using.getField().getFieldInstance(classLoader);
                if (field.getType() == type && !Modifier.isStatic(field.getModifiers())) {
                    return field;
                }
            } catch (Throwable ignored) {
                // a field this loader can't see is not the one
            }
        }
        return null;
    }

    private static boolean open(Context context, String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
            return true;
        } catch (Throwable throwable) {
            ModuleLog.log("Link left to Threads, no app opened it: " + throwable);
            return false;
        }
    }

    /** Parses links with java.net and asks the core about each part. */
    static final class Cleaner {
        private final Policy policy;
        private final List<String> redirectHosts;
        private final String redirectParam;
        private final List<String> always;
        private final List<String> meta;
        private final List<String> metaHosts;

        Cleaner(Policy policy) {
            this.policy = policy;
            redirectHosts = words(policy.featureString(BfAbi.FS_LINK_REDIRECT_HOSTS));
            redirectParam = policy.featureString(BfAbi.FS_LINK_REDIRECT_PARAM);
            always = words(policy.featureString(BfAbi.FS_TRACKING_ALWAYS));
            meta = words(policy.featureString(BfAbi.FS_TRACKING_META));
            metaHosts = words(policy.featureString(BfAbi.FS_META_HOSTS));
        }

        /** The link without its redirect wrapper and tracking keys, when the switch is on. */
        String clean(String url) {
            return url == null || !FeatureSwitches.on(BfAbi.FEATURE_REMOVE_LINK_TRACKING) ? url : strip(url);
        }

        /** The link without its redirect wrapper and tracking keys. */
        String strip(String url) {
            try {
                URI uri = new URI(url);
                String host = lower(uri.getHost());
                if (policy.featureRule(BfAbi.FR_LINK_UNWRAP, 1, redirectHosts.contains(host) ? 1 : 0)) {
                    String target = parameter(uri.getRawQuery(), redirectParam);
                    if (target != null && http(target)) {
                        url = target;
                        uri = new URI(url);
                        host = lower(uri.getHost());
                    }
                }
                String query = uri.getRawQuery();
                if (query == null) {
                    return url;
                }
                int metaHost = onMetaHost(host) ? 1 : 0;
                StringBuilder kept = new StringBuilder();
                for (String pair : query.split("&", -1)) {
                    String key = decode(pair.indexOf('=') < 0 ? pair : pair.substring(0, pair.indexOf('=')));
                    boolean drop = policy.featureRule(BfAbi.FR_DROP_ALWAYS, always.contains(key) ? 1 : 0)
                            || policy.featureRule(BfAbi.FR_DROP_ON_META, meta.contains(key) ? 1 : 0, metaHost);
                    if (!drop) {
                        kept.append(kept.length() == 0 ? "" : "&").append(pair);
                    }
                }
                int start = url.indexOf('?');
                int fragment = url.indexOf('#', start);
                return url.substring(0, kept.length() == 0 ? start : start + 1) + kept
                        + (fragment < 0 ? "" : url.substring(fragment));
            } catch (Throwable throwable) {
                return url;
            }
        }

        /** Whether the link should open in the phone's browser instead of inside Threads. */
        boolean outside(String url) {
            return url != null && outside(url, FeatureSwitches.on(BfAbi.FEATURE_OPEN_LINKS_EXTERNALLY));
        }

        boolean outside(String url, boolean on) {
            try {
                URI uri = new URI(url);
                return policy.featureRule(BfAbi.FR_LINK_OUTSIDE, on ? 1 : 0,
                        http(url) ? 1 : 0,
                        onMetaHost(lower(uri.getHost())) ? 1 : 0);
            } catch (Throwable throwable) {
                return false;
            }
        }

        private boolean onMetaHost(String host) {
            for (String meta : metaHosts) {
                if (host.equals(meta) || host.endsWith("." + meta)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean http(String url) {
            String lower = url.toLowerCase(Locale.ROOT);
            return lower.startsWith("http://") || lower.startsWith("https://");
        }

        private static String parameter(String query, String name) {
            if (query == null) {
                return null;
            }
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && decode(pair.substring(0, eq)).equals(name)) {
                    return decode(pair.substring(eq + 1));
                }
            }
            return null;
        }

        private static String decode(String text) {
            try {
                return URLDecoder.decode(text, "UTF-8");
            } catch (Throwable throwable) {
                return text;
            }
        }

        private static String lower(String text) {
            return text == null ? "" : text.toLowerCase(Locale.ROOT);
        }

        private static List<String> words(String text) {
            return text == null ? Collections.emptyList() : Arrays.asList(text.split(" "));
        }
    }
}
