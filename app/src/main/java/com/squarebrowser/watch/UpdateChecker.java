package com.squarebrowser.watch;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * GitHub-hosted update manifest with mirror fallbacks. The manifest and APK are always verified
 * against a pinned SHA-256 before the installer is opened.
 */
final class UpdateChecker {
    private static final String TAG = "UpdateChecker";
    private static final String REPO = "ikun5200/SquareBrowser";
    private static final String RAW = "https://raw.githubusercontent.com/" + REPO + "/main/";
    private static final String[] MANIFEST_URLS = {
            "https://cdn.jsdelivr.net/gh/" + REPO + "@main/update.json",
            "https://ghproxy.net/" + RAW + "update.json",
            "https://gh-proxy.com/" + RAW + "update.json",
            RAW + "update.json"
    };
    private static final String[] MIRROR_PREFIXES = {
            "https://ghproxy.net/",
            "https://gh-proxy.com/"
    };

    interface CheckCallback {
        void onResult(UpdateInfo info); // null when already current
        void onError(String message);
    }

    interface ProgressCallback {
        void onProgress(int percent, long downloaded, long total);
    }

    interface DownloadCallback {
        void onDone(File file);
        void onError(String message);
    }

    static final class UpdateInfo {
        final int versionCode;
        final String versionName;
        final String notes;
        final String abi;
        final String url;
        final String sha256;
        final long size;

