package com.pcnew870.hadeeth;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.util.Log;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceResponse;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final String SITE_URL = "https://pcnew870-arch.github.io/HDES/";
    private static final String SITE_HOST = "pcnew870-arch.github.io";
    private static final int GREEN = Color.rgb(46, 125, 50);
    private static final int UPDATE_BLUE = Color.rgb(33, 150, 243);
    private static final long SYNC_INTERVAL_MS = TimeUnit.MINUTES.toMillis(30);

    private final Handler syncHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService syncExecutor = Executors.newSingleThreadExecutor();
    private SiteSynchronizer siteSynchronizer;
    private FrameLayout root;
    private WebView webView;
    private ProgressBar progressBar;
    private View errorPanel;
    private View initialDownloadPanel;
    private TextView initialDownloadStatus;
    private ProgressBar initialDownloadProgress;
    private AlertDialog updateDialog;
    private AlertDialog downloadDialog;
    private TextView updateDownloadStatus;
    private ProgressBar updateDownloadProgress;
    private SiteSynchronizer.SiteVersion pendingSiteVersion;
    private String promptedCommit;
    private int pendingChangeCount;
    private boolean syncRunning;
    private long lastSyncStartedAt;

    private final Runnable periodicSync = new Runnable() {
        @Override
        public void run() {
            startSync(false);
            syncHandler.postDelayed(this, SYNC_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        siteSynchronizer = new SiteSynchronizer(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(GREEN);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars =
                        insets.getInsets(WindowInsets.Type.systemBars());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }

        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(240, 232, 216));
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        webView.addJavascriptInterface(
                new NativeNotifications(this), "AndroidNotifications");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ServiceWorkerController.getInstance().setServiceWorkerClient(
                    new ServiceWorkerClient() {
                        @Override
                        public WebResourceResponse shouldInterceptRequest(
                                WebResourceRequest request) {
                            if (!"GET".equalsIgnoreCase(request.getMethod())) {
                                return null;
                            }
                            return siteSynchronizer.intercept(request.getUrl());
                        }
                    });
        }

        progressBar = new ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(
                android.content.res.ColorStateList.valueOf(GREEN));
        progressBar.setBackground(new ColorDrawable(Color.WHITE));
        progressBar.setVisibility(View.GONE);

        FrameLayout.LayoutParams webParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(webView, webParams);

        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP);
        root.addView(progressBar, progressParams);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                progressBar.setVisibility(
                        newProgress == 100 ? View.GONE : View.VISIBLE);
            }

        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if ("https".equalsIgnoreCase(uri.getScheme())
                        && SITE_HOST.equalsIgnoreCase(uri.getHost())) {
                    return false;
                }

                if ("mailto".equalsIgnoreCase(uri.getScheme())) {
                    try {
                        startActivity(new Intent(Intent.ACTION_SENDTO, uri));
                    } catch (ActivityNotFoundException exception) {
                        Log.e("MainActivity", "No email app can handle the suggestion.", exception);
                        Toast.makeText(
                                MainActivity.this,
                                R.string.suggestion_email_unavailable,
                                Toast.LENGTH_LONG).show();
                    }
                    return true;
                }

                if ("http".equalsIgnoreCase(uri.getScheme())
                        || "https".equalsIgnoreCase(uri.getScheme())) {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                }
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                if (!"GET".equalsIgnoreCase(request.getMethod())) {
                    return null;
                }
                return siteSynchronizer.intercept(request.getUrl());
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                hideError();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                syncNativeReminders(url);
                maybeShowUpdatePrompt();
            }

            @Override
            public void onReceivedError(
                    WebView view,
                    WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) {
                    showError();
                }
            }
        });

        setContentView(root);
        if (siteSynchronizer.hasCachedSite()) {
            webView.loadUrl(SITE_URL);
        } else {
            showInitialDownloadScreen();
            startSync(true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.evaluateJavascript(
                    "window.dispatchEvent(new Event('native-notification-permission-change'));",
                    null);
            if ("granted".equals(NativeNotifications.getNotificationStatus(this))) {
                ReminderScheduler.scheduleSavedReminders(this);
            }
        }
        if (siteSynchronizer.hasCachedSite()) {
            startSync(false);
        } else if (!syncRunning) {
            showInitialDownloadScreen();
            startSync(true);
        }
        syncHandler.removeCallbacks(periodicSync);
        syncHandler.postDelayed(periodicSync, SYNC_INTERVAL_MS);
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NativeNotifications.NOTIFICATION_PERMISSION_REQUEST) {
            if (grantResults.length > 0
                    && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                NativeNotifications.openExactAlarmSettings(this);
                ReminderScheduler.scheduleSavedReminders(this);
            }
            if (webView != null) {
                webView.evaluateJavascript(
                        "window.dispatchEvent(new Event('native-notification-permission-change'));",
                        null);
            }
        }
    }

    @Override
    protected void onPause() {
        syncHandler.removeCallbacks(periodicSync);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        syncHandler.removeCallbacksAndMessages(null);
        syncExecutor.shutdownNow();
        if (updateDialog != null) {
            updateDialog.dismiss();
        }
        dismissUpdateDownloadDialog();
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    private void showError() {
        if (errorPanel != null) {
            return;
        }

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(dp(24), dp(24), dp(24), dp(24));
        panel.setBackgroundColor(Color.rgb(240, 232, 216));

        TextView message = new TextView(this);
        message.setText(R.string.load_error);
        message.setTextColor(Color.rgb(27, 58, 31));
        message.setTextSize(18);
        message.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        message.setGravity(Gravity.CENTER);
        panel.addView(message, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        Button retry = new Button(this);
        retry.setText(R.string.retry);
        retry.setOnClickListener(view -> {
            hideError();
            if (siteSynchronizer.hasCachedSite()) {
                webView.reload();
                startSync(true);
            } else {
                showInitialDownloadScreen();
                startSync(true);
            }
        });
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonParams.gravity = Gravity.CENTER;
        buttonParams.topMargin = dp(16);
        panel.addView(retry, buttonParams);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(panel, params);
        errorPanel = panel;
    }

    private void hideError() {
        if (errorPanel != null) {
            root.removeView(errorPanel);
            errorPanel = null;
        }
    }

    private void startSync(boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (syncRunning
                || (!force
                && lastSyncStartedAt != 0
                && now - lastSyncStartedAt < SYNC_INTERVAL_MS)) {
            return;
        }

        syncRunning = true;
        lastSyncStartedAt = now;
        if (!siteSynchronizer.hasCachedSite()) {
            showInitialDownloadScreen();
            downloadInitialSite();
            return;
        }

        syncExecutor.execute(() -> {
            try {
                SiteSynchronizer.SiteVersion latest =
                        siteSynchronizer.fetchLatestSiteVersion();
                SiteSynchronizer.CheckResult result =
                        siteSynchronizer.checkForUpdates(latest);
                runOnUiThread(() -> onSiteChecked(result));
            } catch (java.io.IOException | org.json.JSONException exception) {
                Log.e("MainActivity", "Could not check for website updates.", exception);
                runOnUiThread(this::onSiteCheckFailed);
            }
        });
    }

    private void downloadInitialSite() {
        syncExecutor.execute(() -> {
            try {
                SiteSynchronizer.SiteVersion latest =
                        siteSynchronizer.fetchLatestSiteVersion();
                siteSynchronizer.downloadInitialSite(latest, (completed, total, path) ->
                        runOnUiThread(() -> updateInitialDownloadProgress(completed, total)));
                runOnUiThread(() -> {
                    syncRunning = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    hideInitialDownloadScreen();
                    webView.loadUrl(SITE_URL);
                    Toast.makeText(this, R.string.initial_download_complete, Toast.LENGTH_SHORT)
                            .show();
                });
            } catch (java.io.IOException | org.json.JSONException exception) {
                Log.e("MainActivity", "Could not download the website for first use.", exception);
                runOnUiThread(this::onInitialDownloadFailed);
            }
        });
    }

    private void onSiteChecked(SiteSynchronizer.CheckResult result) {
        syncRunning = false;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (!result.hasUpdates) {
            pendingSiteVersion = null;
            pendingChangeCount = 0;
            return;
        }

        pendingSiteVersion = result.version;
        pendingChangeCount = result.changeCount;
        maybeShowUpdatePrompt();
    }

    private void onSiteCheckFailed() {
        syncRunning = false;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        int message = siteSynchronizer.hasCachedSite()
                ? R.string.sync_failed_with_cache
                : R.string.sync_failed_without_cache;
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        if (!siteSynchronizer.hasCachedSite()) {
            showInitialDownloadError();
        }
    }

    private void onInitialDownloadFailed() {
        syncRunning = false;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (siteSynchronizer.hasCachedSite()) {
            hideInitialDownloadScreen();
            webView.loadUrl(SITE_URL);
            Toast.makeText(this, R.string.update_failed, Toast.LENGTH_LONG).show();
        } else {
            showInitialDownloadError();
        }
    }

    private void maybeShowUpdatePrompt() {
        if (pendingSiteVersion == null
                || updateDialog != null
                || syncRunning
                || !isHomePage()) {
            return;
        }
        if (pendingSiteVersion.commit.equals(promptedCommit)) {
            return;
        }

        SiteSynchronizer.SiteVersion version = pendingSiteVersion;
        promptedCommit = version.commit;
        updateDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.update_available_title)
                .setMessage(R.string.update_available_message)
                .setPositiveButton(R.string.update_now, (dialog, which) ->
                        startUpdateDownload(version))
                .setNegativeButton(R.string.update_later, (dialog, which) -> { })
                .create();
        updateDialog.setOnDismissListener(dialog -> updateDialog = null);
        updateDialog.show();
        updateDialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(UPDATE_BLUE);
    }

    private boolean isHomePage() {
        if (webView == null || webView.getUrl() == null) {
            return false;
        }
        Uri uri = Uri.parse(webView.getUrl());
        String path = uri.getPath();
        return "pcnew870-arch.github.io".equalsIgnoreCase(uri.getHost())
                && ("/HDES".equals(path)
                || "/HDES/".equals(path)
                || "/HDES/index.html".equals(path));
    }

    private void startUpdateDownload(SiteSynchronizer.SiteVersion version) {
        if (syncRunning) {
            return;
        }
        syncRunning = true;
        showUpdateDownloadDialog(pendingChangeCount);
        syncExecutor.execute(() -> {
            try {
                siteSynchronizer.downloadChangedFiles(version, (completed, total, path) ->
                        runOnUiThread(() -> updateDownloadProgress(completed, total)));
                runOnUiThread(() -> {
                    syncRunning = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pendingSiteVersion = null;
                    pendingChangeCount = 0;
                    promptedCommit = null;
                    dismissUpdateDownloadDialog();
                    Toast.makeText(this, R.string.sync_updated, Toast.LENGTH_SHORT).show();
                    reloadUpdatedSite();
                });
            } catch (java.io.IOException exception) {
                Log.e("MainActivity", "Could not download the website update.", exception);
                runOnUiThread(() -> {
                    syncRunning = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    promptedCommit = null;
                    dismissUpdateDownloadDialog();
                    Toast.makeText(this, R.string.update_failed, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showInitialDownloadScreen() {
        if (initialDownloadPanel != null) {
            return;
        }

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(dp(32), dp(32), dp(32), dp(32));
        panel.setBackgroundColor(Color.rgb(240, 232, 216));

        TextView title = new TextView(this);
        title.setText(R.string.initial_download_title);
        title.setTextColor(Color.rgb(27, 58, 31));
        title.setTextSize(23);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, matchWidth());

        TextView message = new TextView(this);
        message.setText(R.string.initial_download_message);
        message.setTextColor(Color.rgb(61, 61, 61));
        message.setTextSize(17);
        message.setGravity(Gravity.CENTER);
        message.setPadding(0, dp(12), 0, dp(24));
        panel.addView(message, matchWidth());

        initialDownloadProgress = new ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        initialDownloadProgress.setMax(100);
        initialDownloadProgress.setIndeterminate(true);
        initialDownloadProgress.setProgressTintList(
                android.content.res.ColorStateList.valueOf(GREEN));
        panel.addView(initialDownloadProgress, matchWidth());

        initialDownloadStatus = new TextView(this);
        initialDownloadStatus.setText(R.string.initial_download_waiting);
        initialDownloadStatus.setTextColor(Color.rgb(27, 58, 31));
        initialDownloadStatus.setTextSize(15);
        initialDownloadStatus.setGravity(Gravity.CENTER);
        initialDownloadStatus.setPadding(0, dp(12), 0, 0);
        panel.addView(initialDownloadStatus, matchWidth());

        attachInitialDownloadPanel(panel);
    }

    private void updateInitialDownloadProgress(int completed, int total) {
        if (initialDownloadPanel == null || initialDownloadStatus == null) {
            return;
        }
        int percent = progressPercent(completed, total);
        initialDownloadProgress.setIndeterminate(false);
        initialDownloadProgress.setMax(100);
        initialDownloadProgress.setProgress(percent);
        initialDownloadStatus.setText(
                getString(R.string.initial_download_progress, percent));
    }

    private void showInitialDownloadError() {
        if (initialDownloadPanel != null) {
            root.removeView(initialDownloadPanel);
            initialDownloadPanel = null;
        }
        initialDownloadStatus = null;
        initialDownloadProgress = null;

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(dp(32), dp(32), dp(32), dp(32));
        panel.setBackgroundColor(Color.rgb(240, 232, 216));

        TextView message = new TextView(this);
        message.setText(R.string.initial_download_failed);
        message.setTextColor(Color.rgb(27, 58, 31));
        message.setTextSize(18);
        message.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        message.setGravity(Gravity.CENTER);
        panel.addView(message, matchWidth());

        Button retry = new Button(this);
        retry.setText(R.string.retry);
        retry.setOnClickListener(view -> {
            hideInitialDownloadScreen();
            showInitialDownloadScreen();
            startSync(true);
        });
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonParams.gravity = Gravity.CENTER;
        buttonParams.topMargin = dp(16);
        panel.addView(retry, buttonParams);
        attachInitialDownloadPanel(panel);
    }

    private void attachInitialDownloadPanel(View panel) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(panel, params);
        initialDownloadPanel = panel;
    }

    private void hideInitialDownloadScreen() {
        if (initialDownloadPanel != null) {
            root.removeView(initialDownloadPanel);
            initialDownloadPanel = null;
        }
        initialDownloadStatus = null;
        initialDownloadProgress = null;
    }

    private void showUpdateDownloadDialog(int total) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(8), dp(24), dp(16));

        updateDownloadProgress = new ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        updateDownloadProgress.setIndeterminate(false);
        updateDownloadProgress.setMax(100);
        updateDownloadProgress.setProgressTintList(
                android.content.res.ColorStateList.valueOf(UPDATE_BLUE));
        updateDownloadProgress.setProgress(0);
        content.addView(updateDownloadProgress, matchWidth());

        updateDownloadStatus = new TextView(this);
        updateDownloadStatus.setText(getString(
                R.string.update_downloading_progress, 0));
        updateDownloadStatus.setTextSize(16);
        updateDownloadStatus.setPadding(0, dp(12), 0, 0);
        content.addView(updateDownloadStatus, matchWidth());

        downloadDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.update_downloading_title)
                .setView(content)
                .create();
        downloadDialog.setCancelable(false);
        downloadDialog.show();
    }

    private void updateDownloadProgress(int completed, int total) {
        if (updateDownloadDialogUnavailable()) {
            return;
        }
        int percent = progressPercent(completed, total);
        updateDownloadProgress.setIndeterminate(false);
        updateDownloadProgress.setMax(100);
        updateDownloadProgress.setProgress(percent);
        updateDownloadStatus.setText(getString(
                R.string.update_downloading_progress, percent));
    }

    private int progressPercent(int completed, int total) {
        if (total <= 0) {
            return 100;
        }
        return Math.max(0, Math.min(100, Math.round(completed * 100f / total)));
    }

    private boolean updateDownloadDialogUnavailable() {
        return downloadDialog == null
                || updateDownloadProgress == null
                || updateDownloadStatus == null;
    }

    private void dismissUpdateDownloadDialog() {
        if (downloadDialog != null) {
            downloadDialog.dismiss();
            downloadDialog = null;
        }
        updateDownloadProgress = null;
        updateDownloadStatus = null;
    }

    private LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void reloadUpdatedSite() {
        webView.reload();
    }

    private void syncNativeReminders(String url) {
        Uri page = Uri.parse(url);
        String path = page.getPath();
        if (!SITE_HOST.equalsIgnoreCase(page.getHost())
                || path == null
                || !path.endsWith("/settings.html")) {
            return;
        }

        webView.evaluateJavascript(
                "(function(){"
                        + "try{"
                        + "var api=window.AndroidNotifications;"
                        + "var saved=localStorage.getItem('app_reminders');"
                        + "if(api&&saved!==null&&api.saveReminders(saved)!=='saved'){"
                        + "console.error('تعذر حفظ التذكيرات في Android.');"
                        + "}"
                        + "}catch(error){console.error('تعذر مزامنة تذكيرات Android:',error);}"
                        + "})()",
                null);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
