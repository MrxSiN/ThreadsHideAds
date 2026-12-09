package my.github.MrxSiN.threadshideads.settings;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import my.github.MrxSiN.threadshideads.bridge.Policy;

/**
 * Reads a post's Pando tree by field name, keyed by the name's {@link String#hashCode()}: a live
 * tree ({@code LiveTreeJNI}) with its optional reads, a snapshot tree ({@code TreeJNI}, such as a
 * carousel page) with its plain ones, and by the name itself as a last resort. Also finds a post's tree
 * from an object that holds the post: the object's field holding the post, and the post's field
 * holding the tree, found from the values since both are declared as interfaces.
 *
 * <p>The read methods are Pando's native (JNI) API: their names are bound to the native library,
 * so R8 keeps them and they are named here, like an ABI. Each tree class's reads, and each class's
 * fields, are looked up once and kept.
 */
final class PandoTree {

    private static final String TREE_BY_NAME = "getTreeValue";
    private static final String STRING_BY_NAME = "getStringValue";
    private static final String LIST_BY_NAME = "getOptionalTreeList";
    private static final String TREE_BY_HASH = "getOptionalTreeValueByHashCode";
    private static final String STRING_BY_HASH = "getOptionalStringValueByHashCode";
    private static final String LIST_BY_HASH = "getOptionalTreeListByHashCode";
    private static final String SNAPSHOT_TREE_BY_HASH = "getTreeValueByHashCode";
    private static final String SNAPSHOT_STRING_BY_HASH = "getStringValueByHashCode";

    private static final Map<Class<?>, Field[]> PATHS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Reads> READS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, List<Field>> FIELDS = new ConcurrentHashMap<>();
    private static final Field[] NO_PATH = new Field[0];
    private static volatile String snapshotName;

    private PandoTree() {
    }

    /** Takes the snapshot tree's class name from the core (its name table). */
    static void use(Policy policy) {
        if (snapshotName == null) {
            snapshotName = policy.constString(Policy.TABLE_NAMES, Policy.NAME_PANDO_TREE);
        }
    }

    /** One tree class's reads; a missing read is null. */
    private static final class Reads {
        final boolean tree;
        final Method treeByHash;
        final Method snapshotTreeByHash;
        final Method treeByName;
        final Method stringByHash;
        final Method snapshotStringByHash;
        final Method stringByName;
        final Method listByHash;
        final Method listByName;
        final Class<?> snapshot;

        Reads(Class<?> type) {
            treeByHash = method(type, TREE_BY_HASH, int.class, Class.class);
            snapshotTreeByHash = method(type, SNAPSHOT_TREE_BY_HASH, int.class, Class.class);
            treeByName = method(type, TREE_BY_NAME, String.class, Class.class);
            stringByHash = method(type, STRING_BY_HASH, int.class);
            snapshotStringByHash = method(type, SNAPSHOT_STRING_BY_HASH, int.class);
            stringByName = method(type, STRING_BY_NAME, String.class);
            listByHash = method(type, LIST_BY_HASH, int.class, Class.class);
            listByName = method(type, LIST_BY_NAME, String.class, Class.class);
            tree = treeByHash != null || treeByName != null;
            Class<?> found = null;
            String name = snapshotName;
            if (name != null && (treeByHash != null || snapshotTreeByHash != null || listByHash != null)) {
                try {
                    found = Class.forName(name, false, type.getClassLoader());
                } catch (ClassNotFoundException gone) {
                    found = null;
                }
            }
            snapshot = found;
        }
    }

    /**
     * Whether {@code type} is one of Pando's own tree classes: it declares the native reads itself.
     * Threads' typed models inherit the reads and are not.
     */
    static boolean isTreeBase(Class<?> type) {
        Reads reads = reads(type);
        for (Method read : new Method[] {reads.treeByHash, reads.snapshotTreeByHash, reads.treeByName}) {
            if (read != null && read.getDeclaringClass() == type) {
                return true;
            }
        }
        return false;
    }

    private static Reads reads(Class<?> type) {
        Reads reads = READS.get(type);
        if (reads == null) {
            reads = new Reads(type);
            READS.put(type, reads);
        }
        return reads;
    }

