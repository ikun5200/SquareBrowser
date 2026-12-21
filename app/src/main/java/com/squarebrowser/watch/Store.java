package com.squarebrowser.watch;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Small persistence layer: settings, bookmarks, history, downloads and last session. */
public final class Store {

    private static final String PREF = "square_browser";

    public static final int SEARCH_BING = 0;
    public static final int SEARCH_BAIDU = 1;
    public static final int SEARCH_GOOGLE = 2;
    public static final int SEARCH_DUCK = 3;

    public static final String[] SEARCH_NAMES = {"Bing", "百度", "Google", "DuckDuckGo"};
    public static final String[] SEARCH_URLS = {
            "https://www.bing.com/search?q=",
            "https://www.baidu.com/s?wd=",
            "https://www.google.com/search?q=",
            "https://duckduckgo.com/?q="
    };

    public static final int PAGE_MODE_MOBILE = 0;
    public static final int PAGE_MODE_FIT = 1;
    public static final int PAGE_MODE_DESKTOP = 2;
    public static final String[] PAGE_MODE_NAMES = {"手机", "适屏", "桌面版"};

    public static final int DOH_MODE_OFF = 0;
    public static final int DOH_MODE_FIRST = 1;
    public static final int DOH_MODE_ONLY = 2;
    public static final String[] DOH_MODE_NAMES = {"关", "优先", "仅 DoH"};

    public static final int DOH_PROVIDER_DNSSB = 0;
    public static final int DOH_PROVIDER_DNSSB_DOMAIN = 1;
    public static final int DOH_PROVIDER_CLOUDFLARE = 2;
    public static final int DOH_PROVIDER_CLOUDFLARE_IP = 3;
    public static final int DOH_PROVIDER_QUAD9 = 4;
    public static final int DOH_PROVIDER_OPENDNS = 5;
    public static final int DOH_PROVIDER_CONTROLD = 6;
    public static final int DOH_PROVIDER_LINUXDO = 7;
    public static final int DOH_PROVIDER_LINUXDO_PLUS = 8;
    public static final int DOH_PROVIDER_CUSTOM = 9;

    public static final String[] DOH_PROVIDER_NAMES = {
            "DNS.SB IP", "DNS.SB 域名", "Cloudflare", "Cloudflare IP",
            "Quad9", "OpenDNS", "ControlD", "Linux.do",
            "Linux.do Plus（旧）", "自定义"
    };

    public static final String[] DOH_PROVIDER_URLS = {
            "https://185.222.222.222/dns-query",
            "https://doh.dns.sb/dns-query",
            "https://cloudflare-dns.com/dns-query",
            "https://1.1.1.1/dns-query",
            "https://dns.quad9.net/dns-query",
            "https://doh.opendns.com/dns-query",
            "https://freedns.controld.com/p0",
            "https://edge.1molchuan.top/linuxdo",
            "https://edge.1molchuan.top/plus",
            ""
    };

    private final SharedPreferences prefs;

    public Store(Context context) {
        prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        migrateDohProvider();
    }

    private void migrateDohProvider() {
        if (prefs.getBoolean("doh_provider_v2", false)) return;
        int old = prefs.getInt("doh_provider", DOH_PROVIDER_DNSSB);
        int migrated = old == 7 ? DOH_PROVIDER_CUSTOM : old;
        prefs.edit()
                .putInt("doh_provider", migrated)
                .putBoolean("doh_provider_v2", true)
                .apply();
    }

    // ---------------------------------------------------------------------
    // Settings
    // ---------------------------------------------------------------------

    public boolean jsEnabled() {
        return prefs.getBoolean("js", true);
    }

    public void setJsEnabled(boolean value) {
        prefs.edit().putBoolean("js", value).apply();
    }

    public boolean trackingProtection() {
        return prefs.getBoolean("tracking", true);
    }

    public void setTrackingProtection(boolean value) {
        prefs.edit().putBoolean("tracking", value).apply();
    }

    public int searchEngine() {
        int value = prefs.getInt("search", SEARCH_BING);
        if (value < 0 || value >= SEARCH_NAMES.length) {
            return SEARCH_BING;
        }
        return value;
    }

