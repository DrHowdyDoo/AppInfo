package com.drhowdydoo.appinfo.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class AppDetailItem {

    private int icon;
    private String title;
    private StringCount value;
    private boolean isExpanded;
    private final boolean isFontItem;

    public AppDetailItem(int icon, String title, StringCount value) {
        this(icon, title, value, false);
    }

    public AppDetailItem(int icon, String title, String value) {
        this(icon, title, new StringCount(value != null ? value : ""), false);
    }

    public AppDetailItem(int icon, String title, String value, boolean isFontItem) {
        this(icon, title, new StringCount(value != null ? value : ""), isFontItem);
    }

    public AppDetailItem(int icon, String title, StringCount value, boolean isFontItem) {
        this.icon = icon;
        this.title = title != null ? title : "";
        this.value = value != null ? value : new StringCount("");
        this.isExpanded = false;
        this.isFontItem = isFontItem;
    }

    public int getIcon() {
        return icon;
    }

    public void setIcon(int icon) {
        this.icon = icon;
    }

    @NonNull
    public String getTitle() {
        int count = getValue().getCount();
        if (count == 0) return title;
        return title + " (" + count + ")";
    }

    public void setTitle(@Nullable String title) {
        this.title = title != null ? title : "";
    }

    @NonNull
    public StringCount getValue() {
        return value;
    }

    public void setValue(@Nullable StringCount value) {
        this.value = value != null ? value : new StringCount("");
    }

    public boolean isExpanded() {
        return isExpanded;
    }

    public void setExpanded(boolean expanded) {
        isExpanded = expanded;
    }

    public boolean isFontItem() {
        return isFontItem;
    }
}