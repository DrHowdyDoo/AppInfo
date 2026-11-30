package com.drhowdydoo.appinfo;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.drhowdydoo.appinfo.adapter.AppDetailsListAdapter;
import com.drhowdydoo.appinfo.databinding.ActivityAppDetailsBinding;
import com.drhowdydoo.appinfo.model.AppDetailItem;
import com.drhowdydoo.appinfo.model.AppMetadata;
import com.drhowdydoo.appinfo.model.BundleInfo;
import com.drhowdydoo.appinfo.model.LRUCache;
import com.drhowdydoo.appinfo.model.StringCount;
import com.drhowdydoo.appinfo.util.AppDetailsManager;
import com.drhowdydoo.appinfo.util.AppIconShape;
import com.drhowdydoo.appinfo.util.Constants;
import com.drhowdydoo.appinfo.util.Utilities;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class AppDetailsActivity extends AppCompatActivity {

    private static final String TAG = "AppDetailsActivity";
    private static final String LOADING_PLACEHOLDER = "loading • • • • •";

    private static final int IDX_HEADER = 0;
    private static final int IDX_PERMISSIONS = 1;
    private static final int IDX_ACTIVITIES = 2;
    private static final int IDX_FONTS = 3;
    private static final int IDX_RECEIVERS = 4;
    private static final int IDX_SERVICES = 5;
    private static final int IDX_PROVIDERS = 6;
    private static final int IDX_FEATURES = 7;
    private static final int IDX_SIGNATURES = 12;
    private static final int IDX_FINGERPRINTS = 13;

    private final List<Object> appDetails = new ArrayList<>();
    private final CompositeDisposable disposables = new CompositeDisposable();

    private ActivityAppDetailsBinding binding;
    private AppDetailsManager appDetailsManager;
    private AppDetailsListAdapter adapter;
    private LRUCache lruCache;

    private boolean isApk = false;
    private String apkAbsolutePath = "";
    private boolean isSplitApp = false;
    private String appName = "";
    private boolean isInstalled = true;
    private boolean permissionAskedForFirstTime = true;
    @Nullable
    private Drawable currentAppIcon;
    @Nullable
    private Dialog iconPreviewDialog;

    @SuppressLint("SetTextI18n")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DynamicColors.applyToActivityIfAvailable(this);
        binding = ActivityAppDetailsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        Intent intent = getIntent();
        String extraAppName = intent.getStringExtra("appName");
        appName = extraAppName != null ? extraAppName : "";
        binding.materialToolBar.setTitle(appName);

        String appVersion = intent.getStringExtra("appVersion");
        if (appVersion != null && !appVersion.trim().isEmpty()) {
            binding.tvVersion.setText("v" + appVersion);
        }

        isSplitApp = intent.getBooleanExtra("isSplitApp", false);
        binding.imgSplitIndicator.setVisibility(isSplitApp ? View.VISIBLE : View.GONE);
        binding.imgIcon.setOnClickListener(v -> showEnlargedIconDialog());

        isApk = intent.getBooleanExtra("isApk", false);
        String extraApkPath = intent.getStringExtra("apkAbsolutePath");
        apkAbsolutePath = extraApkPath != null ? extraApkPath : "";
        isInstalled = intent.getBooleanExtra("isInstalled", true);

        String packageName = intent.getStringExtra("packageName");
        String identifier = (isApk && !isInstalled) ? apkAbsolutePath : packageName;
        lruCache = LRUCache.getInstance();

        handleToolbarContentAlignment();

        ActivityResultLauncher<Intent> activityResultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        setResult(
                                Constants.RESULT_CODE_UNINSTALL,
                                new Intent().putExtra("appUninstalled", packageName)
                        );
                        finish();
                    }
                });

        adapter = new AppDetailsListAdapter(appDetails, this, activityResultLauncher);
        binding.recyclerView.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerView.setItemAnimator(null);
        binding.recyclerView.setHasFixedSize(true);
        binding.recyclerView.setAdapter(adapter);

        disposables.add(
                Single.fromCallable(() -> getPackageInfo(identifier))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(
                                packageInfoOpt -> {
                                    if (packageInfoOpt.isPresent()) {
                                        PackageInfo value = packageInfoOpt.get();
                                        appDetailsManager = new AppDetailsManager(this, value);
                                        String publicSourceDir = value.applicationInfo != null
                                                ? value.applicationInfo.publicSourceDir
                                                : apkAbsolutePath;
                                        adapter.addApkDetails(
                                                appName, publicSourceDir, isInstalled, isApk, isSplitApp, apkAbsolutePath
                                        );
                                        adapter.setPackageInfo(value);
                                        init(value);
                                    } else {
                                        showPackageNotFoundState();
                                    }
                                },
                                error -> {
                                    Log.e(TAG, "Failed to load package info", error);
                                    showPackageNotFoundState();
                                }
                        )
        );
    }

    private void showEnlargedIconDialog() {
        // At the very top of showEnlargedIconDialog():
        if (isFinishing() || isDestroyed() || currentAppIcon == null) return;
        if (iconPreviewDialog != null && iconPreviewDialog.isShowing()) return;

        int[] sourceLoc = new int[2];
        binding.imgIcon.getLocationOnScreen(sourceLoc);
        int sourceWidth = binding.imgIcon.getWidth();
        int sourceHeight = binding.imgIcon.getHeight();
        if (sourceWidth <= 0 || sourceHeight <= 0) return;

        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_icon_preview);
        dialog.setCancelable(false);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
            );
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0f);
            WindowCompat.setDecorFitsSystemWindows(window, false);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(lp);
            }
        }

        View scrimView = dialog.findViewById(R.id.scrimView);
        MaterialCardView iconCard = dialog.findViewById(R.id.iconCard);
        ImageView imgEnlargedIcon = dialog.findViewById(R.id.imgEnlargedIcon);
        View bottomContainer = dialog.findViewById(R.id.bottomActionContainer);
        TextView tvPreviewAppName = dialog.findViewById(R.id.tvPreviewAppName);
        MaterialButton btnSaveIcon = dialog.findViewById(R.id.btnSaveIcon);
        MaterialButton btnShareIcon = dialog.findViewById(R.id.btnShareIcon);

        imgEnlargedIcon.setImageDrawable(currentAppIcon);
        tvPreviewAppName.setText(appName);

        final int baseBottomPadding = bottomContainer.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(bottomContainer, (v, insets) -> {
            Insets navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            v.setPadding(
                    v.getPaddingLeft(),
                    v.getPaddingTop(),
                    v.getPaddingRight(),
                    baseBottomPadding + navBars.bottom
            );
            return insets;
        });

        final boolean[] isDismissing = {false};
        final float[] reverseTransform = new float[4];
        final List<SpringAnimation> activeSprings = new ArrayList<>(4);

        Runnable dismissWithAnimation = () -> {
            if (isDismissing[0]) return;
            isDismissing[0] = true;

            for (SpringAnimation spring : activeSprings) {
                spring.cancel();
            }
            activeSprings.clear();

            scrimView.animate().alpha(0f).setDuration(200L).start();
            bottomContainer.animate()
                    .alpha(0f)
                    .translationY(Utilities.dpToPx(this, 24))
                    .setDuration(160L)
                    .start();

            iconCard.animate()
                    .translationX(reverseTransform[0])
                    .translationY(reverseTransform[1])
                    .scaleX(reverseTransform[2])
                    .scaleY(reverseTransform[3])
                    .alpha(0.2f)
                    .setDuration(220L)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        binding.imgIcon.setVisibility(View.VISIBLE);
                        if (dialog.isShowing()) {
                            dialog.dismiss();
                        }
                    })
                    .start();
        };

        scrimView.setOnClickListener(v -> dismissWithAnimation.run());
        iconCard.setOnClickListener(v -> dismissWithAnimation.run());

        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                dismissWithAnimation.run();
                return true;
            }
            return false;
        });

        dialog.setOnDismissListener(d -> {
            binding.imgIcon.setVisibility(View.VISIBLE);
            if (iconPreviewDialog == dialog) {
                iconPreviewDialog = null;
            }
        });

        btnSaveIcon.setOnClickListener(v -> saveAppIconAsPng(btnSaveIcon));
        btnShareIcon.setOnClickListener(v -> shareAppIcon(btnShareIcon));

        // Hook OnPreDraw BEFORE dialog.show() so the very first drawn frame starts over imgIcon
        iconCard.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (iconCard.getWidth() == 0 || iconCard.getHeight() == 0) {
                    return true;
                }
                iconCard.getViewTreeObserver().removeOnPreDrawListener(this);

                int[] targetLoc = new int[2];
                iconCard.getLocationOnScreen(targetLoc);

                float sourceCenterX = sourceLoc[0] + sourceWidth / 2f;
                float sourceCenterY = sourceLoc[1] + sourceHeight / 2f;
                float targetCenterX = targetLoc[0] + iconCard.getWidth() / 2f;
                float targetCenterY = targetLoc[1] + iconCard.getHeight() / 2f;

                float startTransX = sourceCenterX - targetCenterX;
                float startTransY = sourceCenterY - targetCenterY;
                float startScaleX = (float) sourceWidth / iconCard.getWidth();
                float startScaleY = (float) sourceHeight / iconCard.getHeight();

                reverseTransform[0] = startTransX;
                reverseTransform[1] = startTransY;
                reverseTransform[2] = startScaleX;
                reverseTransform[3] = startScaleY;

                iconCard.setTranslationX(startTransX);
                iconCard.setTranslationY(startTransY);
                iconCard.setScaleX(startScaleX);
                iconCard.setScaleY(startScaleY);
                iconCard.setVisibility(View.VISIBLE);
                binding.imgIcon.setVisibility(View.INVISIBLE);

                scrimView.animate().alpha(1f).setDuration(220L).start();
                bottomContainer.setTranslationY(Utilities.dpToPx(AppDetailsActivity.this, 24));
                bottomContainer.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setStartDelay(80L)
                        .setDuration(220L)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();

                activeSprings.add(startPreviewSpring(iconCard, DynamicAnimation.TRANSLATION_X, 0f));
                activeSprings.add(startPreviewSpring(iconCard, DynamicAnimation.TRANSLATION_Y, 0f));
                activeSprings.add(startPreviewSpring(iconCard, DynamicAnimation.SCALE_X, 1f));
                activeSprings.add(startPreviewSpring(iconCard, DynamicAnimation.SCALE_Y, 1f));

                return true;
            }
        });

        iconPreviewDialog = dialog;
        dialog.show();
    }

    @NonNull
    private SpringAnimation startPreviewSpring(@NonNull View view,
                                               @NonNull DynamicAnimation.ViewProperty property,
                                               float finalValue) {
        SpringAnimation anim = new SpringAnimation(view, property, finalValue);
        SpringForce force = new SpringForce(finalValue)
                .setDampingRatio(0.76f)
                .setStiffness(420f);
        anim.setSpring(force);
        anim.start();
        return anim;
    }

    private void saveAppIconAsPng(@NonNull MaterialButton btnSave) {
        if (currentAppIcon == null || isFinishing() || isDestroyed()) return;

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !checkStoragePermission()) {
            return;
        }

        Bitmap snapshot;
        try {
            snapshot = AppDetailsManager.renderIconToBitmap(currentAppIcon, 512);
        } catch (Exception | OutOfMemoryError e) {
            Log.e(TAG, "Failed to render app icon bitmap", e);
            Toast.makeText(getApplicationContext(), "Failed to save icon", Toast.LENGTH_SHORT).show();
            return;
        }

        btnSave.setEnabled(false);
        btnSave.setText("Saving...");

        Context appCtx = getApplicationContext();
        disposables.add(
                Single.fromCallable(() -> AppDetailsManager.saveBitmapAsPng(appCtx, snapshot, appName))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .doFinally(() -> {
                            btnSave.setEnabled(true);
                            btnSave.setText("Save PNG");
                        })
                        .subscribe(
                                savedPath -> Toast.makeText(
                                        appCtx,
                                        "Icon saved to " + savedPath,
                                        Toast.LENGTH_SHORT
                                ).show(),
                                error -> {
                                    Log.e(TAG, "Failed to save app icon", error);
                                    Toast.makeText(appCtx, "Failed to save icon", Toast.LENGTH_SHORT).show();
                                }
                        )
        );
    }

    private void shareAppIcon(@NonNull MaterialButton btnShare) {
        if (currentAppIcon == null || isFinishing() || isDestroyed()) return;

        Bitmap snapshot;
        try {
            snapshot = AppDetailsManager.renderIconToBitmap(currentAppIcon, 512);
        } catch (Exception | OutOfMemoryError e) {
            Log.e(TAG, "Failed to render app icon bitmap", e);
            Toast.makeText(getApplicationContext(), "Failed to share icon", Toast.LENGTH_SHORT).show();
            return;
        }

        btnShare.setEnabled(false);
        Context appCtx = getApplicationContext();

        disposables.add(
                Single.fromCallable(() -> AppDetailsManager.saveBitmapToCacheForShare(appCtx, snapshot, appName))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .doFinally(() -> btnShare.setEnabled(true))
                        .subscribe(
                                iconFile -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    try {
                                        Uri contentUri = FileProvider.getUriForFile(
                                                this,
                                                getPackageName() + ".fileprovider",
                                                iconFile
                                        );

                                        Intent shareIntent = new Intent(Intent.ACTION_SEND);
                                        shareIntent.setType("image/png");
                                        shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
                                        shareIntent.setClipData(ClipData.newRawUri(appName, contentUri));
                                        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                                        startActivity(Intent.createChooser(shareIntent, "Share " + appName + " icon"));
                                    } catch (ActivityNotFoundException | IllegalArgumentException e) {
                                        Log.e(TAG, "Unable to launch share chooser", e);
                                        Toast.makeText(appCtx, "Unable to share icon", Toast.LENGTH_SHORT).show();
                                    }
                                },
                                error -> {
                                    Log.e(TAG, "Failed to share app icon", error);
                                    Toast.makeText(appCtx, "Failed to share icon", Toast.LENGTH_SHORT).show();
                                }
                        )
        );
    }

    @Override
    protected void onDestroy() {
        if (iconPreviewDialog != null && iconPreviewDialog.isShowing()) {
            iconPreviewDialog.dismiss();
        }
        iconPreviewDialog = null;
        disposables.clear();
        if (adapter != null) {
            adapter.clearDisposables();
        }
        super.onDestroy();
    }

    @SuppressLint("SetTextI18n")
    private void showPackageNotFoundState() {
        binding.recyclerView.setVisibility(View.GONE);
        binding.tvPackageNotFound.setVisibility(View.VISIBLE);
        binding.appBar.setVisibility(View.GONE);
        if (appName.toLowerCase(Locale.ROOT).startsWith("split")) {
            binding.tvPackageNotFound.setText(
                    "Split Config APK\nContains device-specific resources/configs\nNot a complete APK"
            );
            binding.tvPackageNotFound.setCompoundDrawablesWithIntrinsicBounds(
                    0, R.drawable.ic_split_config_apk, 0, 0
            );
            binding.tvPackageNotFound.setCompoundDrawableTintList(null);
        }
    }

    @SuppressWarnings("deprecation")
    private Optional<PackageInfo> getPackageInfo(@Nullable String identifier) {
        if (identifier == null || identifier.trim().isEmpty()) {
            return Optional.empty();
        }

        try {
            long flags = Constants.packageManagerFlags;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                flags |= PackageManager.GET_SIGNING_CERTIFICATES;
            }

            PackageInfo info;
            if (!appName.isEmpty() && Constants.apkBundleExtensions.contains(Utilities.getExtension(appName))) {
                BundleInfo bundleInfo = !apkAbsolutePath.isEmpty() ? lruCache.get(apkAbsolutePath) : null;
                info = (bundleInfo != null)
                        ? bundleInfo.getPackageInfo()
                        : Utilities.getBundleApkPackageInfo(this, getPackageManager(), apkAbsolutePath);
            } else if (isApk && !isInstalled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    info = getPackageManager().getPackageArchiveInfo(
                            identifier, PackageManager.PackageInfoFlags.of(flags));
                } else {
                    info = getPackageManager().getPackageArchiveInfo(identifier, (int) flags);
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    info = getPackageManager().getPackageInfo(
                            identifier,
                            PackageManager.PackageInfoFlags.of(flags | PackageManager.MATCH_ARCHIVED_PACKAGES));
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    info = getPackageManager().getPackageInfo(
                            identifier, PackageManager.PackageInfoFlags.of(flags));
                } else {
                    info = getPackageManager().getPackageInfo(identifier, (int) flags);
                }
            }

            // getPackageArchiveInfo leaves sourceDir/publicSourceDir null for uninstalled APKs
            if (info != null && info.applicationInfo != null && !apkAbsolutePath.isEmpty()) {
                if (info.applicationInfo.sourceDir == null) {
                    info.applicationInfo.sourceDir = apkAbsolutePath;
                }
                if (info.applicationInfo.publicSourceDir == null) {
                    info.applicationInfo.publicSourceDir = apkAbsolutePath;
                }
            }

            return Optional.ofNullable(info);
        } catch (PackageManager.NameNotFoundException e) {
            return Optional.empty();
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private void init(@NonNull PackageInfo packageInfo) {
        String backupAgent = packageInfo.applicationInfo != null
                ? packageInfo.applicationInfo.backupAgentName
                : null;
        String fontSourcePath = (packageInfo.applicationInfo != null
                && packageInfo.applicationInfo.publicSourceDir != null)
                ? packageInfo.applicationInfo.publicSourceDir
                : apkAbsolutePath;

        appDetails.clear();
        appDetails.add(new AppMetadata()); // IDX_HEADER (0)
        appDetails.add(new AppDetailItem(R.drawable.outline_shield_24, "Permissions", LOADING_PLACEHOLDER)); // 1
        appDetails.add(new AppDetailItem(R.drawable.outline_touch_app_24, "Activities", LOADING_PLACEHOLDER)); // 2
        appDetails.add(new AppDetailItem(R.drawable.round_fonts_24, "Fonts", "", true)); // 3
        appDetails.add(new AppDetailItem(R.drawable.round_cell_tower_24, "Broadcast receivers", LOADING_PLACEHOLDER)); // 4
        appDetails.add(new AppDetailItem(R.drawable.round__services_24, "Services", LOADING_PLACEHOLDER)); // 5
        appDetails.add(new AppDetailItem(R.drawable.outline_extension_24, "Providers", LOADING_PLACEHOLDER)); // 6
        appDetails.add(new AppDetailItem(R.drawable.outline_stars_24, "Features", LOADING_PLACEHOLDER)); // 7
        appDetails.add(new AppDetailItem(R.drawable.outline_backup_24, "Backup agent name",
                backupAgent != null ? backupAgent : "NOT SPECIFIED")); // 8
        appDetails.add(new AppDetailItem(R.drawable.outline_folder_24, "Data dir path",
                appDetailsManager.getDataDirPath())); // 9
        appDetails.add(new AppDetailItem(R.drawable.outline_source_24, "Source dir path",
                appDetailsManager.getSourceDirPath(apkAbsolutePath))); // 10
        appDetails.add(new AppDetailItem(R.drawable.outline_folder_shared_24, "Native library path",
                appDetailsManager.getNativeLibraryPath())); // 11
        appDetails.add(new AppDetailItem(R.drawable.ic_digital_certificate, "Certificates", LOADING_PLACEHOLDER)); // 12
        appDetails.add(new AppDetailItem(R.drawable.round_fingerprint_24, "Certificate fingerprints", LOADING_PLACEHOLDER)); // 13
        adapter.notifyDataSetChanged();

        // 1. App Icon
        disposables.add(
                Single.fromCallable(() -> Optional.ofNullable(appDetailsManager.getIcon(apkAbsolutePath)))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(
                                iconOpt -> iconOpt.ifPresent(drawable -> {
                                    AppIconShape.apply(binding.imgIcon, drawable);
                                    binding.imgIcon.setImageDrawable(drawable);
                                }),
                                error -> Log.e(TAG, "Failed to load app icon", error)
                        )
        );

        // 2. Header Metadata (single IO task avoids 9x scheduling overhead & shares cached Resources)
        disposables.add(
                Single.fromCallable(() -> buildMetadata(packageInfo))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(
                                appMetadata -> {
                                    appDetails.set(IDX_HEADER, appMetadata);
                                    adapter.notifyItemChanged(IDX_HEADER);
                                },
                                error -> Log.e(TAG, "Failed to load metadata", error)
                        )
        );

        // 3. In-memory PackageInfo component lists (fast background task)
        disposables.add(
                Single.fromCallable(() -> new StringCount[]{
                                appDetailsManager.getPermissions(),
                                appDetailsManager.getActivities(),
                                appDetailsManager.getBroadcastReceivers(),
                                appDetailsManager.getServices(),
                                appDetailsManager.getProviders(),
                                appDetailsManager.getFeatures()
                        })
                        .subscribeOn(Schedulers.computation())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(
                                results -> {
                                    updateDetailItem(IDX_PERMISSIONS, results[0]);
                                    updateDetailItem(IDX_ACTIVITIES, results[1]);
                                    updateDetailItem(IDX_RECEIVERS, results[2]);
                                    updateDetailItem(IDX_SERVICES, results[3]);
                                    updateDetailItem(IDX_PROVIDERS, results[4]);
                                    updateDetailItem(IDX_FEATURES, results[5]);
                                },
                                error -> Log.e(TAG, "Failed to load components", error)
                        )
        );

        // 4. Font file scan (disk IO via ZipFile)
        disposables.add(
                Single.fromCallable(() -> appDetailsManager.findFontFiles(fontSourcePath))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(
                                fonts -> updateDetailItem(IDX_FONTS, fonts),
                                error -> {
                                    Log.e(TAG, "Failed to scan fonts", error);
                                    updateDetailItem(IDX_FONTS, new StringCount("NOT FOUND", 0));
                                }
                        )
        );

        // 5. Signatures & Certificates (crypto + X.509 parsing)
        disposables.add(
                Single.fromCallable(appDetailsManager::getSignatures)
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(
                                signatureOpt -> {
                                    CharSequence certs = signatureOpt
                                            .map(AppDetailsManager.SignatureInfo::getCertificates)
                                            .orElse("NOT FOUND");
                                    CharSequence keys = signatureOpt
                                            .map(AppDetailsManager.SignatureInfo::getSigningKeys)
                                            .orElse("NOT FOUND");
                                    getAppDetail(IDX_SIGNATURES).setValue(new StringCount(certs));
                                    getAppDetail(IDX_FINGERPRINTS).setValue(new StringCount(keys));
                                    adapter.notifyItemRangeChanged(IDX_SIGNATURES, 2);
                                },
                                error -> {
                                    Log.e(TAG, "Failed to load signatures", error);
                                    getAppDetail(IDX_SIGNATURES).setValue(new StringCount("NOT FOUND"));
                                    getAppDetail(IDX_FINGERPRINTS).setValue(new StringCount("NOT FOUND"));
                                    adapter.notifyItemRangeChanged(IDX_SIGNATURES, 2);
                                }
                        )
        );

        // 1. App Icon (high-res xxxhdpi / vector)
        disposables.add(
                Single.fromCallable(() -> Optional.ofNullable(appDetailsManager.getHighResIcon(apkAbsolutePath)))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(
                                iconOpt -> iconOpt.ifPresent(drawable -> {
                                    currentAppIcon = drawable;
                                    AppIconShape.apply(binding.imgIcon, drawable);
                                    binding.imgIcon.setImageDrawable(drawable);
                                }),
                                error -> Log.e(TAG, "Failed to load app icon", error)
                        )
        );
    }

    @NonNull
    private AppMetadata buildMetadata(@NonNull PackageInfo packageInfo) {
        String category = appDetailsManager.getCategory();
        String minSdk = appDetailsManager.getMinSdk();
        String targetSdk = appDetailsManager.getTargetSdk();
        String installSource = appDetailsManager.getInstallSource();
        String installDt = appDetailsManager.getInstalledDate();
        String updatedDt = appDetailsManager.getUpdatedDate();
        String mainClass = appDetailsManager.getMainClass();
        String theme = appDetailsManager.getTheme();
        com.drhowdydoo.appinfo.model.Color color = appDetailsManager.getColors();

        int primary = color.getColorPrimary();
        int secondary = color.getColorSecondary();
        String colors;
        if ((primary == 0 && secondary == 0)
                || (primary == Color.WHITE && secondary == Color.WHITE)) {
            colors = "NOT FOUND 😅";
        } else {
            colors = String.format(Locale.ROOT, "#%08x\n#%08x", primary, secondary);
        }

        AppMetadata metadata = new AppMetadata(
                category, minSdk, targetSdk, installDt, updatedDt,
                installSource, packageInfo.packageName, mainClass, theme, colors
        );
        appDetailsManager.populatePlatformBadges(metadata, apkAbsolutePath, isInstalled);
        return metadata;
    }

    private void updateDetailItem(int index, @NonNull StringCount value) {
        if (index < 0 || index >= appDetails.size()) return;
        getAppDetail(index).setValue(value);
        adapter.notifyItemChanged(index);
    }

    public boolean checkStoragePermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED) {
            return true;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            return true;
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (!shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    && !permissionAskedForFirstTime) {
                new MaterialAlertDialogBuilder(this)
                        .setIcon(R.drawable.baseline_gpp_maybe_24)
                        .setTitle("Permission required   😅")
                        .setMessage("Storage access required to perform this action\nTo grant storage permission, please follow these steps:\n" +
                                "1. Press 'Allow' to navigate to the app's settings page\n" +
                                "2. In the settings, navigate to the 'Permissions' tab.\n" +
                                "3. Look for the 'Storage' permission and ensure it is enabled.\n")
                        .setPositiveButton("Allow", (dialog, which) -> openSystemInfo(getPackageName()))
                        .setNegativeButton("Deny", (dialog, which) -> dialog.dismiss())
                        .show();
            } else {
                permissionAskedForFirstTime = false;
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                        0
                );
            }
            return false;
        }

        new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.baseline_gpp_maybe_24)
                .setTitle("Permission required   😅")
                .setMessage("Manage external storage permission required to perform this action\n" +
                        "To grant storage permission, please follow these steps:\n" +
                        "Press 'Allow' to navigate to the ALL FILES ACCESS page for this app\n" +
                        "Then look for the 'Allow access to manage all files' permission and ensure it is enabled.\n")
                .setPositiveButton("Allow", (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    try {
                        startActivity(intent);
                    } catch (ActivityNotFoundException e) {
                        startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                    }
                })
                .setNegativeButton("Deny", (dialog, which) -> dialog.dismiss())
                .show();
        return false;
    }

    private void handleToolbarContentAlignment() {
        binding.tvVersion.post(() -> {
            if (binding.tvVersion.getLineCount() > 1) {
                binding.collapsingToolBar.setExpandedTitleMarginBottom(Utilities.dpToPx(this, 58));
                CollapsingToolbarLayout.LayoutParams layoutParams =
                        (CollapsingToolbarLayout.LayoutParams) binding.tvVersion.getLayoutParams();
                layoutParams.bottomMargin = Utilities.dpToPx(this, 10);
                binding.tvVersion.setLayoutParams(layoutParams);
            }
        });
    }

    public void openSystemInfo(String packageName) {
        Intent systemInfo = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        systemInfo.setData(Uri.parse("package:" + packageName));
        try {
            startActivity(systemInfo);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Unable to open system info", Toast.LENGTH_SHORT).show();
        }
    }

    public void openInPlayStore(String packageName) {
        Intent intent = new Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=" + packageName)
        );
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app available to open Play Store link", Toast.LENGTH_SHORT).show();
        }
    }

    private AppDetailItem getAppDetail(int index) {
        return (AppDetailItem) appDetails.get(index);
    }

    public void hideProgressBar(boolean hide) {
        binding.progressBar.setVisibility(hide ? View.GONE : View.VISIBLE);
    }
}