package com.drhowdydoo.appinfo.util;

import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import com.drhowdydoo.appinfo.fragment.AppFragment;
import com.drhowdydoo.appinfo.model.AppInfo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.disposables.SerialDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class AppInfoManager {

    private static final String TAG = "AppInfoManager";
    private static final String ACTION_APP_FUNCTION_SERVICE = "android.app.appfunctions.AppFunctionService";
    private static final int MAX_CONCURRENCY = Math.max(2, Math.min(Runtime.getRuntime().availableProcessors(), 6));

    private final Context appContext;
    private final UsageStatsManager usageStatsManager;
    private final StorageStatsManager storageStatsManager;
    private final PackageManager packageManager;

    private final SerialDisposable loadAppsDisposable = new SerialDisposable();
    private final SerialDisposable usageStatsDisposable = new SerialDisposable();

    private static final class PackageSnapshot {
        final List<PackageInfo> packages;
        final Set<String> aiAgentReadyPackages;

        PackageSnapshot(List<PackageInfo> packages, Set<String> aiAgentReadyPackages) {
            this.packages = packages;
            this.aiAgentReadyPackages = aiAgentReadyPackages;
        }
    }

    public AppInfoManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.usageStatsManager = (UsageStatsManager) appContext.getSystemService(Context.USAGE_STATS_SERVICE);
        this.storageStatsManager = (StorageStatsManager) appContext.getSystemService(Context.STORAGE_STATS_SERVICE);
        this.packageManager = appContext.getPackageManager();
    }

    public void getAllApps(AppFragment appFragment) {
        final boolean hasUsageStatsPermission = PermissionManager.hasUsageStatsPermission(appContext);
        final long now = System.currentTimeMillis();

        Disposable disposable = Single.fromCallable(this::fetchPackageSnapshot)
                .subscribeOn(Schedulers.io())
                .flatMapObservable(snapshot -> Observable.fromIterable(snapshot.packages)
                        .flatMap(
                                packageInfo -> Maybe.fromCallable(() -> buildAppInfo(
                                                packageInfo,
                                                hasUsageStatsPermission,
                                                now,
                                                snapshot.aiAgentReadyPackages
                                        ))
                                        .subscribeOn(Schedulers.io())
                                        .onErrorComplete()
                                        .toObservable(),
                                MAX_CONCURRENCY
                        ))
                .toList()
                .map(appInfoList -> {
                    int sortState = appFragment.sortedState;
                    if (sortState == Constants.SORT_BY_LAST_USED) {
                        populateLastUsedTime(appInfoList);
                    } else if (sortState == Constants.SORT_BY_MOST_USED) {
                        populateForegroundTime(appInfoList);
                    }
                    return appInfoList;
                })
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(appFragment::hideProgressIndicators)
                .subscribe(
                        appInfoList -> appFragment.setData(appInfoList, true),
                        throwable -> Log.e(TAG, "Failed to load installed apps", throwable)
                );

        loadAppsDisposable.set(disposable);
    }

    private PackageSnapshot fetchPackageSnapshot() {
        List<PackageInfo> packages = fetchInstalledPackages();
        Set<String> aiAgentReadyPackages = fetchAiAgentReadyPackages();
        return new PackageSnapshot(packages, aiAgentReadyPackages);
    }

    @SuppressWarnings("deprecation")
    private List<PackageInfo> fetchInstalledPackages() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return packageManager.getInstalledPackages(
                    PackageManager.PackageInfoFlags.of(PackageManager.MATCH_ARCHIVED_PACKAGES)
            );
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0));
        } else {
            return packageManager.getInstalledPackages(0);
        }
    }

    @SuppressWarnings("deprecation")
    private Set<String> fetchAiAgentReadyPackages() {
        Set<String> packages = new HashSet<>();
        Intent intent = new Intent(ACTION_APP_FUNCTION_SERVICE);
        try {
            List<ResolveInfo> services;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                services = packageManager.queryIntentServices(
                        intent,
                        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS)
                );
            } else {
                services = packageManager.queryIntentServices(intent, PackageManager.MATCH_DISABLED_COMPONENTS);
            }
            for (ResolveInfo resolveInfo : services) {
                if (resolveInfo.serviceInfo != null && resolveInfo.serviceInfo.packageName != null) {
                    packages.add(resolveInfo.serviceInfo.packageName);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to query AppFunctionService providers", e);
        }
        return packages;
    }

    private AppInfo buildAppInfo(PackageInfo packageInfo,
                                 boolean hasUsageStatsPermission,
                                 long now,
                                 Set<String> aiAgentReadyPackages) {
        ApplicationInfo applicationInfo = packageInfo.applicationInfo;
        if (applicationInfo == null) {
            return null;
        }

        boolean isArchived = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                && applicationInfo.isArchived;

        long lastUpdateTime = packageInfo.lastUpdateTime > 0
                ? (now - packageInfo.lastUpdateTime)
                : Constants.LAST_UPDATED_TIME_NOT_AVAILABLE;
        long installTmStamp = packageInfo.firstInstallTime > 0
                ? packageInfo.firstInstallTime
                : Constants.INSTALL_TIMESTAMP_NOT_AVAILABLE;
        String appVersion = packageInfo.versionName != null ? packageInfo.versionName : "";
        String installSource = getInstallSource(applicationInfo.packageName);

        CharSequence label = packageManager.getApplicationLabel(applicationInfo);
        String appName = label != null ? label.toString() : applicationInfo.packageName;

        Drawable appIcon;
        try {
            appIcon = packageManager.getApplicationIcon(applicationInfo);
        } catch (Exception e) {
            appIcon = packageManager.getDefaultActivityIcon();
        }

        boolean isSystemApp = (applicationInfo.flags
                & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        String[] splitSourceDirs = applicationInfo.splitSourceDirs;
        boolean isSplit = splitSourceDirs != null && splitSourceDirs.length > 0;
        boolean isAiAgentReady = aiAgentReadyPackages.contains(applicationInfo.packageName);

        AppInfo appInfo = new AppInfo(
                appName,
                appIcon,
                lastUpdateTime,
                applicationInfo,
                isSplit,
                appVersion,
                isSystemApp,
                applicationInfo.packageName,
                installTmStamp,
                installSource
        );
        appInfo.setArchived(isArchived);
        appInfo.setAiAgentReady(isAiAgentReady);
        appInfo.setSize(resolveAppSize(applicationInfo, splitSourceDirs, hasUsageStatsPermission, isArchived));

        return appInfo;
    }

    private long resolveAppSize(ApplicationInfo applicationInfo,
                                String[] splitSourceDirs,
                                boolean hasUsageStatsPermission,
                                boolean isArchived) {
        if (hasUsageStatsPermission && storageStatsManager != null && applicationInfo.storageUuid != null) {
            try {
                StorageStats storageStats = storageStatsManager.queryStatsForPackage(
                        applicationInfo.storageUuid,
                        applicationInfo.packageName,
                        Process.myUserHandle()
                );
                return storageStats.getAppBytes() + storageStats.getDataBytes();
            } catch (IOException | PackageManager.NameNotFoundException | SecurityException e) {
                Log.w(TAG, "StorageStats unavailable for " + applicationInfo.packageName, e);
                return 0;
            }
        }

        if (isArchived) {
            return 0;
        }

        long appSize = 0;
        if (splitSourceDirs != null) {
            for (String splitSourceDir : splitSourceDirs) {
                if (splitSourceDir != null) {
                    appSize += new File(splitSourceDir).length();
                }
            }
        }
        if (applicationInfo.sourceDir != null) {
            appSize += new File(applicationInfo.sourceDir).length();
        }
        return appSize;
    }

    public void addLastUsedTimeToAppInfo(List<AppInfo> appInfoList, AppFragment appFragment) {
        List<AppInfo> snapshot = new ArrayList<>(appInfoList);

        Disposable disposable = Single.fromCallable(() -> {
                    populateLastUsedTime(snapshot);
                    return snapshot;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        processedList -> appFragment.setData(processedList, true),
                        throwable -> Log.e(TAG, "Failed to query last used stats", throwable)
                );

        usageStatsDisposable.set(disposable);
    }

    public void addForegroundTimeToAppInfo(List<AppInfo> appInfoList, AppFragment appFragment) {
        List<AppInfo> snapshot = new ArrayList<>(appInfoList);

        Disposable disposable = Single.fromCallable(() -> {
                    populateForegroundTime(snapshot);
                    return snapshot;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        processedList -> appFragment.setData(processedList, true),
                        throwable -> Log.e(TAG, "Failed to query foreground usage stats", throwable)
                );

        usageStatsDisposable.set(disposable);
    }

    private void populateLastUsedTime(List<AppInfo> appInfoList) {
        Map<String, UsageStats> usageStatsMap = Collections.emptyMap();
        long now = System.currentTimeMillis();

        if (usageStatsManager != null) {
            Calendar calendar = Calendar.getInstance();
            calendar.setTimeInMillis(now);
            calendar.add(Calendar.YEAR, -1);
            Map<String, UsageStats> result = usageStatsManager.queryAndAggregateUsageStats(
                    calendar.getTimeInMillis(), now
            );
            if (result != null) {
                usageStatsMap = result;
            }
        }

        for (AppInfo appInfo : appInfoList) {
            UsageStats stats = usageStatsMap.get(appInfo.getPackageName());
            long lastUsed = (stats != null && stats.getLastTimeUsed() > 0)
                    ? Math.max(0, now - stats.getLastTimeUsed())
                    : Constants.LAST_USED_TIME_NOT_AVAILABLE;
            appInfo.setLastTimeUsed(lastUsed);
        }
    }

    private void populateForegroundTime(List<AppInfo> appInfoList) {
        Map<String, UsageStats> usageStatsMap = Collections.emptyMap();
        long end = System.currentTimeMillis();
        long start = end - TimeUnit.DAYS.toMillis(7);

        if (usageStatsManager != null) {
            Map<String, UsageStats> result = usageStatsManager.queryAndAggregateUsageStats(start, end);
            if (result != null) {
                usageStatsMap = result;
            }
        }

        for (AppInfo appInfo : appInfoList) {
            UsageStats stats = usageStatsMap.get(appInfo.getPackageName());
            long foregroundTime = stats != null
                    ? stats.getTotalTimeInForeground()
                    : Constants.FOREGROUND_TIME_NOT_AVAILABLE;
            appInfo.setTotalForegroundTime(foregroundTime);
        }
    }

    @SuppressWarnings("deprecation")
    public String getInstallSource(String packageName) {
        if (packageName == null) {
            return "Unknown";
        }
        try {
            String installSource;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                installSource = packageManager.getInstallSourceInfo(packageName).getInstallingPackageName();
            } else {
                installSource = packageManager.getInstallerPackageName(packageName);
            }
            return installSource != null ? installSource : "Unknown";
        } catch (PackageManager.NameNotFoundException | IllegalArgumentException | SecurityException e) {
            return "Unknown";
        }
    }

    public void dispose() {
        loadAppsDisposable.set(null);
        usageStatsDisposable.set(null);
    }
}