    public void setSearchEngine(int value) {
        prefs.edit().putInt("search", value).apply();
    }

    public boolean restoreSession() {
        return prefs.getBoolean("restore", true);
    }

    public void setRestoreSession(boolean value) {
        prefs.edit().putBoolean("restore", value).apply();
    }

    public boolean privateDefault() {
        return prefs.getBoolean("private_default", false);
    }

    public void setPrivateDefault(boolean value) {
        prefs.edit().putBoolean("private_default", value).apply();
    }

    public int dohMode() {
        int value = prefs.getInt("doh_mode", DOH_MODE_FIRST);
        return value >= 0 && value < DOH_MODE_NAMES.length ? value : DOH_MODE_FIRST;
    }

    public void setDohMode(int value) {
        int clamped = Math.max(DOH_MODE_OFF, Math.min(DOH_MODE_ONLY, value));
        prefs.edit().putInt("doh_mode", clamped).apply();
    }

    public int dohProvider() {
        int value = prefs.getInt("doh_provider", DOH_PROVIDER_DNSSB);
        return value >= 0 && value < DOH_PROVIDER_NAMES.length
                ? value : DOH_PROVIDER_DNSSB;
    }

    public void setDohProvider(int value) {
        int clamped = Math.max(0, Math.min(DOH_PROVIDER_NAMES.length - 1, value));
        prefs.edit().putInt("doh_provider", clamped).apply();
    }

    public String dohCustomUrl() {
        return prefs.getString("doh_custom_url", "");
    }

    public void setDohCustomUrl(String value) {
        prefs.edit().putString("doh_custom_url", value == null ? "" : value).apply();
    }

    public String dohUrl() {
        int provider = dohProvider();
        if (provider == DOH_PROVIDER_CUSTOM) {
            String custom = dohCustomUrl();
            return custom == null || custom.isEmpty()
                    ? DOH_PROVIDER_URLS[DOH_PROVIDER_DNSSB] : custom;
        }
        return DOH_PROVIDER_URLS[provider];
    }

    public String dohProviderName() {
        int provider = dohProvider();
        if (provider == DOH_PROVIDER_CUSTOM) {
            String custom = dohCustomUrl();
            return custom == null || custom.isEmpty() ? "自定义（未设置）" : "自定义";
        }
        return DOH_PROVIDER_NAMES[provider];
    }

    public boolean passwordsEnabled() {
        return prefs.getBoolean("passwords_enabled", true);
    }

    public void setPasswordsEnabled(boolean value) {
        prefs.edit().putBoolean("passwords_enabled", value).apply();
    }

    public boolean forceDark() {
        return prefs.getBoolean("force_dark", false);
    }

    public void setForceDark(boolean value) {
        prefs.edit().putBoolean("force_dark", value).apply();
    }

    public int pageMode() {
        if (prefs.contains("page_mode")) {
            int value = prefs.getInt("page_mode", PAGE_MODE_MOBILE);
            if (value < PAGE_MODE_MOBILE || value > PAGE_MODE_DESKTOP) {
                return PAGE_MODE_MOBILE;
            }
            return value;
        }
        return prefs.getBoolean("desktop", false) ? PAGE_MODE_DESKTOP : PAGE_MODE_MOBILE;
    }

    public void setPageMode(int value) {
        int clamped = Math.max(PAGE_MODE_MOBILE, Math.min(PAGE_MODE_DESKTOP, value));
        prefs.edit().putInt("page_mode", clamped).apply();
    }

    public boolean desktopMode() {
        return pageMode() == PAGE_MODE_DESKTOP;
    }

    public void setDesktopMode(boolean value) {
        setPageMode(value ? PAGE_MODE_DESKTOP : PAGE_MODE_MOBILE);
    }

    public String homeUrl() {
        return prefs.getString("home_url", "");
    }

    public void setHomeUrl(String value) {
        prefs.edit().putString("home_url", value == null ? "" : value).apply();
    }

    public boolean keepScreenOn() {
        return prefs.getBoolean("keep_screen_on", false);
    }

    public void setKeepScreenOn(boolean value) {
        prefs.edit().putBoolean("keep_screen_on", value).apply();
    }

