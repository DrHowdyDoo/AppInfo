package com.drhowdydoo.appinfo.adapter;

import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.TextUtils;
import android.transition.AutoTransition;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.RecyclerView;

import com.drhowdydoo.appinfo.AppDetailsActivity;
import com.drhowdydoo.appinfo.R;
import com.drhowdydoo.appinfo.bottomsheet.ShareBottomSheet;
import com.drhowdydoo.appinfo.databinding.AppDeatilsListBinding;
import com.drhowdydoo.appinfo.databinding.AppDetailsGridLayoutBinding;
import com.drhowdydoo.appinfo.model.AppDetailItem;
import com.drhowdydoo.appinfo.model.AppMetadata;
import com.drhowdydoo.appinfo.util.ApkExtractor;
import com.drhowdydoo.appinfo.util.AppDetailsManager;
import com.drhowdydoo.appinfo.util.ArchiveStatusReceiver;
import com.drhowdydoo.appinfo.util.Constants;
import com.drhowdydoo.appinfo.util.Utilities;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.loadingindicator.LoadingIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.RelativeCornerSize;
import com.google.android.material.shape.ShapeAppearanceModel;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class AppDetailsListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final String TAG = "AppDetailsListAdapter";
    private static final int VIEW_TYPE_HEADER = 0;
    private static final int VIEW_TYPE_ITEM = 1;

    private final Context context;
    private final List<Object> appDetails;
    private final ActivityResultLauncher<Intent> activityResultLauncher;
    private final CompositeDisposable disposables = new CompositeDisposable();

    private String appName;
    private String apkFilePath;
    private String apkAbsolutePath;
    private boolean isInstalled;
    private boolean isApk;
    private boolean isSplitApp;
    private PackageInfo packageInfo;

    private boolean isExtractingApk = false;
    private boolean isExtractingFonts = false;
    private PopupWindow activeSplitMenuPopup;

    public AppDetailsListAdapter(List<Object> appDetails,
                                 Context context,
                                 ActivityResultLauncher<Intent> activityResultLauncher) {
        this.appDetails = appDetails;
        this.context = context;
        this.activityResultLauncher = activityResultLauncher;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_HEADER) {
            return new HeaderViewHolder(AppDetailsGridLayoutBinding.inflate(inflater, parent, false));
        }
        return new ItemViewHolder(AppDeatilsListBinding.inflate(inflater, parent, false));
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? VIEW_TYPE_HEADER : VIEW_TYPE_ITEM;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder.getItemViewType() == VIEW_TYPE_HEADER) {
            setHeader((HeaderViewHolder) holder, position);
        } else {
            bindDetailItem((ItemViewHolder) holder, (AppDetailItem) appDetails.get(position));
        }
    }

    private void bindDetailItem(@NonNull ItemViewHolder holder, @NonNull AppDetailItem appDetail) {
        holder.icon.setImageResource(appDetail.getIcon());
        holder.tvTitle.setText(appDetail.getTitle());
        holder.tvValue.setText(appDetail.getValue().getText());

        bindFontSection(holder, appDetail);
        bindExpandSection(holder, appDetail);
    }

    private void bindFontSection(@NonNull ItemViewHolder holder, @NonNull AppDetailItem appDetail) {
        if (!appDetail.isFontItem()) {
            holder.progressBar.setVisibility(View.GONE);
            holder.fontBtnContainer.setVisibility(View.GONE);
            holder.btnExtractFont.setVisibility(View.GONE);
            holder.fontExtractionIndicator.setVisibility(View.GONE);
            holder.fileIcon.setVisibility(View.GONE);
            holder.btnExtractFont.setOnClickListener(null);
            return;
        }

        if (appDetail.getValue().isValueEmpty()) {
            holder.progressBar.setVisibility(View.VISIBLE);
            holder.fontBtnContainer.setVisibility(View.GONE);
            holder.btnExtractFont.setVisibility(View.GONE);
            holder.fontExtractionIndicator.setVisibility(View.GONE);
            holder.fileIcon.setVisibility(View.GONE);
            holder.btnExtractFont.setOnClickListener(null);
            return;
        }

        holder.progressBar.setVisibility(View.GONE);
        if (appDetail.getValue().getPlainText().equalsIgnoreCase("not found")) {
            holder.fontBtnContainer.setVisibility(View.GONE);
            holder.btnExtractFont.setVisibility(View.GONE);
            holder.fontExtractionIndicator.setVisibility(View.GONE);
            holder.fileIcon.setVisibility(View.GONE);
            holder.btnExtractFont.setOnClickListener(null);
        } else {
            holder.fontBtnContainer.setVisibility(View.VISIBLE);
            holder.btnExtractFont.setVisibility(View.VISIBLE);
            holder.btnExtractFont.setEnabled(!isExtractingFonts);
            holder.fontExtractionIndicator.setVisibility(isExtractingFonts ? View.VISIBLE : View.GONE);
            holder.fileIcon.setVisibility(isExtractingFonts ? View.VISIBLE : View.GONE);
            holder.btnExtractFont.setOnClickListener(v -> {
                int adapterPos = holder.getBindingAdapterPosition();
                if (adapterPos != RecyclerView.NO_POSITION) {
                    extractFont(adapterPos);
                }
            });
        }
    }

    private void bindExpandSection(@NonNull ItemViewHolder holder, @NonNull AppDetailItem appDetail) {
        int lineCount = appDetail.getValue().getCount();
        boolean isExpandable = lineCount > Constants.EXPENDABLE_TEXT_VIEW_MAX_LINES;

        applyExpandState(holder, appDetail, isExpandable);

        if (isExpandable) {
            holder.btnExpandView.setOnClickListener(v -> {
                int adapterPos = holder.getBindingAdapterPosition();
                if (adapterPos == RecyclerView.NO_POSITION) return;

                appDetail.setExpanded(!appDetail.isExpanded());
                TransitionManager.beginDelayedTransition(holder.horizontalScrollView, new AutoTransition());
                applyExpandState(holder, appDetail, true);
            });
        } else {
            holder.btnExpandView.setOnClickListener(null);
        }
    }

    private void applyExpandState(@NonNull ItemViewHolder holder,
                                  @NonNull AppDetailItem appDetail,
                                  boolean isExpandable) {
        if (!isExpandable) {
            holder.tvValue.setMaxLines(Integer.MAX_VALUE);
            holder.tvExpandIndicator.setVisibility(View.GONE);
            holder.btnExpandView.setVisibility(View.GONE);
            return;
        }

        holder.btnExpandView.setVisibility(View.VISIBLE);
        if (appDetail.isExpanded()) {
            holder.btnExpandView.setIcon(ContextCompat.getDrawable(context, R.drawable.round_expand_less_24));
            holder.tvValue.setMaxLines(Integer.MAX_VALUE);
            holder.tvExpandIndicator.setVisibility(View.GONE);
        } else {
            holder.btnExpandView.setIcon(ContextCompat.getDrawable(context, R.drawable.round_expand_more_24));
            holder.tvValue.setMaxLines(Constants.EXPENDABLE_TEXT_VIEW_MAX_LINES);
            holder.tvExpandIndicator.setVisibility(View.VISIBLE);
        }
    }

    public void setPackageInfo(PackageInfo packageInfo) {
        this.packageInfo = packageInfo;
    }

    private void setHeader(@NonNull HeaderViewHolder holder, int position) {
        AppMetadata appMetadata = (AppMetadata) appDetails.get(position);
        holder.gridBinding.tvCategoryValue.setText(appMetadata.getCategory());
        holder.gridBinding.tvMinSdkValue.setText(appMetadata.getMinSdk());
        holder.gridBinding.tvTargetSdkValue.setText(appMetadata.getTargetSdk());
        holder.gridBinding.tvSourceValue.setText(appMetadata.getSource());
        holder.gridBinding.tvInstalledDtValue.setText(appMetadata.getInstallDt());
        holder.gridBinding.tvUpdatedDtValue.setText(appMetadata.getUpdatedDt());
        holder.gridBinding.tvPackageNameValue.setText(appMetadata.getPackageName());
        holder.gridBinding.tvMainClassValue.setText(appMetadata.getMainClass());
        holder.gridBinding.tvThemeValue.setText(appMetadata.getTheme());
        holder.gridBinding.tvColorValue.setText(appMetadata.getColors());

        bindMetadataBadges(
                holder.gridBinding.cardPlatformBadges,
                holder.gridBinding.chipGroupBadges,
                appMetadata
        );

        holder.gridBinding.btnInfo.setEnabled(isInstalled);
        holder.gridBinding.btnExtractApk.setEnabled(!isApk && !appMetadata.isArchived());
        holder.gridBinding.expandMoreOrLessFilled.setEnabled(packageInfo != null);
        holder.gridBinding.splitBtn.setVisibility(isExtractingApk ? View.INVISIBLE : View.VISIBLE);
        holder.gridBinding.extractApkLoadingIndicator.setVisibility(isExtractingApk ? View.VISIBLE : View.INVISIBLE);

        setUpClickListeners(holder, appMetadata);
        setUpCopyListeners(holder);
    }

    private void setUpCopyListeners(@NonNull HeaderViewHolder holder) {
        var b = holder.gridBinding;
        attachCopyListener(b.cardCategory, "Category", b.tvCategoryValue);
        attachCopyListener(b.cardSource, "Source", b.tvSourceValue);
        attachCopyListener(b.cardInstalledDt, "Installed On", b.tvInstalledDtValue);
        attachCopyListener(b.cardUpdatedDt, "Last Updated On", b.tvUpdatedDtValue);
        attachCopyListener(b.cardMinSdk, "MinSDK", b.tvMinSdkValue);
        attachCopyListener(b.cardTargetSdk, "TargetSDK", b.tvTargetSdkValue);
        attachCopyListener(b.cardPackageName, "Package name", b.tvPackageNameValue);
        attachCopyListener(b.cardMainClass, "Main class", b.tvMainClassValue);
        attachCopyListener(b.cardTheme, "Theme", b.tvThemeValue);
        attachCopyListener(b.cardColor, "Primary colors", b.tvColorValue);
    }

    private void attachCopyListener(
            @NonNull View card,
            @NonNull String label,
            @NonNull TextView valueView
    ) {
        card.setOnLongClickListener(v -> {
            CharSequence rawText = valueView.getText();
            if (TextUtils.isEmpty(rawText)) {
                return false;
            }

            String textToCopy = rawText.toString().trim();
            if (textToCopy.isEmpty()) {
                return false;
            }

            Context ctx = v.getContext();
            ClipboardManager clipboard =
                    (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) {
                return false;
            }

            clipboard.setPrimaryClip(ClipData.newPlainText(label, textToCopy));

            // Android 13+ (API 33) automatically displays a system clipboard confirmation sheet
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                Toast.makeText(ctx, label + " copied", Toast.LENGTH_SHORT).show();
            }
            return true;
        });
    }

    private void bindMetadataBadges(@NonNull MaterialCardView badgesCard,
                                    @NonNull ChipGroup chipGroup,
                                    @NonNull AppMetadata metadata) {
        chipGroup.removeAllViews();

        // 1. AI Agent Readiness (High-emphasis primary pill)
        if (metadata.isAiReady()) {
            int fnCount = metadata.getAiFunctions().size();
            String label = fnCount > 0 ? "AI Ready · " + fnCount : "AI Ready";
            addBadgeChip(
                    chipGroup,
                    label,
                    R.drawable.outline_stars_24,
                    com.google.android.material.R.attr.colorPrimaryFixed,
                    com.google.android.material.R.attr.colorOnPrimary,
                    v -> showAiFunctionsDialog(metadata)
            );
        }

        // 2. Quantum-Safe Signed (Tertiary accent pill)
        if (metadata.isQuantumSafeSigned()) {
            addBadgeChip(
                    chipGroup,
                    "Quantum-Safe",
                    R.drawable.outline_vpn_key_24,
                    com.google.android.material.R.attr.colorTertiaryContainer,
                    com.google.android.material.R.attr.colorOnTertiaryContainer,
                    v -> showBadgeInfoDialog(
                            "Quantum-Safe Signed",
                            R.drawable.outline_vpn_key_24,
                            "Signed with Android 17 APK Signature Scheme v3.2 (hybrid classical + post-quantum ML-DSA signature)."
                    )
            );
        }

        // 3. Force-Stopped State (Error tonal pill)
        if (metadata.isForceStopped()) {
            addBadgeChip(
                    chipGroup,
                    "Force-Stopped",
                    R.drawable.round_visibility_off,
                    com.google.android.material.R.attr.colorErrorContainer,
                    com.google.android.material.R.attr.colorOnErrorContainer,
                    v -> showBadgeInfoDialog(
                            "Force-Stopped",
                            R.drawable.round_visibility_off,
                            "This app is currently in a stopped state. Background jobs, alarms, and implicit broadcasts won't run until you launch it again."
                    )
            );
        }

        // 4. Archived / Archivable
        if (metadata.isArchived()) {
            addBadgeChip(
                    chipGroup,
                    "Archived",
                    R.drawable.round_folder_zip_24,
                    com.google.android.material.R.attr.colorErrorContainer,
                    com.google.android.material.R.attr.colorOnErrorContainer,
                    v -> showBadgeInfoDialog(
                            "Archived App",
                            R.drawable.round_folder_zip_24,
                            "This app's APK files have been archived to save storage while keeping user data intact."
                    )
            );
        } else if (metadata.isArchivable()) {
            addBadgeChip(
                    chipGroup,
                    "Archivable",
                    R.drawable.outline_backup_24,
                    com.google.android.material.R.attr.colorSecondaryContainer,
                    com.google.android.material.R.attr.colorOnSecondaryContainer,
                    v -> showBadgeInfoDialog(
                            "Archivable",
                            R.drawable.outline_backup_24,
                            "Android can archive this app to reclaim APK storage while preserving your personal data and launcher icon."
                    )
            );
        }

        // 5. App Bubbles Support
        if (metadata.supportsAppBubbles()) {
            addBadgeChip(
                    chipGroup,
                    "App Bubbles",
                    R.drawable.round_widgets_24,
                    com.google.android.material.R.attr.colorSecondaryContainer,
                    com.google.android.material.R.attr.colorOnSecondaryContainer,
                    v -> showBadgeInfoDialog(
                            "App Bubbles Support",
                            R.drawable.round_widgets_24,
                            metadata.getAppBubblesReason()
                    )
            );
        }

        // 6. Predictive Back
        if (metadata.supportsPredictiveBack()) {
            addBadgeChip(
                    chipGroup,
                    "Predictive Back",
                    R.drawable.round_arrow_back,
                    com.google.android.material.R.attr.colorSecondaryContainer,
                    com.google.android.material.R.attr.colorOnSecondaryContainer,
                    v -> showBadgeInfoDialog(
                            "Predictive Back",
                            R.drawable.round_arrow_back,
                            metadata.getPredictiveBackReason()
                    )
            );
        }

        // 7. Safer Intents
        if (metadata.isSaferIntentsEnforced()) {
            addBadgeChip(
                    chipGroup,
                    "Safer Intents",
                    R.drawable.outline_shield_24,
                    com.google.android.material.R.attr.colorSecondaryContainer,
                    com.google.android.material.R.attr.colorOnSecondaryContainer,
                    v -> showBadgeInfoDialog(
                            "Safer Intents",
                            R.drawable.outline_shield_24,
                            metadata.getSaferIntentsReason()
                    )
            );
        }

        badgesCard.setVisibility(chipGroup.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private void addBadgeChip(@NonNull ChipGroup chipGroup,
                              @NonNull String label,
                              @DrawableRes int iconRes,
                              int bgColorAttr,
                              int contentColorAttr,
                              @NonNull View.OnClickListener onClickListener) {
        Chip chip = new Chip(context);
        chip.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
        chip.setText(label);

        chip.setShapeAppearanceModel(
                chip.getShapeAppearanceModel()
                        .toBuilder()
                        .setAllCornerSizes(new RelativeCornerSize(0.5f))
                        .build()
        );

        chip.setChipMinHeight(Utilities.dpToPx(context, 32));
        chip.setChipStartPadding(Utilities.dpToPx(context, 10));
        chip.setChipEndPadding(Utilities.dpToPx(context, 12));
        chip.setChipIconResource(iconRes);
        chip.setChipIconVisible(true);
        chip.setChipIconSize(Utilities.dpToPx(context, 15));
        chip.setIconStartPadding(Utilities.dpToPx(context, 2));
        chip.setIconEndPadding(Utilities.dpToPx(context, 4));
        chip.setTextStartPadding(Utilities.dpToPx(context, 4));
        chip.setTextEndPadding(Utilities.dpToPx(context, 2));
        chip.setEnsureMinTouchTargetSize(false);
        chip.setCheckable(false);
        chip.setClickable(true);
        chip.setChipStrokeWidth(0f);

        int bgColor = MaterialColors.getColor(chipGroup, bgColorAttr);
        int contentColor = MaterialColors.getColor(chipGroup, contentColorAttr);
        chip.setChipBackgroundColor(ColorStateList.valueOf(bgColor));
        chip.setTextColor(contentColor);
        chip.setChipIconTint(ColorStateList.valueOf(contentColor));
        chip.setOnClickListener(onClickListener);

        chipGroup.addView(chip);
    }

    private void showBadgeInfoDialog(@NonNull String title,
                                     @DrawableRes int iconRes,
                                     @NonNull String message) {
        new MaterialAlertDialogBuilder(context)
                .setIcon(iconRes)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Got it", (dialog, which) -> dialog.dismiss())
                .show();
    }

    private void showAiFunctionsDialog(@NonNull AppMetadata metadata) {
        LayoutInflater inflater = LayoutInflater.from(context);
        View dialogView = inflater.inflate(R.layout.dialog_ai_functions, null);

        // 1. Summary callout
        View summaryCard = dialogView.findViewById(R.id.card_ai_summary);
        TextView tvSummary = dialogView.findViewById(R.id.tv_ai_summary);
        if (!TextUtils.isEmpty(metadata.getAiSummary())) {
            tvSummary.setText(metadata.getAiSummary());
            summaryCard.setVisibility(View.VISIBLE);
        }

        // 2. Exposed functions list or empty state
        List<AppMetadata.AiFunctionInfo> functions = metadata.getAiFunctions();
        View headerLayout = dialogView.findViewById(R.id.layout_functions_header);
        TextView tvCount = dialogView.findViewById(R.id.tv_functions_count);
        LinearLayout functionsContainer = dialogView.findViewById(R.id.container_ai_functions);
        View emptyStateCard = dialogView.findViewById(R.id.card_empty_state);

        if (functions.isEmpty()) {
            emptyStateCard.setVisibility(View.VISIBLE);
        } else {
            headerLayout.setVisibility(View.VISIBLE);
            tvCount.setText(String.valueOf(functions.size()));

            int total = functions.size();
            int itemGapPx = Math.round(dpToPx(3f));

            for (int i = 0; i < total; i++) {
                AppMetadata.AiFunctionInfo fn = functions.get(i);
                MaterialCardView itemCard = (MaterialCardView) inflater.inflate(
                        R.layout.item_ai_function, functionsContainer, false);

                applySegmentedCardShape(itemCard, i, total);

                TextView tvIndex = itemCard.findViewById(R.id.tv_fn_index);
                TextView tvName = itemCard.findViewById(R.id.tv_fn_name);
                TextView tvDesc = itemCard.findViewById(R.id.tv_fn_description);
                View idCard = itemCard.findViewById(R.id.card_fn_id);
                TextView tvId = itemCard.findViewById(R.id.tv_fn_id);

                tvIndex.setText(String.valueOf(i + 1));
                tvName.setText(fn.getDisplayName());

                if (!TextUtils.isEmpty(fn.getDescription())) {
                    tvDesc.setText(fn.getDescription());
                    tvDesc.setVisibility(View.VISIBLE);
                }

                if (!TextUtils.isEmpty(fn.getId()) && !fn.getId().equals(fn.getDisplayName())) {
                    tvId.setText(fn.getId());
                    idCard.setVisibility(View.VISIBLE);
                }

                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) itemCard.getLayoutParams();
                lp.bottomMargin = (i < total - 1) ? itemGapPx : 0;
                itemCard.setLayoutParams(lp);

                functionsContainer.addView(itemCard);
            }
        }

        new MaterialAlertDialogBuilder(context)
                .setView(dialogView)
                .setPositiveButton("Close", (dialog, which) -> dialog.dismiss())
                .show();
    }

    /**
     * Applies Material 3 Expressive segmented corners:
     * - Outer ends (first top / last bottom / single item): 20dp
     * - Inner adjacent edges: 4dp
     */
    private void applySegmentedCardShape(@NonNull MaterialCardView card, int index, int total) {
        float outer = dpToPx(20f);
        float inner = dpToPx(4f);

        float topRadius = (index == 0) ? outer : inner;
        float bottomRadius = (index == total - 1) ? outer : inner;

        ShapeAppearanceModel shapeModel = ShapeAppearanceModel.builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, topRadius)
                .setTopRightCorner(CornerFamily.ROUNDED, topRadius)
                .setBottomLeftCorner(CornerFamily.ROUNDED, bottomRadius)
                .setBottomRightCorner(CornerFamily.ROUNDED, bottomRadius)
                .build();

        card.setShapeAppearanceModel(shapeModel);
    }

    private float dpToPx(float dp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                context.getResources().getDisplayMetrics()
        );
    }

    private void setUpClickListeners(@NonNull HeaderViewHolder holder, @NonNull AppMetadata appMetadata) {
        if (!(context instanceof AppDetailsActivity)) return;
        AppDetailsActivity activity = (AppDetailsActivity) context;

        holder.gridBinding.btnInfo.setOnClickListener(v -> {
            if (packageInfo != null) {
                activity.openSystemInfo(packageInfo.packageName);
            }
        });

        holder.gridBinding.btnPlayStore.setOnClickListener(v -> {
            if (packageInfo != null) {
                activity.openInPlayStore(packageInfo.packageName);
            }
        });

        holder.gridBinding.btnShare.setOnClickListener(v -> {
            if (packageInfo == null) return;
            ShareBottomSheet shareBottomSheet = new ShareBottomSheet();
            Bundle args = new Bundle();
            args.putString("packageName", packageInfo.packageName);
            args.putString("appName", appName);
            args.putString("apkPath", isApk ? apkAbsolutePath : apkFilePath);
            args.putBoolean("isSplitApp", isSplitApp);
            args.putBoolean("isApk", isApk);
            shareBottomSheet.setArguments(args);
            shareBottomSheet.show(activity.getSupportFragmentManager(), "shareBottomSheet");
        });

        holder.gridBinding.btnExtractApk.setOnClickListener(v -> {
            if (packageInfo == null || isExtractingApk) return;
            if (!activity.checkStoragePermission()) return;
            if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
                Toast.makeText(context, "Storage not accessible", Toast.LENGTH_SHORT).show();
                return;
            }

            isExtractingApk = true;
            TransitionManager.beginDelayedTransition(holder.gridBinding.getRoot(), new ChangeBounds());
            holder.gridBinding.splitBtn.setVisibility(View.INVISIBLE);
            holder.gridBinding.extractApkLoadingIndicator.setVisibility(View.VISIBLE);
            Utilities.shouldSearchApks = true;
            activity.hideProgressBar(false);

            disposables.add(
                    Completable.fromAction(() -> ApkExtractor.extractApk(appName, packageInfo))
                            .subscribeOn(Schedulers.io())
                            .observeOn(AndroidSchedulers.mainThread())
                            .doFinally(() -> {
                                isExtractingApk = false;
                                activity.hideProgressBar(true);
                                notifyItemChanged(0);
                            })
                            .subscribe(
                                    () -> Toast.makeText(
                                            context,
                                            "APK files extracted to AppInfo folder in the root directory",
                                            Toast.LENGTH_SHORT
                                    ).show(),
                                    error -> {
                                        Log.e(TAG, "APK extraction failed", error);
                                        Toast.makeText(context, "Failed to extract APK", Toast.LENGTH_SHORT).show();
                                    }
                            )
            );
        });

        MaterialButton expandBtn = (MaterialButton) holder.gridBinding.expandMoreOrLessFilled;
        expandBtn.clearOnCheckedChangeListeners();
        expandBtn.setChecked(false);
        expandBtn.addOnCheckedChangeListener((button, isChecked) -> {
            if (isChecked) {
                showFloatingPillMenu(holder.gridBinding.splitBtn, button, appMetadata);
            } else {
                dismissActivePopup();
            }
        });
    }

    private void showFloatingPillMenu(@NonNull View anchor, @NonNull MaterialButton toggleButton, @NonNull AppMetadata appMetadata) {
        dismissActivePopup();

        LayoutInflater inflater = LayoutInflater.from(context);
        View contentView = inflater.inflate(R.layout.popup_split_btn_pills, null);

        MaterialButton pillLaunch = contentView.findViewById(R.id.pillLaunchApp);
        MaterialButton pillUninstall = contentView.findViewById(R.id.pillUninstallApp);
        MaterialButton pillArchive = contentView.findViewById(R.id.pillArchiveApp);

        boolean canArchive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                && isInstalled
                && packageInfo != null
                && !appMetadata.isArchived()
                && appMetadata.isArchivable();

        pillArchive.setVisibility(canArchive ? View.VISIBLE : View.GONE);

        // 1. Configure visibility per option
        Intent launchIntent = (isInstalled && packageInfo != null)
                ? context.getPackageManager().getLaunchIntentForPackage(packageInfo.packageName)
                : null;
        pillLaunch.setVisibility(launchIntent != null ? View.VISIBLE : View.GONE);

        pillUninstall.setVisibility((isInstalled && packageInfo != null) ? View.VISIBLE : View.GONE);

        // Collect visible pills and remove top margin on the first visible one
        List<View> visiblePills = new ArrayList<>();
        for (View pill : new View[]{pillLaunch, pillArchive, pillUninstall}) {
            if (pill.getVisibility() == View.VISIBLE) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pill.getLayoutParams();
                lp.topMargin = visiblePills.isEmpty() ? 0 : Math.round(dpToPx(6f));
                pill.setLayoutParams(lp);
                visiblePills.add(pill);
            }
        }

        if (visiblePills.isEmpty()) {
            toggleButton.setChecked(false);
            return;
        }

        // 2. Build the transparent PopupWindow
        PopupWindow popupWindow = new PopupWindow(
                contentView,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true
        );
        popupWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popupWindow.setOutsideTouchable(true);
        popupWindow.setElevation(0f); // Individual pills render their own elevation shadows
        popupWindow.setAnimationStyle(0); // Handled by our per-pill SpringAnimations

        // 3. Wire pill actions
        pillLaunch.setOnClickListener(v -> {
            popupWindow.dismiss();
            if (launchIntent != null) {
                try {
                    context.startActivity(launchIntent);
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(context, "Unable to launch app", Toast.LENGTH_SHORT).show();
                }
            }
        });

        pillArchive.setOnClickListener(v -> {
            popupWindow.dismiss();
            requestArchiveApp();
        });

        pillUninstall.setOnClickListener(v -> {
            popupWindow.dismiss();
            uninstallApp();
        });

        popupWindow.setOnDismissListener(() -> {
            if (activeSplitMenuPopup == popupWindow) {
                activeSplitMenuPopup = null;
            }
            toggleButton.setChecked(false);
        });

        // 4. Pre-hide pills before showing so frame 1 doesn't flash before the spring starts
        float startOffsetY = -dpToPx(14f);
        for (View pill : visiblePills) {
            pill.setAlpha(0f);
            pill.setScaleX(0.78f);
            pill.setScaleY(0.78f);
            pill.setTranslationY(startOffsetY);
        }

        // 5. Measure & align the visible right edge of the pills flush with splitBtn's right edge
        contentView.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int measuredWidth = contentView.getMeasuredWidth();

        int[] anchorLoc = new int[2];
        anchor.getLocationInWindow(anchorLoc);

        int x = (anchorLoc[0] + anchor.getWidth()) - measuredWidth + contentView.getPaddingEnd();
        x = Math.max(Math.round(dpToPx(4f)), x); // Keep inside screen on compact 320dp viewports

        int y = (anchorLoc[1] + anchor.getHeight()) + Math.round(dpToPx(8f)) - contentView.getPaddingTop();

        activeSplitMenuPopup = popupWindow;
        popupWindow.showAtLocation(anchor, Gravity.TOP | Gravity.START, x, y);
        applyDimBackdrop(popupWindow, 0.25f);

        // 6. Cascade pills in with M3 Expressive spring physics
        contentView.post(() -> animatePillsIn(visiblePills));
    }

    private void requestArchiveApp() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || packageInfo == null) {
            return;
        }

        Intent callbackIntent = new Intent(context, ArchiveStatusReceiver.class);
        PendingIntent statusPendingIntent = PendingIntent.getBroadcast(
                context,
                1001,
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE
        );

        try {
            context.getPackageManager()
                    .getPackageInstaller()
                    .requestArchive(packageInfo.packageName, statusPendingIntent.getIntentSender());
        } catch (PackageManager.NameNotFoundException e) {
            Toast.makeText(context, "App cannot be archived", Toast.LENGTH_SHORT).show();
        } catch (SecurityException e) {
            Log.e(TAG, "Archive permission denied", e);
            Toast.makeText(context, "Archive permission not granted", Toast.LENGTH_SHORT).show();
        }
    }

    private void animatePillsIn(@NonNull List<View> pills) {
        final long staggerDelayMs = 35L;

        for (int i = 0; i < pills.size(); i++) {
            View pill = pills.get(i);
            // Scale outward from the top-right corner directly beneath the chevron
            pill.setPivotX(pill.getWidth());
            pill.setPivotY(0f);

            pill.postDelayed(() -> {
                if (!pill.isAttachedToWindow()) return;

                pill.animate()
                        .alpha(1f)
                        .setDuration(130L)
                        .start();

                startExpressiveSpring(pill, DynamicAnimation.SCALE_X, 1f);
                startExpressiveSpring(pill, DynamicAnimation.SCALE_Y, 1f);
                startExpressiveSpring(pill, DynamicAnimation.TRANSLATION_Y, 0f);
            }, i * staggerDelayMs);
        }
    }

    private void startExpressiveSpring(@NonNull View view,
                                       @NonNull DynamicAnimation.ViewProperty property,
                                       float finalValue) {
        SpringAnimation anim = new SpringAnimation(view, property, finalValue);
        SpringForce spring = new SpringForce(finalValue)
                .setDampingRatio(0.68f) // Expressive subtle bounce
                .setStiffness(550f);    // Snappy Material 3 spatial spring
        anim.setSpring(spring);
        anim.start();
    }

    private void applyDimBackdrop(@NonNull PopupWindow popupWindow, float dimAmount) {
        View root = popupWindow.getContentView().getRootView();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null || !(root.getLayoutParams() instanceof WindowManager.LayoutParams)) {
            return;
        }
        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) root.getLayoutParams();
        lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        lp.dimAmount = dimAmount;
        wm.updateViewLayout(root, lp);
    }

    private void dismissActivePopup() {
        if (activeSplitMenuPopup != null && activeSplitMenuPopup.isShowing()) {
            activeSplitMenuPopup.dismiss();
        }
        activeSplitMenuPopup = null;
    }


    private void uninstallApp() {
        if (packageInfo == null) return;
        @SuppressWarnings("deprecation")
        Intent intent = new Intent(Intent.ACTION_UNINSTALL_PACKAGE);
        intent.setData(Uri.parse("package:" + packageInfo.packageName));
        intent.putExtra(Intent.EXTRA_RETURN_RESULT, true);
        try {
            activityResultLauncher.launch(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, "Unable to launch uninstaller", Toast.LENGTH_SHORT).show();
        }
    }

    private void extractFont(int adapterPosition) {
        if (isExtractingFonts || !(context instanceof AppDetailsActivity)) return;
        if (!((AppDetailsActivity) context).checkStoragePermission()) return;

        String sourceApk = (apkFilePath != null && !apkFilePath.isEmpty()) ? apkFilePath : apkAbsolutePath;
        isExtractingFonts = true;
        notifyItemChanged(adapterPosition);

        disposables.add(
                Single.fromCallable(() -> AppDetailsManager.extractFonts(sourceApk, appName))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .doFinally(() -> {
                            isExtractingFonts = false;
                            notifyItemChanged(adapterPosition);
                        })
                        .subscribe(
                                path -> {
                                    if (path.trim().isEmpty()) {
                                        Toast.makeText(context, "Something went wrong !", Toast.LENGTH_SHORT).show();
                                    } else {
                                        Toast.makeText(context, "Fonts extracted to " + path, Toast.LENGTH_SHORT).show();
                                    }
                                },
                                error -> {
                                    Log.e(TAG, "Font extraction failed", error);
                                    Toast.makeText(context, "Something went wrong !", Toast.LENGTH_SHORT).show();
                                }
                        )
        );
    }

    public void addApkDetails(String appName,
                              String apkFilePath,
                              boolean isInstalled,
                              boolean isApk,
                              boolean isSplitApp,
                              String apkAbsolutePath) {
        this.appName = appName;
        this.apkFilePath = apkFilePath;
        this.isApk = isApk;
        this.isInstalled = isInstalled;
        this.isSplitApp = isSplitApp;
        this.apkAbsolutePath = apkAbsolutePath;
    }

    public void clearDisposables() {
        dismissActivePopup();
        disposables.clear();
    }

    @Override
    public int getItemCount() {
        return appDetails.size();
    }

    public static class ItemViewHolder extends RecyclerView.ViewHolder {

        public ImageView icon, fileIcon;
        public TextView tvTitle, tvValue, tvExpandIndicator;
        public MaterialCardView container;
        public HorizontalScrollView horizontalScrollView;
        public LoadingIndicator progressBar;
        public LinearProgressIndicator fontExtractionIndicator;
        public Button btnExtractFont;
        public MaterialButton btnExpandView;
        public LinearLayout fontBtnContainer;

        public ItemViewHolder(@NonNull AppDeatilsListBinding binding) {
            super(binding.getRoot());
            icon = binding.icon;
            tvTitle = binding.tvTitle;
            tvValue = binding.tvValue;
            tvExpandIndicator = binding.tvExpandIndicator;
            container = binding.listContainer;
            horizontalScrollView = binding.horizontalScrollView;
            btnExtractFont = binding.btnExtractFont;
            progressBar = binding.progressBar;
            fontExtractionIndicator = binding.pbFontExtraction;
            fileIcon = binding.imgFontFile;
            fontBtnContainer = binding.fontBtnContainer;
            btnExpandView = binding.btnExpandView;
        }
    }

    public static class HeaderViewHolder extends RecyclerView.ViewHolder {

        public AppDetailsGridLayoutBinding gridBinding;

        public HeaderViewHolder(@NonNull AppDetailsGridLayoutBinding binding) {
            super(binding.getRoot());
            gridBinding = binding;
        }
    }
}