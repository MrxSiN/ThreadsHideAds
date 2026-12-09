package my.github.MrxSiN.threadshideads.settings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;
import my.github.MrxSiN.threadshideads.core.ModuleStats;

/**
 * The comment spam filter: replies under an opened post whose text has a link, or one of the
 * user's words, are taken out of the replies response before Threads draws them. A reply's text is
 * its post's caption, read from the post's Pando tree by field name; the link preview a reply can
 * carry is read the same way. The core decides from those facts (OP_FEATURE_RULE).
 */
final class CommentFilter {

    /** Where the user's words are kept, comma or line separated. */
    static final String WORDS = "comment_words";

    private static final Map<Class<?>, Field[]> TREE_PATHS = new ConcurrentHashMap<>();
    private static final Field[] NO_PATH = new Field[0];

    /** Pando reads by name (a snapshot tree) or by the name's String.hashCode() (a live tree). */
    private static final String TREE_BY_NAME = "getTreeValue";
    private static final String STRING_BY_NAME = "getStringValue";
    private static final String TREE_BY_HASH = "getOptionalTreeValueByHashCode";
    private static final String STRING_BY_HASH = "getOptionalStringValueByHashCode";
    private static final String SNAPSHOT_TREE = "com.facebook.pando.TreeJNI";

    private CommentFilter() {
    }

    /** Takes spam replies out of the response's reply lists, in place or through a copy. */
    static void filter(Policy policy, Object response, List<Field> lists) {
        if (!FeatureSwitches.on(BfAbi.FEATURE_COMMENT_FILTER)) {
            return;
        }
        try {
            ClassLoader loader = response.getClass().getClassLoader();
            Class<?> reply = Class.forName(policy.featureString(BfAbi.FS_REPLY_TYPE), false, loader);
            List<String> words = words();
            for (Field field : lists) {
                List<?> list = (List<?>) field.get(response);
                if (list == null || list.isEmpty() || !reply.isInstance(list.get(0))) {
                    continue;
                }
                List<Object> kept = new ArrayList<>(list.size());
                for (Object entry : list) {
                    if (!spam(policy, entry, words)) {
                        kept.add(entry);
                    }
                }
                int removed = list.size() - kept.size();
                if (removed > 0) {
                    field.set(response, kept);
                    FeatureSwitches.acted("spam replies removed");
                    ModuleStats.recordModelRemoval(removed, "replies by the comment spam filter");
                }
            }
        } catch (Throwable throwable) {
            ModuleLog.log("Comment filter skipped a page: " + throwable);
        }
    }

    private static boolean spam(Policy policy, Object reply, List<String> words) throws ReflectiveOperationException {
        // ponytail: judges a reply by its own post only; its nested replies stay with it, since
        // taking a match out of the middle of a thread would need writing into Threads' own model.
        List<Object> trees = trees(reply);
        for (Object tree : trees.subList(0, Math.min(1, trees.size()))) {
            String text = text(policy, tree);
            String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
            int link = lower.contains(policy.featureString(BfAbi.FS_LINK_SCHEME))
                    || lower.contains(policy.featureString(BfAbi.FS_LINK_WWW))
                    || linkPreview(policy, tree) ? 1 : 0;
            if (policy.featureRule(BfAbi.FR_SPAM_LINK, 1, link)) {
                return true;
            }
            int word = 0;
            for (String candidate : words) {
                if (lower.contains(candidate)) {
                    word = 1;
                    break;
                }
            }
            if (policy.featureRule(BfAbi.FR_SPAM_WORD, 1, word)) {
                return true;
            }
        }
        return false;
    }

    /** The Pando trees of a reply's posts: each of its items holds a post that holds its tree. */
    private static List<Object> trees(Object reply) throws IllegalAccessException {
        List<Object> trees = new ArrayList<>();
        for (Field field : fields(reply.getClass())) {
            Object value = field.get(reply);
            if (!(value instanceof List)) {
                continue;
            }
            for (Object item : (List<?>) value) {
                if (item == null) {
                    continue;
                }
                Field[] path = TREE_PATHS.get(item.getClass());
                if (path == null) {
                    path = treePath(item);
                    if (path.length == 2) {
                        TREE_PATHS.put(item.getClass(), path);
                    }
                }
                if (path.length == 2) {
                    Object post = path[0].get(item);
                    Object tree = post == null ? null : path[1].get(post);
                    if (tree != null) {
                        trees.add(tree);
                    }
                }
            }
        }
        return trees;
    }

    /**
     * The item field holding the post, and the post field holding its Pando tree, read from the
     * values (the fields are declared as interfaces); empty when this item has none.
     */
    private static Field[] treePath(Object item) throws IllegalAccessException {
        for (Field outer : fields(item.getClass())) {
            Object post = outer.get(item);
            if (post == null) {
                continue;
            }
            for (Field inner : fields(post.getClass())) {
                Object value = inner.get(post);
                if (value != null && tree(value.getClass())) {
                    return new Field[] {outer, inner};
                }
            }
        }
        return NO_PATH;
    }

    /** A Pando tree, live or snapshot, known by the read method it has. */
    private static boolean tree(Class<?> type) {
        return method(type, TREE_BY_HASH, int.class, Class.class) != null
                || method(type, TREE_BY_NAME, String.class, Class.class) != null;
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) {
        try {
            return type.getMethod(name, parameters);
        } catch (NoSuchMethodException | SecurityException missing) {
            return null;
        }
    }

    private static List<Field> fields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        if (type == null || type.isPrimitive() || type.isArray() || type.getName().startsWith("java.")) {
            return fields;
        }
        for (Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && !field.getType().isPrimitive()) {
                field.setAccessible(true);
                fields.add(field);
            }
        }
        return fields;
    }

    private static String text(Policy policy, Object tree) throws ReflectiveOperationException {
        Object caption = child(tree, policy.featureString(BfAbi.FS_CAPTION));
        return caption == null ? null : string(caption, policy.featureString(BfAbi.FS_CAPTION_TEXT));
    }

    private static boolean linkPreview(Policy policy, Object tree) throws ReflectiveOperationException {
        Object info = child(tree, policy.featureString(BfAbi.FS_POST_INFO));
        return info != null && child(info, policy.featureString(BfAbi.FS_LINK_PREVIEW)) != null;
    }

    private static Object child(Object tree, String name) throws ReflectiveOperationException {
        Class<?> type = tree.getClass();
        Method byHash = method(type, TREE_BY_HASH, int.class, Class.class);
        if (byHash != null) {
            return byHash.invoke(tree, name.hashCode(), Class.forName(SNAPSHOT_TREE, false, type.getClassLoader()));
        }
        Method byName = method(type, TREE_BY_NAME, String.class, Class.class);
        return byName == null ? null : byName.invoke(tree, name, type);
    }

    private static String string(Object tree, String name) throws ReflectiveOperationException {
        Method byHash = method(tree.getClass(), STRING_BY_HASH, int.class);
        if (byHash != null) {
            return (String) byHash.invoke(tree, name.hashCode());
        }
        Method byName = method(tree.getClass(), STRING_BY_NAME, String.class);
        return byName == null ? null : (String) byName.invoke(tree, name);
    }

    /** The user's words, lower case, empty ones left out. */
    static List<String> words() {
        List<String> words = new ArrayList<>();
        for (String word : FeatureSwitches.text(WORDS).split("[,\\n]")) {
            String trimmed = word.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                words.add(trimmed);
            }
        }
        return words;
    }
}