    /** 0 means automatic (3 on low-RAM devices, 5 otherwise). */
    public int tabLimit() {
        return prefs.getInt("tab_limit", 0);
    }

    public void setTabLimit(int value) {
        prefs.edit().putInt("tab_limit", Math.max(0, value)).apply();
    }

    public String githubMirror() {
        String value = prefs.getString("github_mirror", "auto");
        return value == null || value.isEmpty() ? "auto" : value;
    }

    public void setGithubMirror(String value) {
        prefs.edit().putString("github_mirror",
                value == null || value.isEmpty() ? "auto" : value).apply();
    }

    public String mirrorTestJson() {
        return prefs.getString("mirror_test", "");
    }

    public void setMirrorTestJson(String value) {
        prefs.edit().putString("mirror_test", value == null ? "" : value).apply();
    }

    // ---------------------------------------------------------------------
    // Bookmarks
    // ---------------------------------------------------------------------

    public static final class Bookmark {
        public final String title;
        public final String url;

        Bookmark(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }

    public List<Bookmark> bookmarks() {
        List<Bookmark> result = new ArrayList<>();
        JSONArray array = readArray("bookmarks");
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String url = item.optString("url", "");
            if (url.isEmpty()) continue;
            result.add(new Bookmark(item.optString("title", url), url));
        }
        return result;
    }

    public boolean isBookmarked(String url) {
        for (Bookmark bookmark : bookmarks()) {
            if (bookmark.url.equals(url)) return true;
        }
        return false;
    }

    public boolean addBookmark(String title, String url) {
        if (url == null || url.isEmpty() || isBookmarked(url)) return false;
        JSONArray array = readArray("bookmarks");
        JSONArray out = new JSONArray();
        JSONObject item = new JSONObject();
        try {
            item.put("title", title == null || title.isEmpty() ? url : title);
            item.put("url", url);
            out.put(item);
            for (int i = 0; i < array.length(); i++) out.put(array.get(i));
        } catch (Exception ignored) {
            return false;
        }
        prefs.edit().putString("bookmarks", out.toString()).apply();
        return true;
    }