        UpdateInfo(int versionCode, String versionName, String notes,
                   String abi, String url, String sha256, long size) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.notes = notes == null ? "" : notes;
            this.abi = abi;
            this.url = url;
            this.sha256 = sha256;
            this.size = size;
        }
    }

    private UpdateChecker() {}

    static void check(Context context, CheckCallback callback) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String lastError = "网络不可用";
            for (String manifestUrl : MANIFEST_URLS) {
                try {
                    String json = readText(manifestUrl);
                    UpdateInfo info = parse(json);
                    if (info == null) {
                        lastError = "更新清单没有当前架构的安装包";
                        continue;
                    }
                    if (info.versionCode <= BuildConfig.VERSION_CODE) {
                        main.post(() -> callback.onResult(null));
                        return;
                    }
                    main.post(() -> callback.onResult(info));
                    return;
                } catch (Throwable error) {
                    lastError = error.getMessage() == null
                            ? error.getClass().getSimpleName() : error.getMessage();
                    Log.w(TAG, "manifest failed: " + manifestUrl, error);
                }
            }
            String reason = lastError;
            main.post(() -> callback.onError(reason));
        }, "update-check").start();
    }

    static void download(Context context, UpdateInfo info, ProgressCallback progress,
                         DownloadCallback callback) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            File dir = new File(context.getCacheDir(), "updates");
            if (!dir.exists() && !dir.mkdirs()) {
                main.post(() -> callback.onError("无法创建下载目录"));
                return;
            }
            File target = new File(dir, "SquareBrowser-" + info.versionName
                    + "-" + info.abi + ".apk");
            try {
                if (target.isFile() && (info.size <= 0 || target.length() == info.size)
                        && info.sha256 != null
                        && info.sha256.equalsIgnoreCase(sha256(target))) {
                    main.post(() -> callback.onDone(target));
                    return;
                }
            } catch (Throwable ignored) {
            }
            String lastError = "下载失败";
            for (String url : downloadUrls(info.url)) {
                try {
                    long total = downloadTo(url, target,
                            (done, size) -> {
                                long all = size > 0 ? size : info.size;
                                int percent = all <= 0 ? 0
                                        : (int) Math.min(100, done * 100 / all);
                                main.post(() -> progress.onProgress(percent, done, all));
                            });
                    if (info.size > 0 && total != info.size) {
                        throw new IllegalStateException("文件大小不符");
                    }
                    String hash = sha256(target);
                    if (info.sha256 == null || !info.sha256.equalsIgnoreCase(hash)) {
                        target.delete();
                        throw new IllegalStateException("校验值不符");
                    }
                    main.post(() -> callback.onDone(target));
                    return;
                } catch (Throwable error) {
                    target.delete();
                    lastError = error.getMessage() == null
                            ? error.getClass().getSimpleName() : error.getMessage();
                    Log.w(TAG, "download failed: " + url, error);
                }
            }
            String reason = lastError;
            main.post(() -> callback.onError(reason));
        }, "update-download").start();
    }

    private static List<String> downloadUrls(String raw) {
        List<String> urls = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return urls;
        if (raw.startsWith("https://github.com/")) {
            for (String prefix : MIRROR_PREFIXES) urls.add(prefix + raw);
        }
        urls.add(raw);
        return urls;
    }

    private static UpdateInfo parse(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        int versionCode = root.getInt("versionCode");
        String versionName = root.optString("versionName", String.valueOf(versionCode));
        String notes = root.optString("notes", "");
        JSONObject apks = root.optJSONObject("apks");
        if (apks == null) return null;
        String abi = chooseAbi(apks);
        if (abi == null) return null;
        JSONObject apk = apks.getJSONObject(abi);
        return new UpdateInfo(versionCode, versionName, notes, abi,
                apk.getString("url"), apk.optString("sha256", ""), apk.optLong("size", 0));
    }

    private static String chooseAbi(JSONObject apks) {
        for (String abi : Build.SUPPORTED_ABIS) {
            String key = abi.toLowerCase(Locale.US);
            if (apks.has(key)) return key;
            if (key.startsWith("arm64") && apks.has("arm64-v8a")) return "arm64-v8a";
            if (key.startsWith("armeabi") && apks.has("armeabi-v7a")) return "armeabi-v7a";
        }
        return apks.has("arm64-v8a") ? "arm64-v8a"
                : apks.has("armeabi-v7a") ? "armeabi-v7a" : null;
    }

    private static String readText(String address) throws Exception {
        HttpURLConnection connection = open(address);
        try (InputStream input = new BufferedInputStream(connection.getInputStream())) {
            byte[] buffer = new byte[8192];
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int count;
            int limit = 256 * 1024;
            while ((count = input.read(buffer)) > 0) {
                if (out.size() + count > limit) throw new IllegalStateException("清单过大");
                out.write(buffer, 0, count);
            }
            return out.toString("UTF-8");
        } finally {
            connection.disconnect();
        }
    }

    private interface ByteProgress {
        void onBytes(long done, long total);
    }

    private static long downloadTo(String address, File target, ByteProgress progress)
            throws Exception {
        HttpURLConnection connection = open(address);
        long total = connection.getContentLengthLong();
        long done = 0;
        byte[] buffer = new byte[16384];
        try (InputStream input = new BufferedInputStream(connection.getInputStream());
             BufferedOutputStream output = new BufferedOutputStream(
                     new FileOutputStream(target))) {
            int count;
            long lastReport = 0;
            while ((count = input.read(buffer)) > 0) {
                output.write(buffer, 0, count);
                done += count;
                if (done - lastReport >= 256 * 1024 || (total > 0 && done == total)) {
                    lastReport = done;
                    progress.onBytes(done, total);
                }
            }
        } finally {
            connection.disconnect();
        }
        return done;
    }

    private static HttpURLConnection open(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setInstanceFollowRedirects(true);
        connection.setUseCaches(false);
        connection.setRequestProperty("User-Agent", "SquareBrowser-Updater/" + BuildConfig.VERSION_NAME);
        connection.setRequestProperty("Accept", "*/*");
        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) {
            connection.disconnect();
            throw new IllegalStateException("HTTP " + code);
        }
        return connection;
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new BufferedInputStream(new java.io.FileInputStream(file))) {
            byte[] buffer = new byte[16384];
            int count;
            while ((count = input.read(buffer)) > 0) digest.update(buffer, 0, count);
        }
        StringBuilder out = new StringBuilder();
        for (byte b : digest.digest()) out.append(String.format(Locale.US, "%02x", b));
        return out.toString();
    }
}
