package my.github.MrxSiN.threadshideads.settings;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;
import my.github.MrxSiN.threadshideads.core.ModuleRuntime;

/**
 * Puts a "Threads Hide Ads" row into Threads' own settings, just above More
 * settings, drawn by the row Threads draws Meta Account with, so it looks and
 * scales like its neighbours.
 *
 * Found by shape (OP_SETTINGS_*): the row Threads draws each entry with, the
 * titled row with the same first two parameter types, and the per-entry
 * lambda that calls both. The core installs only when each is unique and
 * names the entry the row goes above. The lambda hook remembers which entry
 * is being drawn; the entry row hook draws the module row first when that
 * entry is the anchor.
 */
public final class SettingsRowHooks {

    private static final String FUNCTION0 = "kotlin.jvm.functions.Function0";

    /** The entry and context the per-entry lambda is drawing on this thread. */
    private static final ThreadLocal<Object[]> DRAWING = new ThreadLocal<>();

    private final Policy policy;
    private final Method titleRow;
    private final Map<Object, Boolean> anchors = new ConcurrentHashMap<>();
    private volatile Object click;
    private volatile int icon = -1;
    private volatile boolean broken;

    private SettingsRowHooks(Policy policy, Method titleRow) {
        this.policy = policy;
        this.titleRow = titleRow;
    }

    private static final String FOUND = "settings_row";

