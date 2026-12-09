package my.github.MrxSiN.threadshideads.settings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads a post's Pando tree by field name: a snapshot tree ({@code TreeJNI}) by the name itself, a
 * live tree ({@code LiveTreeJNI}) by the name's {@link String#hashCode()}. Also finds a post's tree
 * from an object that holds the post: the object's field holding the post, and the post's field
 * holding the tree, found from the values since both are declared as interfaces.
 */
final class PandoTree {

    private static final String TREE_BY_NAME = "getTreeValue";
    private static final String STRING_BY_NAME = "getStringValue";
    private static final String LIST_BY_NAME = "getOptionalTreeList";
    private static final String TREE_BY_HASH = "getOptionalTreeValueByHashCode";
    private static final String STRING_BY_HASH = "getOptionalStringValueByHashCode";
    private static final String LIST_BY_HASH = "getOptionalTreeListByHashCode";
    private static final String SNAPSHOT_TREE = "com.facebook.pando.TreeJNI";

    private static final Map<Class<?>, Field[]> PATHS = new ConcurrentHashMap<>();
    private static final Field[] NO_PATH = new Field[0];

    private PandoTree() {
    }

    /** The tree of the post {@code holder} holds, or null when it holds none. */
    static Object postTree(Object holder) throws IllegalAccessException {
        Field[] path = PATHS.get(holder.getClass());
        if (path == null) {
            path = path(holder);
            if (path.length == 2) {
                PATHS.put(holder.getClass(), path);
            }
        }
        if (path.length != 2) {
            return null;
        }
        Object post = path[0].get(holder);
        return post == null ? null : path[1].get(post);
    }

    private static Field[] path(Object holder) throws IllegalAccessException {
        for (Field outer : fields(holder.getClass())) {
            Object post = outer.get(holder);
            if (post == null) {
                continue;
            }
            for (Field inner : fields(post.getClass())) {
                Object value = inner.get(post);
                if (value != null && isTree(value.getClass())) {
                    return new Field[] {outer, inner};
                }
            }
        }
        return NO_PATH;
    }

    /** A Pando tree, live or snapshot, known by the read method it has. */
    private static boolean isTree(Class<?> type) {
        return method(type, TREE_BY_HASH, int.class, Class.class) != null
                || method(type, TREE_BY_NAME, String.class, Class.class) != null;
    }

    static Object child(Object tree, String name) throws ReflectiveOperationException {
        Class<?> type = tree.getClass();
        Method byHash = method(type, TREE_BY_HASH, int.class, Class.class);
        if (byHash != null) {
            return byHash.invoke(tree, name.hashCode(), snapshot(type));
        }
        Method byName = method(type, TREE_BY_NAME, String.class, Class.class);
        return byName == null ? null : byName.invoke(tree, name, type);
    }

    static String string(Object tree, String name) throws ReflectiveOperationException {
        Method byHash = method(tree.getClass(), STRING_BY_HASH, int.class);
        if (byHash != null) {
            return (String) byHash.invoke(tree, name.hashCode());
        }
        Method byName = method(tree.getClass(), STRING_BY_NAME, String.class);
        return byName == null ? null : (String) byName.invoke(tree, name);
    }

    /** The trees of a list field; empty when the tree has none. */
    static List<?> list(Object tree, String name) throws ReflectiveOperationException {
        Class<?> type = tree.getClass();
        Method byHash = method(type, LIST_BY_HASH, int.class, Class.class);
        Object list = null;
        if (byHash != null) {
            list = byHash.invoke(tree, name.hashCode(), snapshot(type));
        } else {
            Method byName = method(type, LIST_BY_NAME, String.class, Class.class);
            if (byName != null) {
                list = byName.invoke(tree, name, type);
            }
        }
        return list instanceof List ? (List<?>) list : Collections.emptyList();
    }

    private static Class<?> snapshot(Class<?> type) throws ClassNotFoundException {
        return Class.forName(SNAPSHOT_TREE, false, type.getClassLoader());
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) {
        try {
            return type.getMethod(name, parameters);
        } catch (NoSuchMethodException | SecurityException missing) {
            return null;
        }
    }

    static List<Field> fields(Class<?> type) {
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
}
