package com.drhowdydoo.appinfo.model;

import android.content.pm.PackageInfo;

import androidx.annotation.Nullable;

import java.util.Objects;

public class ApkInfo {

    private final String apkName;
    private final long apkSize;
    private final String formattedSize;
    private final String apkPath;
    private final String apkAbsolutePath;
    private final String apkVersion;
    private final String packageName;
    private final long lastModified;
    @Nullable
    private final PackageInfo apkInfo;
    private final boolean isInstalled;
    private final boolean isSplitConfigApk;
    private final boolean isBundleApk;

    public ApkInfo(String apkName,
                   long apkSize,
                   String formattedSize,
                   String apkPath,
                   String apkAbsolutePath,
                   String apkVersion,
                   String packageName,
                   long lastModified,
                   @Nullable PackageInfo apkInfo,
                   boolean isInstalled,
                   boolean isSplitConfigApk,
                   boolean isBundleApk) {
        this.apkName = apkName;
        this.apkSize = apkSize;
        this.formattedSize = formattedSize;
        this.apkPath = apkPath;
        this.apkAbsolutePath = apkAbsolutePath;
        this.apkVersion = apkVersion != null ? apkVersion : "";
        this.packageName = packageName != null ? packageName : "";
        this.lastModified = lastModified;
        this.apkInfo = apkInfo;
        this.isInstalled = isInstalled;
        this.isSplitConfigApk = isSplitConfigApk;
        this.isBundleApk = isBundleApk;
    }

    public String getApkName() { return apkName; }
    public long getApkSize() { return apkSize; }
    public String getFormattedSize() { return formattedSize; }
    public String getApkPath() { return apkPath; }
    public String getApkAbsolutePath() { return apkAbsolutePath; }
    public String getApkVersion() { return apkVersion; }
    public String getPackageName() { return packageName; }
    public long getLastModified() { return lastModified; }
    @Nullable
    public PackageInfo getApkInfo() { return apkInfo; }
    public boolean isInstalled() { return isInstalled; }
    public boolean isSplitConfigApk() { return isSplitConfigApk; }
    public boolean isBundleApk() { return isBundleApk; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ApkInfo)) return false;
        ApkInfo other = (ApkInfo) o;
        return apkSize == other.apkSize
                && lastModified == other.lastModified
                && isInstalled == other.isInstalled
                && isSplitConfigApk == other.isSplitConfigApk
                && isBundleApk == other.isBundleApk
                && Objects.equals(apkName, other.apkName)
                && Objects.equals(apkAbsolutePath, other.apkAbsolutePath)
                && Objects.equals(apkVersion, other.apkVersion)
                && Objects.equals(packageName, other.packageName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(apkAbsolutePath, apkSize, lastModified, isInstalled, apkVersion, packageName);
    }
}