    public void removeBookmark(String url) {
        JSONArray array = readArray("bookmarks");
        JSONArray out = new JSONArray();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            if (!url.equals(item.optString("url", ""))) out.put(item);
        }
        prefs.edit().putString("bookmarks", out.toString()).apply();
    }

    // ---------------------------------------------------------------------
    // History
    // ---------------------------------------------------------------------

    public static final class HistoryItem {
        public final String title;
        public final String url;
        public final long time;

        HistoryItem(String title, String url, long time) {
            this.title = title;
            this.url = url;
            this.time = time;
        }
    }

    public List<HistoryItem> history() {
        List<HistoryItem> result = new ArrayList<>();
        JSONArray array = readArray("history");
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String url = item.optString("url", "");
            if (url.isEmpty()) continue;
            result.add(new HistoryItem(
                    item.optString("title", url),
                    url,
                    item.optLong("time", 0L)));
        }
        return result;
    }

    public void addHistory(String title, String url) {
        if (url == null || url.isEmpty()) return;
        JSONArray array = readArray("history");
        JSONArray out = new JSONArray();
        long now = System.currentTimeMillis();
        try {
            JSONObject first = array.length() > 0 ? array.optJSONObject(0) : null;
            if (first != null && url.equals(first.optString("url", ""))) {
                first.put("title", title == null || title.isEmpty() ? url : title);
                first.put("time", now);
                for (int i = 0; i < array.length(); i++) out.put(array.get(i));
            } else {
                JSONObject item = new JSONObject();
                item.put("title", title == null || title.isEmpty() ? url : title);
                item.put("url", url);
                item.put("time", now);
                out.put(item);
                for (int i = 0; i < array.length() && out.length() < 300; i++) {
                    out.put(array.get(i));
                }
            }
        } catch (Exception ignored) {
            return;
        }
        prefs.edit().putString("history", out.toString()).apply();
    }

    public void removeHistory(String url) {
        JSONArray array = readArray("history");
        JSONArray out = new JSONArray();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            if (!url.equals(item.optString("url", ""))) out.put(item);
        }
        prefs.edit().putString("history", out.toString()).apply();
    }

    public void clearHistory() {
        prefs.edit().putString("history", "[]").apply();
    }

    // ---------------------------------------------------------------------
    // Downloads
    // ---------------------------------------------------------------------

    public static final class DownloadItem {
        public final String name;
        public final String path;
        public final String mime;
        public final String uri;
        public final long time;
        public final long size;

        DownloadItem(
                String name,
                String path,
                String mime,
                String uri,
                long time,
                long size) {
            this.name = name;
            this.path = path;
            this.mime = mime;
            this.uri = uri;
            this.time = time;
            this.size = size;
        }
    }

    public List<DownloadItem> downloads() {
        List<DownloadItem> result = new ArrayList<>();
        JSONArray array = readArray("downloads");
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String path = item.optString("path", "");
            String uri = item.optString("uri", "");
            if (path.isEmpty() && uri.isEmpty()) continue;
            result.add(new DownloadItem(
                    item.optString("name", uri.isEmpty() ? path : uri),
                    path,
                    item.optString("mime", ""),
                    uri,
                    item.optLong("time", 0L),
                    item.optLong("size", 0L)));
        }
        return result;
    }

    public void addDownload(String name, String path, long size) {
        addDownload(name, path, "", "", size);
    }

    public void addDownload(
            String name, String path, String mime, String uri, long size) {
        String key = uri != null && !uri.isEmpty() ? uri : path;
        if (key == null || key.isEmpty()) return;
        JSONArray array = readArray("downloads");
        JSONArray out = new JSONArray();
        try {
            JSONObject item = new JSONObject();
            item.put("name", name == null ? "" : name);
            item.put("path", path == null ? "" : path);
            item.put("mime", mime == null ? "" : mime);
            item.put("uri", uri == null ? "" : uri);
            item.put("time", System.currentTimeMillis());
            item.put("size", size);
            out.put(item);
            for (int i = 0; i < array.length() && out.length() < 100; i++) {
                JSONObject old = array.optJSONObject(i);
                if (old != null && !key.equals(downloadKey(old))) {
                    out.put(old);
                }
            }
        } catch (Exception ignored) {
            return;
        }
        prefs.edit().putString("downloads", out.toString()).apply();
    }

    public void removeDownload(DownloadItem item) {
        if (item == null) return;
        String key = item.uri != null && !item.uri.isEmpty() ? item.uri : item.path;
        if (key == null || key.isEmpty()) return;
        JSONArray array = readArray("downloads");
        JSONArray out = new JSONArray();
        for (int i = 0; i < array.length(); i++) {
            JSONObject old = array.optJSONObject(i);
            if (old == null) continue;
            if (!key.equals(downloadKey(old))) out.put(old);
        }
        prefs.edit().putString("downloads", out.toString()).apply();
    }

    public void removeDownload(String path) {
        JSONArray array = readArray("downloads");
        JSONArray out = new JSONArray();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            if (!path.equals(item.optString("path", ""))) out.put(item);
        }
        prefs.edit().putString("downloads", out.toString()).apply();
    }

    // ---------------------------------------------------------------------
    // Last session
    // ---------------------------------------------------------------------

    public void saveTabs(List<String> urls, int currentIndex) {
        JSONArray array = new JSONArray();
        for (String url : urls) {
            if (url != null && !url.isEmpty()) array.put(url);
        }
        prefs.edit()
                .putString("tabs", array.toString())
                .putInt("tab_index", Math.max(0, currentIndex))
                .apply();
    }

    public List<String> savedTabs() {
        List<String> result = new ArrayList<>();
        JSONArray array = readArray("tabs");
        for (int i = 0; i < array.length() && result.size() < 8; i++) {
            String url = array.optString(i, "");
            if (!url.isEmpty()) result.add(url);
        }
        return result;
    }

    public int savedTabIndex() {
        return Math.max(0, prefs.getInt("tab_index", 0));
    }

    // ---------------------------------------------------------------------

    private static String downloadKey(JSONObject item) {
        String uri = item.optString("uri", "");
        return uri.isEmpty() ? item.optString("path", "") : uri;
    }

    private JSONArray readArray(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }
}
