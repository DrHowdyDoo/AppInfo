package com.drhowdydoo.appinfo.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AppMetadata {

    public static final class AiFunctionInfo {
        @NonNull private final String id;
        @NonNull private final String displayName;
        @NonNull private final String description;

        public AiFunctionInfo(@NonNull String id,
                              @NonNull String displayName,
                              @NonNull String description) {
            this.id = id;
            this.displayName = displayName;
            this.description = description;
        }

        @NonNull
        public String getId() {
            return id;
        }

        @NonNull
        public String getDisplayName() {
            return displayName;
        }

        @NonNull
        public String getDescription() {
            return description;
        }
    }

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

    // Platform & Android 15-17 metadata badges
    private boolean quantumSafeSigned;
    private boolean aiReady;
    private String aiSummary = "";
    private List<AiFunctionInfo> aiFunctions = Collections.emptyList();
    private boolean supportsAppBubbles;
    private String appBubblesReason = "";
    private boolean forceStopped;
    private boolean supportsPredictiveBack;
    private String predictiveBackReason = "";
    private boolean saferIntentsEnforced;
    private String saferIntentsReason = "";
    private boolean archivable;
    private boolean archived;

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

    public boolean isQuantumSafeSigned() {
        return quantumSafeSigned;
    }

    public void setQuantumSafeSigned(boolean quantumSafeSigned) {
        this.quantumSafeSigned = quantumSafeSigned;
    }

    public boolean isAiReady() {
        return aiReady;
    }

    public void setAiReady(boolean aiReady) {
        this.aiReady = aiReady;
    }

    @NonNull
    public String getAiSummary() {
        return aiSummary != null ? aiSummary : "";
    }

    public void setAiSummary(@Nullable String aiSummary) {
        this.aiSummary = aiSummary != null ? aiSummary : "";
    }

    @NonNull
    public List<AiFunctionInfo> getAiFunctions() {
        return aiFunctions;
    }

    public void setAiFunctions(@Nullable List<AiFunctionInfo> aiFunctions) {
        this.aiFunctions = (aiFunctions == null || aiFunctions.isEmpty())
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(aiFunctions));
    }

    public boolean supportsAppBubbles() {
        return supportsAppBubbles;
    }

    public void setSupportsAppBubbles(boolean supportsAppBubbles, @Nullable String reason) {
        this.supportsAppBubbles = supportsAppBubbles;
        this.appBubblesReason = reason != null ? reason : "";
    }

    @NonNull
    public String getAppBubblesReason() {
        return appBubblesReason;
    }

    public boolean isForceStopped() {
        return forceStopped;
    }

    public void setForceStopped(boolean forceStopped) {
        this.forceStopped = forceStopped;
    }

    public boolean supportsPredictiveBack() {
        return supportsPredictiveBack;
    }

    public void setSupportsPredictiveBack(boolean supportsPredictiveBack, @Nullable String reason) {
        this.supportsPredictiveBack = supportsPredictiveBack;
        this.predictiveBackReason = reason != null ? reason : "";
    }

    @NonNull
    public String getPredictiveBackReason() {
        return predictiveBackReason;
    }

    public boolean isSaferIntentsEnforced() {
        return saferIntentsEnforced;
    }

    public void setSaferIntentsEnforced(boolean saferIntentsEnforced, @Nullable String reason) {
        this.saferIntentsEnforced = saferIntentsEnforced;
        this.saferIntentsReason = reason != null ? reason : "";
    }

    @NonNull
    public String getSaferIntentsReason() {
        return saferIntentsReason;
    }

    public boolean isArchivable() {
        return archivable;
    }

    public void setArchivable(boolean archivable) {
        this.archivable = archivable;
    }

    public boolean isArchived() {
        return archived;
    }

    public void setArchived(boolean archived) {
        this.archived = archived;
    }
}