    /**
     * Discovers and hooks; logs and installs nothing unless the core accepts every part. What a
     * previous start of this build found is used without asking DexKit again.
     */
    public static void install(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        try {
            Member[] kept = FoundCache.members(policy, FOUND, classLoader);
            if (kept != null) {
                new SettingsRowHooks(policy, (Method) kept[2]).hook((Method) kept[0], (Method) kept[1]);
                return;
            }
            List<Method> textRows = new ArrayList<>();
            for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .modifiers(Modifier.STATIC)
                    .returnType("void")
                    .paramTypes(null, null, "java.lang.Integer", FUNCTION0,
                            "int", "int", "int", "int", "boolean")))) {
                Method method = resolve(data, classLoader);
                if (method != null && policy.settingsTextRow(method)) {
                    textRows.add(method);
                }
            }
            List<Method> titleRows = new ArrayList<>();
            List<Method> lambdas = new ArrayList<>();
            if (textRows.size() == 1) {
                Method text = textRows.get(0);
                MethodData textData = bridge.getMethodData(text);
                MethodData lambdaData = null;
                for (MethodData data : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                        .name("invoke")
                        .paramCount(4)
                        .addInvoke(MethodMatcher.create().descriptor(textData.getDescriptor()))))) {
                    Method method = resolve(data, classLoader);
                    if (method != null) {
                        lambdas.add(method);
                        lambdaData = data;
                    }
                }
                if (lambdas.size() == 1) {
                    // The titled rows this lambda draws: same first two parameter types as the entry row.
                    for (MethodData data : lambdaData.getInvokes()) {
                        Method method = data.isMethod() ? resolve(data, classLoader) : null;
                        if (method != null && !method.equals(text) && !titleRows.contains(method)
                                && policy.settingsTitleRow(method, text)) {
                            titleRows.add(method);
                        }
                    }
                }
            }
            if (!policy.settingsDecision(textRows.size(), titleRows.size(), lambdas.size())) {
                ModuleLog.log("Settings row not added: entry rows=" + textRows.size()
                        + ", titled rows=" + titleRows.size() + ", entry lambdas=" + lambdas.size());
                return;
            }
            new SettingsRowHooks(policy, titleRows.get(0)).hook(lambdas.get(0), textRows.get(0));
            FoundCache.put(FOUND, FoundCache.describe(lambdas.get(0), textRows.get(0), titleRows.get(0)));
        } catch (Throwable throwable) {
            ModuleLog.log("Settings row discovery failed: " + throwable);
        }
    }

    private static Method resolve(MethodData data, ClassLoader classLoader) {
        try {
            return data.getMethodInstance(classLoader);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void hook(Method lambda, Method textRow) {
        titleRow.setAccessible(true);
        ModuleRuntime.hook(lambda, lambda.toGenericString() + "#settingsEntry", chain -> {
            Object entry = null;
            for (Object arg : chain.getArgs()) {
                if (arg instanceof Enum) {
                    entry = arg;
                    break;
                }
            }
            Object[] previous = DRAWING.get();
            DRAWING.set(new Object[] {entry, chain.getThisObject()});
            try {
                return chain.proceed();
            } finally {
                DRAWING.set(previous);
            }
        });
        ModuleRuntime.hook(textRow, textRow.toGenericString() + "#settingsRow", chain -> {
            Object[] drawing = DRAWING.get();
            if (drawing != null && drawing[0] != null && !broken && isAnchor(drawing[0])) {
                drawRow(chain.getArgs().get(0), chain.getArgs().get(1), drawing[1]);
            }
            return chain.proceed();
        });
        ModuleLog.log("Settings row added above More settings: " + textRow.getDeclaringClass().getName()
                + ", " + titleRow + ", " + lambda.getDeclaringClass().getName());
    }

    private boolean isAnchor(Object entry) {
        Boolean known = anchors.get(entry);
        if (known == null) {
            known = policy.settingsAnchor(((Enum<?>) entry).name());
            anchors.put(entry, known);
        }
        return known;
    }

    private void drawRow(Object composer, Object modifier, Object lambda) {
        try {
            Context context = contextOf(lambda);
            if (context == null) {
                return;
            }
            if (icon < 0) {
                icon = lookUpIcon(context, policy.featureString(BfAbi.FS_SETTINGS_ICONS));
            }
            if (icon == 0) {
                return;
            }
            titleRow.invoke(null, composer, modifier, SettingsPage.TITLE, SettingsPage.SUBTITLE,
                    click(context), icon, 0, 0, false); // true adds Meta Account's Meta logo
        } catch (Throwable throwable) {
            // A failure inside composition would repeat on every frame: stop drawing the row.
            broken = true;
            ModuleLog.log("Settings row draw failed; row disabled: " + throwable, throwable);
        }
    }

    /** The context the per-entry lambda captured, looked up once by type. */
    private static Context contextOf(Object lambda) {
        if (lambda == null) {
            return null;
        }
        for (Field field : lambda.getClass().getDeclaredFields()) {
            if (Context.class.isAssignableFrom(field.getType()) && !Modifier.isStatic(field.getModifiers())) {
                try {
                    field.setAccessible(true);
                    return (Context) field.get(lambda);
                } catch (Throwable ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    /** The first of the core's icon names (space separated) that Threads has. */
    private static int lookUpIcon(Context context, String names) {
        for (String name : names == null ? new String[0] : names.split(" ")) {
            int id = context.getResources().getIdentifier(name, "drawable", context.getPackageName());
            if (id != 0) {
                return id;
            }
        }
        ModuleLog.log("Settings row left out: Threads has none of its icons");
        return 0;
    }

    /** One stable Function0, so Compose sees the same click on every frame. */
    private Object click(Context context) throws ClassNotFoundException {
        Object current = click;
        if (current != null) {
            return current;
        }
        ClassLoader loader = titleRow.getDeclaringClass().getClassLoader();
        Class<?> function0 = Class.forName(FUNCTION0, false, loader);
        Object unit = unit(loader);
        final Context base = context;
        current = Proxy.newProxyInstance(loader, new Class<?>[] {function0}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "invoke":
                    open(base);
                    return unit;
                case "equals":
                    return args != null && args.length == 1 && proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                default:
                    return "ThreadsHideAdsSettingsClick";
            }
        });
        click = current;
        return current;
    }

    static Object unit(ClassLoader loader) {
        try {
            return Class.forName("kotlin.Unit", false, loader).getField("INSTANCE").get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void open(Context context) {
        Activity activity = activityOf(context);
        if (activity == null) {
            ModuleLog.log("Settings page not opened: no activity behind the settings screen");
            return;
        }
        new Handler(Looper.getMainLooper()).post(() -> SettingsPage.show(activity));
    }

    private static Activity activityOf(Context context) {
        Context current = context;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current instanceof Activity) {
                return (Activity) current;
            }
            current = current instanceof ContextWrapper ? ((ContextWrapper) current).getBaseContext() : null;
        }
        return null;
    }
}