    /** The tree of the post {@code holder} holds, or null when it holds none. */
    static Object postTree(Object holder) throws IllegalAccessException {
        Object post = post(holder);
        return post == null ? null : PATHS.get(holder.getClass())[1].get(post);
    }

    /** The post {@code holder} holds: its field whose value holds a Pando tree; null when none. */
    static Object post(Object holder) throws IllegalAccessException {
        Field[] path = PATHS.get(holder.getClass());
        if (path == null) {
            path = path(holder);
            if (path.length == 2) {
                PATHS.put(holder.getClass(), path);
            }
        }
        return path.length == 2 ? path[0].get(holder) : null;
    }

    /** The Pando tree {@code post} holds, or null when it holds none. */
    static Object tree(Object post) throws IllegalAccessException {
        for (Field field : fields(post.getClass())) {
            Object value = field.get(post);
            if (value != null && reads(value.getClass()).tree) {
                return value;
            }
        }
        return null;
    }

    private static Field[] path(Object holder) throws IllegalAccessException {
        for (Field outer : fields(holder.getClass())) {
            Object post = outer.get(holder);
            if (post == null) {
                continue;
            }
            for (Field inner : fields(post.getClass())) {
                Object value = inner.get(post);
                if (value != null && reads(value.getClass()).tree) {
                    return new Field[] {outer, inner};
                }
            }
        }
        return NO_PATH;
    }

    static Object child(Object tree, String name) throws ReflectiveOperationException {
        Reads reads = reads(tree.getClass());
        if (reads.treeByHash != null && reads.snapshot != null) {
            return reads.treeByHash.invoke(tree, name.hashCode(), reads.snapshot);
        }
        if (reads.snapshotTreeByHash != null && reads.snapshot != null) {
            return absentAsNull(reads.snapshotTreeByHash, tree, name.hashCode(), reads.snapshot);
        }
        return reads.treeByName == null ? null : reads.treeByName.invoke(tree, name, tree.getClass());
    }

    static String string(Object tree, String name) throws ReflectiveOperationException {
        Reads reads = reads(tree.getClass());
        if (reads.stringByHash != null) {
            return (String) reads.stringByHash.invoke(tree, name.hashCode());
        }
        if (reads.snapshotStringByHash != null) {
            return (String) absentAsNull(reads.snapshotStringByHash, tree, name.hashCode());
        }
        return reads.stringByName == null ? null : (String) reads.stringByName.invoke(tree, name);
    }

    /** A snapshot tree's plain read throws when the field is absent; that reads as null here. */
    private static Object absentAsNull(Method read, Object tree, Object... args) throws IllegalAccessException {
        try {
            return read.invoke(tree, args);
        } catch (InvocationTargetException absent) {
            return null;
        }
    }

    /** The trees of a list field; empty when the tree has none. */
    static List<?> list(Object tree, String name) throws ReflectiveOperationException {
        Reads reads = reads(tree.getClass());
        Object list = null;
        if (reads.listByHash != null && reads.snapshot != null) {
            list = reads.listByHash.invoke(tree, name.hashCode(), reads.snapshot);
        } else if (reads.listByName != null) {
            list = reads.listByName.invoke(tree, name, tree.getClass());
        }
        return list instanceof List ? (List<?>) list : Collections.emptyList();
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) {
        try {
            return type.getMethod(name, parameters);
        } catch (NoSuchMethodException | SecurityException missing) {
            return null;
        }
    }

    /** The instance fields of {@code type} that hold objects, accessible; kept per class. */
    static List<Field> fields(Class<?> type) {
        if (type == null) {
            return Collections.emptyList();
        }
        List<Field> fields = FIELDS.get(type);
        if (fields == null) {
            List<Field> found = new ArrayList<>();
            boolean opaque = type.isPrimitive() || type.isArray() || type.getName().startsWith("java.");
            for (Field field : opaque ? new Field[0] : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.getType().isPrimitive()) {
                    field.setAccessible(true);
                    found.add(field);
                }
            }
            fields = found.isEmpty() ? Collections.<Field>emptyList() : Collections.unmodifiableList(found);
            FIELDS.put(type, fields);
        }
        return fields;
    }
}
