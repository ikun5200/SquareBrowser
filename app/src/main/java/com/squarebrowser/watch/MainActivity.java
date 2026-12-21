package com.squarebrowser.watch;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentCallbacks2;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.Autocomplete;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSession.NavigationDelegate.LoadRequest;
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AlertPrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AuthPrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AutocompleteRequest;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BeforeUnloadPrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ButtonPrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ColorPrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PopupPrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.RepostConfirmPrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.SharePrompt;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.TextPrompt;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.MediaSession;
import org.mozilla.geckoview.StorageController;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;
import org.mozilla.geckoview.WebRequestError;
import org.mozilla.geckoview.WebResponse;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {

    public static final String EXTRA_URL = "url";

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final String OVERLAY_ADDRESS = "address";
    private static final String OVERLAY_MENU = "menu";
    private static final String OVERLAY_TABS = "tabs";
    private static final String OVERLAY_BOOKMARKS = "bookmarks";
    private static final String OVERLAY_HISTORY = "history";
    private static final String OVERLAY_DOWNLOADS = "downloads";
    private static final String OVERLAY_SETTINGS = "settings";
    private static final String OVERLAY_PASSWORDS = "passwords";
    private static final String OVERLAY_MIRRORS = "mirrors";
    private static final String APK_MIME = "application/vnd.android.package-archive";

    private static GeckoRuntime sRuntime;
    private static boolean autoUpdateChecked;

    private GeckoRuntime runtime;
    private Store store;
    private PasswordStore passwordStore;
    private WebExtension forceDarkExtension;

    private GeckoView geckoView;
    private FrameLayout contentHost;
    private LinearLayout toolbar;
    private TextView addressView;
    private ImageButton backBtn;
    private ImageButton forwardBtn;
    private ImageButton chromeHandle;
    private TextView tabBadge;
    private ProgressBar progressBar;
    private TextView startupView;
    private boolean startupHidden = false;
    private FrameLayout overlayHost;

    private FrameLayout toastHost;
    private TextView toastView;
    private Runnable hideToast;
    private LinearLayout downloadBar;
    private ProgressBar downloadProgress;
    private TextView downloadLabel;
    private Handler uiHandler;
    private DownloadManager downloadManager;
    private RowAdapter downloadsAdapter;
    private TextView downloadsEmptyView;

    private final ArrayList<BrowserTab> tabs = new ArrayList<>();
    private BrowserTab current;

    private int toolbarHeight;
    private int screenWidthDp;
    private boolean compact;
    private int menuColumns;
    private int tabLimit;
    private boolean chromeVisible = true;
    private boolean fullscreen = false;
    private boolean loading = false;
    private boolean overlayShown = false;
    private String overlayKind;
    private String homeDataUrl;

    private static final int REQ_WRITE_STORAGE = 1001;
    private boolean writePermissionRequested = false;
    private File pendingUpdateApk;
    private String pendingInstallUri;
    private boolean mirrorTesting = false;
    private String mirrorTestingId;
    private int mirrorTestDone = 0;
    private int mirrorTestTotal = 0;
    private GitHubMirrors.Snapshot mirrorSnapshot;
    private final Map<String, GitHubMirrors.TestResult> liveMirrorResults = new HashMap<>();

    private final DownloadManager.Listener downloadListener = new DownloadManager.Listener() {
        @Override
        public void onDownloadsChanged() {
            if (isFinishing() || isDestroyed()) return;
            updateDownloadBar();
            refreshDownloadsOverlay();
        }

        @Override
        public void onDownloadFinished(String name, boolean isApk) {
            if (isFinishing() || isDestroyed()) return;
            toast("下载完成：" + name + (isApk ? "（点击安装）" : ""));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        uiHandler = new Handler(Looper.getMainLooper());
        store = new Store(this);
        passwordStore = new PasswordStore(this);
        downloadManager = DownloadManager.get(this);
        downloadManager.addListener(downloadListener);

        ActivityManager activityManager =
                (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        boolean lowRam = activityManager != null && activityManager.isLowRamDevice();
        int configuredLimit = store.tabLimit();
        tabLimit = configuredLimit > 0 ? configuredLimit : (lowRam ? 3 : 5);
        if (tabLimit < 2) tabLimit = 2;

        setImmersive();
        loadHomeHtml();
        buildUi();
        try {
            runtime = ensureRuntime();
        } catch (Throwable error) {
            sRuntime = null;
            showRuntimeFailure(error);
            return;
        }
        applyKeepScreenOn();
        cleanupTempDownloads();
        String launchUrl = savedInstanceState == null ? intentUrl(getIntent()) : null;
        if ("about:blank".equals(launchUrl)) launchUrl = null;
        if (launchUrl != null && !launchUrl.isEmpty()) {
            openExternalUrl(launchUrl);
        } else {
            restoreSessionOrHome();
        }
        uiHandler.postDelayed(this::syncForceDarkExtension, 1500);
        if (!autoUpdateChecked) {
            autoUpdateChecked = true;
            uiHandler.postDelayed(() -> checkForUpdates(false), 4000);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String url = intentUrl(intent);
        if ("about:blank".equals(url)) url = null;
        if (url != null && !url.isEmpty()) {
            openExternalUrl(url);
        }
    }

    private void openExternalUrl(String url) {
        if (url == null || url.isEmpty() || runtime == null) return;
        if (overlayShown) hideOverlay();
        if (fullscreen) setFullscreen(false);
        if (!chromeVisible) setChromeVisible(true);
        createTab(url, false, true, true);
        toast("已打开外部链接");
    }

    /** Accepts EXTRA_URL, ACTION_VIEW http(s) links, intent:// links and shared text URLs. */
    private static String intentUrl(Intent intent) {
        if (intent == null) return null;
        String extra = intent.getStringExtra(EXTRA_URL);
        String normalized = normalizeExternalUrl(extra);
        if (normalized != null) return normalized;
        Uri data = intent.getData();
        if (data != null) {
            normalized = normalizeExternalUrl(data.toString());
            if (normalized != null) return normalized;
            if ("intent".equalsIgnoreCase(data.getScheme())) {
                try {
                    Intent parsed = Intent.parseUri(
                            data.toString(), Intent.URI_INTENT_SCHEME);
                    Uri parsedData = parsed.getData();
                    normalized = normalizeExternalUrl(
                            parsedData == null ? null : parsedData.toString());
                    if (normalized != null) return normalized;
                    normalized = normalizeExternalUrl(
                            parsed.getStringExtra("browser_fallback_url"));
                    if (normalized != null) return normalized;
                } catch (Exception ignored) {
                }
            }
        }
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null) {
                java.util.regex.Matcher matcher = java.util.regex.Pattern
                        .compile("https?://[^\\s\\u3000]+")
                        .matcher(text);
                if (matcher.find()) {
                    String found = matcher.group();
                    while (!found.isEmpty()
                            && ".,;:!?)]}，。；：！？）】".indexOf(found.charAt(found.length() - 1)) >= 0) {
                        found = found.substring(0, found.length() - 1);
                    }
                    return normalizeExternalUrl(found);
                }
            }
        }
        return null;
    }

    private static String normalizeExternalUrl(String value) {
        if (value == null) return null;
        value = value.trim();
        if (value.startsWith("//")) value = "https:" + value;
        String lower = value.toLowerCase(Locale.US);
        if (lower.startsWith("http://") || lower.startsWith("https://")) return value;
        return null;
    }

    // ---------------------------------------------------------------------
    // Runtime and home page
    // ---------------------------------------------------------------------

    private GeckoRuntime ensureRuntime() {
        if (sRuntime == null) {
            GeckoRuntimeSettings.Builder builder = new GeckoRuntimeSettings.Builder()
                    .loginAutofillEnabled(true)
                    // Page console output is diagnostic only and can contain page data.
                    .consoleOutput(BuildConfig.DEBUG);
            int mode = store.dohMode();
            if (mode == Store.DOH_MODE_OFF) {
                builder.trustedRecursiveResolverMode(
                        GeckoRuntimeSettings.TRR_MODE_OFF);
            } else {
                builder.trustedRecursiveResolverMode(
                        mode == Store.DOH_MODE_ONLY
                                ? GeckoRuntimeSettings.TRR_MODE_ONLY
                                : GeckoRuntimeSettings.TRR_MODE_FIRST);
                builder.trustedRecursiveResolverUri(store.dohUrl());
            }
            sRuntime = GeckoRuntime.create(getApplicationContext(), builder.build());
            sRuntime.setAutocompleteStorageDelegate(createAutocompleteDelegate());
            Log.d("SquareBrowser", "DoH mode=" + mode + " url=" + store.dohUrl());
        }
        return sRuntime;
    }

    private void syncForceDarkExtension() {
        if (sRuntime == null) return;
        if (store.forceDark()) {
            installForceDarkExtension(false);
            return;
        }
        forceDarkExtension = null;
        sRuntime.getWebExtensionController().list().accept(extensions -> {
            for (WebExtension extension : extensions) {
                if ("force-dark@squarebrowser.local".equals(extension.id)) {
                    sRuntime.getWebExtensionController().uninstall(extension)
                            .accept(value -> {
                                if (current != null) current.session.reload();
                            }, error -> Log.e("SquareBrowser",
                                    "Force dark uninstall failed", error));
                }
            }
        }, error ->
                Log.e("SquareBrowser", "Force dark list failed", error));
    }

    private void installForceDarkExtension(boolean reloadCurrent) {
        if (sRuntime == null) return;
        if (forceDarkExtension != null) {
            if (reloadCurrent && current != null && isWebUrl(current.url)) {
                current.session.reload();
            }
            return;
        }
        sRuntime.getWebExtensionController()
                .ensureBuiltIn("resource://android/assets/extensions/force-dark/",
                        "force-dark@squarebrowser.local")
                .accept(extension -> {
                    forceDarkExtension = extension;
                    Log.d("SquareBrowser", "Force dark extension ready"
                            + " enabled=" + extension.metaData.enabled
                            + " private=" + extension.metaData.allowedInPrivateBrowsing
                            + " version=" + extension.metaData.version);
                    if (reloadCurrent && store.forceDark()
                            && current != null && isWebUrl(current.url)) {
                        current.session.reload();
                    }
                }, error ->
                        Log.e("SquareBrowser", "Force dark extension failed", error));
    }

    private void uninstallForceDarkExtension() {
        if (sRuntime == null) return;
        WebExtension extension = forceDarkExtension;
        forceDarkExtension = null;
        if (extension == null) {
            syncForceDarkExtension();
            if (current != null) current.session.reload();
            return;
        }
        sRuntime.getWebExtensionController().uninstall(extension).accept(value -> {
            if (current != null) current.session.reload();
        }, error ->
                Log.e("SquareBrowser", "Force dark uninstall failed", error));
    }

    private void toggleForceDark() {
        boolean enabled = !store.forceDark();
        store.setForceDark(enabled);
        toast("强制暗黑：" + (enabled ? "开" : "关"));
        showSettingsOverlay();
        if (enabled) {
            installForceDarkExtension(true);
        } else {
            uninstallForceDarkExtension();
        }
    }

    private Autocomplete.StorageDelegate createAutocompleteDelegate() {
        return new Autocomplete.StorageDelegate() {
            @Override
            public GeckoResult<Autocomplete.LoginEntry[]> onLoginFetch(String domain) {
                if (!store.passwordsEnabled() || !passwordStore.isAvailable()
                        || (current != null && current.privateMode)) {
                    Log.d("SquareBrowser", "onLoginFetch skipped domain=" + domain);
                    return GeckoResult.fromValue(new Autocomplete.LoginEntry[0]);
                }
                Autocomplete.LoginEntry[] entries =
                        toLoginEntries(passwordStore.forDomain(domain));
                Log.d("SquareBrowser", "onLoginFetch domain=" + domain
                        + " entries=" + entries.length);
                return GeckoResult.fromValue(entries);
            }

            @Override
            public GeckoResult<Autocomplete.LoginEntry[]> onLoginFetch() {
                if (!store.passwordsEnabled() || !passwordStore.isAvailable()
                        || (current != null && current.privateMode)) {
                    Log.d("SquareBrowser", "onLoginFetch(all) skipped");
                    return GeckoResult.fromValue(new Autocomplete.LoginEntry[0]);
                }
                Autocomplete.LoginEntry[] entries =
                        toLoginEntries(passwordStore.all());
                Log.d("SquareBrowser", "onLoginFetch(all) entries=" + entries.length);
                return GeckoResult.fromValue(entries);
            }

            @Override
            public void onLoginSave(Autocomplete.LoginEntry login) {
                if (!store.passwordsEnabled() || !passwordStore.isAvailable()) return;
                if (login == null || login.password == null || login.password.isEmpty()) {
                    return;
                }
                passwordStore.save(
                        login.origin, login.formActionOrigin,
                        login.username, login.password);
                Log.d("SquareBrowser", "onLoginSave origin=" + login.origin
                        + " user=" + login.username);
                toast("密码已保存");
            }

            @Override
            public void onLoginUsed(Autocomplete.LoginEntry login, int usedFields) {
                if (login != null && login.guid != null) {
                    passwordStore.markUsed(login.guid);
                }
            }
        };
    }

    private Autocomplete.LoginEntry[] toLoginEntries(List<PasswordStore.Entry> entries) {
        List<Autocomplete.LoginEntry> result = new ArrayList<>();
        for (PasswordStore.Entry entry : entries) {
            String password = passwordStore.decrypt(entry);
            if (password.isEmpty()) continue;
            result.add(new Autocomplete.LoginEntry.Builder()
                    .guid(entry.guid)
                    .origin(entry.origin)
                    .formActionOrigin(entry.formActionOrigin)
                    .username(entry.username)
                    .password(password)
                    .build());
        }
        return result.toArray(new Autocomplete.LoginEntry[0]);
    }

    private String displayHost(String origin) {
        if (origin == null || origin.isEmpty()) return "";
        try {
            String host = Uri.parse(origin).getHost();
            if (host != null && !host.isEmpty()) return host;
        } catch (Exception ignored) {
        }
        return origin;
    }

    private void applyDohSettings() {
        if (runtime == null) return;
        GeckoRuntimeSettings settings = runtime.getSettings();
        int mode = store.dohMode();
        if (mode == Store.DOH_MODE_OFF) {
            settings.setTrustedRecursiveResolverMode(
                    GeckoRuntimeSettings.TRR_MODE_OFF);
        } else {
            settings.setTrustedRecursiveResolverMode(
                    mode == Store.DOH_MODE_ONLY
                            ? GeckoRuntimeSettings.TRR_MODE_ONLY
                            : GeckoRuntimeSettings.TRR_MODE_FIRST);
            settings.setTrustedRecursiveResolverUri(store.dohUrl());
        }
        Log.d("SquareBrowser", "DoH updated mode=" + mode + " url=" + store.dohUrl());
        toast("DoH 设置已更新");
    }

    private void showDohProviderDialog() {
        new AlertDialog.Builder(this)
                .setTitle("DoH 服务器")
                .setItems(Store.DOH_PROVIDER_NAMES, (dialog, which) -> {
                    if (which == Store.DOH_PROVIDER_CUSTOM) {
                        EditText input = inputField(
                                "https://doh.dns.sb/dns-query", store.dohCustomUrl());
                        new AlertDialog.Builder(this)
                                .setTitle("自定义 DoH 地址")
                                .setView(input)
                                .setPositiveButton("保存", (d, w) -> {
                                    String url = normalizeDohUrl(
                                            input.getText().toString());
                                    if (url == null) {
                                        toast("需要 https:// 开头的地址");
                                        return;
                                    }
                                    store.setDohProvider(which);
                                    store.setDohCustomUrl(url);
                                    applyDohSettings();
                                    showSettingsOverlay();
                                })
                                .setNegativeButton("取消", null)
                                .show();
                    } else {
                        store.setDohProvider(which);
                        store.setDohCustomUrl("");
                        applyDohSettings();
                        showSettingsOverlay();
                    }
                })
                .show();
    }

    private void showMirrorSelectDialog() {
        final List<String> ids = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        ids.add(GitHubMirrors.MODE_AUTO);
        labels.add("自动（选择最快）");
        ids.add(GitHubMirrors.MODE_DIRECT);
        labels.add("直连（不使用镜像）");
        for (GitHubMirrors.Mirror mirror : GitHubMirrors.MIRRORS) {
            ids.add(mirror.id);
            labels.add(mirror.name);
        }
        String current = store.githubMirror();
        int checked = ids.indexOf(current);
        if (checked < 0) checked = 0;
        new AlertDialog.Builder(this)
                .setTitle("GitHub 下载镜像")
                .setSingleChoiceItems(labels.toArray(new String[0]), checked,
                        (dialog, which) -> {
                            store.setGithubMirror(ids.get(which));
                            dialog.dismiss();
                            toast("镜像：" + GitHubMirrors.settingLabel(store));
                            showSettingsOverlay();
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showMirrorTestOverlay() {
        overlayKind = OVERLAY_MIRRORS;
        if (!mirrorTesting) mirrorSnapshot = GitHubMirrors.loadSnapshot(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));

        TextView note = Ui.text(this,
                "自动模式会优先使用测速最快的镜像；结果过期或未测速时，下载前会自动探测。"
                        + "样本 256 KB，结果仅代表当前网络。",
                9, Ui.DIM);
        note.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 6));
        container.addView(note, new LinearLayout.LayoutParams(MP, WC));

        Button autoButton = smallButton("自动选择最快镜像", false, () -> {
            store.setGithubMirror(GitHubMirrors.MODE_AUTO);
            toast("镜像：" + GitHubMirrors.settingLabel(store));
            showMirrorTestOverlay();
        });
        LinearLayout.LayoutParams autoParams =
                new LinearLayout.LayoutParams(MP, Ui.dp(this, 34));
        autoParams.bottomMargin = Ui.dp(this, 6);
        container.addView(autoButton, autoParams);

        if (mirrorTesting) {
            TextView status = Ui.text(this,
                    "正在测速 " + mirrorTestDone + "/" + mirrorTestTotal + "…",
                    10, Ui.ACCENT);
            status.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 4));
            container.addView(status, new LinearLayout.LayoutParams(MP, WC));
        }

        GitHubMirrors.Snapshot snapshot = mirrorSnapshot;
        GitHubMirrors.TestResult fastest = GitHubMirrors.fastest(snapshot);
        String mode = store.githubMirror();
        boolean auto = GitHubMirrors.MODE_AUTO.equals(mode)
                || GitHubMirrors.byId(mode) == null;
        for (GitHubMirrors.Mirror mirror : GitHubMirrors.MIRRORS) {
            GitHubMirrors.TestResult result = liveMirrorResults.get(mirror.id);
            if (result == null && snapshot != null) {
                result = GitHubMirrors.resultFor(snapshot, mirror.id);
            }
            boolean fastestThis = fastest != null && mirror.id.equals(fastest.id);
            boolean manualSelected = mode.equals(mirror.id);
            boolean testingThis = mirrorTesting && mirror.id.equals(mirrorTestingId);
            addMirrorCard(container, mirror, result, manualSelected || (auto && fastestThis),
                    manualSelected, fastestThis, testingThis);
        }

        scroll.addView(container, new FrameLayout.LayoutParams(MP, WC));
        showOverlay(overlayBase("镜像测速", scroll,
                mirrorTesting ? null : "开始测速", this::startMirrorTest));
    }

    private void addMirrorCard(
            LinearLayout container,
            GitHubMirrors.Mirror mirror,
            GitHubMirrors.TestResult result,
            boolean inUse,
            boolean manualSelected,
            boolean fastest,
            boolean testingThis) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rippleBg(
                this, Ui.SURFACE, 10, Ui.DIVIDER, 0.7f, Ui.RIPPLE));
        row.setPadding(Ui.dp(this, 9), Ui.dp(this, 7),
                Ui.dp(this, 7), Ui.dp(this, 7));

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        String title = mirror.name;
        if (inUse) title += " · 使用中";
        if (fastest) title += " · 最快";
        TextView titleView = Ui.text(this, title, 11, inUse ? Ui.ACCENT : Ui.TEXT);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);

        String subtitle;
        if (testingThis) {
            subtitle = "测速中…";
        } else if (result != null && result.ok) {
            subtitle = formatSpeed(result.speedBps) + " · 延迟 " + result.latencyMs + " ms";
            if (!mirrorTesting && result.bytes > 0) {
                subtitle += " · 样本 " + formatSize(result.bytes);
            }
        } else if (result != null) {
            subtitle = "失败：" + (result.error.isEmpty() ? "不可用" : result.error);
        } else if (mirrorTesting) {
            subtitle = "等待测速…";
        } else {
            subtitle = "尚未测速";
        }
        TextView subtitleView = Ui.text(this, subtitle, 9,
                result != null && !result.ok && !testingThis ? Ui.DANGER : Ui.DIM);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subtitleParams =
                new LinearLayout.LayoutParams(MP, WC);
        subtitleParams.topMargin = Ui.dp(this, 2);
        textColumn.addView(titleView);
        textColumn.addView(subtitleView, subtitleParams);
        row.addView(textColumn, new LinearLayout.LayoutParams(0, WC, 1f));

        Runnable choose = () -> {
            store.setGithubMirror(mirror.id);
            toast("镜像：" + mirror.name);
            showMirrorTestOverlay();
        };
        Button chooseButton = smallButton(manualSelected ? "已选" : "使用",
                manualSelected, choose);
        LinearLayout.LayoutParams buttonParams =
                new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 32));
        buttonParams.leftMargin = Ui.dp(this, 4);
        row.addView(chooseButton, buttonParams);
        Ui.click(row, choose);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MP, WC);
        params.bottomMargin = Ui.dp(this, 5);
        container.addView(row, params);
    }

    private void startMirrorTest() {
        if (mirrorTesting) return;
        mirrorTesting = true;
        mirrorTestingId = GitHubMirrors.MIRRORS.length > 0
                ? GitHubMirrors.MIRRORS[0].id : null;
        mirrorTestDone = 0;
        mirrorTestTotal = GitHubMirrors.MIRRORS.length;
        liveMirrorResults.clear();
        if (overlayShown && OVERLAY_MIRRORS.equals(overlayKind)) showMirrorTestOverlay();
        GitHubMirrors.runSpeedTest(getApplicationContext(), new GitHubMirrors.TestListener() {
            @Override
            public void onProgress(int index, int total, GitHubMirrors.TestResult result) {
                runOnUiThread(() -> {
                    liveMirrorResults.put(result.id, result);
                    mirrorTestDone = index + 1;
                    mirrorTestTotal = total;
                    mirrorTestingId = index + 1 < total
                            ? GitHubMirrors.MIRRORS[index + 1].id : null;
                    if (!isFinishing() && !isDestroyed()
                            && overlayShown && OVERLAY_MIRRORS.equals(overlayKind)) {
                        showMirrorTestOverlay();
                    }
                });
            }

            @Override
            public void onDone(GitHubMirrors.Snapshot snapshot) {
                runOnUiThread(() -> {
                    mirrorTesting = false;
                    mirrorTestingId = null;
                    mirrorSnapshot = snapshot;
                    if (isFinishing() || isDestroyed()) return;
                    GitHubMirrors.TestResult best = GitHubMirrors.fastest(snapshot);
                    toast(best == null
                            ? "测速完成：没有可用镜像"
                            : "测速完成，最快：" + GitHubMirrors.mirrorName(best.id));
                    if (overlayShown && OVERLAY_MIRRORS.equals(overlayKind)) {
                        showMirrorTestOverlay();
                    } else if (overlayShown && OVERLAY_SETTINGS.equals(overlayKind)) {
                        showSettingsOverlay();
                    }
                });
            }
        });
    }

    private String normalizeDohUrl(String input) {
        String value = input == null ? "" : input.trim();
        if (!value.startsWith("https://")) return null;
        return value;
    }

    private void loadHomeHtml() {
        try (InputStream input = getAssets().open("home.html")) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) > 0) {
                output.write(buffer, 0, count);
            }
            byte[] bytes = output.toByteArray();
            homeDataUrl = "data:text/html;charset=utf-8;base64,"
                    + Base64.encodeToString(bytes, Base64.NO_WRAP);
        } catch (Exception ignored) {
            homeDataUrl = "data:text/html;charset=utf-8,"
                    + Uri.encode("<html><body style='background:#0b0f14;color:#e6edf3'>"
                    + "<h3>方屏浏览器</h3><p>主页资源加载失败。</p></body></html>");
        }
    }

    private void applyPageInsets() {
        int left = 0, top = 0, right = 0, bottom = 0;
        if (ScreenInsets.isFitPage(this)) {
            Rect safe = ScreenInsets.from(this);
            left = safe.left; top = safe.top; right = safe.right; bottom = safe.bottom;
        }
        contentHost.setPadding(left, top, right, bottom);
        Rect safe = ScreenInsets.from(this);
        if (chromeHandle != null) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) chromeHandle.getLayoutParams();
            params.rightMargin = safe.right + Ui.dp(this, 6);
            params.bottomMargin = safe.bottom + Ui.dp(this, 6);
            chromeHandle.setLayoutParams(params);
        }
    }

    private void restoreSessionOrHome() {
        List<String> saved = store.restoreSession() ? store.savedTabs() : new ArrayList<>();
        if (saved.isEmpty()) {
            createTab(effectiveHomeUrl(), store.privateDefault(), true, true);
            return;
        }
        int count = Math.min(saved.size(), tabLimit);
        int index = Math.max(0, Math.min(store.savedTabIndex(), count - 1));
        for (int i = 0; i < count; i++) {
            String url = deserializeUrl(saved.get(i));
            boolean selected = i == index;
            BrowserTab tab = createTab(url, false, selected, selected);
            if (tab != null && !selected) {
                // Keep the tab entry and address visible, but defer network/rendering work until
                // the user actually switches to it. Startup only pays for the selected page.
                tab.url = url;
                tab.pendingUrl = url;
                tab.pendingLoad = true;
                tab.title = isHome(url) ? "主页" : displayUrl(url);
            }
        }
    }

    private String effectiveHomeUrl() {
        String home = store.homeUrl();
        return home == null || home.isEmpty() ? homeDataUrl : home;
    }

    private void applyKeepScreenOn() {
        if (store.keepScreenOn()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void showRuntimeFailure(Throwable error) {
        String detail = error.getClass().getSimpleName();
        if (error.getMessage() != null && !error.getMessage().isEmpty()) {
            detail += ": " + error.getMessage();
        }
        new AlertDialog.Builder(this)
                .setTitle("Gecko 内核启动失败")
                .setMessage("请确认安装的是与手表 CPU 架构匹配的 APK"
                        + "（arm64-v8a 或 armeabi-v7a）。\n\n" + detail)
                .setCancelable(false)
                .setPositiveButton("退出", (dialog, which) -> finish())
                .show();
    }

    private void cleanupTempDownloads() {
        File directory = new File(getCacheDir(), "downloads");
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) {
            file.delete();
        }
    }

    private void checkForUpdates(boolean manual) {
        if (manual) toast("正在检查更新…");
        UpdateChecker.check(this, new UpdateChecker.CheckCallback() {
            @Override
            public void onResult(UpdateChecker.UpdateInfo info) {
                if (isFinishing()) return;
                if (info == null) {
                    if (manual) toast("已是最新版本 " + BuildConfig.VERSION_NAME);
                    return;
                }
                showUpdateDialog(info);
            }

            @Override
            public void onError(String message) {
                if (manual) toast("检查更新失败：" + message);
            }
        });
    }

    private void showUpdateDialog(UpdateChecker.UpdateInfo info) {
        String notes = info.notes.isEmpty() ? "包含问题修复与稳定性改进。" : info.notes;
        String size = info.size > 0
                ? String.format(Locale.US, "%.1f MB", info.size / 1024d / 1024d) : "未知大小";
        new AlertDialog.Builder(this)
                .setTitle("发现新版本 " + info.versionName)
                .setMessage(notes + "\n\n架构：" + info.abi + "\n大小：" + size
                        + "\n下载后校验 SHA-256，再由系统安装器覆盖升级。")
                .setPositiveButton("下载更新", (dialog, which) -> downloadUpdate(info))
                .setNegativeButton("稍后", null)
                .show();
    }

    private void downloadUpdate(UpdateChecker.UpdateInfo info) {
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("下载更新 " + info.versionName);
        progress.setMessage("准备下载…");
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(100);
        progress.setCancelable(false);
        progress.show();
        UpdateChecker.download(this, info,
                (percent, downloaded, total) -> {
                    progress.setProgress(percent);
                    progress.setMessage(percent + "%  ·  "
                            + String.format(Locale.US, "%.1f / %.1f MB",
                            downloaded / 1024d / 1024d, total / 1024d / 1024d));
                },
                new UpdateChecker.DownloadCallback() {
                    @Override
                    public void onDone(File file) {
                        progress.dismiss();
                        if (!isFinishing()) {
                            pendingUpdateApk = file;
                            installUpdate(file);
                        }
                    }

                    @Override
                    public void onError(String message) {
                        progress.dismiss();
                        if (!isFinishing()) toast("下载失败：" + message);
                    }
                });
    }

    private boolean canRequestPackageInstallsNow() {
        return Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
    }

    private void openUnknownSourcesSettings() {
        toast("请允许本应用安装未知应用");
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception error) {
            toast("无法打开安装权限设置");
        }
    }

    private void installUpdate(File file) {
        if (!canRequestPackageInstallsNow()) {
            pendingUpdateApk = file;
            pendingInstallUri = null;
            openUnknownSourcesSettings();
            return;
        }
        pendingUpdateApk = null;
        try {
            Uri uri = FileProvider.getUriForFile(this,
                    getPackageName() + ".fileprovider", file);
            launchApkInstaller(uri);
        } catch (Exception error) {
            toast("无法打开安装器：" + error.getMessage());
        }
    }

    private void launchApkInstaller(Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, APK_MIME);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("apk", uri));
            List<ResolveInfo> handlers = getPackageManager().queryIntentActivities(
                    intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (handlers.isEmpty()) {
                toast("没有可用的安装器");
                return;
            }
            for (ResolveInfo info : handlers) {
                if (info.activityInfo != null && info.activityInfo.packageName != null) {
                    grantUriPermission(info.activityInfo.packageName, uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
            }
            startActivity(intent);
            pendingInstallUri = null;
        } catch (Exception error) {
            toast("无法打开安装器：" + error.getMessage());
        }
    }

    // ---------------------------------------------------------------------
    // UI construction
    // ---------------------------------------------------------------------

    private void buildUi() {
        Configuration configuration = getResources().getConfiguration();
        screenWidthDp = configuration.screenWidthDp;
        compact = screenWidthDp < 200;
        menuColumns = screenWidthDp >= 260 ? 4 : 3;
        toolbarHeight = compact ? 40 : 48;
        int iconSize = compact ? 36 : 44;
        float addressTextSize = compact
                ? 9.5f
                : Math.max(10f, Math.min(13f, screenWidthDp / 18f));

        FrameLayout rootView = new FrameLayout(this);
        rootView.setBackgroundColor(Ui.BG);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Ui.BG);

        contentHost = new FrameLayout(this);
        contentHost.setBackgroundColor(Ui.BG);
        geckoView = new GeckoView(this);
        geckoView.setBackgroundColor(Ui.BG);
        contentHost.addView(geckoView, new FrameLayout.LayoutParams(MP, MP));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setVisibility(View.GONE);
        if (progressBar.getProgressDrawable() != null) {
            progressBar.getProgressDrawable().setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
        }
        contentHost.addView(progressBar,
                new FrameLayout.LayoutParams(MP, Math.max(2, Ui.dp(this, 1.5f)), Gravity.TOP));

        startupView = Ui.text(this, "正在启动 Gecko 内核…", 11, Ui.DIM);
        startupView.setGravity(Gravity.CENTER);
        startupView.setBackgroundColor(Ui.BG);
        startupView.setClickable(false);
        contentHost.addView(startupView, new FrameLayout.LayoutParams(MP, MP));

        downloadBar = new LinearLayout(this);
        downloadBar.setOrientation(LinearLayout.HORIZONTAL);
        downloadBar.setGravity(Gravity.CENTER_VERTICAL);
        downloadBar.setBackground(Ui.rippleBg(this, Ui.SURFACE, 0, Ui.RIPPLE));
        downloadBar.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        downloadBar.setVisibility(View.GONE);
        downloadBar.setContentDescription("打开下载列表");
        Ui.click(downloadBar, this::showDownloadsOverlay);
        downloadProgress = new ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        downloadProgress.setMax(100);
        downloadProgress.setProgress(0);
        if (downloadProgress.getProgressDrawable() != null) {
            downloadProgress.getProgressDrawable().setColorFilter(
                    Ui.ACCENT, PorterDuff.Mode.SRC_IN);
        }
        downloadBar.addView(downloadProgress,
                new LinearLayout.LayoutParams(0, Ui.dp(this, 3), 1f));
        downloadLabel = Ui.text(this, "", 9, Ui.TEXT);
        downloadLabel.setSingleLine(true);
        downloadLabel.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams downloadLabelParams =
                new LinearLayout.LayoutParams(WC, WC);
        downloadLabelParams.leftMargin = Ui.dp(this, 6);
        downloadBar.addView(downloadLabel, downloadLabelParams);
        contentHost.addView(downloadBar,
                new FrameLayout.LayoutParams(MP, Ui.dp(this, 22), Gravity.BOTTOM));

        column.addView(contentHost, new LinearLayout.LayoutParams(MP, 0, 1f));

        toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setBackgroundColor(Ui.SURFACE);
        toolbar.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));

        backBtn = Ui.icon(this, R.drawable.ic_back, iconSize, Ui.TEXT, "后退",
                v -> goBackToolbar());
        forwardBtn = Ui.icon(this, R.drawable.ic_forward, iconSize, Ui.TEXT, "前进",
                v -> goForwardToolbar());
        toolbar.addView(backBtn);

        addressView = Ui.text(this, "主页", addressTextSize, Ui.TEXT);
        addressView.setSingleLine(true);
        addressView.setEllipsize(TextUtils.TruncateAt.END);
        addressView.setGravity(Gravity.CENTER_VERTICAL);
        addressView.setBackground(Ui.rippleBg(
                this, Ui.SURFACE2, 10, Ui.DIVIDER, 0.7f, Ui.RIPPLE));
        addressView.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        addressView.setContentDescription("地址栏");
        Ui.click(addressView, this::showAddressOverlay);
        LinearLayout.LayoutParams addressParams = new LinearLayout.LayoutParams(0, MP, 1f);
        addressParams.leftMargin = Ui.dp(this, 2);
        addressParams.rightMargin = Ui.dp(this, 2);
        toolbar.addView(addressView, addressParams);

        FrameLayout tabHost = new FrameLayout(this);
        ImageButton tabButton = Ui.icon(this, R.drawable.ic_tabs, iconSize, Ui.TEXT, "标签页",
                v -> showTabsOverlay());
        tabHost.addView(tabButton, new FrameLayout.LayoutParams(Ui.dp(this, iconSize), MP));
        tabBadge = Ui.text(this, "", 8, Ui.ON_ACCENT);
        tabBadge.setGravity(Gravity.CENTER);
        tabBadge.setBackground(Ui.bg(Ui.ACCENT, this, 6));
        tabBadge.setContentDescription("标签数量");
        tabBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams badgeParams =
                new FrameLayout.LayoutParams(Ui.dp(this, 14), Ui.dp(this, 14),
                        Gravity.TOP | Gravity.RIGHT);
        tabHost.addView(tabBadge, badgeParams);
        toolbar.addView(tabHost, new LinearLayout.LayoutParams(Ui.dp(this, iconSize), MP));

        ImageButton menuButton = Ui.icon(this, R.drawable.ic_menu, iconSize, Ui.TEXT, "菜单",
                v -> showMenuOverlay());
        toolbar.addView(menuButton);

        column.addView(toolbar, new LinearLayout.LayoutParams(MP, Ui.dp(this, toolbarHeight)));
        ScreenInsets.applyChromePadding(toolbar);

        rootView.addView(column, new FrameLayout.LayoutParams(MP, MP));

        overlayHost = new FrameLayout(this);
        overlayHost.setBackgroundColor(Ui.BG);
        overlayHost.setVisibility(View.GONE);
        rootView.addView(overlayHost, new FrameLayout.LayoutParams(MP, MP));
        ScreenInsets.applyOverlayPadding(overlayHost);

        chromeHandle = Ui.icon(this, R.drawable.ic_menu, 34, Ui.TEXT, "显示工具栏",
                v -> setChromeVisible(true));
        chromeHandle.setAlpha(0.55f);
        chromeHandle.setBackground(Ui.rippleBg(this, Ui.SURFACE, 17, Ui.RIPPLE));
        FrameLayout.LayoutParams handleParams =
                new FrameLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34),
                        Gravity.BOTTOM | Gravity.RIGHT);
        handleParams.rightMargin = Ui.dp(this, 6);
        handleParams.bottomMargin = Ui.dp(this, 6);
        chromeHandle.setLayoutParams(handleParams);
        chromeHandle.setVisibility(View.GONE);
        rootView.addView(chromeHandle);
        applyPageInsets();

        toastHost = new FrameLayout(this);
        toastHost.setClipChildren(false);
        toastHost.setClickable(false);
        toastHost.setFocusable(false);
        toastHost.setVisibility(View.GONE);
        FrameLayout.LayoutParams toastHostParams =
                new FrameLayout.LayoutParams(MP, WC, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        toastHostParams.topMargin = Ui.dp(this, 8);
        rootView.addView(toastHost, toastHostParams);

        toastView = Ui.text(this, "", 11, Ui.TEXT);
        toastView.setGravity(Gravity.CENTER);
        toastView.setMaxLines(3);
        toastView.setEllipsize(TextUtils.TruncateAt.END);
        toastView.setBackground(Ui.bg(Ui.SURFACE2, this, 12, Ui.DIVIDER, 0.7f));
        toastView.setPadding(Ui.dp(this, 10), Ui.dp(this, 6),
                Ui.dp(this, 10), Ui.dp(this, 6));
        toastView.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.9f));
        toastView.setClickable(false);
        toastHost.addView(toastView, new FrameLayout.LayoutParams(WC, WC));

        setContentView(rootView);
        updateUi();
        updateDownloadBar();
    }

    // ---------------------------------------------------------------------
    // Tabs
    // ---------------------------------------------------------------------

    private BrowserTab createTab(String url, boolean privateMode, boolean switchTo, boolean load) {
        return createTab(url, privateMode, switchTo, load, true);
    }

    /**
     * @param openSession false only for onNewSession: GeckoView asserts that a session returned
     *                    from onNewSession is still unopened, then opens and navigates it itself.
     */
    private BrowserTab createTab(
            String url, boolean privateMode, boolean switchTo, boolean load, boolean openSession) {
        if (tabs.size() >= tabLimit) {
            BrowserTab victim = null;
            for (BrowserTab tab : tabs) {
                if (tab != current) {
                    victim = tab;
                    break;
                }
            }
            if (victim != null) {
                closeTabInternal(victim);
                toast("标签已达上限，已关闭最旧标签");
            }
        }

        int pageMode = store.pageMode();
        int userAgent = pageMode == Store.PAGE_MODE_DESKTOP
                ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE;
        int viewport = pageMode == Store.PAGE_MODE_MOBILE
                ? GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                : GeckoSessionSettings.VIEWPORT_MODE_DESKTOP;

        GeckoSessionSettings settings = new GeckoSessionSettings.Builder()
                .usePrivateMode(privateMode)
                .allowJavascript(store.jsEnabled())
                .useTrackingProtection(store.trackingProtection())
                .suspendMediaWhenInactive(true)
                .userAgentMode(userAgent)
                .viewportMode(viewport)
                .displayMode(GeckoSessionSettings.DISPLAY_MODE_BROWSER)
                .build();

        GeckoSession session = new GeckoSession(settings);
        BrowserTab tab = new BrowserTab(session, privateMode);
        attachDelegates(tab);
        if (openSession) {
            try {
                session.open(runtime);
            } catch (Throwable error) {
                toast("无法创建标签：" + error.getMessage());
                return null;
            }
        }
        tabs.add(tab);

        if (openSession) {
            if (switchTo) {
                switchTo(tab);
            } else {
                session.setActive(false);
                session.setFocused(false);
                session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
            }
            if (load && url != null && !url.isEmpty()) {
                session.loadUri(url);
            }
        }
        updateUi();
        return tab;
    }

    /** Pauses active page media; used for background tabs, screen lock and leaving the app. */
    private void pauseMedia(BrowserTab tab) {
        if (tab == null) return;
        try {
            MediaSession media = tab.mediaSession;
            if (media != null && media.isActive()) media.pause();
        } catch (Exception ignored) {
            // A page may have torn down its media session between the check and the call.
        }
    }

    private void switchTo(BrowserTab tab) {
        if (tab == null) return;
        WebExtensionController extensions = sRuntime == null
                ? null : sRuntime.getWebExtensionController();
        if (current != null && current != tab) {
            pauseMedia(current);
            current.session.setActive(false);
            current.session.setFocused(false);
            current.session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
            if (extensions != null) {
                extensions.setTabActive(current.session, false);
            }
        }
        current = tab;
        if (extensions != null) {
            extensions.setTabActive(tab.session, true);
        }
        loading = tab.loading;
        geckoView.setSession(tab.session);
        tab.session.setActive(true);
        tab.session.setFocused(true);
        tab.session.setPriorityHint(GeckoSession.PRIORITY_HIGH);
        if (tab.pendingLoad) {
            tab.pendingLoad = false;
            String pending = tab.pendingUrl;
            tab.pendingUrl = null;
            if (pending != null && !pending.isEmpty()) tab.session.loadUri(pending);
        }
        updateUi();
    }

    private void closeTabInternal(BrowserTab tab) {
        pauseMedia(tab);
        tabs.remove(tab);
        try {
            tab.session.setActive(false);
            tab.session.close();
        } catch (Exception ignored) {
        }
    }

    private void closeTab(BrowserTab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        boolean wasCurrent = tab == current;
        closeTabInternal(tab);
        if (tabs.isEmpty()) {
            createTab(effectiveHomeUrl(), store.privateDefault(), true, true);
            return;
        }
        if (wasCurrent) {
            BrowserTab next = tabs.get(Math.min(index, tabs.size() - 1));
            switchTo(next);
        }
        updateUi();
    }

    private void closeCurrentTab() {
        if (current != null) closeTab(current);
    }

    private void closeAllTabs() {
        for (BrowserTab tab : new ArrayList<>(tabs)) {
            closeTabInternal(tab);
        }
        current = null;
        createTab(effectiveHomeUrl(), store.privateDefault(), true, true);
        toast("已关闭全部标签");
    }

    private void recoverTab(BrowserTab tab) {
        if (!tabs.contains(tab)) return;
        String url = tab.url;
        boolean wasCurrent = tab == current;
        boolean privateMode = tab.privateMode;
        closeTabInternal(tab);
        if (url == null || url.isEmpty()
                || "about:blank".equals(url)
                || url.startsWith("about:crash")) {
            url = effectiveHomeUrl();
        }
        BrowserTab replacement = createTab(url, privateMode, wasCurrent, true);
        if (replacement != null) {
            toast("页面崩溃，已恢复");
        } else {
            if (wasCurrent) {
                current = null;
                updateUi();
            }
            toast("页面崩溃，恢复失败");
        }
    }

    private BrowserTab findTab(GeckoSession session) {
        for (BrowserTab tab : tabs) {
            if (tab.session == session) return tab;
        }
        return null;
    }

    private void saveOpenTabs() {
        List<String> urls = new ArrayList<>();
        int index = 0;
        for (BrowserTab tab : tabs) {
            if (tab.privateMode) continue;
            if (tab == current) index = urls.size();
            urls.add(serializeUrl(tab.url));
        }
        store.saveTabs(urls, index);
    }

    private String serializeUrl(String url) {
        if (isHome(url)) return "about:home";
        if (url != null && url.startsWith("data:text/html")) return "about:home";
        return url == null ? "" : url;
    }

    private String deserializeUrl(String url) {
        return "about:home".equals(url) ? effectiveHomeUrl() : url;
    }

    // ---------------------------------------------------------------------
    // GeckoSession delegates
    // ---------------------------------------------------------------------

    private void attachDelegates(final BrowserTab tab) {
        final GeckoSession session = tab.session;

        // GeckoView keeps decoding HTML5 media in inactive sessions in some cases. Remember the
        // page's media session and pause it explicitly whenever this tab stops being the current
        // one, so audio never comes from a background tab.
        session.setMediaSessionDelegate(new MediaSession.Delegate() {
            @Override
            public void onActivated(GeckoSession s, MediaSession mediaSession) {
                tab.mediaSession = mediaSession;
            }

            @Override
            public void onDeactivated(GeckoSession s, MediaSession mediaSession) {
                if (tab.mediaSession == mediaSession) tab.mediaSession = null;
            }
        });

        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession s, String url) {
                tab.loading = true;
                if (tab.selectWhenStarted) {
                    tab.selectWhenStarted = false;
                    // Gecko has now opened the session we returned unopened from onNewSession;
                    // attach it to the GeckoView and show it as the active tab.
                    uiHandler.post(() -> {
                        if (tabs.contains(tab) && tab != current) switchTo(tab);
                    });
                }
                if (tab == current) {
                    loading = true;
                    if (chromeVisible) progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(0);
                }
            }

            @Override
            public void onPageStop(GeckoSession s, boolean success) {
                tab.loading = false;
                if (!startupHidden) {
                    startupHidden = true;
                    startupView.setVisibility(View.GONE);
                }
                if (tab == current) {
                    loading = false;
                    progressBar.setVisibility(View.GONE);
                    progressBar.setProgress(0);
                    updateUi();
                }
                if (success && !tab.pendingLoad && !tab.privateMode && isWebUrl(tab.url)) {
                    store.addHistory(tab.title, tab.url);
                }
            }

            @Override
            public void onProgressChange(GeckoSession s, int progress) {
                if (tab == current && chromeVisible) {
                    progressBar.setProgress(progress);
                    progressBar.setVisibility(progress >= 100 ? View.GONE : View.VISIBLE);
                }
            }
        });

        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(
                    GeckoSession s, String url,
                    List<ContentPermission> permissions, Boolean hasUserGesture) {
                // An unselected restored tab sits at about:blank until selected; keep the saved
                // address visible in the tab list instead of the placeholder.
                if (tab.pendingLoad) return;
                tab.url = url == null ? "" : url;
                if (tab == current) updateUi();
            }

            @Override
            public void onCanGoBack(GeckoSession s, boolean canGoBack) {
                tab.canGoBack = canGoBack;
                if (tab == current) updateUi();
            }

            @Override
            public void onCanGoForward(GeckoSession s, boolean canGoForward) {
                tab.canGoForward = canGoForward;
                if (tab == current) updateUi();
            }

            @Override
            public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest request) {
                String uri = request.uri;
                if (uri != null && (uri.startsWith("http://") || uri.startsWith("https://"))) {
                    tab.lastRequestUri = uri;
                }
                if (uri != null && (uri.startsWith("mailto:")
                        || uri.startsWith("tel:")
                        || uri.startsWith("market:")
                        || uri.startsWith("intent:"))) {
                    try {
                        Intent intent;
                        if (uri.startsWith("intent:")) {
                            intent = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME);
                        } else {
                            intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
                        }
                        startActivity(intent);
                    } catch (Exception ignored) {
                    }
                    return GeckoResult.fromValue(AllowOrDeny.DENY);
                }
                return null;
            }

            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                BrowserTab opener = findTab(s);
                boolean privateMode = opener != null && opener.privateMode;
                // GeckoView requires the returned session to be unopened; it opens it and loads
                // the URI itself. Opening it here throws "Must use an unopened GeckoSession".
                BrowserTab tab = createTab(uri, privateMode, false, false, false);
                if (tab == null) return GeckoResult.fromValue(null);
                tab.url = uri == null ? "" : uri;
                tab.title = displayUrl(tab.url);
                tab.selectWhenStarted = true;
                return GeckoResult.fromValue(tab.session);
            }

            @Override
            public GeckoResult<String> onLoadError(
                    GeckoSession s, String uri, WebRequestError error) {
                String safeUri = uri == null ? "" : uri;
                String message;
                if (error.category == WebRequestError.ERROR_CATEGORY_NETWORK) {
                    message = "网络不可用，或连接被中断。";
                } else if (error.category == WebRequestError.ERROR_CATEGORY_SECURITY) {
                    message = "安全连接失败。请检查系统时间或证书。";
                } else {
                    message = "无法打开这个页面。";
                }
                String html = "<!doctype html><html><head>"
                        + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                        + "<style>body{background:#0b0f14;color:#e6edf3;font-family:sans-serif;"
                        + "padding:16px;line-height:1.5}.u{color:#8b98a5;word-break:break-all;"
                        + "font-size:12px}a{color:#4da3ff}</style></head><body>"
                        + "<h3 style='margin:0 0 8px'>页面加载失败</h3>"
                        + "<p style='color:#8b98a5;font-size:12px'>" + escapeHtml(message) + "</p>"
                        + "<p class='u'>" + escapeHtml(safeUri) + "</p>"
                        + "<p style='color:#8b98a5;font-size:12px'>错误码 " + error.code + "</p>"
                        + (safeUri.isEmpty() ? ""
                        : "<p><a href='" + escapeHtml(safeUri) + "'>重试</a></p>")
                        + "</body></html>";
                String data = "data:text/html;charset=utf-8;base64,"
                        + Base64.encodeToString(html.getBytes(StandardCharsets.UTF_8),
                        Base64.NO_WRAP);
                return GeckoResult.fromValue(data);
            }
        });

        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession s, String title) {
                if (tab.pendingLoad) return;
                tab.title = title == null || title.isEmpty() ? "新标签页" : title;
                if (tab == current) updateUi();
            }

            @Override
            public void onCloseRequest(GeckoSession s) {
                runOnUiThread(() -> closeTab(tab));
            }

            @Override
            public void onFullScreen(GeckoSession s, boolean fullScreen) {
                runOnUiThread(() -> setFullscreen(fullScreen));
            }

            @Override
            public void onExternalResponse(GeckoSession s, WebResponse response) {
                handleDownload(tab, response);
            }

            @Override
            public void onCrash(GeckoSession s) {
                runOnUiThread(() -> recoverTab(tab));
            }

            @Override
            public void onKill(GeckoSession s) {
                runOnUiThread(() -> recoverTab(tab));
            }
        });

        session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override
            public GeckoResult<Integer> onContentPermissionRequest(
                    GeckoSession s, ContentPermission permission) {
                return GeckoResult.fromValue(ContentPermission.VALUE_DENY);
            }
        });

        session.setPromptDelegate(new GeckoSession.PromptDelegate() {
            @Override
            public GeckoResult<PromptResponse> onAlertPrompt(
                    GeckoSession s, AlertPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                AlertDialog dialog = new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title != null ? prompt.title : "提示")
                        .setMessage(prompt.message != null ? prompt.message : "")
                        .setPositiveButton("确定", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .create();
                dialog.show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onButtonPrompt(
                    GeckoSession s, ButtonPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                AlertDialog dialog = new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title != null ? prompt.title : "确认")
                        .setMessage(prompt.message != null ? prompt.message : "")
                        .setPositiveButton("确定", (d, w) ->
                                result.complete(prompt.confirm(ButtonPrompt.Type.POSITIVE)))
                        .setNegativeButton("取消", (d, w) ->
                                result.complete(prompt.confirm(ButtonPrompt.Type.NEGATIVE)))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .create();
                dialog.show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onTextPrompt(
                    GeckoSession s, TextPrompt prompt) {
                EditText input = inputField("", prompt.defaultValue);
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                AlertDialog dialog = new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title != null ? prompt.title : "输入")
                        .setMessage(prompt.message != null ? prompt.message : "")
                        .setView(input)
                        .setPositiveButton("确定", (d, w) ->
                                result.complete(prompt.confirm(input.getText().toString())))
                        .setNegativeButton("取消", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .create();
                dialog.show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onAuthPrompt(
                    GeckoSession s, AuthPrompt prompt) {
                LinearLayout box = new LinearLayout(MainActivity.this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(Ui.dp(MainActivity.this, 12), Ui.dp(MainActivity.this, 4),
                        Ui.dp(MainActivity.this, 12), 0);
                EditText user = inputField("用户名",
                        prompt.authOptions.username != null ? prompt.authOptions.username : "");
                EditText pass = inputField("密码", "");
                pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                box.addView(user);
                box.addView(pass);
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                AlertDialog dialog = new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title != null ? prompt.title : "需要登录")
                        .setMessage(prompt.message != null ? prompt.message : "")
                        .setView(box)
                        .setPositiveButton("登录", (d, w) -> {
                            String username = user.getText().toString();
                            String password = pass.getText().toString();
                            if (prompt.authOptions.username != null) {
                                result.complete(prompt.confirm(username, password));
                            } else {
                                result.complete(prompt.confirm(password));
                            }
                        })
                        .setNegativeButton("取消", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .create();
                dialog.show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onBeforeUnloadPrompt(
                    GeckoSession s, BeforeUnloadPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("离开页面？")
                        .setMessage("当前页面可能不会保存你的输入。")
                        .setPositiveButton("离开", (d, w) ->
                                result.complete(prompt.confirm(AllowOrDeny.ALLOW)))
                        .setNegativeButton("留下", (d, w) ->
                                result.complete(prompt.confirm(AllowOrDeny.DENY)))
                        .setOnCancelListener(d ->
                                result.complete(prompt.confirm(AllowOrDeny.DENY)))
                        .show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onRepostConfirmPrompt(
                    GeckoSession s, RepostConfirmPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("重新提交表单？")
                        .setMessage("刷新页面需要重新提交之前的数据。")
                        .setPositiveButton("重新提交", (d, w) ->
                                result.complete(prompt.confirm(AllowOrDeny.ALLOW)))
                        .setNegativeButton("取消", (d, w) ->
                                result.complete(prompt.confirm(AllowOrDeny.DENY)))
                        .setOnCancelListener(d ->
                                result.complete(prompt.confirm(AllowOrDeny.DENY)))
                        .show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onChoicePrompt(
                    GeckoSession s, ChoicePrompt prompt) {
                List<ChoicePrompt.Choice> choices = new ArrayList<>();
                for (ChoicePrompt.Choice choice : prompt.choices) {
                    if (choice.items != null) {
                        for (ChoicePrompt.Choice child : choice.items) {
                            if (!child.separator) choices.add(child);
                        }
                    } else if (!choice.separator) {
                        choices.add(choice);
                    }
                }
                if (choices.isEmpty()) {
                    return GeckoResult.fromValue(prompt.dismiss());
                }
                String[] labels = new String[choices.size()];
                for (int i = 0; i < choices.size(); i++) {
                    labels[i] = choices.get(i).label;
                }
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                if (prompt.type == ChoicePrompt.Type.MULTIPLE) {
                    boolean[] checked = new boolean[choices.size()];
                    for (int i = 0; i < choices.size(); i++) {
                        checked[i] = choices.get(i).selected;
                    }
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(prompt.title != null ? prompt.title : "请选择")
                            .setMultiChoiceItems(labels, checked,
                                    (d, which, isChecked) -> checked[which] = isChecked)
                            .setPositiveButton("确定", (d, w) -> {
                                List<String> ids = new ArrayList<>();
                                for (int i = 0; i < choices.size(); i++) {
                                    if (checked[i]) ids.add(choices.get(i).id);
                                }
                                result.complete(prompt.confirm(ids.toArray(new String[0])));
                            })
                            .setNegativeButton("取消", (d, w) -> result.complete(prompt.dismiss()))
                            .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                            .show();
                } else {
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(prompt.title != null ? prompt.title : "请选择")
                            .setItems(labels, (d, which) ->
                                    result.complete(prompt.confirm(choices.get(which).id)))
                            .setNegativeButton("取消", (d, w) -> result.complete(prompt.dismiss()))
                            .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                            .show();
                }
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onColorPrompt(
                    GeckoSession s, ColorPrompt prompt) {
                EditText input = inputField("#ffffff", prompt.defaultValue);
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title != null ? prompt.title : "选择颜色")
                        .setView(input)
                        .setPositiveButton("确定", (d, w) ->
                                result.complete(prompt.confirm(input.getText().toString())))
                        .setNegativeButton("取消", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onDateTimePrompt(
                    GeckoSession s, DateTimePrompt prompt) {
                EditText input = inputField("例如 2026-10-25", prompt.defaultValue);
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title != null ? prompt.title : "选择日期/时间")
                        .setView(input)
                        .setPositiveButton("确定", (d, w) ->
                                result.complete(prompt.confirm(input.getText().toString())))
                        .setNegativeButton("取消", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onFilePrompt(
                    GeckoSession s, FilePrompt prompt) {
                return GeckoResult.fromValue(prompt.dismiss());
            }

            @Override
            public GeckoResult<PromptResponse> onPopupPrompt(
                    GeckoSession s, PopupPrompt prompt) {
                return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY));
            }

            @Override
            public GeckoResult<PromptResponse> onSharePrompt(
                    GeckoSession s, SharePrompt prompt) {
                String text = prompt.text != null ? prompt.text : prompt.uri;
                if (text != null && !text.isEmpty()) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_SEND);
                        intent.setType("text/plain");
                        intent.putExtra(Intent.EXTRA_TEXT, text);
                        startActivity(Intent.createChooser(intent, "分享"));
                        return GeckoResult.fromValue(
                                prompt.confirm(SharePrompt.Result.SUCCESS));
                    } catch (Exception ignored) {
                    }
                }
                return GeckoResult.fromValue(prompt.dismiss());
            }

            @Override
            public GeckoResult<PromptResponse> onLoginSave(
                    GeckoSession s,
                    AutocompleteRequest<Autocomplete.LoginSaveOption> request) {
                BrowserTab tab = findTab(s);
                if (tab != null && tab.privateMode) {
                    return GeckoResult.fromValue(request.dismiss());
                }
                if (!store.passwordsEnabled() || !passwordStore.isAvailable()
                        || request.options.length == 0) {
                    return GeckoResult.fromValue(request.dismiss());
                }
                Autocomplete.LoginSaveOption option = request.options[0];
                Autocomplete.LoginEntry entry = option.value;
                if (entry == null || entry.password == null || entry.password.isEmpty()) {
                    return GeckoResult.fromValue(request.dismiss());
                }
                String host = displayHost(entry.origin);
                String username = entry.username == null || entry.username.isEmpty()
                        ? "（无用户名）" : entry.username;
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("保存密码？")
                        .setMessage(host + "\n用户名：" + username)
                        .setPositiveButton("保存", (d, w) ->
                                result.complete(request.confirm(option)))
                        .setNegativeButton("不保存", (d, w) ->
                                result.complete(request.dismiss()))
                        .setOnCancelListener(d -> result.complete(request.dismiss()))
                        .show();
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onLoginSelect(
                    GeckoSession s,
                    AutocompleteRequest<Autocomplete.LoginSelectOption> request) {
                BrowserTab tab = findTab(s);
                if (tab != null && tab.privateMode) {
                    return GeckoResult.fromValue(request.dismiss());
                }
                if (!store.passwordsEnabled() || !passwordStore.isAvailable()
                        || request.options.length == 0) {
                    return GeckoResult.fromValue(request.dismiss());
                }
                String[] labels = new String[request.options.length];
                for (int i = 0; i < request.options.length; i++) {
                    Autocomplete.LoginEntry entry = request.options[i].value;
                    labels[i] = entry == null || entry.username == null
                            || entry.username.isEmpty()
                            ? "（无用户名）" : entry.username;
                }
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("选择账号")
                        .setItems(labels, (d, which) ->
                                result.complete(request.confirm(request.options[which])))
                        .setNegativeButton("取消", (d, w) ->
                                result.complete(request.dismiss()))
                        .setOnCancelListener(d -> result.complete(request.dismiss()))
                        .show();
                return result;
            }
        });
    }

    // ---------------------------------------------------------------------
    // Toolbar and address navigation
    // ---------------------------------------------------------------------

    private void goBackToolbar() {
        if (current != null && current.canGoBack) current.session.goBack();
    }

    private void goForwardToolbar() {
        if (current != null && current.canGoForward) current.session.goForward();
    }

    private void navigate(String input) {
        String value = input == null ? "" : input.trim();
        if (value.isEmpty()) {
            loadHome();
            return;
        }
        if ("about:home".equals(value)) {
            loadHome();
            return;
        }
        if (value.startsWith("//")) {
            value = "https:" + value;
        }
        if (isSpecialUrl(value)) {
            loadUrl(value);
            return;
        }
        if (value.matches("^(\\d{1,3}\\.){3}\\d{1,3}(:\\d+)?(/.*)?$")) {
            loadUrl("http://" + value);
            return;
        }
        if (value.startsWith("localhost") || value.startsWith("127.0.0.1")) {
            loadUrl("http://" + value);
            return;
        }
        if (value.matches("^[^\\s/]+\\.[a-zA-Z]{2,}(:\\d+)?(/.*)?$")) {
            loadUrl("https://" + value);
            return;
        }
        loadUrl(searchUrl(value));
    }

    private boolean isSpecialUrl(String value) {
        return value.startsWith("http://")
                || value.startsWith("https://")
                || value.startsWith("about:")
                || value.startsWith("data:")
                || value.startsWith("file:")
                || value.startsWith("resource:");
    }

    private String searchUrl(String query) {
        return Store.SEARCH_URLS[store.searchEngine()] + Uri.encode(query);
    }

    private void loadUrl(String url) {
        if (url == null || url.isEmpty()) return;
        if (current == null) {
            createTab(url, store.privateDefault(), true, true);
        } else {
            current.session.loadUri(url);
        }
    }

    private void loadHome() {
        loadUrl(effectiveHomeUrl());
    }

    private boolean isHome(String url) {
        if (url == null) return false;
        if (homeDataUrl != null && url.equals(homeDataUrl)) return true;
        String home = store.homeUrl();
        return home != null && !home.isEmpty() && home.equals(url);
    }

    private boolean isWebUrl(String url) {
        return url != null && (url.startsWith("http://") || url.startsWith("https://"));
    }

    private String displayUrl(String url) {
        if (url == null || url.isEmpty()) return "新标签页";
        if (isHome(url) || "about:home".equals(url)) return "主页";
        if (url.startsWith("data:text/html")) return "页面";
        return displayRawUrl(url);
    }

    private String displayRawUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        String value = url;
        if (value.startsWith("https://")) {
            value = value.substring(8);
        } else if (value.startsWith("http://")) {
            value = value.substring(7);
        }
        return value;
    }

    private void updateUi() {
        if (current != null) {
            addressView.setText(displayUrl(current.url));
            backBtn.setAlpha(current.canGoBack ? 1f : 0.35f);
            forwardBtn.setAlpha(current.canGoForward ? 1f : 0.35f);
        } else {
            addressView.setText("主页");
            backBtn.setAlpha(0.35f);
            forwardBtn.setAlpha(0.35f);
        }
        tabBadge.setText(String.valueOf(Math.max(1, tabs.size())));
        tabBadge.setContentDescription("标签数量 " + Math.max(1, tabs.size()));
        tabBadge.setVisibility(tabs.size() > 1 ? View.VISIBLE : View.GONE);
    }

    private void setChromeVisible(boolean visible) {
        chromeVisible = visible;
        toolbar.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            chromeHandle.setVisibility(View.GONE);
            if (loading) progressBar.setVisibility(View.VISIBLE);
        } else {
            progressBar.setVisibility(View.GONE);
            chromeHandle.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
        }
    }

    private void setFullscreen(boolean value) {
        fullscreen = value;
        if (value) {
            toolbar.setVisibility(View.GONE);
            progressBar.setVisibility(View.GONE);
            chromeHandle.setVisibility(View.GONE);
        } else {
            setChromeVisible(true);
        }
    }

    private void toggleChrome() {
        setChromeVisible(!chromeVisible);
    }

    private void cyclePageMode() {
        int next = (store.pageMode() + 1) % Store.PAGE_MODE_NAMES.length;
        store.setPageMode(next);
        applySettingsToAll();
        if (current != null) current.session.reload();
        toast("页面模式：" + Store.PAGE_MODE_NAMES[next]);
    }

    private void applySettingsToAll() {
        int pageMode = store.pageMode();
        int userAgent = pageMode == Store.PAGE_MODE_DESKTOP
                ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE;
        int viewport = pageMode == Store.PAGE_MODE_MOBILE
                ? GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                : GeckoSessionSettings.VIEWPORT_MODE_DESKTOP;
        for (BrowserTab tab : tabs) {
            GeckoSessionSettings settings = tab.session.getSettings();
            settings.setAllowJavascript(store.jsEnabled());
            settings.setUseTrackingProtection(store.trackingProtection());
            settings.setUserAgentMode(userAgent);
            settings.setViewportMode(viewport);
        }
    }

    // ---------------------------------------------------------------------
    // Overlays
    // ---------------------------------------------------------------------

    private void showOverlay(View panel) {
        overlayHost.removeAllViews();
        overlayHost.addView(panel, new FrameLayout.LayoutParams(MP, MP));
        overlayHost.setVisibility(View.VISIBLE);
        overlayShown = true;
        geckoView.setVisibility(View.INVISIBLE);
        progressBar.setVisibility(View.GONE);
        chromeHandle.setVisibility(View.GONE);
        hideKeyboard();
    }

    private void hideOverlay() {
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        overlayShown = false;
        overlayKind = null;
        downloadsAdapter = null;
        downloadsEmptyView = null;
        geckoView.setVisibility(View.VISIBLE);
        chromeHandle.setVisibility(!chromeVisible && !fullscreen ? View.VISIBLE : View.GONE);
        if (loading && chromeVisible) progressBar.setVisibility(View.VISIBLE);
        hideKeyboard();
        updateUi();
    }

    private LinearLayout overlayBase(
            String title, View content, String actionLabel, Runnable action) {
        return overlayBase(title, content, actionLabel, action, 0, null, null);
    }

    private LinearLayout overlayBase(
            String title,
            View content,
            String actionLabel,
            Runnable action,
            int headerIcon,
            CharSequence headerDescription,
            Runnable headerAction) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Ui.BG);
        panel.setPadding(Ui.dp(this, 8), Ui.dp(this, 6),
                Ui.dp(this, 8), Ui.dp(this, 8));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView = Ui.text(this, title, 15, Ui.TEXT);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(titleView, new LinearLayout.LayoutParams(0, WC, 1f));
        if (headerIcon != 0 && headerAction != null) {
            header.addView(Ui.icon(this, headerIcon, 32, Ui.ACCENT,
                    headerDescription, v -> headerAction.run()));
        }
        header.addView(Ui.icon(this, R.drawable.ic_close, 32, Ui.DIM, "关闭",
                v -> hideOverlay()));
        panel.addView(header, new LinearLayout.LayoutParams(MP, WC));
        panel.addView(Ui.divider(this), new LinearLayout.LayoutParams(MP, 1));

        panel.addView(content, new LinearLayout.LayoutParams(MP, 0, 1f));

        if (actionLabel != null && action != null) {
            Button actionButton = new Button(this);
            actionButton.setText(actionLabel);
            actionButton.setTextSize(12);
            actionButton.setAllCaps(false);
            actionButton.setTextColor(Ui.ON_ACCENT);
            actionButton.setBackground(Ui.rippleBg(this, Ui.ACCENT, 10, Ui.RIPPLE));
            actionButton.setPadding(0, 0, 0, 0);
            actionButton.setMinHeight(0);
            actionButton.setMinimumHeight(0);
            Ui.click(actionButton, action);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MP, Ui.dp(this, 40));
            params.topMargin = Ui.dp(this, 6);
            panel.addView(actionButton, params);
        }
        return panel;
    }

    private void showListOverlay(
            String title,
            String kind,
            List<Row> rows,
            String emptyText,
            String actionLabel,
            Runnable action) {
        overlayKind = kind;
        View content;
        if (rows.isEmpty()) {
            TextView empty = Ui.text(this, emptyText, 12, Ui.DIM);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(Ui.dp(this, 16), Ui.dp(this, 16),
                    Ui.dp(this, 16), Ui.dp(this, 16));
            content = empty;
        } else {
            ListView list = new ListView(this);
            list.setBackgroundColor(Ui.BG);
            list.setDivider(new ColorDrawable(Ui.DIVIDER));
            list.setDividerHeight(1);
            list.setCacheColorHint(Color.TRANSPARENT);
            list.setSelector(new ColorDrawable(Ui.SURFACE2));
            list.setAdapter(new RowAdapter(rows));
            content = list;
        }
        showOverlay(overlayBase(title, content, actionLabel, action));
    }

    private void showAddressOverlay() {
        overlayKind = OVERLAY_ADDRESS;

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, Ui.dp(this, 4), 0, 0);

        final EditText input = inputField("输入网址或搜索词",
                current != null && !isHome(current.url) ? current.url : "");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.addView(input, new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1f));
        Button open = smallButton("打开", true, () -> {
            navigate(input.getText().toString());
            hideOverlay();
        });
        LinearLayout.LayoutParams openParams =
                new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 42));
        openParams.leftMargin = Ui.dp(this, 4);
        inputRow.addView(open, openParams);
        content.addView(inputRow, new LinearLayout.LayoutParams(MP, WC));

        final ListView suggestions = new ListView(this);
        suggestions.setBackgroundColor(Ui.BG);
        suggestions.setDivider(new ColorDrawable(Ui.DIVIDER));
        suggestions.setDividerHeight(1);
        suggestions.setCacheColorHint(Color.TRANSPARENT);
        suggestions.setSelector(new ColorDrawable(Ui.SURFACE2));
        final RowAdapter suggestionAdapter = new RowAdapter(new ArrayList<>());
        suggestions.setAdapter(suggestionAdapter);
        content.addView(suggestions, new LinearLayout.LayoutParams(MP, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setPadding(0, Ui.dp(this, 6), 0, 0);
        Button home = smallButton("主页", false, () -> {
            loadHome();
            hideOverlay();
        });
        Button cancel = smallButton("取消", false, this::hideOverlay);
        addButton(bottom, home);
        addButton(bottom, cancel);
        content.addView(bottom, new LinearLayout.LayoutParams(MP, Ui.dp(this, 36)));

        final Runnable refreshSuggestions = () ->
                suggestionAdapter.setRows(buildSuggestions(input.getText().toString()));
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refreshSuggestions.run();
            }
        });
        refreshSuggestions.run();

        suggestions.setOnItemClickListener((parent, view, position, id) -> {
            Row row = (Row) suggestionAdapter.getItem(position);
            if (row != null && row.onClick != null) {
                row.onClick.run();
            }
        });

        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                navigate(input.getText().toString());
                hideOverlay();
                return true;
            }
            return false;
        });

        showOverlay(overlayBase("地址", content, null, null,
                R.drawable.ic_paste, "粘贴并打开", this::pasteAndGo));
        input.requestFocus();
        input.selectAll();
        input.postDelayed(() -> {
            InputMethodManager manager =
                    (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (manager != null) {
                manager.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 250);
    }

    private void pasteAndGo() {
        ClipboardManager manager =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager == null || !manager.hasPrimaryClip()) {
            toast("剪贴板为空");
            return;
        }
        ClipData clip = manager.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            toast("剪贴板为空");
            return;
        }
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        String value = text == null ? "" : text.toString().trim();
        if (value.isEmpty()) {
            toast("剪贴板为空");
            return;
        }
        navigate(value);
        hideOverlay();
    }

    private List<Row> buildSuggestions(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.getDefault());
        List<Row> rows = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (Store.Bookmark bookmark : store.bookmarks()) {
            if (!matchesSuggestion(bookmark.title, bookmark.url, q)) continue;
            if (!seen.add(bookmark.url)) continue;
            Row row = new Row();
            row.title = bookmark.title;
            row.subtitle = "书签 · " + displayUrl(bookmark.url);
            row.onClick = () -> {
                navigate(bookmark.url);
                hideOverlay();
            };
            rows.add(row);
            if (rows.size() >= 8) return rows;
        }

        for (Store.HistoryItem item : store.history()) {
            if (!matchesSuggestion(item.title, item.url, q)) continue;
            if (!seen.add(item.url)) continue;
            Row row = new Row();
            row.title = item.title;
            row.subtitle = displayUrl(item.url);
            row.onClick = () -> {
                navigate(item.url);
                hideOverlay();
            };
            rows.add(row);
            if (rows.size() >= 8) break;
        }
        return rows;
    }

    private boolean matchesSuggestion(String title, String url, String query) {
        if (query.isEmpty()) return true;
        String safeTitle = title == null ? "" : title.toLowerCase(Locale.getDefault());
        String safeUrl = url == null ? "" : url.toLowerCase(Locale.getDefault());
        return safeTitle.contains(query) || safeUrl.contains(query);
    }

    private void showMenuOverlay() {
        overlayKind = OVERLAY_MENU;
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0, Ui.dp(this, 4), 0, 0);

        List<MenuItem> items = new ArrayList<>();
        items.add(new MenuItem(R.drawable.ic_home, "主页", this::loadHome));
        items.add(new MenuItem(R.drawable.ic_forward, "前进", this::goForwardToolbar));
        items.add(new MenuItem(
                loading ? R.drawable.ic_stop : R.drawable.ic_refresh,
                loading ? "停止" : "刷新",
                () -> {
                    if (current == null) return;
                    if (loading) current.session.stop();
                    else current.session.reload();
                }));
        items.add(new MenuItem(R.drawable.ic_plus, "新标签",
                () -> newTab(effectiveHomeUrl(), store.privateDefault())));
        items.add(new MenuItem(R.drawable.ic_star, "书签", this::showBookmarksOverlay));
        items.add(new MenuItem(R.drawable.ic_history, "历史", this::showHistoryOverlay));
        items.add(new MenuItem(R.drawable.ic_download, "下载", this::showDownloadsOverlay));
        items.add(new MenuItem(R.drawable.ic_search, "查找", this::showFindDialog));
        items.add(new MenuItem(R.drawable.ic_share, "分享", this::shareCurrent));
        items.add(new MenuItem(R.drawable.ic_desktop,
                Store.PAGE_MODE_NAMES[store.pageMode()], this::cyclePageMode));
        items.add(new MenuItem(R.drawable.ic_fullscreen,
                chromeVisible ? "全屏" : "退出全屏", this::toggleChrome));
        items.add(new MenuItem(R.drawable.ic_settings, "设置", this::showSettingsOverlay));
        items.add(new MenuItem(R.drawable.ic_private, "隐私标签",
                () -> newTab(effectiveHomeUrl(), true)));
        items.add(new MenuItem(R.drawable.ic_close, "关闭当前", this::closeCurrentTab));
        items.add(new MenuItem(R.drawable.ic_close, "关闭全部", this::closeAllTabs));
        items.add(new MenuItem(R.drawable.ic_exit, "退出", this::finish));

        for (int rowIndex = 0; rowIndex * menuColumns < items.size(); rowIndex++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int column = 0; column < menuColumns; column++) {
                int index = rowIndex * menuColumns + column;
                LinearLayout.LayoutParams cellParams =
                        new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f);
                cellParams.leftMargin = Ui.dp(this, 3);
                cellParams.rightMargin = Ui.dp(this, 3);
                if (index < items.size()) {
                    row.addView(menuCell(items.get(index)), cellParams);
                } else {
                    row.addView(new View(this), cellParams);
                }
            }
            LinearLayout.LayoutParams rowParams =
                    new LinearLayout.LayoutParams(MP, WC);
            rowParams.bottomMargin = Ui.dp(this, 3);
            container.addView(row, rowParams);
        }

        scroll.addView(container, new FrameLayout.LayoutParams(MP, WC));
        showOverlay(overlayBase("菜单", scroll, null, null));
    }

    private LinearLayout menuCell(MenuItem item) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setBackground(Ui.rippleBg(
                this, Ui.SURFACE, 9, Ui.DIVIDER, 0.7f, Ui.RIPPLE));
        cell.setPadding(Ui.dp(this, 3), Ui.dp(this, 4),
                Ui.dp(this, 3), Ui.dp(this, 4));
        cell.setContentDescription("菜单项：" + item.label);

        ImageView icon = new ImageView(this);
        icon.setImageResource(item.icon);
        icon.setColorFilter(Ui.TEXT);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        cell.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));

        TextView label = Ui.text(this, item.label, 9.5f, Ui.TEXT);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(MP, WC);
        labelParams.topMargin = Ui.dp(this, 2);
        cell.addView(label, labelParams);

        Ui.click(cell, () -> {
            hideOverlay();
            item.action.run();
        });
        return cell;
    }

    private void showTabsOverlay() {
        List<Row> rows = new ArrayList<>();
        for (BrowserTab tab : new ArrayList<>(tabs)) {
            Row row = new Row();
            String title = tab.title == null || tab.title.isEmpty()
                    ? displayUrl(tab.url) : tab.title;
            row.title = (tab.privateMode ? "[隐私] " : "") + title;
            row.subtitle = displayUrl(tab.url);
            row.highlight = tab == current;
            row.actionLabel = "×";
            row.onClick = () -> {
                hideOverlay();
                switchTo(tab);
            };
            row.onAction = () -> {
                closeTab(tab);
                if (tabs.isEmpty()) hideOverlay();
                else showTabsOverlay();
            };
            rows.add(row);
        }
        showListOverlay("标签 (" + tabs.size() + ")", OVERLAY_TABS, rows,
                "没有标签", "新建标签", () -> {
                    hideOverlay();
                    createTab(effectiveHomeUrl(), store.privateDefault(), true, true);
                });
    }

    private void showBookmarksOverlay() {
        List<Store.Bookmark> bookmarks = store.bookmarks();
        List<Row> rows = new ArrayList<>();
        for (Store.Bookmark bookmark : bookmarks) {
            Row row = new Row();
            row.title = bookmark.title;
            row.subtitle = displayUrl(bookmark.url);
            row.actionLabel = "删除";
            row.onClick = () -> {
                hideOverlay();
                loadUrl(bookmark.url);
            };
            row.onAction = () -> {
                store.removeBookmark(bookmark.url);
                showBookmarksOverlay();
            };
            rows.add(row);
        }
        showListOverlay("书签", OVERLAY_BOOKMARKS, rows,
                "还没有书签。\n打开页面后点“添加当前页”。",
                "添加当前页", this::addCurrentBookmark);
    }

    private void addCurrentBookmark() {
        if (current == null || current.url == null || current.url.isEmpty()
                || isHome(current.url)) {
            toast("当前没有可收藏的页面");
            return;
        }
        String title = current.title == null || current.title.isEmpty()
                ? current.url : current.title;
        if (store.addBookmark(title, current.url)) {
            toast("已添加书签");
        } else {
            toast("已经在书签里了");
        }
        showBookmarksOverlay();
    }

    private void showHistoryOverlay() {
        List<Store.HistoryItem> history = store.history();
        List<Row> rows = new ArrayList<>();
        for (Store.HistoryItem item : history) {
            Row row = new Row();
            row.title = item.title;
            row.subtitle = formatTime(item.time) + "  " + displayUrl(item.url);
            row.actionLabel = "删除";
            row.onClick = () -> {
                hideOverlay();
                loadUrl(item.url);
            };
            row.onAction = () -> {
                store.removeHistory(item.url);
                showHistoryOverlay();
            };
            rows.add(row);
        }
        showListOverlay("历史", OVERLAY_HISTORY, rows, "还没有历史记录。",
                "清空历史", () -> confirmDialog("清空历史", "确定要清空全部历史记录吗？", () -> {
                    store.clearHistory();
                    showHistoryOverlay();
                }));
    }

    private void showDownloadsOverlay() {
        List<Row> rows = buildDownloadRows();
        if (overlayShown && OVERLAY_DOWNLOADS.equals(overlayKind)
                && downloadsAdapter != null && downloadsEmptyView != null) {
            downloadsAdapter.setRows(rows);
            downloadsEmptyView.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
            return;
        }
        overlayKind = OVERLAY_DOWNLOADS;
        FrameLayout content = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setBackgroundColor(Ui.BG);
        list.setDivider(new ColorDrawable(Ui.DIVIDER));
        list.setDividerHeight(1);
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setSelector(new ColorDrawable(Ui.SURFACE2));
        downloadsAdapter = new RowAdapter(rows);
        list.setAdapter(downloadsAdapter);
        content.addView(list, new FrameLayout.LayoutParams(MP, MP));

        TextView empty = Ui.text(this,
                "暂无下载。\n网页下载会显示在“下载中”，可暂停、继续和断点续传。",
                12, Ui.DIM);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(this, 16), Ui.dp(this, 16),
                Ui.dp(this, 16), Ui.dp(this, 16));
        empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        downloadsEmptyView = empty;
        content.addView(empty, new FrameLayout.LayoutParams(MP, MP));

        showOverlay(overlayBase("下载", content, null, null));
    }

    private void showPasswordsOverlay() {
        if (!passwordStore.isAvailable()) {
            toast("密码保存需要 Android 6.0+");
            return;
        }
        List<PasswordStore.Entry> entries = passwordStore.all();
        List<Row> rows = new ArrayList<>();
        for (PasswordStore.Entry entry : entries) {
            Row row = new Row();
            row.title = displayHost(entry.origin);
            row.subtitle = entry.username == null || entry.username.isEmpty()
                    ? "（无用户名）" : entry.username;
            row.actionLabel = "删除";
            row.onAction = () -> {
                passwordStore.remove(entry.guid);
                showPasswordsOverlay();
                toast("已删除");
            };
            rows.add(row);
        }
        showListOverlay("密码管理", OVERLAY_PASSWORDS, rows,
                "还没有保存的密码。\n登录网站后选择“保存”即可。",
                entries.isEmpty() ? null : "清空全部",
                entries.isEmpty() ? null : () -> confirmDialog(
                        "清空密码", "确定删除全部保存的密码吗？", () -> {
                            passwordStore.clear();
                            showPasswordsOverlay();
                            toast("已清空密码");
                        }));
    }

    private void showSettingsOverlay() {
        overlayKind = OVERLAY_SETTINGS;
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));

        addSetting(container, "页面模式",
                Store.PAGE_MODE_NAMES[store.pageMode()], () -> {
                    cyclePageMode();
                    showSettingsOverlay();
                });
        addSetting(container, "屏幕 R 角校准", "调整安全区",
                () -> startActivity(new Intent(this, ScreenCalibrationActivity.class)));
        addSetting(container, "网页显示区域",
                ScreenInsets.isFitPage(this) ? "完整避角" : "尽量铺满", () -> {
                    ScreenInsets.setFitPage(this, !ScreenInsets.isFitPage(this));
                    applyPageInsets();
                    showSettingsOverlay();
                });
        addSetting(container, "搜索引擎",
                Store.SEARCH_NAMES[store.searchEngine()], () -> {
                    int next = (store.searchEngine() + 1) % Store.SEARCH_NAMES.length;
                    store.setSearchEngine(next);
                    showSettingsOverlay();
                });
        addSetting(container, "DoH",
                Store.DOH_MODE_NAMES[store.dohMode()], () -> {
                    int next = (store.dohMode() + 1) % Store.DOH_MODE_NAMES.length;
                    store.setDohMode(next);
                    applyDohSettings();
                    showSettingsOverlay();
                });
        addSetting(container, "DoH 服务器",
                store.dohProviderName(), this::showDohProviderDialog);
        addSetting(container, "GitHub 下载镜像",
                GitHubMirrors.settingLabel(store), this::showMirrorSelectDialog);
        addSetting(container, "镜像测速", "测试并选择最快镜像",
                this::showMirrorTestOverlay);
        addSetting(container, "保存密码",
                store.passwordsEnabled() ? "开" : "关", () -> {
                    store.setPasswordsEnabled(!store.passwordsEnabled());
                    showSettingsOverlay();
                });
        addSetting(container, "密码管理",
                passwordStore.isAvailable()
                        ? passwordStore.all().size() + " 条"
                        : "需要 Android 6.0+",
                this::showPasswordsOverlay);
        addSetting(container, "主页",
                store.homeUrl().isEmpty() ? "内置" : displayRawUrl(store.homeUrl()),
                this::showHomeUrlDialog);
        addSetting(container, "标签上限",
                store.tabLimit() == 0 ? "自动 (" + tabLimit + ")" : String.valueOf(store.tabLimit()),
                () -> {
                    cycleTabLimit();
                    showSettingsOverlay();
                });
        addSetting(container, "JavaScript",
                store.jsEnabled() ? "开" : "关", () -> {
                    store.setJsEnabled(!store.jsEnabled());
                    applySettingsToAll();
                    if (current != null) current.session.reload();
                    showSettingsOverlay();
                });
        addSetting(container, "强制暗黑",
                store.forceDark() ? "开" : "关", this::toggleForceDark);
        addSetting(container, "跟踪保护",
                store.trackingProtection() ? "开" : "关", () -> {
                    store.setTrackingProtection(!store.trackingProtection());
                    applySettingsToAll();
                    showSettingsOverlay();
                });
        addSetting(container, "启动时恢复标签",
                store.restoreSession() ? "开" : "关", () -> {
                    store.setRestoreSession(!store.restoreSession());
                    showSettingsOverlay();
                });
        addSetting(container, "新标签默认隐私",
                store.privateDefault() ? "开" : "关", () -> {
                    store.setPrivateDefault(!store.privateDefault());
                    showSettingsOverlay();
                });
        addSetting(container, "保持屏幕常亮",
                store.keepScreenOn() ? "开" : "关", () -> {
                    store.setKeepScreenOn(!store.keepScreenOn());
                    applyKeepScreenOn();
                    showSettingsOverlay();
                });
        addSetting(container, "清除浏览数据", "点击清除", () ->
                confirmDialog("清除浏览数据",
                        "将清除 Cookie、缓存和站点数据。书签和历史不会被删除。", () -> {
                            runtime.getStorageController()
                                    .clearData(StorageController.ClearFlags.ALL);
                            toast("已清除浏览数据");
                        }));
        addSetting(container, "检查更新", "当前 " + BuildConfig.VERSION_NAME,
                () -> checkForUpdates(true));
        addSetting(container, "关于", BuildConfig.VERSION_NAME, () ->
                new AlertDialog.Builder(this)
                        .setTitle("方屏浏览器 · " + BuildConfig.VERSION_NAME)
                        .setMessage("版本 " + BuildConfig.VERSION_NAME
                                + "\n内核 GeckoView 128（Firefox 同款 Gecko，内置）\n"
                                + "界面为 1:1 方屏设计，四入口底栏\n\n"
                                + "只使用随安装包附带的内核，不调用系统 WebView；"
                                + "内核加载失败时停留在应用内错误页。\n"
                                + "DoH 默认 DNS.SB IP（185.222.222.222），"
                                + "可在设置里切换服务器或关闭。\n"
                                + "密码使用 Android Keystore 加密保存在本机，不会上传。\n"
                                + "强制暗黑通过内置扩展反转页面颜色，部分网站可能显示异常。\n"
                                + "下载文件保存到公共下载目录（旧系统可能需要存储权限）。\n"
                                + "GeckoView 由 Mozilla 提供，MPL 2.0 许可。")
                        .setPositiveButton("知道了", null)
                        .show());

        TextView dohNote = Ui.text(this,
                "DoH 默认 DNS.SB IP（185.222.222.222），无需域名引导；"
                        + "“优先”模式失败时会回退系统 DNS。"
                        + "Linux.do 服务器会返回 Cloudflare 优选 IP 和 ECH。",
                9, Ui.DIM);
        dohNote.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), 0);
        container.addView(dohNote);

        TextView passwordNote = Ui.text(this,
                "密码使用 Android Keystore 加密保存在本机，不会上传。", 9, Ui.DIM);
        passwordNote.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), 0);
        container.addView(passwordNote);

        TextView darkNote = Ui.text(this,
                "强制暗黑会反转页面颜色，部分网站的布局或图片可能显示异常。",
                9, Ui.DIM);
        darkNote.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), 0);
        container.addView(darkNote);

        TextView note = Ui.text(this,
                "提示：长按下载列表中的条目会删除记录和文件。", 9, Ui.DIM);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), 0);
        container.addView(note);

        scroll.addView(container, new FrameLayout.LayoutParams(MP, WC));
        showOverlay(overlayBase("设置", scroll, null, null));
    }

    private void addSetting(
            LinearLayout container, String title, String value, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rippleBg(
                this, Ui.SURFACE, 10, Ui.DIVIDER, 0.7f, Ui.RIPPLE));
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 9),
                Ui.dp(this, 10), Ui.dp(this, 9));

        TextView titleView = Ui.text(this, title, 12, Ui.TEXT);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        TextView valueView = Ui.text(this, value, 11, Ui.ACCENT);
        valueView.setGravity(Gravity.END);
        row.addView(titleView);
        row.addView(valueView);
        row.setContentDescription(title + " " + value);
        Ui.click(row, action);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MP, WC);
        params.bottomMargin = Ui.dp(this, 5);
        container.addView(row, params);
    }

    private void showHomeUrlDialog() {
        String[] options = {"使用内置主页", "使用当前页面", "输入网址"};
        new AlertDialog.Builder(this)
                .setTitle("主页")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        store.setHomeUrl("");
                        toast("已使用内置主页");
                        showSettingsOverlay();
                    } else if (which == 1) {
                        if (current == null || !isWebUrl(current.url)) {
                            toast("当前页面不能作为主页");
                            return;
                        }
                        store.setHomeUrl(current.url);
                        toast("已使用当前页面作为主页");
                        showSettingsOverlay();
                    } else {
                        EditText input = inputField("https://example.com", store.homeUrl());
                        new AlertDialog.Builder(this)
                                .setTitle("主页网址")
                                .setView(input)
                                .setPositiveButton("保存", (d, w) -> {
                                    String normalized =
                                            normalizeHomeUrl(input.getText().toString());
                                    if (normalized == null) {
                                        toast("网址无效");
                                        return;
                                    }
                                    store.setHomeUrl(normalized);
                                    toast("主页已保存");
                                    showSettingsOverlay();
                                })
                                .setNegativeButton("取消", null)
                                .show();
                    }
                })
                .show();
    }

    private String normalizeHomeUrl(String input) {
        String value = input == null ? "" : input.trim();
        if (value.isEmpty()) return null;
        String lower = value.toLowerCase(Locale.US);
        if (lower.startsWith("javascript:")
                || lower.startsWith("data:")
                || lower.startsWith("file:")) {
            return null;
        }
        if (!value.contains("://")) {
            if (value.matches("^(\\d{1,3}\\.){3}\\d{1,3}(:\\d+)?(/.*)?$")
                    || value.startsWith("localhost")) {
                value = "http://" + value;
            } else {
                value = "https://" + value;
            }
        }
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            return null;
        }
        return value;
    }

    private void cycleTabLimit() {
        int configured = store.tabLimit();
        int next = configured == 0 ? 3 : configured == 3 ? 5 : 0;
        store.setTabLimit(next);
        tabLimit = next == 0 ? autoTabLimit() : next;
        if (tabLimit < 2) tabLimit = 2;
        enforceTabLimit();
        toast("标签上限：" + (next == 0
                ? "自动 (" + tabLimit + ")"
                : String.valueOf(tabLimit)));
    }

    private int autoTabLimit() {
        ActivityManager activityManager =
                (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        boolean lowRam = activityManager != null && activityManager.isLowRamDevice();
        return lowRam ? 3 : 5;
    }

    private void enforceTabLimit() {
        boolean closed = false;
        for (BrowserTab tab : new ArrayList<>(tabs)) {
            if (tabs.size() <= tabLimit) break;
            if (tab != current) {
                closeTabInternal(tab);
                closed = true;
            }
        }
        if (closed) {
            updateUi();
            toast("已按新的标签上限关闭部分后台标签");
        }
    }

    private void showFindDialog() {
        if (current == null) return;
        final EditText input = inputField("输入要查找的文字", "");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("页内查找")
                .setView(input)
                .setPositiveButton("查找", (d, w) -> {
                    String query = input.getText().toString().trim();
                    if (query.isEmpty()) return;
                    current.session.getFinder()
                            .find(query, GeckoSession.FINDER_FIND_FORWARD)
                            .then(result -> {
                                runOnUiThread(() -> toast(result.found
                                        ? "匹配 " + result.current + "/" + result.total
                                        : "没有找到"));
                                return GeckoResult.fromValue((Void) null);
                            });
                })
                .setNegativeButton("关闭", (d, w) -> {
                    if (current != null) current.session.getFinder().clear();
                })
                .setOnCancelListener(d -> {
                    if (current != null) current.session.getFinder().clear();
                })
                .create();
        dialog.show();
    }

    private void shareCurrent() {
        if (current == null || current.url == null || current.url.isEmpty()) return;
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT, current.url);
            startActivity(Intent.createChooser(intent, "分享链接"));
        } catch (Exception ignored) {
            toast("没有可用的分享应用");
        }
    }

    private void newTab(String url, boolean privateMode) {
        hideOverlay();
        createTab(url, privateMode, true, true);
    }

    // ---------------------------------------------------------------------
    // Downloads
    // ---------------------------------------------------------------------

    private void handleDownload(BrowserTab tab, WebResponse response) {
        if (response == null) {
            toast("无法下载：没有内容");
            return;
        }
        String uri = response.uri == null ? "" : response.uri;
        // GitHub release downloads redirect to a signed URL that expires. Remember the original
        // asset URL so pause/resume/reopen works later and mirrors proxy the canonical URL.
        if (tab != null && GitHubMirrors.isSignedGitHubAssetUrl(uri)
                && GitHubMirrors.isGitHubAssetUrl(tab.lastRequestUri)) {
            uri = tab.lastRequestUri;
        }
        boolean http = uri.startsWith("http://") || uri.startsWith("https://");
        if (response.body == null && !http) {
            toast("无法下载：没有内容");
            return;
        }
        String mime = headerValue(response, "Content-Type");
        if (mime != null) {
            int semicolon = mime.indexOf(';');
            if (semicolon > 0) mime = mime.substring(0, semicolon);
            mime = mime.trim();
        }
        String disposition = headerValue(response, "Content-Disposition");
        String name;
        try {
            name = URLUtil.guessFileName(response.uri, disposition, mime);
        } catch (Exception ignored) {
            name = "download";
        }
        if (name == null || name.isEmpty()) name = "download";
        name = sanitizeFileName(name);
        long total = parseContentLength(headerValue(response, "Content-Length"));
        String encoding = headerValue(response, "Content-Encoding");
        if (encoding != null && !encoding.isEmpty()
                && !"identity".equalsIgnoreCase(encoding.trim())) {
            total = -1;
        }
        String referer = current != null && isWebUrl(current.url) ? current.url : "";
        DownloadManager.Task task = downloadManager.enqueue(
                uri, name, mime, total, referer, response.body);
        if (task == null) {
            toast("无法下载：没有内容");
            return;
        }
        toast("开始下载：" + name);
        ensureStoragePermissionForDownloads();
    }

    private void ensureStoragePermissionForDownloads() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Build.VERSION.SDK_INT > Build.VERSION_CODES.P) {
            return;
        }
        if (hasWritePermission() || writePermissionRequested) return;
        writePermissionRequested = true;
        requestPermissions(
                new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                REQ_WRITE_STORAGE);
    }

    private boolean hasWritePermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        return ContextCompat.checkSelfPermission(
                this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_WRITE_STORAGE) return;
        if (grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            toast("已允许存储权限，文件会保存到公共下载目录");
        } else {
            toast("未授予存储权限，文件会保存到应用下载目录");
        }
    }

    private long parseContentLength(String value) {
        if (value == null) return -1;
        try {
            return Long.parseLong(value.trim());
        } catch (Exception ignored) {
            return -1;
        }
    }

    private String sanitizeFileName(String name) {
        String value = name == null ? "download" : name;
        value = value.replace('/', '_').replace('\\', '_').replace(':', '_');
        value = value.replace('\n', '_').replace('\r', '_');
        return value.isEmpty() ? "download" : value;
    }

    private List<Row> buildDownloadRows() {
        List<Row> rows = new ArrayList<>();
        List<DownloadManager.Task> active = downloadManager.activeTasks();
        List<Store.DownloadItem> downloads = store.downloads();
        if (!active.isEmpty()) {
            rows.add(Row.header("下载中", String.valueOf(active.size())));
            for (DownloadManager.Task task : active) {
                final String id = task.id;
                final String name = task.name;
                Row row = new Row();
                row.title = name;
                row.subtitle = describeTask(task);
                if (task.status == DownloadManager.Task.STATUS_DOWNLOADING
                        || task.status == DownloadManager.Task.STATUS_QUEUED) {
                    int percent = task.percent();
                    row.progress = percent >= 0 ? percent : -2;
                    row.actionLabel = "暂停";
                    row.onAction = () -> downloadManager.pause(id);
                    row.onClick = row.onAction;
                    row.onLongClick = () -> confirmCancelTask(id, name);
                } else if (task.status == DownloadManager.Task.STATUS_PAUSED) {
                    row.progress = task.percent();
                    row.actionLabel = "继续";
                    row.onAction = () -> downloadManager.resume(id);
                    row.onClick = row.onAction;
                    row.onLongClick = () -> confirmCancelTask(id, name);
                } else if (task.status == DownloadManager.Task.STATUS_FAILED) {
                    row.progress = task.percent();
                    row.actionLabel = "重试";
                    row.onAction = () -> downloadManager.resume(id);
                    row.onClick = row.onAction;
                    row.onLongClick = () -> confirmCancelTask(id, name);
                } else {
                    row.progress = task.percent();
                }
                rows.add(row);
            }
        }
        if (!downloads.isEmpty()) {
            rows.add(Row.header("已完成", String.valueOf(downloads.size())));
            for (Store.DownloadItem item : downloads) {
                Row row = new Row();
                boolean apk = isApkItem(item);
                row.title = item.name;
                row.subtitle = formatSize(item.size) + "  " + formatTime(item.time)
                        + (apk ? "  · 安装包"
                        : (item.uri != null && !item.uri.isEmpty() ? "  · 公共下载" : ""));
                row.actionLabel = apk ? "安装" : "打开";
                row.onClick = () -> {
                    if (apk) installDownloadedApk(item);
                    else openFile(item);
                };
                row.onAction = row.onClick;
                row.onLongClick = () -> deleteDownload(item);
                rows.add(row);
            }
        }
        return rows;
    }

    private String describeTask(DownloadManager.Task task) {
        int percent = task.percent();
        StringBuilder text = new StringBuilder();
        if (task.status == DownloadManager.Task.STATUS_FAILED) {
            text.append("失败");
            if (task.error != null && !task.error.isEmpty()) {
                text.append("：").append(task.error);
            }
            if (percent >= 0) text.append(" · 已下载 ").append(percent).append("%");
            return text.toString();
        }
        if (task.status == DownloadManager.Task.STATUS_PAUSED) {
            text.append("已暂停");
        } else if (task.status == DownloadManager.Task.STATUS_SAVING) {
            text.append("正在保存…");
        } else if (task.status == DownloadManager.Task.STATUS_QUEUED) {
            text.append("排队中");
        } else {
            if (task.speedBps > 0) text.append(formatSpeed(task.speedBps)).append(" · ");
            text.append("下载中");
        }
        if (percent >= 0) {
            text.append(" · ").append(formatSize(task.done)).append(" / ")
                    .append(formatSize(task.total)).append(" · ").append(percent).append("%");
        } else if (task.done > 0) {
            text.append(" · ").append(formatSize(task.done));
        }
        return text.toString();
    }

    private void confirmCancelTask(String id, String name) {
        confirmDialog("取消下载",
                "删除“" + name + "”的下载任务和已下载的部分吗？",
                () -> downloadManager.cancel(id));
    }

    private void updateDownloadBar() {
        if (downloadBar == null) return;
        List<DownloadManager.Task> active = downloadManager.activeTasks();
        DownloadManager.Task primary = null;
        int priority = Integer.MAX_VALUE;
        for (DownloadManager.Task task : active) {
            int rank;
            switch (task.status) {
                case DownloadManager.Task.STATUS_DOWNLOADING: rank = 0; break;
                case DownloadManager.Task.STATUS_QUEUED: rank = 1; break;
                case DownloadManager.Task.STATUS_PAUSED: rank = 2; break;
                case DownloadManager.Task.STATUS_FAILED: rank = 3; break;
                default: rank = 4; break;
            }
            if (rank < priority) {
                priority = rank;
                primary = task;
            }
        }
        if (primary == null) {
            downloadBar.setVisibility(View.GONE);
            return;
        }
        downloadBar.setVisibility(View.VISIBLE);
        int percent = primary.percent();
        if (percent >= 0 && primary.status != DownloadManager.Task.STATUS_SAVING) {
            downloadProgress.setIndeterminate(false);
            downloadProgress.setProgress(percent);
        } else if (primary.status == DownloadManager.Task.STATUS_DOWNLOADING
                && primary.total <= 0) {
            downloadProgress.setIndeterminate(true);
        } else {
            downloadProgress.setIndeterminate(false);
            downloadProgress.setProgress(percent >= 0 ? percent : 0);
        }
        String label = primary.name;
        if (primary.status == DownloadManager.Task.STATUS_PAUSED) {
            label += " 已暂停";
        } else if (primary.status == DownloadManager.Task.STATUS_FAILED) {
            label += " 失败";
        } else if (primary.status == DownloadManager.Task.STATUS_SAVING) {
            label += " 保存中";
        } else if (primary.status == DownloadManager.Task.STATUS_QUEUED) {
            label += " 排队中";
        } else if (percent >= 0) {
            label += " " + percent + "%";
        }
        if (active.size() > 1) label += " (+" + (active.size() - 1) + ")";
        downloadLabel.setText(label);
    }

    private String formatSpeed(long bytesPerSecond) {
        if (bytesPerSecond <= 0) return "";
        if (bytesPerSecond < 1024) {
            return bytesPerSecond + " B/s";
        }
        if (bytesPerSecond < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB/s", bytesPerSecond / 1024.0);
        }
        return String.format(Locale.US, "%.2f MB/s", bytesPerSecond / 1024.0 / 1024.0);
    }

    private void refreshDownloadsOverlay() {
        if (!overlayShown || !OVERLAY_DOWNLOADS.equals(overlayKind)
                || downloadsAdapter == null) {
            return;
        }
        List<Row> rows = buildDownloadRows();
        downloadsAdapter.setRows(rows);
        if (downloadsEmptyView != null) {
            downloadsEmptyView.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private String headerValue(WebResponse response, String name) {
        for (Map.Entry<String, String> entry : response.headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private String guessMime(String name) {
        if (name == null) return "*/*";
        int dot = name.lastIndexOf('.');
        String extension = dot > 0 ? name.substring(dot + 1).toLowerCase(Locale.US) : "";
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return mime == null ? "*/*" : mime;
    }

    private boolean isApkItem(Store.DownloadItem item) {
        if (item == null) return false;
        return DownloadManager.isApkName(item.name) || APK_MIME.equals(item.mime);
    }

    private Uri resolveDownloadUri(Store.DownloadItem item) {
        if (item == null) return null;
        try {
            if (item.uri != null && !item.uri.isEmpty()) {
                Uri uri = Uri.parse(item.uri);
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new IOException("文件不存在");
                }
                return uri;
            }
            if (item.path == null || item.path.isEmpty()) {
                toast("文件不存在");
                return null;
            }
            File file = new File(item.path);
            if (!file.exists()) {
                toast("文件不存在");
                return null;
            }
            return FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", file);
        } catch (Exception error) {
            toast("文件不存在或无法访问");
            return null;
        }
    }

    private void installDownloadedApk(Store.DownloadItem item) {
        Uri uri = resolveDownloadUri(item);
        if (uri == null) return;
        if (!canRequestPackageInstallsNow()) {
            pendingInstallUri = uri.toString();
            pendingUpdateApk = null;
            openUnknownSourcesSettings();
            return;
        }
        pendingInstallUri = null;
        launchApkInstaller(uri);
    }

    private void openFile(Store.DownloadItem item) {
        if (isApkItem(item)) {
            installDownloadedApk(item);
            return;
        }
        String mime = item.mime == null || item.mime.isEmpty()
                ? guessMime(item.name) : item.mime;
        try {
            Uri uri = resolveDownloadUri(item);
            if (uri == null) return;
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception ignored) {
            toast("没有可打开此文件的应用");
        }
    }

    private void deleteDownload(Store.DownloadItem item) {
        if (item.uri != null && !item.uri.isEmpty()) {
            try {
                getContentResolver().delete(Uri.parse(item.uri), null, null);
            } catch (Exception ignored) {
            }
        } else if (item.path != null && !item.path.isEmpty()) {
            new File(item.path).delete();
        }
        store.removeDownload(item);
        showDownloadsOverlay();
        toast("已删除下载");
    }

    // ---------------------------------------------------------------------
    // Small helpers
    // ---------------------------------------------------------------------

    private EditText inputField(String hint, String value) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(value == null ? "" : value);
        input.setHint(hint);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.DIM);
        input.setTextSize(13);
        input.setBackground(Ui.bg(Ui.SURFACE2, this, 9, Ui.DIVIDER, 0.7f));
        input.setPadding(Ui.dp(this, 10), Ui.dp(this, 8),
                Ui.dp(this, 10), Ui.dp(this, 8));
        return input;
    }

    private Button smallButton(String text, boolean accent, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(11);
        button.setAllCaps(false);
        button.setTextColor(accent ? Ui.ON_ACCENT : Ui.TEXT);
        button.setBackground(accent
                ? Ui.rippleBg(this, Ui.ACCENT, 9, Ui.RIPPLE)
                : Ui.rippleBg(this, Ui.SURFACE2, 9, Ui.DIVIDER, 0.7f, Ui.RIPPLE));
        button.setPadding(0, 0, 0, 0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        Ui.click(button, action);
        return button;
    }

    private void addButton(LinearLayout row, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, MP, 1f);
        params.leftMargin = Ui.dp(this, 2);
        params.rightMargin = Ui.dp(this, 2);
        row.addView(button, params);
    }

    private void confirmDialog(String title, String message, Runnable onConfirm) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("确定", (d, w) -> onConfirm.run())
                .setNegativeButton("取消", null)
                .show();
    }

    private void toast(final String message) {
        if (message == null) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> toast(message));
            return;
        }
        if (toastView == null || toastHost == null) return;
        if (hideToast != null) {
            uiHandler.removeCallbacks(hideToast);
            hideToast = null;
        }
        toastView.animate().cancel();
        toastView.setText(message);
        toastView.setAlpha(0f);
        toastHost.setVisibility(View.VISIBLE);
        toastView.animate().alpha(1f).setDuration(120).start();
        hideToast = () -> toastView.animate()
                .alpha(0f)
                .setDuration(200)
                .withEndAction(() -> toastHost.setVisibility(View.GONE))
                .start();
        uiHandler.postDelayed(hideToast, 1800);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus == null) return;
        InputMethodManager manager =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) {
            manager.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private String formatTime(long time) {
        if (time <= 0) return "";
        return new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                .format(new Date(time));
    }

    private String escapeHtml(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private void setImmersive() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
    }

    // ---------------------------------------------------------------------
    // Lifecycle and back
    // ---------------------------------------------------------------------

    @Override
    public void onBackPressed() {
        if (overlayShown) {
            hideOverlay();
            return;
        }
        if (fullscreen) {
            setFullscreen(false);
            return;
        }
        if (current != null && current.canGoBack) {
            current.session.goBack();
            return;
        }
        if (tabs.size() > 1) {
            closeCurrentTab();
            return;
        }
        if (current != null && !isHome(current.url)) {
            loadHome();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        saveOpenTabs();
        if (current != null) {
            try {
                pauseMedia(current);
                current.session.setActive(false);
                current.session.setFocused(false);
                current.session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
            } catch (Exception ignored) {
            }
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        setImmersive();
        applyKeepScreenOn();
        // Calibration can change while this Activity is stopped; re-apply all safe-area padding.
        if (toolbar != null) ScreenInsets.applyChromePadding(toolbar);
        if (overlayHost != null) ScreenInsets.applyOverlayPadding(overlayHost);
        applyPageInsets();
        if (pendingUpdateApk != null && canRequestPackageInstallsNow()) {
            File apk = pendingUpdateApk;
            pendingUpdateApk = null;
            installUpdate(apk);
        } else if (pendingInstallUri != null && canRequestPackageInstallsNow()) {
            String uri = pendingInstallUri;
            pendingInstallUri = null;
            launchApkInstaller(Uri.parse(uri));
        }
        updateDownloadBar();
        if (current != null) {
            try {
                current.session.setActive(true);
                current.session.setFocused(true);
                current.session.setPriorityHint(GeckoSession.PRIORITY_HIGH);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            for (BrowserTab tab : tabs) {
                if (tab != current) {
                    pauseMedia(tab);
                    tab.session.setActive(false);
                    tab.session.setFocused(false);
                    tab.session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
                }
            }
        }
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            boolean closed = false;
            for (BrowserTab tab : new ArrayList<>(tabs)) {
                if (tabs.size() <= 2) break;
                if (tab != current) {
                    closeTabInternal(tab);
                    closed = true;
                }
            }
            if (closed) {
                updateUi();
                toast("内存不足，已关闭部分后台标签");
            }
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        boolean closed = false;
        for (BrowserTab tab : new ArrayList<>(tabs)) {
            if (tabs.size() <= 2) break;
            if (tab != current) {
                closeTabInternal(tab);
                closed = true;
            }
        }
        if (closed) updateUi();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) setImmersive();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        saveOpenTabs();
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        if (uiHandler != null) {
            if (hideToast != null) uiHandler.removeCallbacks(hideToast);
        }
        if (downloadManager != null) downloadManager.removeListener(downloadListener);
        if (geckoView != null) {
            try {
                geckoView.releaseSession();
            } catch (Exception ignored) {
            }
        }
        for (BrowserTab tab : new ArrayList<>(tabs)) {
            try {
                tab.session.setActive(false);
                tab.session.close();
            } catch (Exception ignored) {
            }
        }
        tabs.clear();
        current = null;
        super.onDestroy();
    }

    // ---------------------------------------------------------------------
    // Row list adapter
    // ---------------------------------------------------------------------

    private static final class MenuItem {
        final int icon;
        final String label;
        final Runnable action;

        MenuItem(int icon, String label, Runnable action) {
            this.icon = icon;
            this.label = label;
            this.action = action;
        }
    }

    private static final class Row {
        String title;
        String subtitle;
        String actionLabel;
        boolean highlight;
        boolean header;
        /** -1 hidden, -2 indeterminate, 0..100 determinate progress. */
        int progress = -1;
        Runnable onClick;
        Runnable onAction;
        Runnable onLongClick;

        static Row header(String title, String detail) {
            Row row = new Row();
            row.header = true;
            row.title = title;
            row.subtitle = detail;
            return row;
        }
    }

    private static final class Holder {
        final TextView title;
        final TextView subtitle;
        final TextView action;
        final ProgressBar progressBar;

        Holder(TextView title, TextView subtitle, TextView action, ProgressBar progressBar) {
            this.title = title;
            this.subtitle = subtitle;
            this.action = action;
            this.progressBar = progressBar;
        }
    }

    private final class RowAdapter extends BaseAdapter {

        private final List<Row> rows;

        RowAdapter(List<Row> rows) {
            this.rows = rows;
        }

        void setRows(List<Row> newRows) {
            rows.clear();
            rows.addAll(newRows);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position).header ? 0 : 1;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Row row = rows.get(position);
            if (row.header) {
                TextView header;
                if (convertView instanceof TextView) {
                    header = (TextView) convertView;
                } else {
                    header = Ui.text(MainActivity.this, "", 10, Ui.DIM);
                    header.setTypeface(Typeface.DEFAULT_BOLD);
                    header.setBackgroundColor(Ui.BG);
                    header.setPadding(Ui.dp(MainActivity.this, 8),
                            Ui.dp(MainActivity.this, 8),
                            Ui.dp(MainActivity.this, 8),
                            Ui.dp(MainActivity.this, 4));
                }
                String detail = row.subtitle == null || row.subtitle.isEmpty()
                        ? "" : "  " + row.subtitle;
                header.setText(row.title + detail);
                return header;
            }
            LinearLayout root;
            Holder holder;
            if (convertView == null) {
                root = new LinearLayout(MainActivity.this);
                root.setOrientation(LinearLayout.HORIZONTAL);
                root.setGravity(Gravity.CENTER_VERTICAL);
                root.setBackground(Ui.rippleBg(
                        MainActivity.this, Ui.SURFACE, 0, Ui.RIPPLE));
                root.setPadding(Ui.dp(MainActivity.this, 10), Ui.dp(MainActivity.this, 8),
                        Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8));

                LinearLayout textColumn = new LinearLayout(MainActivity.this);
                textColumn.setOrientation(LinearLayout.VERTICAL);
                textColumn.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));

                TextView title = Ui.text(MainActivity.this, "", 12, Ui.TEXT);
                title.setSingleLine(true);
                title.setEllipsize(TextUtils.TruncateAt.END);
                TextView subtitle = Ui.text(MainActivity.this, "", 9, Ui.DIM);
                subtitle.setSingleLine(true);
                subtitle.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(MP, WC);
                subtitleParams.topMargin = Ui.dp(MainActivity.this, 2);
                textColumn.addView(title);
                textColumn.addView(subtitle, subtitleParams);

                ProgressBar bar = new ProgressBar(MainActivity.this, null,
                        android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100);
                bar.setVisibility(View.GONE);
                if (bar.getProgressDrawable() != null) {
                    bar.getProgressDrawable().setColorFilter(
                            Ui.ACCENT, PorterDuff.Mode.SRC_IN);
                }
                LinearLayout.LayoutParams barParams =
                        new LinearLayout.LayoutParams(MP, Ui.dp(MainActivity.this, 4));
                barParams.topMargin = Ui.dp(MainActivity.this, 4);
                textColumn.addView(bar, barParams);
                root.addView(textColumn);

                TextView action = Ui.text(MainActivity.this, "", 11, Ui.ACCENT);
                action.setPadding(Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 4),
                        Ui.dp(MainActivity.this, 4), Ui.dp(MainActivity.this, 4));
                root.addView(action);

                holder = new Holder(title, subtitle, action, bar);
                root.setTag(holder);
                convertView = root;
            } else {
                holder = (Holder) convertView.getTag();
            }

            holder.title.setText(row.title);
            holder.title.setTextColor(row.highlight ? Ui.ACCENT : Ui.TEXT);
            holder.subtitle.setText(row.subtitle == null ? "" : row.subtitle);
            holder.subtitle.setVisibility(
                    row.subtitle == null || row.subtitle.isEmpty() ? View.GONE : View.VISIBLE);
            if (row.progress >= 0) {
                holder.progressBar.setVisibility(View.VISIBLE);
                holder.progressBar.setIndeterminate(false);
                holder.progressBar.setProgress(Math.min(100, row.progress));
            } else if (row.progress == -2) {
                holder.progressBar.setVisibility(View.VISIBLE);
                holder.progressBar.setIndeterminate(true);
            } else {
                holder.progressBar.setVisibility(View.GONE);
                holder.progressBar.setIndeterminate(false);
            }
            holder.action.setText(row.actionLabel == null ? "" : row.actionLabel);
            holder.action.setTextColor("删除".equals(row.actionLabel) ? Ui.DANGER : Ui.ACCENT);
            holder.action.setVisibility(row.actionLabel == null ? View.GONE : View.VISIBLE);
            holder.action.setContentDescription(row.actionLabel);
            convertView.setContentDescription(
                    row.title + (row.subtitle == null ? "" : " " + row.subtitle));

            convertView.setOnClickListener(v -> {
                Ui.haptic(v);
                if (row.onClick != null) row.onClick.run();
            });
            convertView.setOnLongClickListener(v -> {
                if (row.onLongClick != null) {
                    Ui.hapticLong(v);
                    row.onLongClick.run();
                    return true;
                }
                return false;
            });
            holder.action.setOnClickListener(v -> {
                Ui.haptic(v);
                if (row.onAction != null) row.onAction.run();
            });
            return convertView;
        }
    }
}
