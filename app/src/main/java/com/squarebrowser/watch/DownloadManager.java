package com.squarebrowser.watch;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * App-scoped persistent download engine. Tasks survive Activity recreation and process restart;
 * unfinished tasks are restored and resumed on next launch. Supports pause/resume via HTTP Range.
 */
public final class DownloadManager {

    private static final String TAG = "DownloadManager";
    private static final String PREFS = "download_tasks";
    private static final String KEY_TASKS = "tasks";
    private static final int MAX_CONCURRENT = 2;
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Android 8.1; Mobile; rv:128.0) Gecko/128.0 Firefox/128.0";
    private static DownloadManager sInstance;

    public interface Listener {
        void onDownloadsChanged();
        void onDownloadFinished(String name, boolean isApk);
    }

    public static final class Task {
        public static final int STATUS_QUEUED = 0;
        public static final int STATUS_DOWNLOADING = 1;
        public static final int STATUS_PAUSED = 2;
        public static final int STATUS_SAVING = 3;
        public static final int STATUS_FAILED = 4;

        public final String id;
        public final String name;
        public final String url;
        public final String referer;
        public final long createdAt;
        public volatile String mime;
        public volatile int status;
        public volatile long total;
        public volatile long done;
        public volatile long speedBps;
        public volatile long updatedAt;
        public volatile String error;
        public volatile String etag;
        public volatile String lastModified;
        public volatile boolean resumable;
        volatile boolean cancelRequested;
        transient InputStream geckoBody;
        transient boolean useGeckoStream;

        Task(String id, String name, String mime, String url, String referer, long createdAt) {
            this.id = id;
            this.name = name;
            this.mime = mime == null ? "" : mime;
            this.url = url == null ? "" : url;
            this.referer = referer == null ? "" : referer;
            this.createdAt = createdAt;
            this.total = -1L;
            this.done = 0L;
            this.updatedAt = createdAt;
            this.error = "";
            this.etag = "";
            this.lastModified = "";
            this.resumable = isHttpUrl(this.url);
        }

        public int percent() {
            long knownTotal = total;
            long current = done;
            if (knownTotal <= 0L) return -1;
            long value = current * 100L / knownTotal;
            if (value < 0L) return 0;
            if (value > 100L) return 100;
            return (int) value;
        }
    }

    private static final class SavedFile {
        final String name;
        final String path;
        final String mime;
        final String uri;
        final long size;

        SavedFile(String name, String path, String mime, String uri, long size) {
            this.name = name;
            this.path = path == null ? "" : path;
            this.mime = mime == null ? "" : mime;
            this.uri = uri == null ? "" : uri;
            this.size = size;
        }
    }

    private final Context appContext;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();
    private final Object notifyLock = new Object();
    private final ArrayList<Task> tasks = new ArrayList<>();
    private final HashMap<String, Worker> workers = new HashMap<>();
    private final ArrayDeque<String> queue = new ArrayDeque<>();
    private boolean progressNotifyPending;

    private DownloadManager(Context context) {
        appContext = context.getApplicationContext();
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        synchronized (lock) {
            restoreLocked();
        }
        startNext();
    }

    public static synchronized DownloadManager get(Context context) {
        if (sInstance == null) {
            sInstance = new DownloadManager(context.getApplicationContext());
        }
        return sInstance;
    }

    public void addListener(Listener listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    public void removeListener(Listener listener) {
        if (listener != null) listeners.remove(listener);
    }

    public List<Task> activeTasks() {
        synchronized (lock) {
            List<Task> copy = new ArrayList<>(tasks);
            Collections.sort(copy, new Comparator<Task>() {
                @Override
                public int compare(Task a, Task b) {
                    int rankA = statusRank(a.status);
                    int rankB = statusRank(b.status);
                    if (rankA != rankB) return rankA - rankB;
                    return Long.compare(b.createdAt, a.createdAt);
                }
            });
            return copy;
        }
    }

    private static int statusRank(int status) {
        switch (status) {
            case Task.STATUS_DOWNLOADING: return 0;
            case Task.STATUS_QUEUED: return 1;
            case Task.STATUS_SAVING: return 2;
            case Task.STATUS_PAUSED: return 3;
            default: return 4;
        }
    }

    /**
     * Starts a download. Non-GitHub HTTP responses use Gecko's authenticated response stream first
     * and fall back to HTTP Range on pause/restart; GitHub downloads go through mirrors directly.
     */
    public Task enqueue(String url, String name, String mime, long total,
                        String referer, InputStream geckoBody) {
        String cleanName = sanitizeFileName(name);
        String cleanMime = mime == null ? "" : mime;
        if (isApkName(cleanName)) cleanMime = APK_MIME;
        String cleanUrl = url == null ? "" : url;
        boolean http = isHttpUrl(cleanUrl);
        boolean github = GitHubMirrors.isGitHubDownloadUrl(cleanUrl);
        InputStream firstBody = null;
        if (http && !github) {
            firstBody = geckoBody;
        } else {
            closeQuietly(geckoBody);
        }
        if (!http && firstBody == null) return null;
        if (http && github && geckoBody != null) {
            // geckoBody was already closed above; mirrors/releases are fetched with Range support.
        }
        long now = System.currentTimeMillis();
        String id = now + "-" + Integer.toHexString(new Random().nextInt(0x7fffffff));
        Task task = new Task(id, cleanName, cleanMime, cleanUrl, referer, now);
        task.total = total > 0L ? total : -1L;
        task.geckoBody = firstBody;
        task.useGeckoStream = firstBody != null;
        synchronized (lock) {
            tasks.add(0, task);
            queue.add(task.id);
            persistLocked();
        }
        notifyListeners();
        startNext();
        return task;
    }

    public void pause(String id) {
        Worker worker;
        synchronized (lock) {
            Task task = findLocked(id);
            if (task == null) return;
            if (task.status != Task.STATUS_DOWNLOADING && task.status != Task.STATUS_QUEUED) {
                return;
            }
            task.status = Task.STATUS_PAUSED;
            task.speedBps = 0L;
            task.updatedAt = System.currentTimeMillis();
            queue.remove(id);
            File part = partFile(task);
            if (part.isFile()) {
                long length = part.length();
                task.done = task.total > 0L ? Math.min(length, task.total) : length;
            }
            worker = workers.get(id);
            persistLocked();
        }
        if (worker != null) worker.abort();
        notifyListeners();
    }

    public void resume(String id) {
        boolean queued = false;
        synchronized (lock) {
            Task task = findLocked(id);
            if (task == null) return;
            if (task.status != Task.STATUS_PAUSED && task.status != Task.STATUS_FAILED) {
                return;
            }
            if (!isHttpUrl(task.url)) {
                task.status = Task.STATUS_FAILED;
                task.error = "该链接不支持断点续传";
                task.speedBps = 0L;
                persistLocked();
            } else {
                File part = partFile(task);
                task.done = part.isFile() ? part.length() : 0L;
                if (task.total > 0L && task.done > task.total) task.done = 0L;
                task.status = Task.STATUS_QUEUED;
                task.error = "";
                task.speedBps = 0L;
                task.updatedAt = System.currentTimeMillis();
                if (!queue.contains(id)) queue.add(id);
                persistLocked();
                queued = true;
            }
        }
        notifyListeners();
        if (queued) startNext();
    }

    public void cancel(String id) {
        Worker worker;
        Task task;
        synchronized (lock) {
            task = findLocked(id);
            if (task == null) return;
            if (task.status == Task.STATUS_SAVING) return;
            task.cancelRequested = true;
            tasks.remove(task);
            queue.remove(id);
            worker = workers.get(id);
            persistLocked();
        }
        if (worker != null) {
            worker.abort();
        } else {
            File part = partFile(task);
            if (part.isFile()) part.delete();
            closeQuietly(task.geckoBody);
            task.geckoBody = null;
        }
        notifyListeners();
        if (worker == null) startNext();
    }

    private Task findLocked(String id) {
        if (id == null) return null;
        for (Task task : tasks) {
            if (id.equals(task.id)) return task;
        }
        return null;
    }

    private File partFile(Task task) {
        File directory = new File(appContext.getFilesDir(), "downloads");
        if (!directory.exists()) directory.mkdirs();
        return new File(directory, task.id + ".part");
    }

    private void startNext() {
        List<Worker> starts = new ArrayList<>();
        synchronized (lock) {
            int attempts = queue.size();
            while (workers.size() < MAX_CONCURRENT && attempts-- > 0 && !queue.isEmpty()) {
                String id = queue.poll();
                Task task = findLocked(id);
                if (task == null || task.status != Task.STATUS_QUEUED) continue;
                // A paused worker may still be unwinding from its socket read. Keep the task
                // queued until that worker exits so two threads never write the same .part file.
                if (workers.containsKey(id)) {
                    queue.addLast(id);
                    continue;
                }
                task.status = Task.STATUS_DOWNLOADING;
                task.error = "";
                task.speedBps = 0L;
                task.updatedAt = System.currentTimeMillis();
                File part = partFile(task);
                if (part.isFile()) {
                    long length = part.length();
                    task.done = task.total > 0L ? Math.min(length, task.total) : length;
                }
                Worker worker = new Worker(task);
                workers.put(task.id, worker);
                starts.add(worker);
                persistLocked();
            }
        }
        if (!starts.isEmpty()) {
            notifyListeners();
            for (Worker worker : starts) worker.start();
        }
    }

    private final class Worker implements Runnable {
        final Task task;
        private Thread thread;
        private volatile boolean abortRequested;
        private volatile InputStream activeInput;
        private volatile HttpURLConnection connection;

        Worker(Task task) {
            this.task = task;
        }

        void start() {
            thread = new Thread(this, "download-" + task.id);
            thread.start();
        }

        void abort() {
            abortRequested = true;
            InputStream input = activeInput;
            if (input != null) closeQuietly(input);
            HttpURLConnection current = connection;
            if (current != null) {
                try {
                    current.disconnect();
                } catch (Exception ignored) {
                }
            }
        }

        boolean isStopped() {
            return abortRequested || task.cancelRequested
                    || task.status != Task.STATUS_DOWNLOADING;
        }

        void cleanup() {
            activeInput = null;
            connection = null;
            closeQuietly(task.geckoBody);
            task.geckoBody = null;
        }

        @Override
        public void run() {
            try {
                if (task.useGeckoStream && task.geckoBody != null) {
                    InputStream body = task.geckoBody;
                    task.geckoBody = null;
                    task.useGeckoStream = false;
                    activeInput = body;
                    try {
                        boolean completed = streamGecko(this, body);
                        if (completed) {
                            completeTask(this);
                            return;
                        }
                        return; // paused or canceled
                    } catch (Throwable error) {
                        if (isStopped()) return;
                        // Fall through to HTTP: Range resumes from any bytes already written.
                    } finally {
                        activeInput = null;
                        closeQuietly(body);
                    }
                }
                if (!isStopped()) runHttp(this);
            } catch (Throwable error) {
                if (!isStopped()) {
                    failTask(task, message(error));
                }
            } finally {
                cleanup();
                synchronized (lock) {
                    if (workers.get(task.id) == this) workers.remove(task.id);
                    if (task.cancelRequested) {
                        File part = partFile(task);
                        if (part.isFile()) part.delete();
                    } else if (task.status == Task.STATUS_PAUSED && tasks.contains(task)) {
                        File part = partFile(task);
                        if (part.isFile()) {
                            long length = part.length();
                            task.done = task.total > 0L
                                    ? Math.min(length, task.total) : length;
                        }
                        task.speedBps = 0L;
                    }
                    persistLocked();
                }
                notifyListeners();
                startNext();
            }
        }
    }

    // Kept as a separate method to make the response-stream fast path easy to audit.
    private boolean streamGecko(Worker worker, InputStream input) throws IOException {
        Task task = worker.task;
        File part = partFile(task);
        if (part.isFile()) part.delete();
        long done = 0L;
        task.done = 0L;
        task.speedBps = 0L;
        try (FileOutputStream output = new FileOutputStream(part, false)) {
            byte[] buffer = new byte[16384];
            long lastPersist = System.currentTimeMillis();
            long windowStart = System.nanoTime();
            long windowBytes = 0L;
            while (true) {
                if (worker.isStopped()) return false;
                int count = input.read(buffer);
                if (count < 0) break;
                if (count == 0) continue;
                output.write(buffer, 0, count);
                done += count;
                task.done = done;
                long now = System.nanoTime();
                long elapsed = now - windowStart;
                if (elapsed >= 400_000_000L) {
                    long bps = (done - windowBytes) * 1_000_000_000L
                            / Math.max(1L, elapsed);
                    task.speedBps = task.speedBps <= 0L
                            ? bps : (task.speedBps * 2L + bps) / 3L;
                    task.updatedAt = System.currentTimeMillis();
                    windowStart = now;
                    windowBytes = done;
                    notifyProgress();
                    long nowMs = System.currentTimeMillis();
                    if (nowMs - lastPersist >= 1000L) {
                        persistNow();
                        lastPersist = nowMs;
                    }
                }
            }
            task.done = done;
            task.speedBps = 0L;
        }
        if (worker.isStopped()) return false;
        long length = part.length();
        task.done = length;
        if (task.total > 0L && length < task.total) {
            throw new IOException("下载不完整");
        }
        if (task.total <= 0L) task.total = length;
        return true;
    }

    private void runHttp(Worker worker) {
        Task task = worker.task;
        if (!isHttpUrl(task.url)) {
            failTask(task, "该链接不支持断点续传");
            return;
        }
        List<String> candidates = GitHubMirrors.resolveUrls(appContext, task.url);
        String lastError = "下载失败";
        for (String candidate : candidates) {
            if (worker.isStopped()) return;
            try {
                transferUrl(worker, candidate);
                if (worker.isStopped()) return;
                File part = partFile(task);
                long length = part.isFile() ? part.length() : 0L;
                task.done = length;
                if (task.total > 0L && length < task.total) {
                    throw new IOException("下载不完整");
                }
                if (task.total <= 0L) task.total = length;
                completeTask(worker);
                return;
            } catch (Throwable error) {
                if (worker.isStopped()) return;
                lastError = message(error);
                task.speedBps = 0L;
                persistNow();
            }
        }
        if (!worker.isStopped()) failTask(task, lastError);
    }

    private void transferUrl(Worker worker, String candidate) throws IOException {
        Task task = worker.task;
        String current = candidate;
        int redirects = 0;
        boolean restarted = false;
        while (true) {
            if (worker.isStopped()) return;
            File part = partFile(task);
            long existing = part.isFile() ? part.length() : 0L;
            if (task.total > 0L && existing > task.total) {
                part.delete();
                existing = 0L;
                task.done = 0L;
            }
            boolean useRange = existing > 0L && task.resumable;
            HttpURLConnection connection = null;
            try {
                URL url = new URL(current);
                connection = (HttpURLConnection) url.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setUseCaches(false);
                connection.setRequestProperty("User-Agent", USER_AGENT);
                connection.setRequestProperty("Accept", "*/*");
                connection.setRequestProperty("Accept-Encoding", "identity");
                if (!GitHubMirrors.isGitHubDownloadUrl(task.url)
                        && task.referer != null && !task.referer.isEmpty()) {
                    connection.setRequestProperty("Referer", task.referer);
                }
                if (useRange) {
                    connection.setRequestProperty("Range", "bytes=" + existing + "-");
                    String validator = task.etag != null && !task.etag.isEmpty()
                            ? task.etag : task.lastModified;
                    if (validator != null && !validator.isEmpty()) {
                        connection.setRequestProperty("If-Range", validator);
                    }
                }
                worker.connection = connection;
                int code = connection.getResponseCode();
                if (isRedirect(code)) {
                    String location = connection.getHeaderField("Location");
                    connection.disconnect();
                    worker.connection = null;
                    if (location == null || location.isEmpty()) {
                        throw new IOException("重定向缺少地址");
                    }
                    if (++redirects > 6) throw new IOException("重定向次数过多");
                    current = new URL(url, location).toString();
                    continue;
                }
                if (code == 416) {
                    long knownTotal = task.total;
                    connection.disconnect();
                    worker.connection = null;
                    if (knownTotal > 0L && existing >= knownTotal) {
                        task.done = existing;
                        return;
                    }
                    if (existing > 0L && !restarted) {
                        restarted = true;
                        part.delete();
                        task.done = 0L;
                        task.etag = "";
                        task.lastModified = "";
                        persistNow();
                        continue;
                    }
                    throw new IOException("HTTP 416");
                }
                if (code != 200 && code != 206) {
                    connection.disconnect();
                    worker.connection = null;
                    throw new IOException("HTTP " + code);
                }
                boolean append;
                if (code == 206) {
                    String contentRange = connection.getHeaderField("Content-Range");
                    long start = parseRangeStart(contentRange);
                    if (existing > 0L && start >= 0L && start != existing) {
                        connection.disconnect();
                        worker.connection = null;
                        if (!restarted) {
                            restarted = true;
                            part.delete();
                            task.done = 0L;
                            task.etag = "";
                            task.lastModified = "";
                            persistNow();
                            continue;
                        }
                        throw new IOException("服务器返回的续传位置不一致");
                    }
                    append = existing > 0L;
                    long rangeTotal = parseRangeTotal(contentRange);
                    if (rangeTotal > 0L) task.total = rangeTotal;
                } else {
                    if (existing > 0L) {
                        append = false;
                        task.done = 0L;
                        task.etag = "";
                        task.lastModified = "";
                        restarted = true;
                    } else {
                        append = false;
                    }
                    long length = connection.getContentLengthLong();
                    if (length >= 0L) task.total = length;
                }
                String etag = connection.getHeaderField("ETag");
                if (etag != null && !etag.isEmpty()) task.etag = etag;
                String lastModified = connection.getHeaderField("Last-Modified");
                if (lastModified != null && !lastModified.isEmpty()) {
                    task.lastModified = lastModified;
                }
                if (task.mime == null || task.mime.isEmpty()
                        || "application/octet-stream".equals(task.mime)) {
                    String contentType = connection.getHeaderField("Content-Type");
                    if (contentType != null) {
                        int semi = contentType.indexOf(';');
                        if (semi > 0) contentType = contentType.substring(0, semi);
                        contentType = contentType.trim();
                        if (!contentType.isEmpty()) task.mime = contentType;
                    }
                }
                if (!append) {
                    if (part.isFile()) part.delete();
                    task.done = 0L;
                } else {
                    task.done = existing;
                }
                persistNow();
                InputStream input = connection.getInputStream();
                worker.activeInput = input;
                try (FileOutputStream output = new FileOutputStream(part, append)) {
                    long done = append ? existing : 0L;
                    byte[] buffer = new byte[16384];
                    long lastPersist = System.currentTimeMillis();
                    long windowStart = System.nanoTime();
                    long windowBytes = done;
                    while (true) {
                        if (worker.isStopped()) return;
                        int count = input.read(buffer);
                        if (count < 0) break;
                        if (count == 0) continue;
                        output.write(buffer, 0, count);
                        done += count;
                        task.done = done;
                        long now = System.nanoTime();
                        long elapsed = now - windowStart;
                        if (elapsed >= 400_000_000L) {
                            long bps = (done - windowBytes) * 1_000_000_000L
                                    / Math.max(1L, elapsed);
                            task.speedBps = task.speedBps <= 0L
                                    ? bps : (task.speedBps * 2L + bps) / 3L;
                            task.updatedAt = System.currentTimeMillis();
                            windowStart = now;
                            windowBytes = done;
                            notifyProgress();
                            long nowMs = System.currentTimeMillis();
                            if (nowMs - lastPersist >= 1000L) {
                                persistNow();
                                lastPersist = nowMs;
                            }
                        }
                        if (task.total > 0L && done >= task.total) break;
                    }
                    task.done = done;
                    task.speedBps = 0L;
                } finally {
                    worker.activeInput = null;
                }
                connection.disconnect();
                worker.connection = null;
                long partLength = part.length();
                task.done = partLength;
                if (task.total > 0L && partLength < task.total) {
                    throw new IOException("下载中断 " + partLength + "/" + task.total);
                }
                if (task.total <= 0L) task.total = partLength;
                return;
            } catch (IOException error) {
                if (worker.connection == connection) worker.connection = null;
                if (connection != null) {
                    try {
                        connection.disconnect();
                    } catch (Exception ignored) {
                    }
                }
                throw error;
            } catch (RuntimeException error) {
                if (worker.connection == connection) worker.connection = null;
                if (connection != null) {
                    try {
                        connection.disconnect();
                    } catch (Exception ignored) {
                    }
                }
                String detail = error.getMessage();
                throw new IOException(detail == null || detail.isEmpty()
                        ? error.getClass().getSimpleName() : detail);
            }
        }
    }

    private void completeTask(Worker worker) {
        Task task = worker.task;
        File part = partFile(task);
        synchronized (lock) {
            if (!tasks.contains(task) || task.cancelRequested) return;
            if (task.status != Task.STATUS_DOWNLOADING) return;
            if (!part.isFile() || part.length() <= 0L) {
                task.status = Task.STATUS_FAILED;
                task.error = "下载文件为空";
                task.speedBps = 0L;
                persistLocked();
            } else {
                task.status = Task.STATUS_SAVING;
                task.done = part.length();
                if (task.total <= 0L) task.total = task.done;
                task.speedBps = 0L;
                task.updatedAt = System.currentTimeMillis();
                persistLocked();
            }
        }
        if (task.status == Task.STATUS_FAILED) {
            notifyListeners();
            return;
        }
        notifyListeners();

        SavedFile saved;
        try {
            saved = saveCompletedFile(task, part);
        } catch (Throwable error) {
            failTask(task, "保存失败：" + message(error));
            return;
        }
        boolean isApk = isApkName(saved.name) || APK_MIME.equals(saved.mime);
        new Store(appContext).addDownload(
                saved.name, saved.path, saved.mime, saved.uri, saved.size);
        synchronized (lock) {
            tasks.remove(task);
            persistLocked();
        }
        notifyListeners();
        notifyFinished(saved.name, isApk);
    }

    private SavedFile saveCompletedFile(Task task, File part) throws IOException {
        String mime = task.mime == null ? "" : task.mime;
        if (isApkName(task.name)) mime = APK_MIME;
        if (mime.isEmpty()) mime = "application/octet-stream";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return saveMediaStore(task, part, mime);
            } catch (Throwable error) {
                Log.w(TAG, "MediaStore save failed, using app directory", error);
                return saveAppDir(task, part, mime);
            }
        }
        if (ContextCompat.checkSelfPermission(appContext,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            try {
                return savePublicDownloads(task, part, mime);
            } catch (Throwable error) {
                Log.w(TAG, "public Download save failed, using app directory", error);
                return saveAppDir(task, part, mime);
            }
        }
        return saveAppDir(task, part, mime);
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.Q)
    private SavedFile saveMediaStore(Task task, File part, String mime) throws IOException {
        Uri uri = null;
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, task.name);
            values.put(MediaStore.Downloads.MIME_TYPE, mime);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            uri = appContext.getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("无法创建下载记录");
            try (OutputStream output = appContext.getContentResolver().openOutputStream(uri)) {
                if (output == null) throw new IOException("无法打开下载文件");
                copyFile(part, output);
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Downloads.IS_PENDING, 0);
            appContext.getContentResolver().update(uri, done, null, null);
            if (!part.delete()) Log.w(TAG, "Could not delete part file " + part);
            return new SavedFile(task.name, "", mime, uri.toString(), task.done);
        } catch (Throwable error) {
            if (uri != null) {
                try {
                    appContext.getContentResolver().delete(uri, null, null);
                } catch (Exception ignored) {
                }
            }
            if (error instanceof IOException) throw (IOException) error;
            throw new IOException(message(error));
        }
    }

    @SuppressWarnings("deprecation")
    private SavedFile savePublicDownloads(Task task, File part, String mime) throws IOException {
        File directory = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS);
        if (directory == null) throw new IOException("公共下载目录不可用");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("无法创建公共下载目录");
        }
        String finalName = uniqueFileName(directory, task.name);
        File target = new File(directory, finalName);
        copyFileTo(part, target);
        if (!part.delete()) Log.w(TAG, "Could not delete part file " + part);
        MediaScannerConnection.scanFile(
                appContext, new String[]{target.getAbsolutePath()}, null, null);
        return new SavedFile(finalName, target.getAbsolutePath(), mime, "", task.done);
    }

    private SavedFile saveAppDir(Task task, File part, String mime) throws IOException {
        File directory = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (directory == null) directory = new File(appContext.getFilesDir(), "Download");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("无法创建应用下载目录");
        }
        String finalName = uniqueFileName(directory, task.name);
        File target = new File(directory, finalName);
        copyFileTo(part, target);
        if (!part.delete()) Log.w(TAG, "Could not delete part file " + part);
        return new SavedFile(finalName, target.getAbsolutePath(), mime, "", task.done);
    }

    private static void copyFileTo(File source, File target) throws IOException {
        try (FileInputStream input = new FileInputStream(source);
             FileOutputStream output = new FileOutputStream(target)) {
            copyStream(input, output);
        } catch (IOException error) {
            if (target.exists()) target.delete();
            throw error;
        }
    }

    private static void copyFile(File source, OutputStream output) throws IOException {
        try (FileInputStream input = new FileInputStream(source)) {
            copyStream(input, output);
        }
    }

    private static void copyStream(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[16384];
        int count;
        while ((count = input.read(buffer)) > 0) {
            output.write(buffer, 0, count);
        }
    }

    private void failTask(Task task, String error) {
        synchronized (lock) {
            if (!tasks.contains(task) || task.cancelRequested) return;
            if (task.status == Task.STATUS_PAUSED || task.status == Task.STATUS_SAVING) {
                return;
            }
            File part = partFile(task);
            if (part.isFile()) {
                long length = part.length();
                task.done = task.total > 0L ? Math.min(length, task.total) : length;
            }
            task.status = Task.STATUS_FAILED;
            task.error = error == null || error.isEmpty() ? "下载失败" : error;
            task.speedBps = 0L;
            task.updatedAt = System.currentTimeMillis();
            persistLocked();
        }
        notifyListeners();
    }

    private void restoreLocked() {
        String raw = prefs.getString(KEY_TASKS, "[]");
        JSONArray array;
        try {
            array = new JSONArray(raw);
        } catch (Exception ignored) {
            array = new JSONArray();
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString("id", "");
            String url = item.optString("url", "");
            if (id.isEmpty() || url.isEmpty()) continue;
            String name = sanitizeFileName(item.optString("name", "download"));
            long created = item.optLong("createdAt", System.currentTimeMillis());
            Task task = new Task(id, name, item.optString("mime", ""), url,
                    item.optString("referer", ""), created);
            task.done = item.optLong("done", 0L);
            task.total = item.optLong("total", -1L);
            task.status = item.optInt("status", Task.STATUS_PAUSED);
            task.error = item.optString("error", "");
            task.etag = item.optString("etag", "");
            task.lastModified = item.optString("lastModified", "");
            task.resumable = item.optBoolean("resumable", isHttpUrl(url));
            task.updatedAt = item.optLong("updatedAt", created);
            File part = partFile(task);
            if (part.isFile()) {
                long length = part.length();
                task.done = task.total > 0L ? Math.min(length, task.total) : length;
            } else {
                task.done = 0L;
            }
            if (task.status == Task.STATUS_DOWNLOADING
                    || task.status == Task.STATUS_QUEUED
                    || task.status == Task.STATUS_SAVING) {
                task.status = Task.STATUS_QUEUED;
                task.error = "";
                queue.add(task.id);
            }
            tasks.add(task);
        }
        Set<String> known = new HashSet<>();
        for (Task task : tasks) known.add(task.id);
        File directory = new File(appContext.getFilesDir(), "downloads");
        File[] files = directory.listFiles();
        if (files != null) {
            for (File file : files) {
                String name = file.getName();
                if (!name.endsWith(".part")) continue;
                String id = name.substring(0, name.length() - 5);
                if (!known.contains(id)) file.delete();
            }
        }
        persistLocked();
    }

    private void persistNow() {
        synchronized (lock) {
            persistLocked();
        }
    }

    private void persistLocked() {
        JSONArray array = new JSONArray();
        for (Task task : tasks) {
            try {
                JSONObject item = new JSONObject();
                item.put("id", task.id);
                item.put("name", task.name);
                item.put("mime", task.mime);
                item.put("url", task.url);
                item.put("referer", task.referer);
                item.put("createdAt", task.createdAt);
                item.put("status", task.status);
                item.put("total", task.total);
                item.put("done", task.done);
                item.put("etag", task.etag);
                item.put("lastModified", task.lastModified);
                item.put("resumable", task.resumable);
                item.put("error", task.error);
                item.put("updatedAt", task.updatedAt);
                array.put(item);
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString(KEY_TASKS, array.toString()).apply();
    }

    private void notifyProgress() {
        boolean post;
        synchronized (notifyLock) {
            post = !progressNotifyPending;
            progressNotifyPending = true;
        }
        if (post) {
            mainHandler.postDelayed(() -> {
                synchronized (notifyLock) {
                    progressNotifyPending = false;
                }
                notifyListenersOnMain();
            }, 200L);
        }
    }

    private void notifyListeners() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            notifyListenersOnMain();
        } else {
            mainHandler.post(this::notifyListenersOnMain);
        }
    }

    private void notifyListenersOnMain() {
        for (Listener listener : listeners) {
            try {
                listener.onDownloadsChanged();
            } catch (Exception ignored) {
            }
        }
    }

    private void notifyFinished(final String name, final boolean isApk) {
        mainHandler.post(() -> {
            for (Listener listener : listeners) {
                try {
                    listener.onDownloadFinished(name, isApk);
                } catch (Exception ignored) {
                }
            }
        });
    }

    private static String message(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
        String detail = cause.getMessage();
        if (detail == null || detail.isEmpty()) detail = cause.getClass().getSimpleName();
        return detail;
    }

    private static String sanitizeFileName(String name) {
        String value = name == null || name.isEmpty() ? "download" : name;
        value = value.replace('/', '_').replace('\\', '_').replace(':', '_');
        value = value.replace('\n', '_').replace('\r', '_').trim();
        return value.isEmpty() ? "download" : value;
    }

    public static boolean isApkName(String name) {
        return name != null && name.toLowerCase(Locale.US).endsWith(".apk");
    }

    private static boolean isHttpUrl(String url) {
        return url != null
                && (url.startsWith("http://") || url.startsWith("https://"));
    }

    private static boolean isRedirect(int code) {
        return code == 301 || code == 302 || code == 303
                || code == 307 || code == 308;
    }

    private static long parseRangeStart(String contentRange) {
        if (contentRange == null) return -1L;
        String value = contentRange.trim();
        if (!value.toLowerCase(Locale.US).startsWith("bytes")) return -1L;
        int space = value.indexOf(' ');
        if (space < 0) return -1L;
        int dash = value.indexOf('-', space + 1);
        if (dash < 0) return -1L;
        try {
            return Long.parseLong(value.substring(space + 1, dash).trim());
        } catch (Exception ignored) {
            return -1L;
        }
    }

    private static long parseRangeTotal(String contentRange) {
        if (contentRange == null) return -1L;
        int slash = contentRange.lastIndexOf('/');
        if (slash < 0 || slash + 1 >= contentRange.length()) return -1L;
        String value = contentRange.substring(slash + 1).trim();
        if ("*".equals(value)) return -1L;
        try {
            return Long.parseLong(value);
        } catch (Exception ignored) {
            return -1L;
        }
    }

    private static String uniqueFileName(File directory, String name) {
        String safe = sanitizeFileName(name);
        File file = new File(directory, safe);
        int dot = safe.lastIndexOf('.');
        String base = dot > 0 ? safe.substring(0, dot) : safe;
        String extension = dot > 0 ? safe.substring(dot) : "";
        int counter = 1;
        while (file.exists()) {
            file = new File(directory, base + " (" + counter + ")" + extension);
            counter++;
        }
        return file.getName();
    }

    private static void closeQuietly(InputStream input) {
        if (input == null) return;
        try {
            input.close();
        } catch (Exception ignored) {
        }
    }
}
