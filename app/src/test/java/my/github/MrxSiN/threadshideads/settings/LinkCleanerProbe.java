package my.github.MrxSiN.threadshideads.settings;

import my.github.MrxSiN.threadshideads.bridge.Policy;

/** Opens the package-private link cleaner to the parity tests. */
public final class LinkCleanerProbe {
    private final LinkHooks.Cleaner cleaner;

    public LinkCleanerProbe(Policy policy) {
        cleaner = new LinkHooks.Cleaner(policy);
    }

    public String strip(String url) {
        return cleaner.strip(url);
    }

    public boolean outside(String url, boolean on) {
        return cleaner.outside(url, on);
    }
}
