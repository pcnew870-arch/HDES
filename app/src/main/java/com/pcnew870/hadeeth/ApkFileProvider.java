package com.pcnew870.hadeeth;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;

public final class ApkFileProvider extends ContentProvider {
    public static final String AUTHORITY =
            "com.pcnew870.hadeeth.synced.fileprovider";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(
            Uri uri,
            String[] projection,
            String selection,
            String[] selectionArgs,
            String sortOrder) {
        String[] columns = projection != null
                ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(columns);
        File file;
        try {
            file = fileForUri(uri);
        } catch (FileNotFoundException exception) {
            return cursor;
        }
        Object[] values = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) {
                values[i] = file.getName();
            } else if (OpenableColumns.SIZE.equals(columns[i])) {
                values[i] = file.length();
            }
        }
        cursor.addRow(values);
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        String extension = MimeTypeMap.getFileExtensionFromUrl(uri.toString());
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return type != null ? type : "application/vnd.android.package-archive";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Insert is not supported.");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(
            Uri uri,
            ContentValues values,
            String selection,
            String[] selectionArgs) {
        throw new UnsupportedOperationException("Update is not supported.");
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        File file = fileForUri(uri);
        if (!file.isFile()) {
            throw new FileNotFoundException(file.getAbsolutePath());
        }
        int accessMode = mode.contains("w")
                ? ParcelFileDescriptor.MODE_WRITE_ONLY
                : ParcelFileDescriptor.MODE_READ_ONLY;
        return ParcelFileDescriptor.open(file, accessMode);
    }

    private File fileForUri(Uri uri) throws FileNotFoundException {
        String fileName = uri.getLastPathSegment();
        if (fileName == null) {
            throw new FileNotFoundException("APK file name is missing.");
        }
        File directory = new File(getContext().getCacheDir(), "app-updates");
        try {
            File file = new File(directory, fileName).getCanonicalFile();
            String root = directory.getCanonicalPath() + File.separator;
            if (!file.getPath().startsWith(root)) {
                throw new FileNotFoundException("Invalid APK path.");
            }
            return file;
        } catch (java.io.IOException exception) {
            throw new FileNotFoundException(exception.getMessage());
        }
    }

    public static Uri uriForApk(android.content.Context context, File file) {
        return Uri.parse("content://" + AUTHORITY + "/"
                + Uri.encode(file.getName()));
    }
}
