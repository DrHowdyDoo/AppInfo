package com.drhowdydoo.appinfo.adapter;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.transition.AutoTransition;
import android.transition.ChangeBounds;
import android.transition.Slide;
import android.transition.TransitionManager;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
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
import com.drhowdydoo.appinfo.util.Constants;
import com.drhowdydoo.appinfo.util.Utilities;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.loadingindicator.LoadingIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;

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
        if (appDetail.getValue().getText().equalsIgnoreCase("not found")) {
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

        holder.gridBinding.btnInfo.setEnabled(isInstalled);
        holder.gridBinding.splitBtn.setEnabled(!isApk);
        holder.gridBinding.splitBtn.setVisibility(isExtractingApk ? View.INVISIBLE : View.VISIBLE);
        holder.gridBinding.extractApkLoadingIndicator.setVisibility(isExtractingApk ? View.VISIBLE : View.INVISIBLE);

        setUpClickListeners(holder);
    }

    private void setUpClickListeners(@NonNull HeaderViewHolder holder) {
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

        holder.gridBinding.expandMoreOrLessFilled.setOnClickListener(v -> {
            int nextVisibility = holder.gridBinding.btnUninstallApp.getVisibility() == View.VISIBLE
                    ? View.INVISIBLE
                    : View.VISIBLE;
            TransitionManager.beginDelayedTransition(
                    holder.gridBinding.containerSplitBtnOptions,
                    new Slide(Gravity.TOP)
            );
            holder.gridBinding.btnUninstallApp.setVisibility(nextVisibility);
        });

        holder.gridBinding.btnUninstallApp.setOnClickListener(v -> {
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
        });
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