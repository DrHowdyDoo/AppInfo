package com.drhowdydoo.appinfo.util;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Environment;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.drhowdydoo.appinfo.model.BundleInfo;
import com.drhowdydoo.appinfo.model.LRUCache;
import com.drhowdydoo.appinfo.model.StringCount;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.DateFormat;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class AppDetailsManager {

    private static final String TAG = "AppDetailsManager";
    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();
    private static final int COPY_BUFFER_SIZE = 8192;

    private final Context appContext;
    private final PackageManager packageManager;
    private final PackageInfo packageInfo;
    private final LRUCache lruCache;

    @Nullable
    private Resources cachedAppResources;
    private boolean appResourcesLoaded = false;

    public AppDetailsManager(@NonNull Context context, @NonNull PackageInfo packageInfo) {
        this.appContext = context.getApplicationContext();
        this.packageManager = this.appContext.getPackageManager();
        this.packageInfo = packageInfo;
        this.lruCache = LRUCache.getInstance();
    }

    @NonNull
    public static String extractFonts(@Nullable String apkFilePath, @Nullable String appName) {
        if (apkFilePath == null || apkFilePath.trim().isEmpty()) {
            return "";
        }

        String safeAppName = sanitizeFileName(appName != null ? appName : "UnknownApp");
        File destinationRootFolder = new File(Environment.getExternalStorageDirectory(), "AppInfo");
        File destinationAppFolder = new File(destinationRootFolder, safeAppName + File.separator + "fonts");

        if (!destinationAppFolder.exists() && !destinationAppFolder.mkdirs()) {
            Log.w(TAG, "Failed to create destination folder: " + destinationAppFolder.getPath());
            return "";
        }

        int extractedCount = 0;
        try (ZipFile zipFile = new ZipFile(apkFilePath)) {
            String canonicalDestDir = destinationAppFolder.getCanonicalPath() + File.separator;
            Enumeration<? extends ZipEntry> entries = zipFile.entries();

            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;

                String entryName = entry.getName();
                if (isFontFile(entryName)) {
                    String rawFontName = entryName.substring(entryName.lastIndexOf('/') + 1);
                    String safeFontName = sanitizeFileName(rawFontName);
                    File outFile = new File(destinationAppFolder, safeFontName);

                    // Prevent Zip Slip path traversal
                    if (!outFile.getCanonicalPath().startsWith(canonicalDestDir)) {
                        continue;
                    }

                    try (InputStream in = zipFile.getInputStream(entry);
                         OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile))) {
                        byte[] buffer = new byte[COPY_BUFFER_SIZE];
                        int bytesRead;
                        while ((bytesRead = in.read(buffer)) != -1) {
                            out.write(buffer, 0, bytesRead);
                        }
                        extractedCount++;
                    }
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Failed to extract fonts from " + apkFilePath, e);
            return "";
        }

        return extractedCount > 0 ? destinationAppFolder.getPath() : "";
    }

    @NonNull
    public StringCount findFontFiles(@Nullable String apkFilePath) {
        if (apkFilePath == null || apkFilePath.trim().isEmpty()) {
            return new StringCount("NOT FOUND", 0);
        }

        StringBuilder fontFiles = new StringBuilder();
        int count = 0;

        try (ZipFile zipFile = new ZipFile(apkFilePath)) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;

                String entryName = entry.getName();
                if (isFontFile(entryName)) {
                    if (count > 0) fontFiles.append('\n');
                    fontFiles.append(entryName);
                    count++;
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Failed to scan fonts in " + apkFilePath, e);
        }

        if (count == 0) {
            return new StringCount("NOT FOUND", 0);
        }
        return new StringCount(fontFiles.toString(), count);
    }

    @Nullable
    public Drawable getIcon(@Nullable String apkAbsolutePath) {
        if (apkAbsolutePath != null && !apkAbsolutePath.isEmpty()) {
            BundleInfo bundleInfo = lruCache.get(apkAbsolutePath);
            if (bundleInfo != null && bundleInfo.getIcon() != null) {
                return new BitmapDrawable(appContext.getResources(), bundleInfo.getIcon());
            }
        }

        try {
            return packageManager.getApplicationIcon(packageInfo.packageName);
        } catch (PackageManager.NameNotFoundException e) {
            ApplicationInfo appInfo = packageInfo.applicationInfo;
            if (appInfo == null) return null;
            if (apkAbsolutePath != null && !apkAbsolutePath.isEmpty()) {
                appInfo.sourceDir = apkAbsolutePath;
                appInfo.publicSourceDir = apkAbsolutePath;
            }
            return appInfo.loadIcon(packageManager);
        }
    }

    @NonNull
    public String getCategory() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        if (appInfo == null) {
            return "Undefined";
        }
        CharSequence category = ApplicationInfo.getCategoryTitle(appContext, appInfo.category);
        return category != null ? category.toString() : "Undefined";
    }

    @NonNull
    public String getInstalledDate() {
        long installDate = packageInfo.firstInstallTime;
        return installDate > 0 ? DateFormat.getDateTimeInstance().format(installDate) : "-- NA --";
    }

    @NonNull
    public String getUpdatedDate() {
        long lastUpdateTime = packageInfo.lastUpdateTime;
        return lastUpdateTime > 0 ? DateFormat.getDateTimeInstance().format(lastUpdateTime) : "-- NA --";
    }

    @NonNull
    public String getMainClass() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        String className = appInfo != null ? appInfo.className : null;
        return (className != null && !className.isEmpty()) ? className : "None";
    }

    @NonNull
    public String getTheme() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        if (appInfo == null || appInfo.theme == 0) {
            return "NOT FOUND";
        }
        try {
            Resources resources = getAppResources();
            if (resources == null) return "NOT FOUND";
            String theme = resources.getResourceEntryName(appInfo.theme);
            return (theme != null && !theme.isEmpty()) ? theme : "NOT FOUND";
        } catch (Resources.NotFoundException e) {
            return "NOT FOUND";
        }
    }

    @SuppressLint("ResourceType")
    @NonNull
    public com.drhowdydoo.appinfo.model.Color getColors() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        if (appInfo == null || appInfo.theme == 0) {
            return new com.drhowdydoo.appinfo.model.Color(0, 0);
        }

        TypedArray colorPrimaryStyledAttr = null;
        TypedArray colorSecondaryStyledAttr = null;
        try {
            Resources resources = getAppResources();
            if (resources == null) {
                return new com.drhowdydoo.appinfo.model.Color(0, 0);
            }

            Resources.Theme theme = resources.newTheme();
            theme.applyStyle(appInfo.theme, true);

            colorPrimaryStyledAttr = theme.obtainStyledAttributes(
                    getAttr("colorPrimary", android.R.attr.colorPrimary, resources));
            colorSecondaryStyledAttr = theme.obtainStyledAttributes(
                    getAttr("colorSecondary", android.R.attr.colorSecondary, resources));

            int colorPrimary = colorPrimaryStyledAttr.getColor(
                    0, colorPrimaryStyledAttr.getColor(1, Color.WHITE));
            int colorSecondary = colorSecondaryStyledAttr.getColor(
                    0, colorSecondaryStyledAttr.getColor(1, Color.WHITE));

            return new com.drhowdydoo.appinfo.model.Color(colorPrimary, colorSecondary);
        } catch (Exception e) {
            Log.w(TAG, "Unable to resolve theme colors for " + packageInfo.packageName, e);
            return new com.drhowdydoo.appinfo.model.Color(0, 0);
        } finally {
            if (colorPrimaryStyledAttr != null) colorPrimaryStyledAttr.recycle();
            if (colorSecondaryStyledAttr != null) colorSecondaryStyledAttr.recycle();
        }
    }

    @SuppressLint("DiscouragedApi")
    private int[] getAttr(String colorName, int colorId, Resources resources) {
        return new int[]{
                resources.getIdentifier(colorName, "attr", packageInfo.packageName),
                colorId
        };
    }

    @SuppressWarnings("deprecation")
    @NonNull
    public String getInstallSource() {
        try {
            String installSource;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                installSource = packageManager
                        .getInstallSourceInfo(packageInfo.packageName)
                        .getInstallingPackageName();
            } else {
                installSource = packageManager.getInstallerPackageName(packageInfo.packageName);
            }

            if (installSource != null) {
                return Utilities.sourcePackageMap.getOrDefault(installSource, installSource);
            }
            return "System update or\nInstalled via ADB";
        } catch (PackageManager.NameNotFoundException | IllegalArgumentException exception) {
            return "Unknown";
        }
    }

    @NonNull
    public String getMinSdk() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        if (appInfo == null) {
            return "Unknown";
        }
        int minSdk = appInfo.minSdkVersion;
        String androidName = Utilities.androidVersions.getOrDefault(minSdk, "Unknown");
        return "API " + minSdk + "\n" + androidName;
    }

    @NonNull
    public String getTargetSdk() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        if (appInfo == null) return "Unknown";
        int targetSdk = appInfo.targetSdkVersion;
        String androidName = Utilities.androidVersions.getOrDefault(targetSdk, "Unknown");
        return "API " + targetSdk + "\n" + androidName;
    }

    @NonNull
    public StringCount getPermissions() {
        String[] requestedPermissions = packageInfo.requestedPermissions;
        if (requestedPermissions == null || requestedPermissions.length == 0) {
            return new StringCount("NO PERMISSIONS REQUESTED");
        }
        StringBuilder permissions = new StringBuilder();
        for (int i = 0; i < requestedPermissions.length; i++) {
            if (i > 0) permissions.append('\n');
            permissions.append(requestedPermissions[i]);
        }
        return new StringCount(permissions.toString(), requestedPermissions.length);
    }

    @NonNull
    public StringCount getActivities() {
        return formatComponentNames(packageInfo.activities);
    }

    @NonNull
    public StringCount getBroadcastReceivers() {
        return formatComponentNames(packageInfo.receivers);
    }

    @NonNull
    public StringCount getServices() {
        return formatComponentNames(packageInfo.services);
    }

    @NonNull
    public StringCount getProviders() {
        return formatComponentNames(packageInfo.providers);
    }

    @NonNull
    public StringCount getFeatures() {
        FeatureInfo[] featureInfos = packageInfo.reqFeatures;
        if (featureInfos == null || featureInfos.length == 0) {
            return new StringCount("NO FEATURES REQUESTED");
        }

        StringBuilder features = new StringBuilder();
        int count = 0;
        for (FeatureInfo feature : featureInfos) {
            String featureLabel;
            if (feature.name != null && !feature.name.trim().isEmpty()) {
                featureLabel = feature.name;
            } else if (feature.reqGlEsVersion != FeatureInfo.GL_ES_VERSION_UNDEFINED) {
                featureLabel = "OpenGL ES " + feature.getGlEsVersion();
            } else {
                continue;
            }

            if (count > 0) features.append('\n');
            features.append(featureLabel);
            count++;
        }

        if (count == 0) {
            return new StringCount("NO FEATURES REQUESTED");
        }
        return new StringCount(features.toString(), count);
    }

    @NonNull
    public String getDataDirPath() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        String path = appInfo != null ? appInfo.dataDir : null;
        return (path != null && !path.isEmpty()) ? path : "NOT FOUND";
    }

    @NonNull
    public String getSourceDirPath(@Nullable String apkAbsolutePath) {
        if (apkAbsolutePath != null && !apkAbsolutePath.isEmpty()
                && Constants.apkBundleExtensions.contains(Utilities.getExtension(apkAbsolutePath))) {
            return apkAbsolutePath;
        }
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        String sourceDir = appInfo != null ? appInfo.sourceDir : null;
        if (sourceDir != null && !sourceDir.isEmpty()) {
            return sourceDir;
        }
        return apkAbsolutePath != null ? apkAbsolutePath : "NOT FOUND";
    }

    @NonNull
    public String getNativeLibraryPath() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        String path = appInfo != null ? appInfo.nativeLibraryDir : null;
        return (path != null && !path.isEmpty()) ? path : "NOT FOUND";
    }

    public static final class SignatureInfo {
        @NonNull private final String certificates;
        @NonNull private final String signingKeys;

        public SignatureInfo(@NonNull String certificates, @NonNull String signingKeys) {
            this.certificates = certificates;
            this.signingKeys = signingKeys;
        }

        @NonNull
        public String getCertificates() {
            return certificates;
        }

        @NonNull
        public String getSigningKeys() {
            return signingKeys;
        }
    }

    @SuppressWarnings("deprecation")
    @NonNull
    public Optional<SignatureInfo> getSignatures() {
        Signature[] apkContentsSigners;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (packageInfo.signingInfo == null) return Optional.empty();
            apkContentsSigners = packageInfo.signingInfo.hasMultipleSigners()
                    ? packageInfo.signingInfo.getApkContentsSigners()
                    : packageInfo.signingInfo.getSigningCertificateHistory();
        } else {
            apkContentsSigners = packageInfo.signatures;
        }

        if (apkContentsSigners == null || apkContentsSigners.length == 0) {
            return Optional.empty();
        }

        StringBuilder signingKeys = new StringBuilder();
        StringBuilder certificates = new StringBuilder();

        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            CertificateFactory certFactory = CertificateFactory.getInstance("X.509");

            for (Signature signer : apkContentsSigners) {
                if (signer == null) continue;

                final byte[] rawCert = signer.toByteArray();
                md5.reset();
                sha1.reset();
                sha256.reset();

                byte[] md5Digest = md5.digest(rawCert);
                byte[] sha1Digest = sha1.digest(rawCert);
                byte[] sha256Digest = sha256.digest(rawCert);

                signingKeys.append("Hash : ").append(Base64.encodeToString(sha1Digest, Base64.NO_WRAP)).append('\n')
                        .append("MD5 : ").append(hashToHex(md5Digest)).append('\n')
                        .append("SHA1 : ").append(hashToHex(sha1Digest)).append('\n')
                        .append("SHA256 : ").append(hashToHex(sha256Digest)).append("\n\n");

                try (InputStream certStream = new ByteArrayInputStream(rawCert)) {
                    X509Certificate x509Cert = (X509Certificate) certFactory.generateCertificate(certStream);
                    certificates.append("Certificate serial number : ").append(x509Cert.getSerialNumber()).append('\n')
                            .append("Signature Algorithm : ").append(x509Cert.getSigAlgName()).append('\n');

                    String issuerName = x509Cert.getIssuerX500Principal() != null
                            ? x509Cert.getIssuerX500Principal().getName()
                            : "";
                    certificates.append(transformIssuerDNString(issuerName)).append('\n');
                }
            }
        } catch (NoSuchAlgorithmException | CertificateException | IOException e) {
            Log.e(TAG, "Error parsing signatures for " + packageInfo.packageName, e);
        }

        String keysResult = signingKeys.toString().trim();
        String certsResult = certificates.toString().trim();
        if (keysResult.isEmpty() && certsResult.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new SignatureInfo(
                certsResult.isEmpty() ? "NOT FOUND" : certsResult,
                keysResult.isEmpty() ? "NOT FOUND" : keysResult
        ));
    }

    @Nullable
    private synchronized Resources getAppResources() {
        if (!appResourcesLoaded) {
            appResourcesLoaded = true;
            ApplicationInfo appInfo = packageInfo.applicationInfo;
            if (appInfo != null) {
                try {
                    cachedAppResources = packageManager.getResourcesForApplication(appInfo);
                } catch (PackageManager.NameNotFoundException e) {
                    cachedAppResources = null;
                }
            }
        }
        return cachedAppResources;
    }

    @NonNull
    private StringCount formatComponentNames(@Nullable android.content.pm.ComponentInfo[] components) {
        if (components == null || components.length == 0) {
            return new StringCount("NONE");
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < components.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(components[i].name);
        }
        return new StringCount(sb.toString(), components.length);
    }

    private static boolean isFontFile(@NonNull String entryName) {
        String lower = entryName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".ttf") || lower.endsWith(".otf");
    }

    @NonNull
    private static String sanitizeFileName(@NonNull String name) {
        String sanitized = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return sanitized.isEmpty() ? "unnamed" : sanitized;
    }

    @NonNull
    private String hashToHex(@NonNull byte[] digest) {
        if (digest.length == 0) return "";
        StringBuilder sb = new StringBuilder(digest.length * 3 - 1);
        for (int i = 0; i < digest.length; i++) {
            if (i > 0) sb.append(':');
            int v = digest[i] & 0xFF;
            sb.append(HEX_CHARS[v >>> 4]).append(HEX_CHARS[v & 0x0F]);
        }
        return sb.toString();
    }

    @NonNull
    private String transformIssuerDNString(@Nullable String issuerDNString) {
        if (issuerDNString == null || issuerDNString.trim().isEmpty()) {
            return "";
        }
        // Split on unescaped commas
        String[] pairs = issuerDNString.split("(?<!\\\\),");
        StringBuilder transformed = new StringBuilder();

        for (String pair : pairs) {
            String[] keyValue = pair.split("=", 2);
            if (keyValue.length == 2) {
                String attribute = keyValue[0].trim().toUpperCase(Locale.ROOT);
                String value = keyValue[1].trim().replace("\\", "");
                transformed.append(expandSignatureAbbreviation(attribute))
                        .append(" : ")
                        .append(value)
                        .append('\n');
            }
        }
        return transformed.toString();
    }

    @NonNull
    private String expandSignatureAbbreviation(@NonNull String abbreviation) {
        switch (abbreviation) {
            case "EMAILADDRESS":
            case "1.2.840.113549.1.9.1":
                return "Email Address";
            case "CN":
                return "Common Name";
            case "OU":
                return "Organizational Unit";
            case "O":
                return "Organization";
            case "L":
                return "Locality";
            case "ST":
                return "State";
            case "C":
                return "Country";
            default:
                return abbreviation;
        }
    }
}