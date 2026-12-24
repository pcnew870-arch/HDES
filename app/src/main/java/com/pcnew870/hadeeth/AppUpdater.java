package com.pcnew870.hadeeth;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class AppUpdater {
    private static final String TAG = "AppUpdater";
    private static final String RELEASES_URL =
            "https://api.github.com/repos/pcnew870-arch/HDES/releases/latest";

    interface Listener {
        void onUpdateAvailable(AppUpdate update);
        void onProgress(int percent);
        void onDownloadComplete(File apk);
        void onNoUpdate();
        void onFailed(Exception exception);
    }

    static final class AppUpdate {
        final String versionName;
        final String releaseUrl;
        final String assetUrl;
        final long assetSize;

        AppUpdate(String versionName, String releaseUrl, String assetUrl, long assetSize) {
            this.versionName = versionName;
            this.releaseUrl = releaseUrl;
            this.assetUrl = assetUrl;
            this.assetSize = assetSize;
        }
    }

    private final Context context;

    AppUpdater(Context context) {
        this.context = context.getApplicationContext();
    }

    void check(Listener listener) {
        HttpURLConnection connection = null;
        try {
            connection = openConnection(RELEASES_URL);
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new java.io.IOException("GitHub Releases returned HTTP " + code);
            }
            JSONObject release = new JSONObject(readAll(connection.getInputStream()));
            String tag = release.optString("tag_name", "").trim();
            String versionName = tag.replaceFirst("^v", "");
            if (!isNewerVersion(versionName,
                    context.getPackageManager()
                            .getPackageInfo(context.getPackageName(), 0)
                            .versionName)) {
                listener.onNoUpdate();
                return;
            }

            JSONArray assets = release.optJSONArray("assets");
            if (assets == null) {
                listener.onFailed(new java.io.IOException("Release APK asset is missing."));
                return;
            }
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) {
                    continue;
                }
                String name = asset.optString("name", "");
                String downloadUrl = asset.optString("browser_download_url", "");
                if (name.toLowerCase().endsWith(".apk") && !downloadUrl.isEmpty()) {
                    listener.onUpdateAvailable(new AppUpdate(
                            versionName,
                            release.optString("html_url", ""),
                            downloadUrl,
                            asset.optLong("size", 0)));
                    return;
                }
            }
            listener.onFailed(new java.io.IOException("Release APK asset is missing."));
        } catch (Exception exception) {
            Log.e(TAG, "Could not check for a full application update.", exception);
            listener.onFailed(exception);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    void download(AppUpdate update, Listener listener) {
        HttpURLConnection connection = null;
        try {
            connection = openConnection(update.assetUrl);
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new java.io.IOException("APK download returned HTTP " + code);
            }
            long length = connection.getContentLengthLong();
            File directory = new File(context.getCacheDir(), "app-updates");
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new java.io.IOException("Could not create the update directory.");
            }
            File apk = new File(directory, "hadeeth-" + update.versionName + ".apk");
            if (apk.exists() && !apk.delete()) {
                throw new java.io.IOException("Could not replace the previous update APK.");
            }

            long downloaded = 0;
            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(apk)) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                int lastPercent = -1;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    downloaded += count;
                    long total = length > 0 ? length : update.assetSize;
                    int percent = total > 0
                            ? (int) Math.min(100, downloaded * 100L / total)
                            : 0;
                    if (percent != lastPercent) {
                        listener.onProgress(percent);
                        lastPercent = percent;
                    }
                }
                output.flush();
            }
            if (apk.length() <= 0) {
                throw new java.io.IOException("The downloaded APK is empty.");
            }
            listener.onDownloadComplete(apk);
        } catch (Exception exception) {
            Log.e(TAG, "Could not download the full application update.", exception);
            listener.onFailed(exception);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static HttpURLConnection openConnection(String url) throws Exception {
        HttpURLConnection connection =
                (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(20_000);
        connection.setReadTimeout(60_000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "HadeethAndroid");
        return connection;
    }

    private static String readAll(InputStream stream) throws Exception {
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                result.append(line);
            }
        }
        return result.toString();
    }

    private static boolean isNewerVersion(String candidate, String installed) {
        int[] candidateParts = parseVersion(candidate);
        int[] installedParts = parseVersion(installed);
        int length = Math.max(candidateParts.length, installedParts.length);
        for (int i = 0; i < length; i++) {
            int candidatePart = i < candidateParts.length ? candidateParts[i] : 0;
            int installedPart = i < installedParts.length ? installedParts[i] : 0;
            if (candidatePart != installedPart) {
                return candidatePart > installedPart;
            }
        }
        return false;
    }

    private static int[] parseVersion(String version) {
        String[] segments = version.split("[^0-9]+");
        int count = 0;
        for (String segment : segments) {
            if (!segment.isEmpty()) {
                count++;
            }
        }
        int[] result = new int[count];
        int index = 0;
        for (String segment : segments) {
            if (!segment.isEmpty()) {
                result[index++] = Integer.parseInt(segment);
            }
        }
        return result;
    }
}
