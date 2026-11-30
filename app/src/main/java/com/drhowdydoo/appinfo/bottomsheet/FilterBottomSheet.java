package com.drhowdydoo.appinfo.bottomsheet;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;

import com.drhowdydoo.appinfo.R;
import com.drhowdydoo.appinfo.databinding.BottomSheetFilterApkBinding;
import com.drhowdydoo.appinfo.databinding.BottomSheetFilterBinding;
import com.drhowdydoo.appinfo.fragment.ApkFragment;
import com.drhowdydoo.appinfo.fragment.AppFragment;
import com.drhowdydoo.appinfo.util.Constants;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

public class FilterBottomSheet extends BottomSheetDialogFragment implements View.OnClickListener {

    private Fragment fragment;

    public FilterBottomSheet(Fragment fragment) {
        this.fragment = fragment;
    }

    public FilterBottomSheet() {
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
            BottomSheetBehavior<FrameLayout> behavior = dialog.getBehavior();
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        if (fragment == null) {
            dismiss();
            return new View(requireContext());
        }

        if (fragment instanceof AppFragment) {
            BottomSheetFilterBinding binding = BottomSheetFilterBinding.inflate(inflater, container, false);
            AppFragment appFragment = (AppFragment) fragment;

            binding.btnFilterAllApps.setOnClickListener(this);
            binding.btnFilterSystemApps.setOnClickListener(this);
            binding.btnFilterNonSystemApps.setOnClickListener(this);
            binding.btnFilterAiAgentReady.setOnClickListener(this);
            binding.btnFilterArchivedApps.setOnClickListener(this);
            binding.btnFilterNonPlaystoreApps.setOnClickListener(this);

            bindAppCountsAndSelection(binding, appFragment);
            return binding.getRoot();
        } else if (fragment instanceof ApkFragment) {
            BottomSheetFilterApkBinding binding = BottomSheetFilterApkBinding.inflate(inflater, container, false);
            ApkFragment apkFragment = (ApkFragment) fragment;

            binding.btnFilterAllApks.setOnClickListener(this);
            binding.btnFilterInstalledApks.setOnClickListener(this);
            binding.btnFilterNotInstalledApks.setOnClickListener(this);

            bindApkCountsAndSelection(binding, apkFragment);
            return binding.getRoot();
        } else {
            dismiss();
            return new View(requireContext());
        }
    }

    private void bindAppCountsAndSelection(@NonNull BottomSheetFilterBinding binding, @NonNull AppFragment appFragment) {
        AppFragment.FilterCounts counts = appFragment.getFilterCounts();
        int activeFilter = appFragment.getFilterState();

        binding.tvCountAllApps.setText(String.valueOf(counts.all));
        binding.tvCountSystemApps.setText(String.valueOf(counts.system));
        binding.tvCountNonSystemApps.setText(String.valueOf(counts.nonSystem));
        binding.tvCountAiAgentReady.setText(String.valueOf(counts.aiAgentReady));
        binding.tvCountArchivedApps.setText(String.valueOf(counts.archived));
        binding.tvCountNonPlaystoreApps.setText(String.valueOf(counts.sideloaded));

        applyCardState(
                binding.btnFilterAllApps, binding.ivAllApps, binding.tvAllAppsLabel, null,
                binding.badgeAllApps, binding.tvCountAllApps,
                activeFilter == Constants.NO_FILTER
        );
        applyCardState(
                binding.btnFilterSystemApps, binding.ivSystemApps, binding.tvSystemAppsLabel, null,
                binding.badgeSystemApps, binding.tvCountSystemApps,
                activeFilter == Constants.FILTER_SYSTEM_APPS
        );
        applyCardState(
                binding.btnFilterNonSystemApps, binding.ivNonSystemApps, binding.tvNonSystemAppsLabel, null,
                binding.badgeNonSystemApps, binding.tvCountNonSystemApps,
                activeFilter == Constants.FILTER_NON_SYSTEM_APPS
        );
        applyCardState(
                binding.btnFilterAiAgentReady, binding.ivAiAgentReady, binding.tvAiAgentReadyLabel, binding.tvAiAgentReadySub,
                binding.badgeAiAgentReady, binding.tvCountAiAgentReady,
                activeFilter == Constants.FILTER_AI_AGENT_READY
        );
        applyCardState(
                binding.btnFilterArchivedApps, binding.ivArchivedApps, binding.tvArchivedAppsLabel, null,
                binding.badgeArchivedApps, binding.tvCountArchivedApps,
                activeFilter == Constants.FILTER_ARCHIVED_APPS
        );
        applyCardState(
                binding.btnFilterNonPlaystoreApps, binding.ivNonPlaystoreApps, binding.tvNonPlaystoreAppsLabel, binding.tvNonPlaystoreAppsSub,
                binding.badgeNonPlaystoreApps, binding.tvCountNonPlaystoreApps,
                activeFilter == Constants.FILTER_NON_PLAYSTORE_APPS
        );
    }

