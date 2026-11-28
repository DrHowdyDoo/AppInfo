package com.drhowdydoo.appinfo.model;

import androidx.annotation.NonNull;

public class AppMetadata {

    private String category;
    private String minSdk;
    private String targetSdk;
    private String installDt;
    private String updatedDt;
    private String source;
    private String packageName;
    private String mainClass;
    private String theme;
    private String colors;

    public AppMetadata(String category,
                       String minSdk,
                       String targetSdk,
                       String installDt,
                       String updatedDt,
                       String source,
                       String packageName,
                       String mainClass,
                       String theme,
                       String colors) {
        this.category = category;
        this.minSdk = minSdk;
        this.targetSdk = targetSdk;
        this.installDt = installDt;
        this.updatedDt = updatedDt;
        this.source = source;
        this.packageName = packageName;
        this.mainClass = mainClass;
        this.theme = theme;
        this.colors = colors;
    }

    public AppMetadata() {
        this("", "", "", "", "", "", "", "", "", "");
    }

    @NonNull
    public String getCategory() {
        return (category == null || category.isEmpty()) ? "Undefined" : category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    @NonNull
    public String getMinSdk() {
        return minSdk != null ? minSdk : "";
    }

    public void setMinSdk(String minSdk) {
        this.minSdk = minSdk;
    }

    @NonNull
    public String getTargetSdk() {
        return targetSdk != null ? targetSdk : "";
    }

    public void setTargetSdk(String targetSdk) {
        this.targetSdk = targetSdk;
    }

    @NonNull
    public String getInstallDt() {
        return installDt != null ? installDt : "";
    }

    public void setInstallDt(String installDt) {
        this.installDt = installDt;
    }

    @NonNull
    public String getUpdatedDt() {
        return updatedDt != null ? updatedDt : "";
    }

    public void setUpdatedDt(String updatedDt) {
        this.updatedDt = updatedDt;
    }

    @NonNull
    public String getSource() {
        return (source == null || source.isEmpty()) ? "Unknown" : source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    @NonNull
    public String getPackageName() {
        return packageName != null ? packageName : "";
    }

    public void setPackageName(String packageName) {
        this.packageName = packageName;
    }

    @NonNull
    public String getMainClass() {
        return (mainClass == null || mainClass.isEmpty()) ? "None" : mainClass;
    }

    public void setMainClass(String mainClass) {
        this.mainClass = mainClass;
    }

    @NonNull
    public String getTheme() {
        return theme != null ? theme : "";
    }

    public void setTheme(String theme) {
        this.theme = theme;
    }

    @NonNull
    public String getColors() {
        return colors != null ? colors : "";
    }

    public void setColors(String colors) {
        this.colors = colors;
    }
}