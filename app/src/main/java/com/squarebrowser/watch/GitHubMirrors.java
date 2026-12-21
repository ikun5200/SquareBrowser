package com.squarebrowser.watch;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Built-in GitHub download mirrors with speed testing and automatic fastest-mirror selection.
 * Mirrors are transparent prefix proxies: https://mirror/https://github.com/...
 */
final class GitHubMirrors {

    static final String MODE_AUTO = "auto";
    static final String MODE_DIRECT = "direct";

    private static final long CACHE_TTL_MS = 6L * 60 * 60 * 1000L;
    private static final String TEST_URL =
            "https://github.com/ikun5200/SquareBrowser/releases/download/v2.0.1/"
                    + "SquareBrowser-2.0.1-arm64-v8a.apk";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Android 8.1; Mobile; rv:128.0) Gecko/128.0 Firefox/128.0";
    private static final Object PROBE_LOCK = new Object();

    static final class Mirror {
        final String id;
        final String name;
        final String prefix;

        Mirror(String id, String prefix) {
            this.id = id;
            this.name = id;
            this.prefix = prefix.endsWith("/") ? prefix : prefix + "/";
        }
    }

    // Verified working/major community mirrors. Dead or blocked ones simply fail the quick probe
    // and are skipped automatically; the direct GitHub URL is always the final fallback.
    static final Mirror[] MIRRORS = {
            new Mirror("gh-proxy.com", "https://gh-proxy.com/"),
            new Mirror("ghfast.top", "https://ghfast.top/"),
            new Mirror("ghproxy.net", "https://ghproxy.net/"),
            new Mirror("gh-proxy.org", "https://gh-proxy.org/"),
            new Mirror("hk.gh-proxy.org", "https://hk.gh-proxy.org/"),
            new Mirror("cors.isteed.cc", "https://cors.isteed.cc/"),
            new Mirror("fastgit.cc", "https://fastgit.cc/")
    };

    static final class TestResult {
        final String id;
        final boolean ok;
        final long speedBps;
        final long latencyMs;
        final long bytes;
        final String error;

        TestResult(String id, boolean ok, long speedBps, long latencyMs,
                   long bytes, String error) {
            this.id = id;
            this.ok = ok;
            this.speedBps = speedBps;
            this.latencyMs = latencyMs;
            this.bytes = bytes;
            this.error = error == null ? "" : error;
        }
    }

    static final class Snapshot {
        final long time;
        final List<TestResult> results;

        Snapshot(long time, List<TestResult> results) {
            this.time = time;
            this.results = results;
        }
    }

    interface TestListener {
        void onProgress(int index, int total, TestResult result);
        void onDone(Snapshot snapshot);
    }

    private static final Comparator<TestResult> RESULT_ORDER =
            new Comparator<TestResult>() {
                @Override
                public int compare(TestResult a, TestResult b) {
                    if (a.ok != b.ok) return a.ok ? -1 : 1;
                    if (a.ok) {
                        int cmp = Long.compare(b.speedBps, a.speedBps);
                        if (cmp != 0) return cmp;
                        cmp = Long.compare(a.latencyMs, b.latencyMs);
                        if (cmp != 0) return cmp;
                    }
                    return a.id.compareTo(b.id);
                }
            };

    private GitHubMirrors() {}

    static Mirror byId(String id) {
        if (id == null) return null;
        for (Mirror mirror : MIRRORS) {
            if (mirror.id.equals(id)) return mirror;
        }
        return null;
    }

    static String mirrorName(String id) {
        Mirror mirror = byId(id);
        return mirror == null ? (id == null ? "" : id) : mirror.name;
    }

    static boolean isGitHubDownloadUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            URL url = new URL(rawUrl);
            String protocol = url.getProtocol();
            if (!"https".equalsIgnoreCase(protocol) && !"http".equalsIgnoreCase(protocol)) {
                return false;
            }
            String host = url.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.US);
            return host.equals("github.com")
                    || host.equals("www.github.com")
                    || host.equals("raw.githubusercontent.com")
                    || host.equals("raw.github.com")
                    || host.equals("gist.githubusercontent.com")
                    || host.equals("codeload.github.com")
                    || host.equals("objects.githubusercontent.com")
                    || host.equals("release-assets.githubusercontent.com")
                    || host.equals("github-releases.githubusercontent.com");
        } catch (Exception ignored) {
            return false;
        }
    }

    /** True for short-lived signed GitHub asset URLs that replace the original release URL. */
    static boolean isSignedGitHubAssetUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            String host = new URL(rawUrl).getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.US);
            return host.equals("objects.githubusercontent.com")
                    || host.equals("release-assets.githubusercontent.com")
                    || host.equals("github-releases.githubusercontent.com");
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Original release/archive/raw URLs worth mirrors; narrower than any github.com page URL. */
    static boolean isGitHubAssetUrl(String rawUrl) {
        if (!isGitHubDownloadUrl(rawUrl)) return false;
        try {
            URL url = new URL(rawUrl);
            String host = url.getHost().toLowerCase(Locale.US);
            if (host.equals("github.com") || host.equals("www.github.com")) {
                String path = url.getPath() == null ? "" : url.getPath();
                return path.contains("/releases/download/")
                        || path.contains("/releases/latest/download/")
                        || path.contains("/archive/")
                        || path.contains("/zipball/")
                        || path.contains("/tarball/");
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Returns download candidates in order: selected/ranked mirror(s), remaining mirrors, then
     * direct GitHub. A small Range probe runs when auto mode has no fresh speed-test snapshot.
     */
    static List<String> resolveUrls(Context context, String originalUrl) {
        return resolveUrls(context, originalUrl, true);
    }

    static List<String> resolveUrls(Context context, String originalUrl, boolean allowProbe) {
        List<String> out = new ArrayList<>();
        if (!isGitHubDownloadUrl(originalUrl)) {
            out.add(originalUrl);
            return out;
        }
        Store store = new Store(context);
        String mode = store.githubMirror();
        if (MODE_DIRECT.equals(mode)) {
            out.add(originalUrl);
            logSelection(mode, out);
            return out;
        }
        Mirror selected = byId(mode);
        if (selected != null) {
            out.add(selected.prefix + originalUrl);
            out.add(originalUrl);
            logSelection(mode, out);
            return out;
        }

        Snapshot snapshot = loadSnapshot(store);
        if (!isFresh(snapshot) && allowProbe) {
            snapshot = probeAndSave(context, store, originalUrl);
        }
        List<TestResult> ranked = new ArrayList<>();
        if (snapshot != null) ranked.addAll(snapshot.results);
        Collections.sort(ranked, RESULT_ORDER);

        Set<String> added = new HashSet<>();
        for (TestResult result : ranked) {
            if (!result.ok) continue;
            Mirror mirror = byId(result.id);
            if (mirror != null && added.add(mirror.id)) {
                out.add(mirror.prefix + originalUrl);
            }
        }
        for (TestResult result : ranked) {
            if (result.ok) continue;
            Mirror mirror = byId(result.id);
            if (mirror != null && added.add(mirror.id)) {
                out.add(mirror.prefix + originalUrl);
            }
        }
        for (Mirror mirror : MIRRORS) {
            if (added.add(mirror.id)) out.add(mirror.prefix + originalUrl);
        }
        out.add(originalUrl);
        logSelection(mode, out);
        return out;
    }

    private static void logSelection(String mode, List<String> candidates) {
        if (candidates.isEmpty()) return;
        String first = candidates.get(0);
        String mirror = "direct";
        for (Mirror item : MIRRORS) {
            if (first.startsWith(item.prefix)) {
                mirror = item.id;
                break;
            }
        }
        Log.d("GitHubMirrors", "mode=" + mode + " first=" + mirror
                + " candidates=" + candidates.size());
    }

    static String settingLabel(Store store) {
        String mode = store.githubMirror();
        if (MODE_DIRECT.equals(mode)) return "直连（不使用镜像）";
        Mirror selected = byId(mode);
        if (selected != null) return selected.name;
        TestResult best = fastest(loadSnapshot(store));
        return best == null ? "自动（选择最快）" : "自动 · " + mirrorName(best.id);
    }

    static TestResult fastest(Snapshot snapshot) {
        if (snapshot == null) return null;
        List<TestResult> sorted = new ArrayList<>(snapshot.results);
        Collections.sort(sorted, RESULT_ORDER);
        for (TestResult result : sorted) {
            if (result.ok) return result;
        }
        return null;
    }

    static TestResult resultFor(Snapshot snapshot, String mirrorId) {
        if (snapshot == null || mirrorId == null) return null;
        for (TestResult result : snapshot.results) {
            if (mirrorId.equals(result.id)) return result;
        }
        return null;
    }

    static Snapshot loadSnapshot(Context context) {
        return loadSnapshot(new Store(context));
    }

    private static Snapshot loadSnapshot(Store store) {
        String raw = store.mirrorTestJson();
        if (raw == null || raw.isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(raw);
            long time = root.optLong("time", 0L);
            JSONArray array = root.optJSONArray("results");
            List<TestResult> results = new ArrayList<>();
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.optJSONObject(i);
                    if (item == null) continue;
                    String id = item.optString("id", "");
                    if (byId(id) == null) continue;
                    results.add(new TestResult(
                            id,
                            item.optBoolean("ok", false),
                            item.optLong("speed", 0L),
                            item.optLong("latency", 0L),
                            item.optLong("bytes", 0L),
                            item.optString("error", "")));
                }
            }
            return new Snapshot(time, results);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void saveSnapshot(Store store, Snapshot snapshot) {
        if (snapshot == null) return;
        try {
            JSONObject root = new JSONObject();
            root.put("time", snapshot.time);
            JSONArray array = new JSONArray();
            for (TestResult result : snapshot.results) {
                JSONObject item = new JSONObject();
                item.put("id", result.id);
                item.put("ok", result.ok);
                item.put("speed", result.speedBps);
                item.put("latency", result.latencyMs);
                item.put("bytes", result.bytes);
                item.put("error", result.error);
                array.put(item);
            }
            root.put("results", array);
            store.setMirrorTestJson(root.toString());
        } catch (Exception ignored) {
        }
    }

    private static boolean isFresh(Snapshot snapshot) {
        if (snapshot == null || snapshot.time <= 0L) return false;
        long age = System.currentTimeMillis() - snapshot.time;
        return age >= 0 && age <= CACHE_TTL_MS;
    }

    private static Snapshot probeAndSave(Context context, Store store, String url) {
        synchronized (PROBE_LOCK) {
            Snapshot existing = loadSnapshot(store);
            if (isFresh(existing)) return existing;
            List<TestResult> results = probeAll(url);
            Snapshot snapshot = new Snapshot(System.currentTimeMillis(), results);
            saveSnapshot(store, snapshot);
            return snapshot;
        }
    }

    private static List<TestResult> probeAll(final String originalUrl) {
        ExecutorService pool = Executors.newFixedThreadPool(MIRRORS.length);
        List<Future<TestResult>> futures = new ArrayList<>();
        for (final Mirror mirror : MIRRORS) {
            futures.add(pool.submit(() ->
                    testMirror(mirror, originalUrl, 131072, 2600, 3500)));
        }
        List<TestResult> results = new ArrayList<>();
        for (int i = 0; i < MIRRORS.length; i++) {
            Mirror mirror = MIRRORS[i];
            try {
                results.add(futures.get(i).get(5000, TimeUnit.MILLISECONDS));
            } catch (Exception error) {
                futures.get(i).cancel(true);
                results.add(new TestResult(mirror.id, false, 0L, 5000L, 0L, "超时"));
            }
        }
        pool.shutdownNow();
        return results;
    }

    /** Runs the full speed test sequentially so mirrors do not compete for bandwidth. */
    static void runSpeedTest(Context context, TestListener listener) {
        final Context appContext = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            List<TestResult> results = new ArrayList<>();
            int total = MIRRORS.length;
            for (int i = 0; i < total; i++) {
                if (Thread.currentThread().isInterrupted()) return;
                TestResult result = testMirror(MIRRORS[i], TEST_URL, 262144, 4000, 6000);
                results.add(result);
                if (listener != null) listener.onProgress(i, total, result);
            }
            Snapshot snapshot = new Snapshot(
                    System.currentTimeMillis(), new ArrayList<>(results));
            saveSnapshot(new Store(appContext), snapshot);
            if (listener != null) listener.onDone(snapshot);
        }, "mirror-speed-test");
        thread.start();
    }

    private static TestResult testMirror(Mirror mirror, String originalUrl,
                                         int maxBytes, int connectTimeout, int readTimeout) {
        long start = System.nanoTime();
        HttpURLConnection connection = null;
        try {
            URL url = new URL(mirror.prefix + originalUrl);
            connection = (HttpURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(connectTimeout);
            connection.setReadTimeout(readTimeout);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Accept", "*/*");
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("Range", "bytes=0-" + (maxBytes - 1));
            int code = connection.getResponseCode();
            if (code != 200 && code != 206) {
                throw new IOException("HTTP " + code);
            }
            long firstByte = -1L;
            long bytes = 0L;
            byte[] buffer = new byte[16384];
            try (InputStream input = connection.getInputStream()) {
                while (bytes < maxBytes) {
                    int want = (int) Math.min(buffer.length, maxBytes - bytes);
                    int count = input.read(buffer, 0, want);
                    if (count < 0) break;
                    if (count == 0) continue;
                    if (firstByte < 0L) firstByte = System.nanoTime();
                    bytes += count;
                }
            }
            long end = System.nanoTime();
            if (bytes <= 0L) throw new IOException("没有返回内容");
            long minBytes = maxBytes >= 65536 ? 16384L : 1L;
            if (bytes < Math.min(maxBytes, minBytes)) {
                throw new IOException("返回内容过短");
            }
            if (firstByte < 0L) firstByte = end;
            long latencyMs = Math.max(1L, (firstByte - start) / 1_000_000L);
            long elapsedMs = Math.max(1L, (end - start) / 1_000_000L);
            long speedBps = bytes * 1000L / elapsedMs;
            return new TestResult(mirror.id, true, speedBps, latencyMs, bytes, "");
        } catch (Throwable error) {
            String message = error.getMessage();
            if (message == null || message.isEmpty()) {
                message = error.getClass().getSimpleName();
            }
            return new TestResult(mirror.id, false, 0L,
                    Math.max(1L, (System.nanoTime() - start) / 1_000_000L), 0L, message);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
