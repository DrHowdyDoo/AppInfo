package com.drhowdydoo.appinfo.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.text.format.Formatter;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.drhowdydoo.appinfo.model.ApkInfo;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.functions.Action;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class ApkInfoManager {

    private static final String TAG = "ApkInfoManager";
    private static final String APK_EXTENSION = ".apk";
    private static final String[] BUNDLE_JSON_ENTRIES = {
            "manifest.json",      // XAPK
            "info.json",          // APKM
            "meta.sai_v2.json",   // SAI v2
            "meta.sai_v1.json"    // SAI v1
    };

    private final Context appContext;
    private final PackageManager packageManager;
    private final SharedPreferences preferences;

    public ApkInfoManager(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.packageManager = appContext.getPackageManager();
        this.preferences = appContext.getSharedPreferences(
                "com.drhowdydoo.appinfo.preferences", Context.MODE_PRIVATE);
    }

    public Disposable getAllApks(@NonNull File directory,
                                 @NonNull Consumer<List<ApkInfo>> onBatchLoaded,
                                 @NonNull Action onComplete,
                                 @NonNull Consumer<Throwable> onError) {

        final boolean scanHiddenFolders = preferences.getBoolean(
                "com.drhowdydoo.appinfo.scan-hidden-folders", true);
        final boolean showSplitApks = preferences.getBoolean(
                "com.drhowdydoo.appinfo.show-split-apks", true);
        final int scanMode = preferences.getInt(
                "com.drhowdydoo.appinfo.scan-mode", 2);
        final int concurrency = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));

        return Single.fromCallable(this::fetchInstalledPackageNames)
                .subscribeOn(Schedulers.io())
                .flatMapObservable(installedPackages -> {
                    File[] topLevelEntries = directory.listFiles();
                    if (topLevelEntries == null || topLevelEntries.length == 0) {
                        return Observable.empty();
                    }

                    return Observable.fromArray(topLevelEntries)
                            .filter(entry -> scanMode != 2 || !Utilities.skipDirectoriesSet.contains(entry.getName()))
                            .flatMap(entry -> Observable.fromCallable(() ->
                                            findApkFiles(entry, scanHiddenFolders, showSplitApks))
                                    .subscribeOn(Schedulers.io())
                                    .onErrorReturnItem(Collections.emptyList()), concurrency)
                            .flatMapIterable(files -> files)
                            .flatMap(apkFile -> Maybe.fromCallable(() ->
                                            parseApkMetadata(apkFile, installedPackages))
                                    .subscribeOn(Schedulers.computation())
                                    .doOnError(e -> Log.e(TAG, "Failed parsing " + apkFile.getAbsolutePath(), e))
                                    .onErrorComplete()
                                    .toObservable(), concurrency);
                })
                .buffer(150, TimeUnit.MILLISECONDS)
                .filter(batch -> !batch.isEmpty())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(onComplete)
                .subscribe(onBatchLoaded, onError);
    }

    private Set<String> fetchInstalledPackageNames() {
        List<ApplicationInfo> apps = packageManager.getInstalledApplications(0);
        Set<String> installed = new HashSet<>(apps.size());
        for (ApplicationInfo app : apps) {
            installed.add(app.packageName);
        }
        return installed;
    }

    private List<File> findApkFiles(File entry, boolean scanHiddenFolders, boolean showSplitApks) throws IOException {
        if (!scanHiddenFolders && entry.isHidden()) {
            return Collections.emptyList();
        }

        if (entry.isFile()) {
            String name = entry.getName();
            if (isApkOrBundle(name) && (showSplitApks || !Utilities.isSplitApk(name.toLowerCase(Locale.ROOT)))) {
                return Collections.singletonList(entry);
            }
            return Collections.emptyList();
        }

        List<File> apkFiles = new ArrayList<>();
        Files.walkFileTree(entry.toPath(), new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                try {
                    if (!scanHiddenFolders && Files.isHidden(dir)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                } catch (IOException ignored) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isDirectory()) return FileVisitResult.CONTINUE;

                String fileName = file.getFileName().toString();
                // Check extension first to avoid lowercasing tens of thousands of non-APK files
                if (!isApkOrBundle(fileName)) {
                    return FileVisitResult.CONTINUE;
                }
                if (!showSplitApks && Utilities.isSplitApk(fileName.toLowerCase(Locale.ROOT))) {
                    return FileVisitResult.CONTINUE;
                }
                apkFiles.add(file.toFile());
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        });
        return apkFiles;
    }

    private boolean isApkOrBundle(String fileName) {
        String ext = Utilities.getExtension(fileName);
        if (ext.isEmpty()) return false;
        return APK_EXTENSION.equalsIgnoreCase(ext)
                || Constants.apkBundleExtensions.contains(ext);
    }

    @Nullable
    private ApkInfo parseApkMetadata(File apkFile, Set<String> installedPackages) {
        long apkSize = apkFile.length();
        long lastModified = apkFile.lastModified();
        String formattedSize = Formatter.formatShortFileSize(appContext, apkSize);
        String apkName = apkFile.getName();
        String apkPath = apkFile.getParent();
        String apkAbsolutePath = apkFile.getAbsolutePath();
        String ext = Utilities.getExtension(apkName);

        if (Constants.apkBundleExtensions.contains(ext)) {
            return parseBundleMetadata(apkFile, apkName, apkSize, formattedSize, apkPath,
                    apkAbsolutePath, lastModified, installedPackages);
        }

        // Flag 0 skips meta-data & signature parsing for fast list loading
        PackageInfo pkgInfo = packageManager.getPackageArchiveInfo(apkAbsolutePath, 0);
        String packageName = "";
        String apkVersion = "";
        boolean isInstalled = false;

        if (pkgInfo != null) {
            packageName = pkgInfo.packageName != null ? pkgInfo.packageName : "";
            apkVersion = pkgInfo.versionName != null ? pkgInfo.versionName : "";
            isInstalled = installedPackages.contains(packageName);
        }

        boolean isSplit = Utilities.isSplitApk(apkName.toLowerCase(Locale.ROOT));
        return new ApkInfo(
                apkName, apkSize, formattedSize, apkPath, apkAbsolutePath,
                apkVersion, packageName, lastModified, pkgInfo,
                isInstalled, isSplit, false
        );
    }

    @Nullable
    private ApkInfo parseBundleMetadata(File bundleFile,
                                        String apkName,
                                        long apkSize,
                                        String formattedSize,
                                        String apkPath,
                                        String apkAbsolutePath,
                                        long lastModified,
                                        Set<String> installedPackages) {
        String packageName = "";
        String apkVersion = "";
        PackageInfo pkgInfo = null;

        try (ZipFile zipFile = new ZipFile(bundleFile)) {
            // Fast path: read manifest.json / info.json directly from memory (no disk extraction)
            BundleJsonMeta jsonMeta = readBundleJsonMetadata(zipFile);
            if (jsonMeta != null) {
                packageName = jsonMeta.packageName;
                apkVersion = jsonMeta.versionName;
            } else {
                // Fallback for raw bundletool .apks without JSON metadata
                pkgInfo = extractAndParseBaseApk(zipFile);
                if (pkgInfo != null) {
                    packageName = pkgInfo.packageName != null ? pkgInfo.packageName : "";
                    apkVersion = pkgInfo.versionName != null ? pkgInfo.versionName : "";
                }
            }

            boolean isInstalled = !packageName.isEmpty() && installedPackages.contains(packageName);
            return new ApkInfo(
                    apkName, apkSize, formattedSize, apkPath, apkAbsolutePath,
                    apkVersion, packageName, lastModified, pkgInfo,
                    isInstalled, false, true
            );
        } catch (IOException e) {
            Log.w(TAG, "Skipping unreadable bundle: " + apkAbsolutePath, e);
            return null;
        }
    }

    @Nullable
    private BundleJsonMeta readBundleJsonMetadata(ZipFile zipFile) {
        for (String entryName : BUNDLE_JSON_ENTRIES) {
            ZipEntry entry = zipFile.getEntry(entryName); // O(1) lookup
            if (entry == null || entry.getSize() > 512 * 1024) continue;

            try (InputStream is = zipFile.getInputStream(entry)) {
                JSONObject json = new JSONObject(readUtf8(is));
                String pkg = firstNonEmpty(json, "package_name", "pname", "package");
                String ver = firstNonEmpty(json, "version_name", "release_version", "version");
                if (!pkg.isEmpty()) {
                    return new BundleJsonMeta(pkg, ver);
                }
            } catch (Exception ignored) {
                // Fall through to next metadata format or base.apk fallback
            }
        }
        return null;
    }

    @Nullable
    private PackageInfo extractAndParseBaseApk(ZipFile zipFile) {
        ZipEntry baseEntry = findBaseApkEntry(zipFile);
        if (baseEntry == null) return null;

        File tempApk = null;
        try {
            tempApk = Utilities.extractToTempFile(zipFile, baseEntry, appContext);
            // Flag 0 only; defer GET_SIGNING_CERTIFICATES to AppDetailsActivity
            return packageManager.getPackageArchiveInfo(tempApk.getAbsolutePath(), 0);
        } catch (IOException e) {
            Log.w(TAG, "Failed extracting base APK from bundle", e);
            return null;
        } finally {
            if (tempApk != null && !tempApk.delete()) {
                tempApk.deleteOnExit();
            }
        }
    }

    @Nullable
    public static ZipEntry findBaseApkEntry(ZipFile zipFile) {
        ZipEntry direct = zipFile.getEntry("base.apk");
        if (direct != null) return direct;

        Enumeration<? extends ZipEntry> entries = zipFile.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (!entry.isDirectory()
                    && name.endsWith(".apk")
                    && !Utilities.isSplitApk(name.toLowerCase(Locale.ROOT))) {
                return entry;
            }
        }
        return null;
    }

    private static String readUtf8(InputStream is) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int len;
        while ((len = is.read(buf)) != -1) {
            out.write(buf, 0, len);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }

    private static String firstNonEmpty(JSONObject json, String... keys) {
        for (String key : keys) {
            String value = json.optString(key, "");
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private static final class BundleJsonMeta {
        final String packageName;
        final String versionName;

        BundleJsonMeta(String packageName, String versionName) {
            this.packageName = packageName;
            this.versionName = versionName;
        }
    }
}