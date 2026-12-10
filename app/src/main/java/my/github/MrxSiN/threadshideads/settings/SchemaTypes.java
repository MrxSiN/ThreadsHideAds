package my.github.MrxSiN.threadshideads.settings;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;
import java.util.Arrays;
import java.util.List;
import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.ModuleLog;

/**
 * Threads' server model types. Each is looked up by its name first, which costs nothing; when a
 * build renames it, DexKit finds the JSON parser that reads its keys and takes the class the parser
 * builds with the most constructor arguments (rule 27). An interface type is that class's own
 * interface.
 */
final class SchemaTypes {

    private SchemaTypes() {
    }

    /** The type named by feature string {@code name}; null when gone and no bridge is given. */
    static Class<?> find(Policy policy, DexKitBridge bridge, ClassLoader loader, int name, int keys, boolean intf) {
        try {
            return Class.forName(policy.featureString(name), false, loader);
        } catch (ClassNotFoundException gone) {
            return bridge == null ? null : parsed(policy, bridge, loader, keys, intf);
        }
    }

    private static Class<?> parsed(Policy policy, DexKitBridge bridge, ClassLoader loader, int keys, boolean intf) {
        try {
            List<MethodData> parsers = bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
                    .name(policy.featureString(BfAbi.FS_POST_LINK_PARSER))
                    .usingStrings(Arrays.asList(policy.featureString(keys).split(" ")), StringMatchType.Equals, false)));
            MethodData built = null;
            int most = -1;
            int tied = 0;
            for (MethodData parser : parsers) {
                for (MethodData invoked : parser.getInvokes()) {
                    if (!invoked.isConstructor() || invoked.getClassName().startsWith("java.")) {
                        continue;
                    }
                    int count = invoked.getParamTypeNames().size();
                    if (count > most) {
                        built = invoked;
                        most = count;
                        tied = 1;
                    } else if (count == most && !invoked.getClassName().equals(built.getClassName())) {
                        tied++;
                    }
                }
            }
            if (!policy.featureRule(BfAbi.FR_SCHEMA_PARSER, parsers.size(), tied)) {
                ModuleLog.log("Schema type not unique: parsers=" + parsers.size() + ", built=" + tied);
                return null;
            }
            Class<?> type = Class.forName(built.getClassName(), false, loader);
            if (intf) {
                for (Class<?> each : type.getInterfaces()) {
                    if (!each.getName().startsWith("android.")) {
                        return each;
                    }
                }
            }
            return type;
        } catch (Throwable throwable) {
            ModuleLog.log("Schema type not found: " + throwable);
            return null;
        }
    }
}