    private void bindApkCountsAndSelection(@NonNull BottomSheetFilterApkBinding binding, @NonNull ApkFragment apkFragment) {
        ApkFragment.ApkFilterCounts counts = apkFragment.getFilterCounts();
        int activeFilter = apkFragment.getFilterState();

        binding.tvCountAllApks.setText(String.valueOf(counts.all));
        binding.tvCountInstalledApks.setText(String.valueOf(counts.installed));
        binding.tvCountNotInstalledApks.setText(String.valueOf(counts.notInstalled));

        applyCardState(
                binding.btnFilterAllApks, binding.ivAllApks, binding.tvAllApksLabel, null,
                binding.badgeAllApks, binding.tvCountAllApks,
                activeFilter == Constants.NO_FILTER
        );
        applyCardState(
                binding.btnFilterInstalledApks, binding.ivInstalledApks, binding.tvInstalledApksLabel, null,
                binding.badgeInstalledApks, binding.tvCountInstalledApks,
                activeFilter == Constants.FILTER_INSTALLED_APKS
        );
        applyCardState(
                binding.btnFilterNotInstalledApks, binding.ivNotInstalledApks, binding.tvNotInstalledApksLabel, null,
                binding.badgeNotInstalledApks, binding.tvCountNotInstalledApks,
                activeFilter == Constants.FILTER_NOT_INSTALLED_APKS
        );
    }

    private void applyCardState(
            @NonNull MaterialCardView card,
            @NonNull ImageView icon,
            @NonNull TextView label,
            @Nullable TextView subtitle,
            @NonNull MaterialCardView badge,
            @NonNull TextView countText,
            boolean isSelected
    ) {
        int cardBg = MaterialColors.getColor(
                card,
                isSelected
                        ? com.google.android.material.R.attr.colorSecondaryContainer
                        : com.google.android.material.R.attr.colorSurfaceContainerHigh
        );
        int titleColor = MaterialColors.getColor(
                card,
                isSelected
                        ? com.google.android.material.R.attr.colorOnSecondaryContainer
                        : com.google.android.material.R.attr.colorOnSurface
        );
        int subColor = MaterialColors.getColor(
                card,
                isSelected
                        ? com.google.android.material.R.attr.colorOnSecondaryContainer
                        : com.google.android.material.R.attr.colorOnSurfaceVariant
        );
        int badgeBg = MaterialColors.getColor(
                card,
                isSelected
                        ? com.google.android.material.R.attr.colorPrimaryFixed
                        : com.google.android.material.R.attr.colorSurfaceContainerHighest
        );
        int badgeTextColor = MaterialColors.getColor(
                card,
                isSelected
                        ? com.google.android.material.R.attr.colorOnPrimaryFixed
                        : com.google.android.material.R.attr.colorOnSurfaceVariant
        );

        card.setCardBackgroundColor(cardBg);
        label.setTextColor(titleColor);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(subColor));
        if (subtitle != null) {
            subtitle.setTextColor(subColor);
        }
        badge.setCardBackgroundColor(badgeBg);
        countText.setTextColor(badgeTextColor);
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();

        if (fragment instanceof AppFragment) {
            AppFragment appFragment = (AppFragment) fragment;
            if (id == R.id.btnFilterAllApps) {
                appFragment.filter(Constants.NO_FILTER);
            } else if (id == R.id.btnFilterSystemApps) {
                appFragment.filter(Constants.FILTER_SYSTEM_APPS);
            } else if (id == R.id.btnFilterNonSystemApps) {
                appFragment.filter(Constants.FILTER_NON_SYSTEM_APPS);
            } else if (id == R.id.btnFilterAiAgentReady) {
                appFragment.filter(Constants.FILTER_AI_AGENT_READY);
            } else if (id == R.id.btnFilterArchivedApps) {
                appFragment.filter(Constants.FILTER_ARCHIVED_APPS);
            } else if (id == R.id.btnFilterNonPlaystoreApps) {
                appFragment.filter(Constants.FILTER_NON_PLAYSTORE_APPS);
            }
        } else if (fragment instanceof ApkFragment) {
            ApkFragment apkFragment = (ApkFragment) fragment;
            if (id == R.id.btnFilterInstalledApks) {
                apkFragment.filter(Constants.FILTER_INSTALLED_APKS);
            } else if (id == R.id.btnFilterNotInstalledApks) {
                apkFragment.filter(Constants.FILTER_NOT_INSTALLED_APKS);
            } else if (id == R.id.btnFilterAllApks) {
                apkFragment.filter(Constants.NO_FILTER);
            }
        }

        dismiss();
    }
}