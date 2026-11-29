package com.drhowdydoo.appinfo.glide;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.data.DataFetcher;
import com.bumptech.glide.request.target.Target;
import com.drhowdydoo.appinfo.util.ApkInfoManager;
import com.drhowdydoo.appinfo.util.Utilities;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class ApkIconDataFetcher implements DataFetcher<Bitmap> {

    private final Context appContext;
    private final PackageManager packageManager;
    private final ApkIconModel model;
    private final int targetWidth;
    private final int targetHeight;
    private volatile boolean isCancelled = false;

    public ApkIconDataFetcher(Context appContext, ApkIconModel model, int width, int height) {
        this.appContext = appContext;
        this.packageManager = appContext.getPackageManager();
        this.model = model;
        int fallbackSize = Math.round(48 * appContext.getResources().getDisplayMetrics().density);
        this.targetWidth = width == Target.SIZE_ORIGINAL || width <= 0 ? fallbackSize : width;
        this.targetHeight = height == Target.SIZE_ORIGINAL || height <= 0 ? fallbackSize : height;
    }

    @Override
    public void loadData(@NonNull Priority priority, @NonNull DataCallback<? super Bitmap> callback) {
        if (isCancelled) return;

        try {
            Bitmap bitmap = null;

            // 1. Installed app: fastest lookup via PackageManager cache
            if (model.isInstalled && !model.packageName.isEmpty()) {
                try {
                    Drawable icon = packageManager.getApplicationIcon(model.packageName);
                    bitmap = drawableToBitmap(icon);
                } catch (PackageManager.NameNotFoundException ignored) {
                    // Fall through to archive loading
                }
            }

            if (isCancelled) return;

            // 2. Bundle APK: decode icon.png directly from ZIP stream (zero temp files)
            if (bitmap == null && model.isBundleApk) {
                bitmap = loadBundleIcon(model.apkAbsolutePath);
            }

            if (isCancelled) return;

            // 3. Standalone APK: parse archive header and load icon
            if (bitmap == null && !model.isBundleApk) {
                bitmap = loadArchiveIcon(model.apkAbsolutePath);
            }

            if (isCancelled) return;

            if (bitmap != null) {
                callback.onDataReady(bitmap);
            } else {
                callback.onLoadFailed(new IOException("No icon found for " + model.apkAbsolutePath));
            }
        } catch (Exception e) {
            if (!isCancelled) {
                callback.onLoadFailed(e);
            }
        }
    }

    @Nullable
    private Bitmap loadBundleIcon(String bundlePath) {
        try (ZipFile zipFile = new ZipFile(bundlePath)) {
            ZipEntry iconEntry = zipFile.getEntry("icon.png");
            if (iconEntry != null) {
                try (InputStream is = zipFile.getInputStream(iconEntry)) {
                    Bitmap decoded = BitmapFactory.decodeStream(is);
                    if (decoded != null) return decoded;
                }
            }

            if (isCancelled) return null;

            // Rare fallback: bundle has no icon.png and app isn't installed
            ZipEntry baseEntry = ApkInfoManager.findBaseApkEntry(zipFile);
            if (baseEntry == null) return null;

            File tempApk = null;
            try {
                tempApk = Utilities.extractToTempFile(zipFile, baseEntry, appContext);
                return loadArchiveIcon(tempApk.getAbsolutePath());
            } finally {
                if (tempApk != null && !tempApk.delete()) {
                    tempApk.deleteOnExit();
                }
            }
        } catch (IOException e) {
            return null;
        }
    }

    @Nullable
    private Bitmap loadArchiveIcon(String apkPath) {
        PackageInfo info = packageManager.getPackageArchiveInfo(apkPath, 0);
        if (info == null || info.applicationInfo == null) return null;

        info.applicationInfo.sourceDir = apkPath;
        info.applicationInfo.publicSourceDir = apkPath;
        Drawable drawable = info.applicationInfo.loadIcon(packageManager);
        return drawableToBitmap(drawable);
    }

    private Bitmap drawableToBitmap(Drawable drawable) {
        // Always render into a fresh Bitmap so Glide's BitmapPool never recycles a shared PM Drawable
        Bitmap bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, targetWidth, targetHeight);
        drawable.draw(canvas);
        return bitmap;
    }

    @Override
    public void cleanup() {
        // Nothing to close; streams and ZipFile use try-with-resources
    }

    @Override
    public void cancel() {
        isCancelled = true;
    }

    @NonNull
    @Override
    public Class<Bitmap> getDataClass() {
        return Bitmap.class;
    }

    @NonNull
    @Override
    public DataSource getDataSource() {
        return DataSource.LOCAL;
    }
}