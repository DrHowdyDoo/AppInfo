package com.drhowdydoo.appinfo.glide;

import com.drhowdydoo.appinfo.model.ApkInfo;

import java.util.Objects;

public final class ApkIconModel {

    public final String apkAbsolutePath;
    public final String packageName;
    public final long lastModified;
    public final boolean isInstalled;
    public final boolean isBundleApk;
    public final boolean isSplitConfigApk;

    public ApkIconModel(ApkInfo apkInfo) {
        this.apkAbsolutePath = apkInfo.getApkAbsolutePath();
        this.packageName = apkInfo.getPackageName();
        this.lastModified = apkInfo.getLastModified();
        this.isInstalled = apkInfo.isInstalled();
        this.isBundleApk = apkInfo.isBundleApk();
        this.isSplitConfigApk = apkInfo.isSplitConfigApk();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ApkIconModel)) return false;
        ApkIconModel that = (ApkIconModel) o;
        return lastModified == that.lastModified
                && isInstalled == that.isInstalled
                && isBundleApk == that.isBundleApk
                && isSplitConfigApk == that.isSplitConfigApk
                && Objects.equals(apkAbsolutePath, that.apkAbsolutePath)
                && Objects.equals(packageName, that.packageName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(apkAbsolutePath, packageName, lastModified, isInstalled, isBundleApk, isSplitConfigApk);
    }
}