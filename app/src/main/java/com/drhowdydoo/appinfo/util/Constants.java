package com.drhowdydoo.appinfo.util;

import android.content.pm.PackageManager;

import java.util.Arrays;
import java.util.List;

public class Constants {

    public static final int SHOW_LAST_USED_TIME = 0;
    public static final int SHOW_INSTALL_DATE = -1;
    public static final int SHOW_LAST_UPDATED_TIME = 1;
    public static final int HIDE_APP_STATS = 2;
    public static final int SHOW_SQUARE_APP_ICON = 3;
    public static final int SHOW_ROUND_APP_ICON = -3;
    public static final int FILTER_SYSTEM_APPS = 4;
    public static final int FILTER_NON_SYSTEM_APPS = 5;

    public static final int FILTER_NON_PLAYSTORE_APPS = -5;
    public static final int NO_FILTER = 6;
    public static final int SORT_BY_NAME = 7;
    public static final int SORT_BY_SIZE = 8;
    public static final int SORT_BY_LAST_UPDATED = 9;
    public static final int DEFAULT_SORT = 9;
    public static final int SORT_BY_LAST_USED = 10;

    public static final int SORT_BY_MOST_USED = 11;

    public static final int SORT_BY_INSTALL_DATE = 14;

    public static final int FILTER_INSTALLED_APKS = 12;
    public static final int FILTER_NOT_INSTALLED_APKS = 13;
    public static final int FILTER_ARCHIVED_APPS = 15;

    public static final long LAST_USED_TIME_NOT_AVAILABLE = Long.MAX_VALUE;
    public static final long LAST_UPDATED_TIME_NOT_AVAILABLE = Long.MAX_VALUE;

    public static final long INSTALL_TIMESTAMP_NOT_AVAILABLE = Long.MAX_VALUE;
    public static final long FOREGROUND_TIME_NOT_AVAILABLE = 0;

    public static final int EXPENDABLE_TEXT_VIEW_MAX_LINES = 12;

    public static final int RESULT_CODE_UNINSTALL = 1001;
    public static final int RESULT_CODE_APK_RESULT_CHANGE = 1002;
    public static final String showSplitApks = "SHOW_SPLIT_APKS";

    public static final List<String> apkBundleExtensions = Arrays.asList(".apks", ".apkm", ".xapk", ".apkmx", ".aspk");
    public static final int FILTER_AI_AGENT_READY = 16;
    public static int packageManagerFlags = PackageManager.GET_PERMISSIONS |
            PackageManager.GET_RECEIVERS |
            PackageManager.GET_PROVIDERS |
            PackageManager.GET_ACTIVITIES |
            PackageManager.GET_SERVICES |
            PackageManager.GET_META_DATA |
            PackageManager.GET_SIGNATURES;

}
