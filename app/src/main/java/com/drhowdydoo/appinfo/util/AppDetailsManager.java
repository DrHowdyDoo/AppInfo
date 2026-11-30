package com.drhowdydoo.appinfo.util;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.StyleSpan;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.Xml;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.drhowdydoo.appinfo.model.AppMetadata;
import com.drhowdydoo.appinfo.model.BundleInfo;
import com.drhowdydoo.appinfo.model.LRUCache;
import com.drhowdydoo.appinfo.model.StringCount;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.cert.CertificateException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateFactory;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.security.interfaces.DSAPublicKey;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class AppDetailsManager {

    private static final String TAG = "AppDetailsManager";
    private static final char[] HEX_CHARS = "0123456789ABCDEF".toCharArray();
    private static final int COPY_BUFFER_SIZE = 8192;

    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";
    private static final String PROP_APP_FUNCTIONS_V2 = "android.app.appfunctions.v2";
    private static final String PROP_APP_FUNCTIONS_V1 = "android.app.appfunctions";
    private static final String PERM_BIND_APP_FUNCTION_SERVICE = "android.permission.BIND_APP_FUNCTION_SERVICE";

    private static final int API_ANDROID_15 = 35;
    private static final int API_ANDROID_16 = 36;
    private static final int API_ANDROID_17 = 37;

    // APK Signing Block constants (v3.2 PQC hybrid scheme ID: 0x70e1c89f)
    private static final int ZIP_EOCD_MIN_SIZE = 22;
    private static final int ZIP_EOCD_MAX_COMMENT = 65535;
    private static final int ZIP_EOCD_MAGIC = 0x06054b50;
    private static final long APK_SIG_BLOCK_MAGIC_LO = 0x20676953204b5041L; // "APK Sig "
    private static final long APK_SIG_BLOCK_MAGIC_HI = 0x3234206b636f6c42L; // "Block 42"
    private static final int APK_SIG_SCHEME_V32_BLOCK_ID = 0x70e1c89f;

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

        File apkFile = new File(apkFilePath);
        if (!apkFile.isFile()) {
            return new StringCount("NOT FOUND", 0);
        }

        StringBuilder fontFiles = new StringBuilder();
        int count = 0;

        try (ZipFile zipFile = new ZipFile(apkFile)) {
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

    public void populatePlatformBadges(@NonNull AppMetadata metadata,
                                       @Nullable String apkAbsolutePath,
                                       boolean isInstalled) {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        String apkPath = resolveInspectableApkPath(apkAbsolutePath);
        int targetSdk = appInfo != null ? appInfo.targetSdkVersion : 0;
        boolean isArchived = isAppArchived();

        metadata.setArchived(isArchived);
        metadata.setArchivable(isInstalled && !isArchived && isAppArchivable());
        metadata.setForceStopped(isInstalled && isForceStopped());

        ManifestInsights manifest = parseManifestInsights(apkPath);

        // 1. Quantum-Safe Signed (APK Signature Scheme v3.2 / ML-DSA)
        metadata.setQuantumSafeSigned(isQuantumSafeSigned(apkPath));

        // 2. AI Agent Readiness (AppFunctions)
        AiAgentResult aiResult = inspectAiAgentReadiness(apkPath, manifest);
        metadata.setAiReady(aiResult.isAiReady);
        metadata.setAiSummary(aiResult.summary);
        metadata.setAiFunctions(aiResult.functions);

        // 3. App Bubbles / Adaptive Resizability Support
        boolean isGame = appInfo != null && appInfo.category == ApplicationInfo.CATEGORY_GAME;
        if (targetSdk >= API_ANDROID_17 && !isGame) {
            metadata.setSupportsAppBubbles(
                    true,
                    "Targets Android 17 (API " + targetSdk + "): system enforces adaptive resizability and App Bubbles for non-game apps."
            );
        } else if (Boolean.TRUE.equals(manifest.resizeableActivity)) {
            metadata.setSupportsAppBubbles(
                    true,
                    "Declares android:resizeableActivity=\"true\" in its manifest, enabling multi-window and App Bubbles."
            );
        } else if (manifest.resizeableActivity == null && targetSdk >= Build.VERSION_CODES.N) {
            metadata.setSupportsAppBubbles(
                    true,
                    "Defaults to resizeable (API " + targetSdk + "), allowing floating App Bubbles and multi-window mode."
            );
        } else {
            metadata.setSupportsAppBubbles(false, "");
        }

        // 4. Predictive Back Support
        if (Boolean.TRUE.equals(manifest.enableOnBackInvokedCallback)) {
            metadata.setSupportsPredictiveBack(
                    true,
                    "Explicitly opts in via android:enableOnBackInvokedCallback=\"true\"."
            );
        } else if (Boolean.FALSE.equals(manifest.enableOnBackInvokedCallback)) {
            metadata.setSupportsPredictiveBack(false, "");
        } else if (targetSdk >= API_ANDROID_16) {
            metadata.setSupportsPredictiveBack(
                    true,
                    "Enabled by default for apps targeting Android 16+ (API " + targetSdk + ")."
            );
        } else {
            metadata.setSupportsPredictiveBack(false, "");
        }

        // 5. Safer Intents
        if (targetSdk >= API_ANDROID_15) {
            String reason = targetSdk >= API_ANDROID_16
                    ? "Targets API " + targetSdk + ": enforces Safer Intents filter matching and stricter intent resolution."
                    : "Targets API " + targetSdk + ": enforces Android 15 Safer Intents filter matching for explicit intents.";
            metadata.setSaferIntentsEnforced(true, reason);
        } else if (manifest.explicitSaferIntentFlags) {
            metadata.setSaferIntentsEnforced(
                    true,
                    "Explicitly declares Safer Intents manifest attributes."
            );
        } else {
            metadata.setSaferIntentsEnforced(false, "");
        }
    }

    public boolean isAppArchived() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                && appInfo != null
                && appInfo.isArchived;
    }

    public boolean isAppArchivable() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return false;
        }
        try {
            return packageManager.isAppArchivable(packageInfo.packageName);
        } catch (PackageManager.NameNotFoundException | SecurityException e) {
            return false;
        }
    }

    public boolean isForceStopped() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            try {
                return packageManager.isPackageStopped(packageInfo.packageName);
            } catch (PackageManager.NameNotFoundException | SecurityException e) {
                // Fall through to ApplicationInfo flag check
            }
        }
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        return appInfo != null && (appInfo.flags & ApplicationInfo.FLAG_STOPPED) != 0;
    }

    public boolean isQuantumSafeSigned(@Nullable String apkPath) {
        if (apkPath != null && hasApkSignatureV32Block(apkPath)) {
            return true;
        }
        return hasPqcCertificateInSigningInfo();
    }

    @SuppressWarnings("deprecation")
    private boolean hasPqcCertificateInSigningInfo() {
        Signature[] signers;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (packageInfo.signingInfo == null) return false;
            signers = packageInfo.signingInfo.hasMultipleSigners()
                    ? packageInfo.signingInfo.getApkContentsSigners()
                    : packageInfo.signingInfo.getSigningCertificateHistory();
        } else {
            signers = packageInfo.signatures;
        }
        if (signers == null) return false;

        try {
            CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
            for (Signature signer : signers) {
                if (signer == null) continue;
                try (InputStream is = new ByteArrayInputStream(signer.toByteArray())) {
                    X509Certificate cert = (X509Certificate) certFactory.generateCertificate(is);
                    String sigAlg = cert.getSigAlgName();
                    String keyAlg = cert.getPublicKey() != null ? cert.getPublicKey().getAlgorithm() : "";
                    if (containsPqcAlgorithm(sigAlg) || containsPqcAlgorithm(keyAlg)) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {
            // Non-fatal fallback
        }
        return false;
    }

    private static boolean containsPqcAlgorithm(@Nullable String alg) {
        if (alg == null) return false;
        String upper = alg.toUpperCase(Locale.ROOT);
        return upper.contains("ML-DSA") || upper.contains("MLDSA") || upper.contains("DILITHIUM");
    }

    private boolean hasApkSignatureV32Block(@NonNull String apkPath) {
        File file = new File(apkPath);
        if (!file.isFile() || file.length() < ZIP_EOCD_MIN_SIZE + 32) {
            return false;
        }

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileSize = raf.length();
            long centralDirOffset = findZipCentralDirOffset(raf, fileSize);
            if (centralDirOffset < 32 || centralDirOffset > fileSize) {
                return false;
            }

            // Read 24-byte footer immediately before ZIP Central Directory:
            // [8-byte block size][16-byte magic "APK Sig Block 42"]
            byte[] footerBytes = new byte[24];
            raf.seek(centralDirOffset - 24);
            raf.readFully(footerBytes);
            ByteBuffer footer = ByteBuffer.wrap(footerBytes).order(ByteOrder.LITTLE_ENDIAN);

            long blockSizeFooter = footer.getLong();
            long magicLo = footer.getLong();
            long magicHi = footer.getLong();

            if (magicLo != APK_SIG_BLOCK_MAGIC_LO || magicHi != APK_SIG_BLOCK_MAGIC_HI) {
                return false;
            }
            if (blockSizeFooter < 24 || blockSizeFooter > centralDirOffset - 8) {
                return false;
            }

            long blockStart = centralDirOffset - blockSizeFooter - 8;
            if (blockStart < 0) {
                return false;
            }

            byte[] headerSizeBytes = new byte[8];
            raf.seek(blockStart);
            raf.readFully(headerSizeBytes);
            long blockSizeHeader = ByteBuffer.wrap(headerSizeBytes).order(ByteOrder.LITTLE_ENDIAN).getLong();
            if (blockSizeHeader != blockSizeFooter) {
                return false;
            }

            long pairsEnd = centralDirOffset - 24;
            long cursor = blockStart + 8;
            byte[] pairHeaderBytes = new byte[12];

            while (cursor + 12 <= pairsEnd) {
                raf.seek(cursor);
                raf.readFully(pairHeaderBytes);
                ByteBuffer pairHeader = ByteBuffer.wrap(pairHeaderBytes).order(ByteOrder.LITTLE_ENDIAN);

                long pairLen = pairHeader.getLong();
                int blockId = pairHeader.getInt();

                if (pairLen < 4 || pairLen > (pairsEnd - (cursor + 8))) {
                    break;
                }
                if (blockId == APK_SIG_SCHEME_V32_BLOCK_ID) {
                    return true;
                }
                cursor += 8 + pairLen;
            }
        } catch (IOException e) {
            Log.w(TAG, "Unable to inspect APK Signing Block for " + packageInfo.packageName, e);
        }
        return false;
    }

    private static long findZipCentralDirOffset(@NonNull RandomAccessFile raf, long fileSize) throws IOException {
        int maxSearch = (int) Math.min(fileSize, ZIP_EOCD_MIN_SIZE + ZIP_EOCD_MAX_COMMENT);
        byte[] tail = new byte[maxSearch];
        raf.seek(fileSize - maxSearch);
        raf.readFully(tail);

        ByteBuffer buf = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = maxSearch - ZIP_EOCD_MIN_SIZE; i >= 0; i--) {
            if (buf.getInt(i) == ZIP_EOCD_MAGIC) {
                int commentLength = buf.getShort(i + 20) & 0xFFFF;
                if (i + ZIP_EOCD_MIN_SIZE + commentLength == maxSearch) {
                    return buf.getInt(i + 16) & 0xFFFFFFFFL;
                }
            }
        }
        return -1L;
    }

    private static final class ManifestInsights {
        @Nullable Boolean enableOnBackInvokedCallback;
        @Nullable Boolean resizeableActivity;
        boolean explicitSaferIntentFlags;
        boolean hasAppFunctionService;
        final Set<String> appFunctionXmlFiles = new LinkedHashSet<>();
    }

    @NonNull
    private ManifestInsights parseManifestInsights(@Nullable String apkPath) {
        ManifestInsights insights = new ManifestInsights();

        // API 35+: official PackageManager.parseAndroidManifest(File, Function)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && apkPath != null) {
            File apkFile = new File(apkPath);
            if (apkFile.isFile()) {
                try {
                    packageManager.parseAndroidManifest(apkFile, parser -> {
                        readManifestXml(parser, insights);
                        return Boolean.TRUE;
                    });
                    return insights;
                } catch (Exception e) {
                    Log.w(TAG, "parseAndroidManifest failed for " + packageInfo.packageName, e);
                }
            }
        }

        // Fallback (API 27-34 or if file-based parse failed): open binary AndroidManifest.xml via Resources
        Resources appResources = getAppResources();
        if (appResources != null) {
            try (XmlResourceParser parser = appResources.getAssets().openXmlResourceParser("AndroidManifest.xml")) {
                readManifestXml(parser, insights);
            } catch (Exception e) {
                Log.w(TAG, "Fallback manifest parse failed for " + packageInfo.packageName, e);
            }
        }

        return insights;
    }

    private void readManifestXml(@NonNull XmlResourceParser parser, @NonNull ManifestInsights insights) {
        try {
            int eventType = parser.getEventType();
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    if ("application".equals(tag)) {
                        Boolean back = readOptionalBooleanAttr(parser, "enableOnBackInvokedCallback");
                        if (back != null) {
                            insights.enableOnBackInvokedCallback = back;
                        }
                        Boolean resizeable = readOptionalBooleanAttr(parser, "resizeableActivity");
                        if (resizeable != null) {
                            insights.resizeableActivity = resizeable;
                        }
                        Boolean enforceFilter = readOptionalBooleanAttr(parser, "enforceIntentFilter");
                        if (Boolean.TRUE.equals(enforceFilter)) {
                            insights.explicitSaferIntentFlags = true;
                        }
                    } else if ("activity".equals(tag) || "activity-alias".equals(tag)) {
                        Boolean back = readOptionalBooleanAttr(parser, "enableOnBackInvokedCallback");
                        if (Boolean.TRUE.equals(back) && insights.enableOnBackInvokedCallback == null) {
                            insights.enableOnBackInvokedCallback = true;
                        }
                        Boolean resizeable = readOptionalBooleanAttr(parser, "resizeableActivity");
                        if (resizeable != null && insights.resizeableActivity == null) {
                            insights.resizeableActivity = resizeable;
                        }
                    } else if ("service".equals(tag)) {
                        String permission = parser.getAttributeValue(ANDROID_NS, "permission");
                        if (PERM_BIND_APP_FUNCTION_SERVICE.equals(permission)) {
                            insights.hasAppFunctionService = true;
                        }
                    } else if ("property".equals(tag)) {
                        String propName = parser.getAttributeValue(ANDROID_NS, "name");
                        if (PROP_APP_FUNCTIONS_V2.equals(propName) || PROP_APP_FUNCTIONS_V1.equals(propName)) {
                            insights.hasAppFunctionService = true;
                            String value = parser.getAttributeValue(ANDROID_NS, "value");
                            if (value != null && !value.trim().isEmpty()) {
                                insights.appFunctionXmlFiles.add(value.trim());
                            }
                        }
                    } else if ("intent-filter".equals(tag)) {
                        Boolean enforceFilter = readOptionalBooleanAttr(parser, "enforceIntentFilter");
                        if (Boolean.TRUE.equals(enforceFilter)) {
                            insights.explicitSaferIntentFlags = true;
                        }
                    }
                }
                eventType = parser.next();
            }
        } catch (IOException | XmlPullParserException e) {
            Log.w(TAG, "Error reading manifest XML for " + packageInfo.packageName, e);
        }
    }

    @Nullable
    private static Boolean readOptionalBooleanAttr(@NonNull XmlResourceParser parser, @NonNull String attrName) {
        String raw = parser.getAttributeValue(ANDROID_NS, attrName);
        if (raw == null) return null;
        if ("true".equalsIgnoreCase(raw) || "1".equals(raw)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(raw) || "0".equals(raw)) return Boolean.FALSE;
        // Handle compiled boolean resource values (e.g. "-1" or "@resId")
        int idx = -1;
        for (int i = 0; i < parser.getAttributeCount(); i++) {
            if (attrName.equals(parser.getAttributeName(i))) {
                idx = i;
                break;
            }
        }
        return idx >= 0 ? parser.getAttributeBooleanValue(idx, false) : null;
    }

    private static final class AiAgentResult {
        boolean isAiReady;
        String summary = "";
        final List<AppMetadata.AiFunctionInfo> functions = new ArrayList<>();
    }

    @NonNull
    private AiAgentResult inspectAiAgentReadiness(@Nullable String apkPath,
                                                  @NonNull ManifestInsights manifest) {
        AiAgentResult result = new AiAgentResult();
        Set<String> candidateXmlFiles = new LinkedHashSet<>(manifest.appFunctionXmlFiles);

        if (manifest.hasAppFunctionService) {
            result.isAiReady = true;
        }

        // Check declared services via PackageManager.getProperty() on API 31+
        if (packageInfo.services != null) {
            for (ServiceInfo service : packageInfo.services) {
                if (service == null) continue;
                if (PERM_BIND_APP_FUNCTION_SERVICE.equals(service.permission)) {
                    result.isAiReady = true;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    ComponentName cn = new ComponentName(packageInfo.packageName, service.name);
                    String v2Val = getServiceStringProperty(PROP_APP_FUNCTIONS_V2, cn);
                    if (v2Val != null && !v2Val.isEmpty()) {
                        result.isAiReady = true;
                        candidateXmlFiles.add(v2Val);
                    }
                    String v1Val = getServiceStringProperty(PROP_APP_FUNCTIONS_V1, cn);
                    if (v1Val != null && !v1Val.isEmpty()) {
                        result.isAiReady = true;
                        candidateXmlFiles.add(v1Val);
                    }
                }
            }
        }

        // Inspect APK assets for declared or standard AppFunctions XML files
        if (apkPath != null) {
            File apkFile = new File(apkPath);
            if (apkFile.isFile()) {
                try (ZipFile zipFile = new ZipFile(apkFile)) {
                    Set<String> entryPaths = new LinkedHashSet<>();
                    for (String xmlName : candidateXmlFiles) {
                        String normalized = xmlName.startsWith("assets/") ? xmlName : "assets/" + xmlName;
                        if (zipFile.getEntry(normalized) != null) {
                            entryPaths.add(normalized);
                        }
                    }

                    // Standard generated XML names (Jetpack AppFunctions)
                    if (entryPaths.isEmpty()) {
                        String[] defaults = {"assets/app_functions_v2.xml", "assets/app_functions.xml"};
                        for (String defPath : defaults) {
                            if (zipFile.getEntry(defPath) != null) {
                                entryPaths.add(defPath);
                            }
                        }
                    }

                    Set<String> seenIds = new LinkedHashSet<>();
                    for (String entryPath : entryPaths) {
                        ZipEntry entry = zipFile.getEntry(entryPath);
                        if (entry == null) continue;
                        try (InputStream is = zipFile.getInputStream(entry)) {
                            parseAppFunctionsXml(is, result, seenIds);
                        }
                    }

                    if (!result.functions.isEmpty()) {
                        result.isAiReady = true;
                    }
                } catch (IOException e) {
                    Log.w(TAG, "Unable to inspect AppFunctions XML for " + packageInfo.packageName, e);
                }
            }
        }

        return result;
    }

    @Nullable
    private String getServiceStringProperty(@NonNull String propertyName, @NonNull ComponentName componentName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        try {
            PackageManager.Property prop = packageManager.getProperty(propertyName, componentName);
            return prop.isString() ? prop.getString() : null;
        } catch (PackageManager.NameNotFoundException | SecurityException e) {
            return null;
        }
    }

    private void parseAppFunctionsXml(@NonNull InputStream inputStream,
                                      @NonNull AiAgentResult result,
                                      @NonNull Set<String> seenIds) {
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            parser.setInput(inputStream, null);

            int appFunctionDepth = -1;
            String currentId = null;
            String currentDescription = null;
            String currentDisplayDesc = null;
            String currentSchemaName = null;

            int eventType = parser.getEventType();
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    int depth = parser.getDepth();

                    if ("appfunction".equalsIgnoreCase(tag)) {
                        appFunctionDepth = depth;
                        currentId = null;
                        currentDescription = null;
                        currentDisplayDesc = null;
                        currentSchemaName = null;
                    } else if (appFunctionDepth != -1 && depth == appFunctionDepth + 1) {
                        if ("id".equalsIgnoreCase(tag)) {
                            currentId = safeNextText(parser);
                        } else if ("description".equalsIgnoreCase(tag)) {
                            currentDescription = safeNextText(parser);
                        } else if ("displayDescription".equalsIgnoreCase(tag)) {
                            currentDisplayDesc = safeNextText(parser);
                        } else if ("schemaName".equalsIgnoreCase(tag)) {
                            currentSchemaName = safeNextText(parser);
                        }
                    } else if (appFunctionDepth == -1 && result.summary.isEmpty()
                            && ("description".equalsIgnoreCase(tag)
                            || "instructions".equalsIgnoreCase(tag)
                            || "displayDescription".equalsIgnoreCase(tag))) {
                        String text = safeNextText(parser);
                        if (!text.isEmpty()) {
                            result.summary = text;
                        }
                    }
                } else if (eventType == XmlPullParser.END_TAG) {
                    if ("appfunction".equalsIgnoreCase(parser.getName())
                            && parser.getDepth() == appFunctionDepth) {
                        if (currentId != null && !currentId.isEmpty() && seenIds.add(currentId)) {
                            String displayName = formatFunctionDisplayName(currentId, currentSchemaName);
                            String desc = (currentDisplayDesc != null && !currentDisplayDesc.isEmpty())
                                    ? currentDisplayDesc
                                    : (currentDescription != null ? currentDescription : "");
                            result.functions.add(new AppMetadata.AiFunctionInfo(currentId, displayName, desc));
                        }
                        appFunctionDepth = -1;
                    }
                }
                eventType = parser.next();
            }
        } catch (IOException | XmlPullParserException e) {
            Log.w(TAG, "Failed parsing AppFunctions XML for " + packageInfo.packageName, e);
        }
    }

    @NonNull
    private static String safeNextText(@NonNull XmlPullParser parser) throws IOException, XmlPullParserException {
        String text = parser.nextText();
        return text != null ? text.trim() : "";
    }

    @NonNull
    private static String formatFunctionDisplayName(@NonNull String id, @Nullable String schemaName) {
        if (schemaName != null && !schemaName.trim().isEmpty()) {
            return schemaName.trim();
        }
        int hashIdx = id.lastIndexOf('#');
        if (hashIdx >= 0 && hashIdx < id.length() - 1) {
            return id.substring(hashIdx + 1);
        }
        int dotIdx = id.lastIndexOf('.');
        if (dotIdx >= 0 && dotIdx < id.length() - 1) {
            return id.substring(dotIdx + 1);
        }
        return id;
    }

    @Nullable
    private String resolveInspectableApkPath(@Nullable String apkAbsolutePath) {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        if (appInfo != null && appInfo.publicSourceDir != null && new File(appInfo.publicSourceDir).isFile()) {
            return appInfo.publicSourceDir;
        }
        if (appInfo != null && appInfo.sourceDir != null && new File(appInfo.sourceDir).isFile()) {
            return appInfo.sourceDir;
        }
        if (apkAbsolutePath != null && !apkAbsolutePath.isEmpty() && new File(apkAbsolutePath).isFile()) {
            return apkAbsolutePath;
        }
        return null;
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
        return (apkAbsolutePath != null && !apkAbsolutePath.isEmpty()) ? apkAbsolutePath : "NOT FOUND";
    }

    @NonNull
    public String getNativeLibraryPath() {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        String path = appInfo != null ? appInfo.nativeLibraryDir : null;
        return (path != null && !path.isEmpty()) ? path : "NOT FOUND";
    }

    public static final class SignatureInfo {
        @NonNull private final CharSequence certificates;
        @NonNull private final CharSequence signingKeys;

        public SignatureInfo(@NonNull CharSequence certificates, @NonNull CharSequence signingKeys) {
            this.certificates = certificates;
            this.signingKeys = signingKeys;
        }

        @NonNull
        public CharSequence getCertificates() {
            return certificates;
        }

        @NonNull
        public CharSequence getSigningKeys() {
            return signingKeys;
        }
    }

    @SuppressWarnings("deprecation")
    @NonNull
    public Optional<SignatureInfo> getSignatures() {
        Signature[] rawSigners;
        boolean hasMultipleSigners = false;
        boolean hasPastSigners = false;
        SigningInfo signingInfo = null;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            signingInfo = packageInfo.signingInfo;
            if (signingInfo == null) return Optional.empty();
            hasMultipleSigners = signingInfo.hasMultipleSigners();
            hasPastSigners = signingInfo.hasPastSigningCertificates();

            if (hasMultipleSigners) {
                rawSigners = signingInfo.getApkContentsSigners();
            } else {
                rawSigners = signingInfo.getSigningCertificateHistory();
                if (rawSigners == null || rawSigners.length == 0) {
                    rawSigners = signingInfo.getApkContentsSigners();
                }
            }
        } else {
            rawSigners = packageInfo.signatures;
        }

        if (rawSigners == null || rawSigners.length == 0) {
            return Optional.empty();
        }

        // Filter out any null entries first so counts and numbering stay accurate
        List<Signature> signers = new ArrayList<>(rawSigners.length);
        for (Signature signer : rawSigners) {
            if (signer != null) {
                signers.add(signer);
            }
        }
        if (signers.isEmpty()) {
            return Optional.empty();
        }

        int totalSigners = signers.size();
        SpannableStringBuilder signingKeys = new SpannableStringBuilder();
        SpannableStringBuilder certificates = new SpannableStringBuilder();

        // Summary headers
        appendLabeledLine(certificates, "Certificates", String.valueOf(totalSigners));
        String schemeLabel = getSigningSchemeLabel(signingInfo);
        if (schemeLabel != null) {
            appendLabeledLine(certificates, "APK Signature Scheme", schemeLabel);
        }
        if (hasMultipleSigners) {
            appendLabeledLine(certificates, "Signing Mode", "Multiple Signers");
        } else if (hasPastSigners && totalSigners > 1) {
            appendLabeledLine(certificates, "Signing Mode", "Rotated Key Lineage");
        }
        certificates.append('\n');

        if (totalSigners > 1) {
            appendLabeledLine(signingKeys, "Total Certificates", String.valueOf(totalSigners));
            signingKeys.append('\n');
        }

        MessageDigest md5;
        MessageDigest sha1;
        MessageDigest sha256;
        MessageDigest sha512;
        CertificateFactory certFactory;
        try {
            md5 = MessageDigest.getInstance("MD5");
            sha1 = MessageDigest.getInstance("SHA-1");
            sha256 = MessageDigest.getInstance("SHA-256");
            sha512 = MessageDigest.getInstance("SHA-512");
            certFactory = CertificateFactory.getInstance("X.509");
        } catch (NoSuchAlgorithmException | CertificateException e) {
            Log.e(TAG, "Failed to initialize crypto primitives", e);
            return Optional.empty();
        }

        DateFormat dateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        Date now = new Date();

        for (int i = 0; i < totalSigners; i++) {
            Signature signer = signers.get(i);
            String signerHeader = buildSignerHeader(i, totalSigners, hasMultipleSigners, hasPastSigners);
            final byte[] rawCert = signer.toByteArray();

            // 1. Signing Keys / Fingerprints
            md5.reset();
            sha1.reset();
            sha256.reset();
            sha512.reset();

            byte[] md5Digest = md5.digest(rawCert);
            byte[] sha1Digest = sha1.digest(rawCert);
            byte[] sha256Digest = sha256.digest(rawCert);
            byte[] sha512Digest = sha512.digest(rawCert);

            if (signerHeader != null) {
                appendBoldLine(signingKeys, signerHeader);
            }
            appendLabeledLine(signingKeys, "Key Hash (SHA-1 Base64)", Base64.encodeToString(sha1Digest, Base64.NO_WRAP));
            appendLabeledLine(signingKeys, "SHA-256 (Base64)", Base64.encodeToString(sha256Digest, Base64.NO_WRAP));
            appendLabeledLine(signingKeys, "MD5", hashToHex(md5Digest));
            appendLabeledLine(signingKeys, "SHA-1", hashToHex(sha1Digest));
            appendLabeledLine(signingKeys, "SHA-256", hashToHex(sha256Digest));
            appendLabeledLine(signingKeys, "SHA-512", hashToHex(sha512Digest));
            signingKeys.append('\n');

            // 2. X.509 Certificate Metadata
            if (signerHeader != null) {
                appendBoldLine(certificates, signerHeader);
            }
            try (InputStream certStream = new ByteArrayInputStream(rawCert)) {
                X509Certificate cert = (X509Certificate) certFactory.generateCertificate(certStream);

                Date notBefore = cert.getNotBefore();
                Date notAfter = cert.getNotAfter();
                String subjectDn = cert.getSubjectX500Principal() != null ? cert.getSubjectX500Principal().getName() : "";
                String issuerDn = cert.getIssuerX500Principal() != null ? cert.getIssuerX500Principal().getName() : "";
                boolean selfSigned = isSelfSigned(cert);
                boolean isDebugCert = isDebugCertificate(subjectDn, issuerDn);

                appendLabeledLine(certificates, "Type", cert.getType() + " v" + cert.getVersion());
                appendLabeledLine(certificates, "Serial Number", formatSerialNumber(cert.getSerialNumber()));
                appendLabeledLine(certificates, "Validity Status", formatValidityStatus(cert, now));
                appendLabeledLine(certificates, "Valid From", notBefore != null ? dateFormat.format(notBefore) : "Unknown");
                appendLabeledLine(certificates, "Valid Until", notAfter != null ? dateFormat.format(notAfter) : "Unknown");
                appendLabeledLine(certificates, "Signature Algorithm", formatSignatureAlgorithm(cert));

                PublicKey publicKey = cert.getPublicKey();
                if (publicKey != null) {
                    appendLabeledLine(certificates, "Public Key", formatPublicKeyInfo(publicKey));
                    byte[] encodedKey = publicKey.getEncoded();
                    if (encodedKey != null && encodedKey.length > 0) {
                        sha256.reset();
                        appendLabeledLine(certificates, "Public Key SHA-256", hashToHex(sha256.digest(encodedKey)));
                    }
                }

                appendLabeledLine(certificates, "Self-Signed", selfSigned ? "Yes" : "No");
                if (isDebugCert) {
                    appendLabeledLine(certificates, "Certificate Warning", "Signed with Android Debug Key");
                }

                String keyUsage = formatKeyUsage(cert.getKeyUsage());
                if (!keyUsage.isEmpty()) {
                    appendLabeledLine(certificates, "Key Usage", keyUsage);
                }

                int basicConstraints = cert.getBasicConstraints();
                if (basicConstraints >= 0) {
                    appendLabeledLine(
                            certificates,
                            "Basic Constraints",
                            "CA (Max Path Length: " + (basicConstraints == Integer.MAX_VALUE ? "Unlimited" : basicConstraints) + ")"
                    );
                }

                if (!subjectDn.trim().isEmpty()) {
                    certificates.append('\n');
                    appendBoldLine(certificates, "Subject");
                    appendFormattedDN(certificates, subjectDn);
                }

                if (subjectDn.equals(issuerDn)) {
                    appendLabeledLine(certificates, "Issuer", "Same as Subject");
                } else if (!issuerDn.trim().isEmpty()) {
                    certificates.append('\n');
                    appendBoldLine(certificates, "Issuer");
                    appendFormattedDN(certificates, issuerDn);
                }
                certificates.append('\n');
            } catch (CertificateException | IOException e) {
                Log.e(TAG, "Error parsing certificate #" + (i + 1) + " for " + packageInfo.packageName, e);
                certificates.append("Unable to parse X.509 certificate details\n\n");
            }
        }

        CharSequence keysResult = trimSpannable(signingKeys);
        CharSequence certsResult = trimSpannable(certificates);
        if (keysResult.length() == 0 && certsResult.length() == 0) {
            return Optional.empty();
        }

        return Optional.of(new SignatureInfo(
                certsResult.length() == 0 ? "NOT FOUND" : certsResult,
                keysResult.length() == 0 ? "NOT FOUND" : keysResult
        ));
    }

    @Nullable
    private static String buildSignerHeader(int index,
                                            int total,
                                            boolean hasMultipleSigners,
                                            boolean hasPastSigners) {
        if (total <= 1) return null;
        StringBuilder header = new StringBuilder().append(index + 1).append('.');
        if (!hasMultipleSigners && hasPastSigners) {
            // getSigningCertificateHistory() is ordered oldest -> current
            header.append(index == total - 1 ? " (Current Signer)" : " (Past / Rotated)");
        }
        return header.toString();
    }

    private static void appendLabeledLine(@NonNull SpannableStringBuilder sb,
                                          @NonNull String label,
                                          @NonNull String value) {
        int start = sb.length();
        sb.append(label).append(" : ");
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(value).append('\n');
    }

    private static void appendBoldLine(@NonNull SpannableStringBuilder sb, @NonNull String text) {
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append('\n');
    }

    @NonNull
    private static CharSequence trimSpannable(@NonNull SpannableStringBuilder sb) {
        int start = 0;
        int end = sb.length();
        while (start < end && Character.isWhitespace(sb.charAt(start))) {
            start++;
        }
        while (end > start && Character.isWhitespace(sb.charAt(end - 1))) {
            end--;
        }
        return sb.subSequence(start, end);
    }

    private void appendFormattedDN(@NonNull SpannableStringBuilder sb, @Nullable String dnString) {
        if (dnString == null || dnString.trim().isEmpty()) {
            return;
        }

        List<String> pairs = splitDnComponents(dnString);
        for (String pair : pairs) {
            int eqIdx = pair.indexOf('=');
            if (eqIdx > 0 && eqIdx < pair.length() - 1) {
                String attribute = pair.substring(0, eqIdx).trim().toUpperCase(Locale.ROOT);
                String value = unescapeDnValue(pair.substring(eqIdx + 1).trim());
                appendLabeledLine(sb, expandSignatureAbbreviation(attribute), value);
            }
        }
    }

    @Nullable
    private String getSigningSchemeLabel(@Nullable SigningInfo signingInfo) {
        String base = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && signingInfo != null) {
            switch (signingInfo.getSchemeVersion()) {
                case 1:
                    base = "v1 (JAR Signature)";
                    break;
                case 2:
                    base = "v2 (APK Signature Scheme)";
                    break;
                case 3:
                    base = "v3 (APK Signature Scheme)";
                    break;
                case 4:
                    base = "v4 (Incremental Signature)";
                    break;
                default:
                    break;
            }
        }
        if (isQuantumSafeSigned(resolveInspectableApkPath(null))) {
            return base != null ? base + " + v3.2 (Quantum-Safe)" : "v3.2 (Quantum-Safe)";
        }
        return base;
    }

    @NonNull
    private static String formatSerialNumber(@Nullable BigInteger serialNumber) {
        if (serialNumber == null) return "Unknown";
        String hex = serialNumber.toString(16).toUpperCase(Locale.ROOT);
        if ((hex.length() & 1) != 0) {
            hex = "0" + hex;
        }
        StringBuilder colonHex = new StringBuilder(hex.length() + hex.length() / 2);
        for (int i = 0; i < hex.length(); i += 2) {
            if (i > 0) colonHex.append(':');
            colonHex.append(hex, i, i + 2);
        }
        return colonHex + " (" + serialNumber + ")";
    }

    @NonNull
    private static String formatValidityStatus(@NonNull X509Certificate cert, @NonNull Date now) {
        try {
            cert.checkValidity(now);
            Date notAfter = cert.getNotAfter();
            if (notAfter != null) {
                return "Valid (" + formatRelativeDuration(notAfter.getTime() - now.getTime()) + " remaining)";
            }
            return "Valid";
        } catch (CertificateExpiredException e) {
            Date notAfter = cert.getNotAfter();
            if (notAfter != null) {
                return "Expired (" + formatRelativeDuration(now.getTime() - notAfter.getTime()) + " ago)";
            }
            return "Expired";
        } catch (CertificateNotYetValidException e) {
            Date notBefore = cert.getNotBefore();
            if (notBefore != null) {
                return "Not Yet Valid (starts in " + formatRelativeDuration(notBefore.getTime() - now.getTime()) + ")";
            }
            return "Not Yet Valid";
        }
    }

    @NonNull
    private static String formatRelativeDuration(long millis) {
        long absMillis = Math.abs(millis);
        long days = TimeUnit.MILLISECONDS.toDays(absMillis);
        if (days >= 365) {
            long years = days / 365;
            long months = (days % 365) / 30;
            return months > 0 ? years + "y " + months + "m" : years + "y";
        }
        if (days >= 30) {
            long months = days / 30;
            long remDays = days % 30;
            return remDays > 0 ? months + "m " + remDays + "d" : months + "m";
        }
        if (days > 0) {
            return days + "d";
        }
        long hours = TimeUnit.MILLISECONDS.toHours(absMillis);
        return hours > 0 ? hours + "h" : "< 1h";
    }

    @NonNull
    private static String formatSignatureAlgorithm(@NonNull X509Certificate cert) {
        String name = cert.getSigAlgName();
        String oid = cert.getSigAlgOID();
        if (name == null || name.isEmpty()) {
            return oid != null ? oid : "Unknown";
        }
        return (oid != null && !oid.isEmpty() && !oid.equals(name))
                ? name + " (" + oid + ")"
                : name;
    }

    @NonNull
    private static String formatPublicKeyInfo(@NonNull PublicKey publicKey) {
        String algorithm = publicKey.getAlgorithm();
        int bitLength = -1;

        if (publicKey instanceof RSAPublicKey) {
            bitLength = ((RSAPublicKey) publicKey).getModulus().bitLength();
        } else if (publicKey instanceof ECPublicKey) {
            ECPublicKey ecKey = (ECPublicKey) publicKey;
            if (ecKey.getParams() != null && ecKey.getParams().getCurve() != null) {
                bitLength = ecKey.getParams().getCurve().getField().getFieldSize();
            }
        } else if (publicKey instanceof DSAPublicKey) {
            DSAPublicKey dsaKey = (DSAPublicKey) publicKey;
            if (dsaKey.getParams() != null && dsaKey.getParams().getP() != null) {
                bitLength = dsaKey.getParams().getP().bitLength();
            }
        }

        return bitLength > 0 ? algorithm + " (" + bitLength + "-bit)" : algorithm;
    }

    private static boolean isSelfSigned(@NonNull X509Certificate cert) {
        if (cert.getSubjectX500Principal() == null
                || !cert.getSubjectX500Principal().equals(cert.getIssuerX500Principal())) {
            return false;
        }
        try {
            cert.verify(cert.getPublicKey());
            return true;
        } catch (Exception e) {
            // Fallback when provider lacks algorithm (e.g., newer PQC cert on older OS)
            return true;
        }
    }

    private static boolean isDebugCertificate(@NonNull String subjectDn, @NonNull String issuerDn) {
        String combined = (subjectDn + " " + issuerDn).toLowerCase(Locale.ROOT);
        return combined.contains("cn=android debug");
    }

    @NonNull
    private static String formatKeyUsage(@Nullable boolean[] keyUsage) {
        if (keyUsage == null) return "";
        String[] labels = {
                "Digital Signature", "Non-Repudiation", "Key Encipherment",
                "Data Encipherment", "Key Agreement", "Key Cert Sign",
                "CRL Sign", "Encipher Only", "Decipher Only"
        };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(keyUsage.length, labels.length); i++) {
            if (keyUsage[i]) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(labels[i]);
            }
        }
        return sb.toString();
    }

    @NonNull
    private String transformDNString(@Nullable String dnString) {
        if (dnString == null || dnString.trim().isEmpty()) {
            return "";
        }

        List<String> pairs = splitDnComponents(dnString);
        StringBuilder transformed = new StringBuilder();

        for (String pair : pairs) {
            int eqIdx = pair.indexOf('=');
            if (eqIdx > 0 && eqIdx < pair.length() - 1) {
                String attribute = pair.substring(0, eqIdx).trim().toUpperCase(Locale.ROOT);
                String value = unescapeDnValue(pair.substring(eqIdx + 1).trim());
                transformed.append(expandSignatureAbbreviation(attribute))
                        .append(" : ")
                        .append(value)
                        .append('\n');
            }
        }
        return transformed.toString();
    }

    @NonNull
    private static List<String> splitDnComponents(@NonNull String dn) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean escaped = false;
        boolean inQuotes = false;

        for (int i = 0; i < dn.length(); i++) {
            char c = dn.charAt(i);
            if (escaped) {
                current.append(c);
                escaped = false;
            } else if (c == '\\') {
                current.append(c);
                escaped = true;
            } else if (c == '"') {
                inQuotes = !inQuotes;
                current.append(c);
            } else if (c == ',' && !inQuotes) {
                parts.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (current.length() > 0) {
            parts.add(current.toString());
        }
        return parts;
    }

    @NonNull
    private static String unescapeDnValue(@NonNull String raw) {
        String val = raw;
        if (val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
            val = val.substring(1, val.length() - 1);
        }
        return val.replaceAll("\\\\(.)", "$1");
    }

    @NonNull
    private String expandSignatureAbbreviation(@NonNull String abbreviation) {
        switch (abbreviation) {
            case "E":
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
            case "S":
            case "ST":
                return "State";
            case "C":
                return "Country";
            case "STREET":
                return "Street";
            case "DC":
            case "0.9.2342.19200300.100.1.25":
                return "Domain Component";
            case "UID":
            case "0.9.2342.19200300.100.1.1":
                return "User ID";
            case "SERIALNUMBER":
                return "Subject Serial Number";
            case "T":
            case "TITLE":
                return "Title";
            case "GN":
            case "GIVENNAME":
                return "Given Name";
            case "SN":
            case "SURNAME":
                return "Surname";
            default:
                return abbreviation;
        }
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

    @Nullable
    public Drawable getHighResIcon(@Nullable String apkAbsolutePath) {
        ApplicationInfo appInfo = packageInfo.applicationInfo;
        if (appInfo != null && appInfo.icon != 0) {
            Resources appResources = getAppResources();
            if (appResources != null) {
                try {
                    Drawable hiRes = appResources.getDrawableForDensity(
                            appInfo.icon,
                            DisplayMetrics.DENSITY_XXXHIGH,
                            null
                    );
                    if (hiRes != null) {
                        return hiRes;
                    }
                } catch (Exception | OutOfMemoryError e) {
                    Log.w(TAG, "High-res icon lookup failed for " + packageInfo.packageName, e);
                }
            }
        }
        return getIcon(apkAbsolutePath);
    }

    /**
     * Call on the main thread to safely snapshot a Drawable before passing
     * the resulting Bitmap to Schedulers.io() for PNG compression.
     */
    @NonNull
    public static Bitmap renderIconToBitmap(@NonNull Drawable drawable, int maxSizePx) {
        if (drawable instanceof BitmapDrawable) {
            Bitmap src = ((BitmapDrawable) drawable).getBitmap();
            if (src != null && !src.isRecycled()) {
                // Avoid copying if it's already a small software bitmap? No—returning a copy
                // ensures we can safely recycle it off-thread without touching the ImageView's bitmap.
                Bitmap copy = src.copy(Bitmap.Config.ARGB_8888, false);
                if (copy != null) {
                    return copy;
                }
            }
        }

        int intrinsicW = drawable.getIntrinsicWidth();
        int intrinsicH = drawable.getIntrinsicHeight();
        int targetSize = (intrinsicW > 0 && intrinsicH > 0)
                ? Math.min(Math.max(intrinsicW, intrinsicH), maxSizePx)
                : maxSizePx;

        // Upscale vector/adaptive icons up to maxSizePx (e.g. 512px) for sharp export
        if (!(drawable instanceof BitmapDrawable)) {
            targetSize = maxSizePx;
        }

        Bitmap bitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        Rect oldBounds = drawable.copyBounds();
        drawable.setBounds(0, 0, targetSize, targetSize);
        drawable.draw(canvas);
        drawable.setBounds(oldBounds);

        return bitmap;
    }

    @NonNull
    public static String saveBitmapAsPng(@NonNull Context context,
                                         @NonNull Bitmap bitmap,
                                         @Nullable String appName) throws IOException {
        String baseName = sanitizeFileName(appName != null && !appName.trim().isEmpty() ? appName : "app_icon");
        String fileName = baseName + "_icon.png";

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                values.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + File.separator + "AppInfo");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);

                Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) {
                    throw new IOException("Failed to create MediaStore entry");
                }

                try (OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        throw new IOException("Failed to encode PNG");
                    }
                } catch (IOException e) {
                    resolver.delete(uri, null, null);
                    throw e;
                }

                ContentValues publishValues = new ContentValues();
                publishValues.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(uri, publishValues, null, null);

                return "Pictures/AppInfo/" + fileName;
            } else {
                if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
                    throw new IOException("External storage not mounted");
                }

                File picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
                File targetDir = new File(picturesDir, "AppInfo");
                if (!targetDir.exists() && !targetDir.mkdirs()) {
                    throw new IOException("Failed to create directory: " + targetDir.getPath());
                }

                File outFile = new File(targetDir, fileName);
                int suffix = 1;
                while (outFile.exists()) {
                    outFile = new File(targetDir, baseName + "_icon_" + suffix + ".png");
                    suffix++;
                }

                try (OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile))) {
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        throw new IOException("Failed to encode PNG");
                    }
                }

                MediaScannerConnection.scanFile(
                        context.getApplicationContext(),
                        new String[]{outFile.getAbsolutePath()},
                        new String[]{"image/png"},
                        null
                );

                return "Pictures/AppInfo/" + outFile.getName();
            }
        } finally {
            if (!bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }

    @NonNull
    public static File saveBitmapToCacheForShare(@NonNull Context context,
                                                 @NonNull Bitmap bitmap,
                                                 @Nullable String appName) throws IOException {
        String baseName = sanitizeFileName(appName != null && !appName.trim().isEmpty() ? appName : "app_icon");

        try {
            File shareDir = new File(context.getCacheDir(), "shared_icons");
            if (!shareDir.exists() && !shareDir.mkdirs()) {
                throw new IOException("Failed to create cache directory");
            }

            // Remove stale shared icons so cache never accumulates on low-storage devices
            File[] oldFiles = shareDir.listFiles();
            if (oldFiles != null) {
                for (File oldFile : oldFiles) {
                    //noinspection ResultOfMethodCallIgnored
                    oldFile.delete();
                }
            }

            File outFile = new File(shareDir, baseName + "_icon.png");
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile))) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw new IOException("Failed to encode PNG");
                }
            }
            return outFile;
        } finally {
            if (!bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }
}