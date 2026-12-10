package my.github.MrxSiN.threadshideads.settings;

import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.widget.Toast;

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
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;
import my.github.MrxSiN.threadshideads.core.ModuleRuntime;

/**
 * Download in a post's menu, just below Copy link: it saves the post's photo or video, or every
 * page of a carousel, to the gallery through Android's download manager. A post with no media of its
 * own saves the post it links, attaches, reposts or quotes.
 *
 * Found by shape: the post menu is the lambda holding its marker string; the row, icon, click
 * modifier, role and base modifier are the calls and static field of the shapes Copy link's row is
 * drawn with in that lambda; the close call is the controller call Copy link's click ends with. The
 * core installs only when each is unique (OP_FEATURE_RULE). While the menu draws, the icon hook
 * notes Copy link's icon; when the row drawn with it is done, the Save row is drawn the same way.
 */
public final class SaveMediaHooks {

    private static final String FUNCTION0 = "kotlin.jvm.functions.Function0";
    private static final String LABEL = "Download";
    /** Compose's Role.Button, the role Copy link's row is given. */
    private static final int ROLE_BUTTON = 0;
    private static final String FOLDER = "Threads";

    /** The menu lambda drawing on this thread, and the Copy link icon it last built. */
    private static final ThreadLocal<Object> MENU = new ThreadLocal<>();
    private static final ThreadLocal<Object> COPY_LINK_ICON = new ThreadLocal<>();

    private final Policy policy;
    private final Method row;
    private final Method icon;
    private final Method clickModifier;
    private final Method role;
    private final Object base;
    private final Method dismiss;
    private final Map<Object, Object> clicks = Collections.synchronizedMap(new WeakHashMap<>());
    private volatile int copyLinkIcon = -1;
    private volatile int saveIcon;
    private volatile boolean broken;

    private SaveMediaHooks(Policy policy, Method row, Method icon, Method clickModifier, Method role,
                           Object base, Method dismiss) {
        this.policy = policy;
        this.row = row;
        this.icon = icon;
        this.clickModifier = clickModifier;
        this.role = role;
        this.base = base;
        this.dismiss = dismiss;
    }

    private static final String FOUND = "save_media";

