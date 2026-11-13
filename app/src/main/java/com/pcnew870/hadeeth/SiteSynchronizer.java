package com.pcnew870.hadeeth;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;
import android.webkit.WebResourceResponse;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class SiteSynchronizer {
    private static final String TAG = "SiteSynchronizer";
    private static final String REPOSITORY =
            "https://api.github.com/repos/pcnew870-arch/HDES";
    private static final String SITE_HOST = "pcnew870-arch.github.io";
    private static final String SITE_PATH = "/HDES";
    private static final String PREFERENCES = "site_sync";
    private static final String CONTENT_FINGERPRINT = "content_fingerprint";
    private static final String SITE_FILES = "site_files";
    private static final int CONNECT_TIMEOUT_MS = 20_000;
    private static final int API_READ_TIMEOUT_MS = 30_000;
    private static final int ARCHIVE_READ_TIMEOUT_MS = 90_000;
    private static final int BUFFER_SIZE = 16 * 1024;
    private static final int MAX_FILE_COUNT = 2_000;
    private static final long MAX_ARCHIVE_BYTES = 64L * 1024 * 1024;
    private static final long MAX_SITE_BYTES = 128L * 1024 * 1024;

    private final File siteDirectory;
    private final File stagingDirectory;
    private final File previousDirectory;
    private final SharedPreferences preferences;

    SiteSynchronizer(Context context) {
        Context appContext = context.getApplicationContext();
        File storage = appContext.getFilesDir();
        siteDirectory = new File(storage, "site-mirror");
        stagingDirectory = new File(storage, "site-mirror-staging");
        previousDirectory = new File(storage, "site-mirror-previous");
        preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        restoreInterruptedInstall();
    }

    boolean hasCachedSite() {
        return new File(siteDirectory, "index.html").isFile();
    }

    SiteVersion fetchLatestSiteVersion() throws IOException, JSONException {
        HttpURLConnection connection = openConnection(
                new URL(REPOSITORY + "/commits/main"), API_READ_TIMEOUT_MS);
        String commit;
        String tree;
        try {
            requireSuccessfulResponse(connection);
            JSONObject response = new JSONObject(readUtf8(connection.getInputStream(), 1024 * 1024));
            commit = response.getString("sha");
            tree = response.getJSONObject("commit").getJSONObject("tree").getString("sha");
            if (!commit.matches("[0-9a-fA-F]{40,64}")
                    || !tree.matches("[0-9a-fA-F]{40,64}")) {
                throw new IOException("GitHub returned an invalid commit identifier.");
            }
        } finally {
            connection.disconnect();
        }

        return new SiteVersion(commit, fetchSiteFiles(tree));
    }

    CheckResult checkForUpdates(SiteVersion latest) throws IOException {
        if (!hasCachedSite()) {
            return new CheckResult(true, latest.files.size(), latest);
        }

        Map<String, String> installedFiles = readInstalledFiles();
        ArrayList<String> changedFiles = new ArrayList<>();
        ArrayList<String> removedFiles = new ArrayList<>();

        for (Map.Entry<String, FileInfo> entry : latest.files.entrySet()) {
            String installedSha = installedFiles.get(entry.getKey());
            File installedFile = new File(siteDirectory, entry.getKey());
            if (!entry.getValue().sha.equals(installedSha) || !installedFile.isFile()) {
                changedFiles.add(entry.getKey());
            }
        }
        for (String path : installedFiles.keySet()) {
            if (!latest.files.containsKey(path)) {
                removedFiles.add(path);
            }
        }

        boolean hasUpdates = !changedFiles.isEmpty() || !removedFiles.isEmpty();
        if (!hasUpdates) {
            saveInstalledVersion(latest);
        }

        return new CheckResult(hasUpdates, changedFiles.size() + removedFiles.size(), latest);
    }

    Result downloadInitialSite(
            SiteVersion version, ProgressListener progressListener) throws IOException {
        prepareStagingDirectory();

        HttpURLConnection connection = openConnection(
                new URL(REPOSITORY + "/zipball/" + version.commit), ARCHIVE_READ_TIMEOUT_MS);
        try {
            requireSuccessfulResponse(connection);
            InputStream responseStream = new LimitedInputStream(
                    connection.getInputStream(), MAX_ARCHIVE_BYTES);
            extractWebsite(responseStream, stagingDirectory, version, progressListener);
        } catch (IOException exception) {
            if (!deleteRecursively(stagingDirectory)) {
                exception.addSuppressed(
                        new IOException("Could not remove the incomplete website download."));
            }
            throw exception;
        } finally {
            connection.disconnect();
        }

        if (!new File(stagingDirectory, "index.html").isFile()) {
            if (!deleteRecursively(stagingDirectory)) {
                Log.e(TAG, "Could not remove a website download without index.html.");
            }
            throw new IOException("The downloaded website does not contain index.html.");
        }

        installSiteVersion(version);
        return Result.updated(version.files.size());
    }

    Result downloadChangedFiles(
            SiteVersion version, ProgressListener progressListener) throws IOException {
        prepareStagingDirectory();
        copyDirectory(siteDirectory, stagingDirectory);

        Map<String, String> installedFiles = readInstalledFiles();
        ArrayList<String> changedFiles = new ArrayList<>();
        ArrayList<String> removedFiles = new ArrayList<>();
        for (Map.Entry<String, FileInfo> entry : version.files.entrySet()) {
            File installedFile = new File(siteDirectory, entry.getKey());
            if (!entry.getValue().sha.equals(installedFiles.get(entry.getKey()))
                    || !installedFile.isFile()) {
                changedFiles.add(entry.getKey());
            }
        }
        for (String path : installedFiles.keySet()) {
            if (!version.files.containsKey(path)) {
                removedFiles.add(path);
            }
        }

        int completed = 0;
        int total = changedFiles.size() + removedFiles.size();
        for (String path : removedFiles) {
            deleteStagedFile(path);
            progressListener.onProgress(++completed, total, path);
        }
        for (String path : changedFiles) {
            FileInfo file = version.files.get(path);
            downloadFile(version.commit, path, file, stagingDirectory);
            progressListener.onProgress(++completed, total, path);
        }

        if (!new File(stagingDirectory, "index.html").isFile()) {
            throw new IOException("The updated website does not contain index.html.");
        }

        installSiteVersion(version);
        return Result.updated(total);
    }

    WebResourceResponse intercept(Uri uri) {
        if (uri != null && isAvatarRequest(uri)) {
            return createAvatarResponse(uri);
        }
        if (uri == null
                || !"https".equalsIgnoreCase(uri.getScheme())
                || !SITE_HOST.equalsIgnoreCase(uri.getHost())) {
            return null;
        }

        String path = uri.getPath();
        if (path == null || !(path.equals(SITE_PATH) || path.startsWith(SITE_PATH + "/"))) {
            return null;
        }

        String relativePath = path.equals(SITE_PATH)
                ? "index.html"
                : path.substring(SITE_PATH.length() + 1);
        if (relativePath.isEmpty() || relativePath.endsWith("/")) {
            relativePath += "index.html";
        }
        if (!isSafeRelativePath(relativePath)) {
            return null;
        }

        try {
            File cachedFile = new File(siteDirectory, relativePath).getCanonicalFile();
            String siteRoot = siteDirectory.getCanonicalPath() + File.separator;
            if (!cachedFile.getPath().startsWith(siteRoot) || !cachedFile.isFile()) {
                return null;
            }

            String mimeType = getMimeType(cachedFile.getName());
            Map<String, String> headers = new HashMap<>();
            headers.put("Cache-Control", "no-store");
            headers.put("X-Content-Type-Options", "nosniff");
            String encoding = isTextContent(mimeType) ? "UTF-8" : null;
            return new WebResourceResponse(
                    mimeType,
                    encoding,
                    200,
                    "OK",
                    headers,
                    new FileInputStream(cachedFile));
        } catch (IOException exception) {
            Log.e(TAG, "Failed to read a saved website file.", exception);
            return null;
        }
    }

    private Map<String, FileInfo> fetchSiteFiles(String tree) throws IOException, JSONException {
        HttpURLConnection connection = openConnection(
                new URL(REPOSITORY + "/git/trees/" + tree + "?recursive=1"),
                API_READ_TIMEOUT_MS);
        try {
            requireSuccessfulResponse(connection);
            JSONObject response = new JSONObject(readUtf8(connection.getInputStream(), 8 * 1024 * 1024));
            if (response.getBoolean("truncated")) {
                throw new IOException("GitHub returned an incomplete website file list.");
            }

            JSONArray entries = response.getJSONArray("tree");
            Map<String, FileInfo> siteFiles = new TreeMap<>();
            long totalSize = 0;
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.getJSONObject(i);
                String path = entry.getString("path");
                if ("blob".equals(entry.getString("type"))
                        && isSafeRelativePath(path)
                        && isWebsiteFile(path)) {
                    long size = entry.getLong("size");
                    if (size < 0 || size > MAX_SITE_BYTES) {
                        throw new IOException("The website contains an invalid file size.");
                    }
                    totalSize += size;
                    if (totalSize > MAX_SITE_BYTES) {
                        throw new IOException("The website exceeds the storage limit.");
                    }
                    siteFiles.put(path, new FileInfo(entry.getString("sha"), size));
                }
            }

            if (siteFiles.size() > MAX_FILE_COUNT) {
                throw new IOException("The website contains too many files to download.");
            }
            return siteFiles;
        } finally {
            connection.disconnect();
        }
    }

    private void prepareStagingDirectory() throws IOException {
        if (!deleteRecursively(stagingDirectory)) {
            throw new IOException("Could not clear an incomplete website download.");
        }
        if (!stagingDirectory.mkdirs() && !stagingDirectory.isDirectory()) {
            throw new IOException("Could not create the website download directory.");
        }
    }

    private void cleanupPreviousSite() {
        if (!deleteRecursively(previousDirectory)) {
            Log.e(TAG, "The old website backup could not be removed.");
        }
    }

    private void installSiteVersion(SiteVersion version) throws IOException {
        replaceSavedSite();
        try {
            saveInstalledVersion(version);
        } catch (IOException exception) {
            if (!deleteRecursively(siteDirectory)) {
                exception.addSuppressed(
                        new IOException("Could not remove the incomplete website update."));
            } else if (previousDirectory.exists()
                    && !previousDirectory.renameTo(siteDirectory)) {
                exception.addSuppressed(
                        new IOException("Could not restore the previous website copy."));
            }
            throw exception;
        }
        cleanupPreviousSite();
    }

    private void extractWebsite(
            InputStream archive,
            File destination,
            SiteVersion version,
            ProgressListener progressListener) throws IOException {
        int fileCount = 0;
        long totalBytes = 0;
        byte[] buffer = new byte[BUFFER_SIZE];
        Set<String> extractedFiles = new java.util.HashSet<>();

        try (ZipInputStream zip = new ZipInputStream(archive)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String path = getRepositoryPath(entry.getName());
                if (!entry.isDirectory() && path != null && version.files.containsKey(path)) {
                    if (++fileCount > MAX_FILE_COUNT) {
                        throw new IOException("The website contains too many files to download.");
                    }
                    FileInfo expectedFile = version.files.get(path);
                    if (entry.getSize() >= 0 && entry.getSize() != expectedFile.size) {
                        throw new IOException("The website archive contains a changed file: " + path);
                    }

                    File output = new File(destination, path).getCanonicalFile();
                    String root = destination.getCanonicalPath() + File.separator;
                    if (!output.getPath().startsWith(root)) {
                        throw new IOException("The website archive contains an unsafe file path.");
                    }
                    File parent = output.getParentFile();
                    if (parent == null) {
                        throw new IOException("The website archive contains an invalid file path.");
                    }
                    if (!parent.isDirectory() && !parent.mkdirs()) {
                        throw new IOException("Could not create a website asset directory.");
                    }

                    try (FileOutputStream fileOutput = new FileOutputStream(output)) {
                        int count;
                        while ((count = zip.read(buffer)) != -1) {
                            totalBytes += count;
                            if (totalBytes > MAX_SITE_BYTES) {
                                throw new IOException("The website download exceeds the storage limit.");
                            }
                            fileOutput.write(buffer, 0, count);
                        }
                    }
                    if (output.length() != expectedFile.size) {
                        throw new IOException("A downloaded website file is incomplete: " + path);
                    }
                    extractedFiles.add(path);
                    progressListener.onProgress(fileCount, version.files.size(), path);
                }
                zip.closeEntry();
            }
        }

        if (extractedFiles.size() != version.files.size()) {
            throw new IOException("The website archive is missing one or more files.");
        }
    }

    private void copyDirectory(File source, File destination) throws IOException {
        File[] children = source.listFiles();
        if (children == null) {
            throw new IOException("Could not read the saved website files.");
        }
        for (File child : children) {
            File target = new File(destination, child.getName());
            if (child.isDirectory()) {
                if (!target.mkdirs() && !target.isDirectory()) {
                    throw new IOException("Could not copy a saved website directory.");
                }
                copyDirectory(child, target);
            } else {
                copyFile(child, target);
            }
        }
    }

    private void copyFile(File source, File destination) throws IOException {
        File parent = destination.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) {
            throw new IOException("Could not create a website asset directory.");
        }
        try (InputStream input = new FileInputStream(source);
             FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        }
    }

    private void downloadFile(
            String commit, String path, FileInfo file, File destination) throws IOException {
        Uri.Builder uri = new Uri.Builder()
                .scheme("https")
                .authority("raw.githubusercontent.com")
                .appendPath("pcnew870-arch")
                .appendPath("HDES")
                .appendPath(commit);
        for (String segment : path.split("/")) {
            uri.appendPath(segment);
        }

        File output = resolveWebsiteFile(destination, path);
        HttpURLConnection connection = openConnection(
                new URL(uri.build().toString()), API_READ_TIMEOUT_MS);
        try {
            requireSuccessfulResponse(connection);
            MessageDigest digest = getDigest("SHA-1");
            digest.update(("blob " + file.size + "\0").getBytes(StandardCharsets.UTF_8));

            long downloadedBytes = 0;
            try (InputStream input = connection.getInputStream();
                 FileOutputStream outputStream = new FileOutputStream(output)) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    downloadedBytes += count;
                    if (downloadedBytes > file.size) {
                        throw new IOException("A downloaded website file is larger than expected.");
                    }
                    digest.update(buffer, 0, count);
                    outputStream.write(buffer, 0, count);
                }
            }
            if (downloadedBytes != file.size
                    || !file.sha.equalsIgnoreCase(toHexString(digest.digest()))) {
                throw new IOException("A downloaded website file failed its integrity check.");
            }
        } catch (IOException exception) {
            if (output.exists() && !output.delete()) {
                exception.addSuppressed(new IOException("Could not remove an incomplete file."));
            }
            throw exception;
        } finally {
            connection.disconnect();
        }
    }

    private File resolveWebsiteFile(File root, String path) throws IOException {
        if (!isSafeRelativePath(path)) {
            throw new IOException("The website contains an unsafe file path.");
        }
        File output = new File(root, path).getCanonicalFile();
        String rootPath = root.getCanonicalPath() + File.separator;
        if (!output.getPath().startsWith(rootPath)) {
            throw new IOException("The website contains an unsafe file path.");
        }
        File parent = output.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) {
            throw new IOException("Could not create a website asset directory.");
        }
        return output;
    }

    private void deleteStagedFile(String path) throws IOException {
        File removedFile = resolveWebsiteFile(stagingDirectory, path);
        if (removedFile.exists() && !removedFile.delete()) {
            throw new IOException("Could not remove a deleted website file.");
        }

        File parent = removedFile.getParentFile();
        String root = stagingDirectory.getCanonicalPath();
        while (parent != null
                && !parent.getCanonicalPath().equals(root)
                && parent.isDirectory()) {
            String[] children = parent.list();
            if (children == null) {
                throw new IOException("Could not inspect a website asset directory.");
            }
            if (children.length != 0 || !parent.delete()) {
                break;
            }
            parent = parent.getParentFile();
        }
    }

    private Map<String, String> readInstalledFiles() throws IOException {
        String savedManifest = preferences.getString(SITE_FILES, null);
        if (savedManifest != null) {
            try {
                JSONObject manifest = new JSONObject(savedManifest);
                Map<String, String> files = new TreeMap<>();
                Iterator<String> paths = manifest.keys();
                while (paths.hasNext()) {
                    String path = paths.next();
                    String sha = manifest.getString(path);
                    if (isSafeRelativePath(path) && sha.matches("[0-9a-fA-F]{40,64}")) {
                        files.put(path, sha);
                    }
                }
                return files;
            } catch (JSONException exception) {
                Log.e(TAG, "The saved website file list is invalid.", exception);
            }
        }

        Map<String, String> files = new TreeMap<>();
        readLocalFiles(siteDirectory, siteDirectory, files);
        return files;
    }

    private void readLocalFiles(
            File root, File directory, Map<String, String> files) throws IOException {
        File[] children = directory.listFiles();
        if (children == null) {
            throw new IOException("Could not read the saved website files.");
        }
        for (File child : children) {
            if (child.isDirectory()) {
                readLocalFiles(root, child, files);
            } else {
                String path = root.toURI().relativize(child.toURI())
                        .getPath().replace(File.separatorChar, '/');
                if (isSafeRelativePath(path) && isWebsiteFile(path)) {
                    files.put(path, getGitBlobSha(child));
                }
            }
        }
    }

    private static String getGitBlobSha(File file) throws IOException {
        MessageDigest digest = getDigest("SHA-1");
        digest.update(("blob " + file.length() + "\0").getBytes(StandardCharsets.UTF_8));
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
        }
        return toHexString(digest.digest());
    }

    private void saveInstalledVersion(SiteVersion version) throws IOException {
        JSONObject manifest = new JSONObject();
        try {
            for (Map.Entry<String, FileInfo> entry : version.files.entrySet()) {
                manifest.put(entry.getKey(), entry.getValue().sha);
            }
        } catch (JSONException exception) {
            throw new IOException("Could not save the website file list.", exception);
        }

        String fingerprint = fingerprint(version.files);
        boolean saved = preferences.edit()
                .putString(SITE_FILES, manifest.toString())
                .putString(CONTENT_FINGERPRINT, fingerprint)
                .commit();
        if (!saved) {
            throw new IOException("Could not save the downloaded website version.");
        }
    }

    private static String fingerprint(Map<String, FileInfo> files) throws IOException {
        MessageDigest digest = getDigest("SHA-256");
        for (Map.Entry<String, FileInfo> entry : new TreeMap<>(files).entrySet()) {
            digest.update((entry.getKey() + "\0" + entry.getValue().sha + "\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
        return toHexString(digest.digest());
    }

    private static MessageDigest getDigest(String algorithm) throws IOException {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException(algorithm + " is unavailable on this device.", exception);
        }
    }

    private void replaceSavedSite() throws IOException {
        if (!deleteRecursively(previousDirectory)) {
            throw new IOException("Could not clear the previous website backup.");
        }
        boolean hadPreviousSite = siteDirectory.exists();
        if (hadPreviousSite && !siteDirectory.renameTo(previousDirectory)) {
            throw new IOException("Could not preserve the previous website copy.");
        }

        if (!stagingDirectory.renameTo(siteDirectory)) {
            if (hadPreviousSite && !previousDirectory.renameTo(siteDirectory)) {
                Log.e(TAG, "Could not restore the previous website copy.");
            }
            throw new IOException("Could not activate the downloaded website.");
        }
    }

    private void restoreInterruptedInstall() {
        if (!hasCachedSite() && new File(previousDirectory, "index.html").isFile()) {
            if (!siteDirectory.exists() || deleteRecursively(siteDirectory)) {
                if (!previousDirectory.renameTo(siteDirectory)) {
                    Log.e(TAG, "Could not restore the saved website after interruption.");
                }
            }
        }
        if (!deleteRecursively(stagingDirectory)) {
            Log.e(TAG, "Could not remove an incomplete website download.");
        }
    }

    private static HttpURLConnection openConnection(URL url, int readTimeout)
            throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(readTimeout);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "HadeethAndroid/1.0");
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        return connection;
    }

    private static void requireSuccessfulResponse(HttpURLConnection connection)
            throws IOException {
        int status = connection.getResponseCode();
        if (status < 200 || status >= 300) {
            throw new IOException("GitHub returned HTTP " + status + ".");
        }
    }

    private static String readUtf8(InputStream input, int maxBytes) throws IOException {
        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                if (output.size() + count > maxBytes) {
                    throw new IOException("The GitHub API response is too large.");
                }
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String getRepositoryPath(String archivePath) {
        int rootSeparator = archivePath.indexOf('/');
        if (rootSeparator <= 0 || rootSeparator == archivePath.length() - 1) {
            return null;
        }

        String path = archivePath.substring(rootSeparator + 1).replace('\\', '/');
        if (path.startsWith("android/") || path.startsWith("windows/")) {
            return null;
        }
        return isSafeRelativePath(path) ? path : null;
    }

    private static boolean isWebsiteFile(String path) {
        String lowerPath = path.toLowerCase(Locale.ROOT);
        return !lowerPath.startsWith("android/")
                && !lowerPath.startsWith("windows/")
                && !lowerPath.endsWith(".apk")
                && !lowerPath.endsWith(".aab")
                && !lowerPath.endsWith(".jar")
                && !lowerPath.endsWith(".idsig")
                && !lowerPath.endsWith(".lnk")
                && !lowerPath.endsWith(".bat")
                && !lowerPath.endsWith(".cs")
                && !lowerPath.endsWith(".csproj")
                && !lowerPath.endsWith(".iss")
                && !lowerPath.endsWith(".gradle");
    }

    private static boolean isSafeRelativePath(String path) {
        if (path.isEmpty() || path.startsWith("/") || path.indexOf('\0') >= 0) {
            return false;
        }
        for (String part : path.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                return false;
            }
        }
        return true;
    }

    private static String getMimeType(String fileName) {
        String extension = fileName.substring(fileName.lastIndexOf('.') + 1)
                .toLowerCase(Locale.ROOT);
        switch (extension) {
            case "html":
            case "htm":
                return "text/html";
            case "css":
                return "text/css";
            case "js":
            case "mjs":
                return "application/javascript";
            case "json":
            case "webmanifest":
                return "application/json";
            case "xml":
                return "application/xml";
            case "svg":
                return "image/svg+xml";
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "gif":
                return "image/gif";
            case "webp":
                return "image/webp";
            case "avif":
                return "image/avif";
            case "ico":
                return "image/x-icon";
            case "mp3":
                return "audio/mpeg";
            case "wav":
                return "audio/wav";
            case "ogg":
                return "audio/ogg";
            case "m4a":
                return "audio/mp4";
            case "mp4":
                return "video/mp4";
            case "webm":
                return "video/webm";
            case "woff":
                return "font/woff";
            case "woff2":
                return "font/woff2";
            case "ttf":
                return "font/ttf";
            case "otf":
                return "font/otf";
            case "pdf":
                return "application/pdf";
            case "txt":
                return "text/plain";
            case "md":
            case "markdown":
                return "text/markdown";
            default:
                String guessedType = URLConnection.guessContentTypeFromName(fileName);
                return guessedType == null ? "application/octet-stream" : guessedType;
        }
    }

    private static boolean isAvatarRequest(Uri uri) {
        return "https".equalsIgnoreCase(uri.getScheme())
                && "ui-avatars.com".equalsIgnoreCase(uri.getHost())
                && "/api/".equals(uri.getPath());
    }

    private static WebResourceResponse createAvatarResponse(Uri uri) {
        String name = uri.getQueryParameter("name");
        String initials = "";
        if (name != null && !name.isEmpty()) {
            String[] words = name.trim().split("\\s+");
            StringBuilder letters = new StringBuilder();
            for (int i = 0; i < Math.min(2, words.length); i++) {
                if (!words[i].isEmpty()) {
                    int end = words[i].offsetByCodePoints(
                            0, Math.min(1, words[i].codePointCount(0, words[i].length())));
                    letters.append(words[i], 0, end);
                }
            }
            initials = escapeXml(letters.toString());
        }

        String background = colorForSvg(uri.getQueryParameter("background"), "2e7d32");
        String foreground = colorForSvg(uri.getQueryParameter("color"), "ffffff");
        int size = 200;
        String requestedSize = uri.getQueryParameter("size");
        if (requestedSize != null) {
            try {
                size = Math.max(32, Math.min(512, Integer.parseInt(requestedSize)));
            } catch (NumberFormatException exception) {
                Log.w(TAG, "Invalid profile image size; using the default size.");
            }
        }

        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + size
                + "\" height=\"" + size + "\" viewBox=\"0 0 100 100\">"
                + "<rect width=\"100\" height=\"100\" rx=\"50\" fill=\"#" + background
                + "\"/><text x=\"50\" y=\"51\" text-anchor=\"middle\""
                + " dominant-baseline=\"central\" fill=\"#" + foreground
                + "\" font-family=\"sans-serif\" font-size=\"42\">" + initials
                + "</text></svg>";
        byte[] image = svg.getBytes(StandardCharsets.UTF_8);
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "private, no-store");
        return new WebResourceResponse(
                "image/svg+xml",
                "UTF-8",
                200,
                "OK",
                headers,
                new ByteArrayInputStream(image));
    }

    private static String colorForSvg(String color, String fallback) {
        if (color == null) {
            return fallback;
        }
        String value = color.startsWith("#") ? color.substring(1) : color;
        return value.matches("(?i)[0-9a-f]{3}([0-9a-f]{3})?") ? value : fallback;
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private static String toHexString(byte[] value) {
        StringBuilder result = new StringBuilder(value.length * 2);
        for (byte item : value) {
            result.append(String.format(Locale.ROOT, "%02x", item & 0xff));
        }
        return result.toString();
    }

    private static boolean isTextContent(String mimeType) {
        return mimeType.startsWith("text/")
                || mimeType.equals("application/javascript")
                || mimeType.equals("application/json")
                || mimeType.equals("application/xml");
    }

    private static boolean deleteRecursively(File file) {
        if (!file.exists()) {
            return true;
        }
        File[] children = file.listFiles();
        if (file.isDirectory() && children == null) {
            return false;
        }
        if (children != null) {
            for (File child : children) {
                if (!deleteRecursively(child)) {
                    return false;
                }
            }
        }
        return file.delete();
    }

    interface ProgressListener {
        void onProgress(int completed, int total, String path);
    }

    static final class FileInfo {
        final String sha;
        final long size;

        FileInfo(String sha, long size) {
            this.sha = sha;
            this.size = size;
        }
    }

    static final class SiteVersion {
        final String commit;
        final Map<String, FileInfo> files;

        SiteVersion(String commit, Map<String, FileInfo> files) {
            this.commit = commit;
            this.files = new TreeMap<>(files);
        }
    }

    static final class CheckResult {
        final boolean hasUpdates;
        final int changeCount;
        final SiteVersion version;

        CheckResult(boolean hasUpdates, int changeCount, SiteVersion version) {
            this.hasUpdates = hasUpdates;
            this.changeCount = changeCount;
            this.version = version;
        }
    }

    static final class Result {
        final int downloadedCount;

        private Result(int downloadedCount) {
            this.downloadedCount = downloadedCount;
        }

        static Result updated(int downloadedCount) {
            return new Result(downloadedCount);
        }
    }

    private static final class LimitedInputStream extends FilterInputStream {
        private final long maximumBytes;
        private long bytesRead;

        LimitedInputStream(InputStream input, long maximumBytes) {
            super(input);
            this.maximumBytes = maximumBytes;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value != -1) {
                count(1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int count = super.read(buffer, offset, length);
            if (count > 0) {
                count(count);
            }
            return count;
        }

        private void count(long amount) throws IOException {
            bytesRead += amount;
            if (bytesRead > maximumBytes) {
                throw new IOException("The downloaded website archive exceeds the size limit.");
            }
        }
    }
}
