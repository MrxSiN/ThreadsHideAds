package my.github.MrxSiN.threadshideads.settings;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
        for (Field field : PandoTree.fields(reply.getClass())) {
            Object value = field.get(reply);
            if (!(value instanceof List)) {
                continue;
            }
            for (Object item : (List<?>) value) {
                Object tree = item == null ? null : PandoTree.postTree(item);
                if (tree != null) {
                    trees.add(tree);
                }
            }
        }
        return trees;
    }

    private static String text(Policy policy, Object tree) throws ReflectiveOperationException {
        Object caption = PandoTree.child(tree, policy.featureString(BfAbi.FS_CAPTION));
        return caption == null ? null : PandoTree.string(caption, policy.featureString(BfAbi.FS_CAPTION_TEXT));
    }

    private static boolean linkPreview(Policy policy, Object tree) throws ReflectiveOperationException {
        Object info = PandoTree.child(tree, policy.featureString(BfAbi.FS_POST_INFO));
        return info != null && PandoTree.child(info, policy.featureString(BfAbi.FS_LINK_PREVIEW)) != null;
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
