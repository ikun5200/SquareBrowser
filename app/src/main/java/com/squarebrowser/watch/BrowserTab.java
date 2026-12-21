package com.squarebrowser.watch;

import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.MediaSession;

/** One tab = one GeckoSession. */
public final class BrowserTab {

    public final GeckoSession session;
    public final boolean privateMode;
    /** Latest media session reported for this tab, used to pause audio/video on deactivation. */
    public MediaSession mediaSession;

    public String title = "新标签页";
    public String url = "";
    public boolean canGoBack;
    public boolean canGoForward;
    public boolean loading;
    /** Restored tab metadata exists, but its page is only loaded once the tab is selected. */
    public boolean pendingLoad;
    public String pendingUrl;
    /** Last main-frame http(s) request, used to keep the original GitHub URL across redirects. */
    public String lastRequestUri;
    /** New-window session returned unopened to Gecko; select it once Gecko starts the page. */
    public boolean selectWhenStarted;

    public BrowserTab(GeckoSession session, boolean privateMode) {
        this.session = session;
        this.privateMode = privateMode;
    }
}