    /**
     * Discovers and hooks; logs and installs nothing unless the core accepts every part. What a
     * previous start of this build found is used without asking DexKit again.
     */
    public static void install(Policy policy, DexKitBridge bridge, ClassLoader classLoader) {
        PandoTree.use(policy);
        try {
            Member[] kept = FoundCache.members(policy, FOUND, classLoader);
            if (kept != null) {
                new SaveMediaHooks(policy, (Method) kept[1], (Method) kept[2], (Method) kept[3], (Method) kept[4],
                        ((Field) kept[5]).get(null), kept.length > 6 ? (Method) kept[6] : null).hook((Method) kept[0]);
                return;
            }
            List<MethodData> menus = bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .name("invoke")
                    .paramCount(2)
                    .usingStrings(Collections.singletonList(policy.featureString(BfAbi.FS_POST_MENU)),
                            StringMatchType.Equals, false)));
            List<Method> rows = new ArrayList<>();
            List<Method> icons = new ArrayList<>();
            List<Method> clickModifiers = new ArrayList<>();
            List<Method> roles = new ArrayList<>();
            Map<String, Field> bases = new LinkedHashMap<>();
            Method menu = null;
            if (menus.size() == 1) {
                menu = PrivacyHooks.resolve(menus.get(0), classLoader);
                List<Method> called = new ArrayList<>();
                for (MethodData data : menus.get(0).getInvokes()) {
                    Method method = PrivacyHooks.resolve(data, classLoader);
                    if (method != null && Modifier.isStatic(method.getModifiers()) && !called.contains(method)) {
                        called.add(method);
                    }
                }
                for (Method method : called) {
                    Class<?>[] p = method.getParameterTypes();
                    if (method.getReturnType() == void.class && p.length == 5 && p[4] == String.class) {
                        rows.add(method);
                    }
                }
                if (rows.size() == 1) {
                    Class<?>[] r = rows.get(0).getParameterTypes();
                    for (Method method : called) {
                        Class<?>[] p = method.getParameterTypes();
                        Class<?> answer = method.getReturnType();
                        if (p.length == 2 && p[0] == r[0] && p[1] == int.class && r[3].isAssignableFrom(answer)) {
                            icons.add(method);
                        } else if (p.length == 5 && answer == r[1] && p[0] == r[1] && p[2] == Object.class
                                && p[3] == String.class && p[4] == boolean.class) {
                            clickModifiers.add(method);
                        }
                    }
                    if (clickModifiers.size() == 1) {
                        Class<?> roleType = clickModifiers.get(0).getParameterTypes()[1];
                        for (Method method : called) {
                            Class<?>[] p = method.getParameterTypes();
                            if (p.length == 1 && p[0] == int.class && method.getReturnType() == roleType) {
                                roles.add(method);
                            }
                        }
                    }
                    for (UsingFieldData using : menus.get(0).getUsingFields()) {
                        if (!using.getUsingType().isRead()) {
                            continue;
                        }
                        try {
                            Field field = using.getField().getFieldInstance(classLoader);
                            // The rows are built on a constant sizing modifier (fill the width), not
                            // the empty modifier, which the modifier interface declares itself.
                            if (Modifier.isStatic(field.getModifiers()) && r[1].isAssignableFrom(field.getType())
                                    && field.getDeclaringClass() != r[1]) {
                                bases.put(field.getDeclaringClass().getName() + "." + field.getName(), field);
                            }
                        } catch (Throwable ignored) {
                            // a field this loader can't see is not the base modifier
                        }
                    }
                }
            }
            if (!policy.featureRule(BfAbi.FR_SAVE_SITE, menus.size(), rows.size(), icons.size(),
                    clickModifiers.size(), roles.size(), bases.size()) || menu == null) {
                ModuleLog.log("Save row not added: menus=" + menus.size() + ", rows=" + rows.size()
                        + ", icons=" + icons.size() + ", click modifiers=" + clickModifiers.size()
                        + ", roles=" + roles.size() + ", bases=" + bases.size());
                return;
            }
            Field baseField = bases.values().iterator().next();
            baseField.setAccessible(true);
            Method dismiss = dismiss(policy, bridge, classLoader, menu.getDeclaringClass());
            new SaveMediaHooks(policy, rows.get(0), icons.get(0), clickModifiers.get(0), roles.get(0),
                    baseField.get(null), dismiss).hook(menu);
            List<Member> found = new ArrayList<>(Arrays.asList(menu, rows.get(0), icons.get(0),
                    clickModifiers.get(0), roles.get(0), baseField));
            if (dismiss != null) {
                found.add(dismiss);
            }
            FoundCache.put(FOUND, FoundCache.describe(found.toArray(new Member[0])));
        } catch (Throwable throwable) {
            ModuleLog.log("Save row discovery failed: " + throwable);
        }
    }

    /** The no-argument controller call Copy link's click closes the menu with; null when not unique. */
    private static Method dismiss(Policy policy, DexKitBridge bridge, ClassLoader classLoader, Class<?> menu) {
        List<Class<?>> held = new ArrayList<>();
        for (Field field : menu.getDeclaredFields()) {
            held.add(field.getType());
        }
        List<Method> found = new ArrayList<>();
        for (MethodData click : bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                .name("invoke")
                .paramCount(0)
                .usingStrings(Collections.singletonList(policy.featureString(BfAbi.FS_COPY_LINK_CLICK)),
                        StringMatchType.Equals, false)))) {
            for (MethodData data : click.getInvokes()) {
                Method method = PrivacyHooks.resolve(data, classLoader);
                if (method != null && !Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == 0
                        && method.getReturnType() == void.class && held.contains(method.getDeclaringClass())
                        && !found.contains(method)) {
                    found.add(method);
                }
            }
        }
        if (!policy.featureRule(BfAbi.FR_SAVE_DISMISS, found.size())) {
            ModuleLog.log("Save row will leave the menu open: close calls=" + found.size());
            return null;
        }
        found.get(0).setAccessible(true);
        return found.get(0);
    }

    private void hook(Method menu) {
        for (Method method : new Method[] {row, icon, clickModifier, role}) {
            method.setAccessible(true);
        }
        ModuleRuntime.hook(menu, menu.toGenericString() + "#saveMenu", chain -> {
            Object previous = MENU.get();
            MENU.set(chain.getThisObject());
            try {
                return chain.proceed();
            } finally {
                MENU.set(previous);
                COPY_LINK_ICON.remove();
            }
        });
        ModuleRuntime.hook(icon, icon.toGenericString() + "#saveIcon", chain -> {
            Object built = chain.proceed();
            Object drawing = MENU.get();
            if (drawing != null && chain.getArgs().get(1) instanceof Integer
                    && (Integer) chain.getArgs().get(1) == copyLinkIcon(drawing)) {
                COPY_LINK_ICON.set(built);
            }
            return built;
        });
        ModuleRuntime.hook(row, row.toGenericString() + "#saveRow", chain -> {
            Object result = chain.proceed();
            Object drawing = MENU.get();
            Object linkIcon = COPY_LINK_ICON.get();
            if (drawing != null && linkIcon != null && !broken) {
                // Rows other than Copy link, and a switch that is off, answer no without asking the core.
                if (chain.getArgs().get(3) == linkIcon) {
                    COPY_LINK_ICON.remove();
                    if (FeatureSwitches.on(BfAbi.FEATURE_SAVE_MEDIA) && policy.featureRule(BfAbi.FR_SAVE_ROW, 1, 1)) {
                        drawRow(drawing, chain.getArgs().get(0), chain.getArgs().get(2));
                    }
                }
            }
            return result;
        });
        ModuleLog.log("Save row added below Copy link: " + menu.getDeclaringClass().getName() + ", " + row
                + (dismiss == null ? "" : ", closes with " + dismiss));
    }

    private int copyLinkIcon(Object menu) {
        if (copyLinkIcon < 0) {
            Context context = context(menu);
            if (context == null) {
                return -1;
            }
            saveIcon = drawable(context, policy.featureString(BfAbi.FS_SAVE_ICON));
            copyLinkIcon = drawable(context, policy.featureString(BfAbi.FS_COPY_LINK_ICON));
        }
        return copyLinkIcon;
    }

    private static int drawable(Context context, String name) {
        return name == null ? 0 : context.getResources().getIdentifier(name, "drawable", context.getPackageName());
    }

    private void drawRow(Object menu, Object composer, Object style) {
        try {
            if (saveIcon == 0) {
                return;
            }
            Object rowIcon = icon.invoke(null, composer, saveIcon);
            Object modifier = clickModifier.invoke(null, base, role.invoke(null, ROLE_BUTTON), click(menu), null, true);
            row.invoke(null, composer, modifier, style, rowIcon, LABEL);
        } catch (Throwable throwable) {
            // A failure inside composition would repeat on every frame: stop drawing the row.
            broken = true;
            ModuleLog.log("Save row draw failed; row disabled: " + throwable, throwable);
        }
    }

    /** One Function0 per menu, so Compose sees the same click on every frame. */
    private Object click(Object menu) throws ClassNotFoundException {
        Object current = clicks.get(menu);
        if (current != null) {
            return current;
        }
        ClassLoader loader = row.getDeclaringClass().getClassLoader();
        Class<?> function0 = Class.forName(FUNCTION0, false, loader);
        Object unit = SettingsRowHooks.unit(loader);
        current = Proxy.newProxyInstance(loader, new Class<?>[] {function0}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "invoke":
                    save(menu);
                    return unit;
                case "equals":
                    return args != null && args.length == 1 && proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                default:
                    return "ThreadsHideAdsSaveClick";
            }
        });
        clicks.put(menu, current);
        return current;
    }

    private void save(Object menu) {
        Context context = context(menu);
        try {
            Object post = PandoTree.post(menu);
            Object tree = post == null ? null : PandoTree.tree(post);
            List<String[]> files = tree == null ? Collections.emptyList() : files(post, tree);
            if (context != null) {
                DownloadManager downloads = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
                for (String[] file : files) {
                    downloads.enqueue(request(file[0], "1".equals(file[1])));
                }
                Toast.makeText(context, files.isEmpty() ? "Nothing to save in this post"
                        : files.size() == 1 ? "Saving to the gallery" : "Saving " + files.size() + " files to the gallery",
                        Toast.LENGTH_SHORT).show();
            }
            FeatureSwitches.acted("post media saved");
        } catch (Throwable throwable) {
            ModuleLog.log("Save failed: " + throwable, throwable);
            if (context != null) {
                Toast.makeText(context, "Couldn't save this post", Toast.LENGTH_SHORT).show();
            }
        }
        close(menu);
    }

    /**
     * The post's own files, or else those of the one post it quotes or reposts. A shared post read
     * off the tree comes back empty, like a carousel page, so it is the post object of the post's
     * own kind that the post's model holds a few fields down (rule 26); none or several save nothing.
     */
    private List<String[]> files(Object post, Object tree) throws ReflectiveOperationException {
        List<String[]> own = pages(post, tree);
        if (!own.isEmpty()) {
            return own;
        }
        List<Object> held = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        seen.add(post);
        hold(post, post.getClass(), policy.limits()[0], seen, held);
        if (!policy.featureRule(BfAbi.FR_SAVE_SHARED, held.size())) {
            ModuleLog.log("Save found no shared post: posts=" + held.size());
            return own;
        }
        Object shared = held.get(0);
        Object sharedTree = PandoTree.tree(shared);
        return sharedTree == null ? own : pages(shared, sharedTree);
    }

    /** Collects the objects of {@code kind} below {@code value}'s fields, {@code depth} fields down at most. */
    private static void hold(Object value, Class<?> kind, int depth, Set<Object> seen, List<Object> held)
            throws IllegalAccessException {
        for (Field field : PandoTree.fields(value.getClass())) {
            Object inner = field.get(value);
            if (inner == null || !seen.add(inner)) {
                continue;
            }
            if (inner.getClass() == kind) {
                held.add(inner);
            } else if (depth > 1 && !opaque(inner.getClass())) {
                hold(inner, kind, depth - 1, seen, held);
            }
        }
    }

    /**
     * Each page's file: a carousel's pages, or the post itself. A carousel page read off the tree
     * comes back empty, so the pages are the post objects the post's model holds: its one list of
     * posts as long as the tree's carousel (rule 25).
     */
    private List<String[]> pages(Object post, Object tree) throws ReflectiveOperationException {
        int count = PandoTree.list(tree, policy.featureString(BfAbi.FS_CAROUSEL_MEDIA)).size();
        if (count == 0) {
            return page(tree);
        }
        List<List<?>> found = new ArrayList<>();
        for (Field field : PandoTree.fields(post.getClass())) {
            Object model = field.get(post);
            if (model == null || model instanceof List) {
                continue;
            }
            for (Field inner : PandoTree.fields(model.getClass())) {
                Object value = inner.get(model);
                if (value instanceof List && ((List<?>) value).size() == count && allOf((List<?>) value, post.getClass())) {
                    found.add((List<?>) value);
                }
            }
        }
        if (!policy.featureRule(BfAbi.FR_SAVE_PAGES, found.size())) {
            ModuleLog.log("Save found no carousel pages: " + count + " pages, lists=" + found.size());
            return Collections.emptyList();
        }
        List<String[]> files = new ArrayList<>();
        for (Object page : found.get(0)) {
            Object pageTree = PandoTree.tree(page);
            if (pageTree != null) {
                files.addAll(page(pageTree));
            }
        }
        return files;
    }

    /** Framework objects and Pando's own tree classes: nothing a post's model holds a post through. */
    private static boolean opaque(Class<?> type) {
        return type.getName().startsWith("android.") || PandoTree.isTreeBase(type);
    }

    private static boolean allOf(List<?> list, Class<?> type) {
        for (Object item : list) {
            if (item == null || item.getClass() != type) {
                return false;
            }
        }
        return true;
    }

    /** One page's file: its video when it has one, else its photo; none when it has neither. */
    private List<String[]> page(Object tree) throws ReflectiveOperationException {
        String url = policy.featureString(BfAbi.FS_URL);
        // ponytail: Threads lists sizes largest first, so the first is taken; compare widths if that changes.
        String video = first(PandoTree.list(tree, policy.featureString(BfAbi.FS_VIDEO_VERSIONS)), url);
        if (policy.featureRule(BfAbi.FR_SAVE_VIDEO, video != null ? 1 : 0)) {
            return Collections.singletonList(new String[] {video, "1"});
        }
        Object sizes = PandoTree.child(tree, policy.featureString(BfAbi.FS_IMAGE_VERSIONS));
        String photo = sizes == null ? null : first(PandoTree.list(sizes, policy.featureString(BfAbi.FS_CANDIDATES)), url);
        return photo == null ? Collections.emptyList() : Collections.singletonList(new String[] {photo, "0"});
    }

    private static String first(List<?> trees, String key) throws ReflectiveOperationException {
        for (Object tree : trees) {
            String value = tree == null ? null : PandoTree.string(tree, key);
            if (value != null && value.startsWith("https://")) {
                return value;
            }
        }
        return null;
    }

    private static DownloadManager.Request request(String address, boolean video) {
        Uri uri = Uri.parse(address);
        String name = uri.getLastPathSegment();
        if (name == null || name.isEmpty()) {
            name = System.currentTimeMillis() + (video ? ".mp4" : ".jpg");
        }
        return new DownloadManager.Request(uri)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES,
                        FOLDER + "/" + name);
    }

    /** Closes the menu the way Copy link does, through the controller the menu holds. */
    private void close(Object menu) {
        if (dismiss == null) {
            return;
        }
        try {
            for (Field field : PandoTree.fields(menu.getClass())) {
                if (field.getType() == dismiss.getDeclaringClass()) {
                    Object controller = field.get(menu);
                    if (controller != null) {
                        dismiss.invoke(controller);
                    }
                    return;
                }
            }
        } catch (Throwable throwable) {
            ModuleLog.log("Save left the menu open: " + throwable);
        }
    }

    /** The Context the menu lambda holds. */
    private static Context context(Object menu) {
        for (Field field : PandoTree.fields(menu.getClass())) {
            if (Context.class.isAssignableFrom(field.getType())) {
                try {
                    Object value = field.get(menu);
                    if (value != null) {
                        return (Context) value;
                    }
                } catch (Throwable ignored) {
                    // keep looking
                }
            }
        }
        return null;
    }
}
