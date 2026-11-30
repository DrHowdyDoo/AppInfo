package com.drhowdydoo.appinfo.adapter;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.content.Context;
import android.content.Intent;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityOptionsCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.request.RequestOptions;
import com.drhowdydoo.appinfo.AppDetailsActivity;
import com.drhowdydoo.appinfo.R;
import com.drhowdydoo.appinfo.databinding.AppListItemBinding;
import com.drhowdydoo.appinfo.model.AppInfo;
import com.drhowdydoo.appinfo.util.AppInfoDiffCallback;
import com.drhowdydoo.appinfo.util.Constants;
import com.drhowdydoo.appinfo.util.TimeFormatter;

import java.text.DateFormat;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class AppRecyclerViewAdapter extends RecyclerView.Adapter<AppRecyclerViewAdapter.ViewHolder> {

    // Apply Glide's circle crop only to icons that do not already carry an Android/OEM mask.
    // AdaptiveIconDrawable is masked by the device at draw time (circle on some devices,
    // squircle on Xiaomi/MIUI), while some OEMs return a pre-masked BitmapDrawable.
    private static final RequestOptions CIRCULAR_ICON_OPTIONS = new RequestOptions()
            .circleCrop()
            .error(R.drawable.round_pest_24);

    private static final RequestOptions NATIVE_ICON_OPTIONS = new RequestOptions()
            .dontTransform()
            .error(R.drawable.round_pest_24);

    private static final int ICON_SAMPLE_SIZE = 48;
    private static final int CORNER_SAMPLE_SIZE = 12;
    private static final float TRANSPARENT_CORNER_RATIO = 0.30f;
    private static final int OPAQUE_ALPHA_THRESHOLD = 250;
    private static final Map<Drawable, Boolean> NATIVE_MASK_CACHE = new WeakHashMap<>();

    private final List<AppInfo> appInfoList;
    private final Context context;
    private final HashSet<Integer> flagSet = new HashSet<>();
    private final ActivityResultLauncher<Intent> activityResultLauncher;
    private final RequestManager glide;
    private final DateFormat dateFormat = DateFormat.getDateInstance();

    public AppRecyclerViewAdapter(Context context,
                                  List<AppInfo> appInfoList,
                                  ActivityResultLauncher<Intent> activityResultLauncher) {
        this.appInfoList = appInfoList != null ? new ArrayList<>(appInfoList) : new ArrayList<>();
        this.context = context;
        this.activityResultLauncher = activityResultLauncher;
        this.glide = Glide.with(context);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        AppListItemBinding appListItemBinding = AppListItemBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false
        );
        return new ViewHolder(appListItemBinding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppInfo appInfo = appInfoList.get(position);

        holder.tvAppName.setText(appInfo.getAppName() != null ? appInfo.getAppName() : "");
        holder.tvAppSize.setText(Formatter.formatFileSize(context, appInfo.getSize()));

        Drawable appIcon = appInfo.getAppIcon();
        if (appIcon == null) {
            glide.load(R.drawable.round_pest_24)
                    .apply(CIRCULAR_ICON_OPTIONS)
                    .into(holder.imgAppIcon);
        } else {
            RequestOptions iconOptions = hasNativeMask(appIcon, context.getResources())
                    ? NATIVE_ICON_OPTIONS
                    : CIRCULAR_ICON_OPTIONS;

            glide.load(appIcon)
                    .apply(iconOptions)
                    .into(holder.imgAppIcon);
        }

        holder.tvAppStats.setVisibility(View.VISIBLE);
        holder.dotSeperator.setVisibility(View.VISIBLE);

        if (flagSet.contains(Constants.SHOW_LAST_USED_TIME)) {
            holder.tvAppStats.setText(TimeFormatter.format(appInfo.getLastTimeUsed(), "Used"));
        } else if (flagSet.contains(Constants.HIDE_APP_STATS)) {
            holder.tvAppStats.setText(TimeFormatter.formatDuration(appInfo.getTotalForegroundTime()));
        } else if (flagSet.contains(Constants.SHOW_INSTALL_DATE)) {
            long installTimestamp = appInfo.getInstallTmStamp();
            if (installTimestamp == Constants.INSTALL_TIMESTAMP_NOT_AVAILABLE || installTimestamp <= 0) {
                holder.tvAppStats.setText("Install date unavailable");
            } else {
                holder.tvAppStats.setText("Installed on " + dateFormat.format(installTimestamp));
            }
        } else {
            holder.tvAppStats.setText(TimeFormatter.format(appInfo.getAppLastUpdateTime(), "Updated"));
        }

        String version = appInfo.getAppVersion();
        if (version != null && !version.isEmpty()) {
            holder.tvAppVersion.setText(Character.isDigit(version.charAt(0)) ? "v" + version : version);
        } else {
            holder.tvAppVersion.setText("N/A");
        }

        holder.imgSplitApp.setVisibility(appInfo.isSplitApp() ? View.VISIBLE : View.GONE);
        holder.tvSystemApp.setVisibility(appInfo.isSystemApp() ? View.VISIBLE : View.GONE);
    }

    /**
     * Returns true when the drawable already has a device/OEM mask and must not be
     * passed through Glide's bitmap circleCrop transformation.
     */
    private static boolean hasNativeMask(@NonNull Drawable source, @NonNull Resources resources) {
        if (source instanceof AdaptiveIconDrawable) {
            return true;
        }

        synchronized (NATIVE_MASK_CACHE) {
            Boolean cached = NATIVE_MASK_CACHE.get(source);
            if (cached != null) {
                return cached;
            }
        }

        boolean masked = hasTransparentCorners(source, resources);
        synchronized (NATIVE_MASK_CACHE) {
            NATIVE_MASK_CACHE.put(source, masked);
        }
        return masked;
    }

    /**
     * Some package managers expose their already-masked app icon as a bitmap rather than
     * an AdaptiveIconDrawable. Detect that case by inspecting the rendered corner alpha.
     */
    private static boolean hasTransparentCorners(@NonNull Drawable source, @NonNull Resources resources) {
        Bitmap sample = Bitmap.createBitmap(
                ICON_SAMPLE_SIZE, ICON_SAMPLE_SIZE, Bitmap.Config.ARGB_8888);
        Drawable drawable = source;
        Drawable.ConstantState constantState = source.getConstantState();
        if (constantState != null) {
            drawable = constantState.newDrawable(resources).mutate();
        }

        Rect oldBounds = new Rect(drawable.getBounds());
        try {
            drawable.setBounds(0, 0, ICON_SAMPLE_SIZE, ICON_SAMPLE_SIZE);
            drawable.draw(new Canvas(sample));

            return hasTransparentCorner(sample, 0, 0)
                    && hasTransparentCorner(sample, ICON_SAMPLE_SIZE - CORNER_SAMPLE_SIZE, 0)
                    && hasTransparentCorner(sample, 0, ICON_SAMPLE_SIZE - CORNER_SAMPLE_SIZE)
                    && hasTransparentCorner(sample,
                    ICON_SAMPLE_SIZE - CORNER_SAMPLE_SIZE,
                    ICON_SAMPLE_SIZE - CORNER_SAMPLE_SIZE);
        } catch (RuntimeException ignored) {
            // If an OEM drawable cannot be inspected, preserve it rather than risking
            // another destructive crop of a possibly pre-masked icon.
            return true;
        } finally {
            drawable.setBounds(oldBounds);
            sample.recycle();
        }
    }

    private static boolean hasTransparentCorner(@NonNull Bitmap bitmap, int left, int top) {
        int transparentPixels = 0;
        int totalPixels = CORNER_SAMPLE_SIZE * CORNER_SAMPLE_SIZE;

        for (int y = top; y < top + CORNER_SAMPLE_SIZE; y++) {
            for (int x = left; x < left + CORNER_SAMPLE_SIZE; x++) {
                int alpha = (bitmap.getPixel(x, y) >>> 24) & 0xFF;
                if (alpha < OPAQUE_ALPHA_THRESHOLD) {
                    transparentPixels++;
                }
            }
        }

        return transparentPixels / (float) totalPixels >= TRANSPARENT_CORNER_RATIO;
    }

    @Override
    public int getItemCount() {
        return appInfoList.size();
    }

    public void setFlags(Integer... flags) {
        flagSet.clear();
        if (flags != null) {
            Collections.addAll(flagSet, flags);
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setData(List<AppInfo> newAppInfoList) {
        appInfoList.clear();
        if (newAppInfoList != null) {
            appInfoList.addAll(newAppInfoList);
        }
        notifyDataSetChanged();
    }

    public void updateData(List<AppInfo> newAppInfoList) {
        List<AppInfo> safeNewList = newAppInfoList != null ? newAppInfoList : Collections.emptyList();
        AppInfoDiffCallback appInfoDiffCallback = new AppInfoDiffCallback(appInfoList, safeNewList);
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(appInfoDiffCallback);
        appInfoList.clear();
        appInfoList.addAll(safeNewList);
        diffResult.dispatchUpdatesTo(this);
    }

    public class ViewHolder extends RecyclerView.ViewHolder implements View.OnClickListener {

        public final ImageView imgAppIcon, imgSplitApp;
        public final TextView tvAppName, tvAppSize, tvAppStats, tvAppVersion, tvSystemApp, dotSeperator;

        public ViewHolder(@NonNull AppListItemBinding binding) {
            super(binding.getRoot());
            binding.getRoot().setOnClickListener(this);
            imgAppIcon = binding.imgAppIcon;
            tvAppName = binding.tvAppName;
            tvAppSize = binding.tvAppSize;
            tvAppStats = binding.tvAppStats;
            tvAppVersion = binding.tvAppVersion;
            imgSplitApp = binding.imgSplitApp;
            tvSystemApp = binding.tvSystemApp;
            dotSeperator = binding.dotSeperator;
        }

        @Override
        public void onClick(View v) {
            int position = getBindingAdapterPosition();
            if (position == RecyclerView.NO_POSITION || position >= appInfoList.size()) {
                return;
            }

            AppInfo appInfo = appInfoList.get(position);
            String packageName = appInfo.getPackageName();
            if (packageName == null && appInfo.getAppInfo() != null) {
                packageName = appInfo.getAppInfo().packageName;
            }

            Intent intent = new Intent(context, AppDetailsActivity.class);
            intent.putExtra("isApk", false);
            intent.putExtra("appName", appInfo.getAppName());
            intent.putExtra("appVersion", appInfo.getAppVersion());
            intent.putExtra("appSize", appInfo.getSize());
            intent.putExtra("isSplitApp", appInfo.isSplitApp());
            intent.putExtra("packageName", packageName);

            if (context instanceof Activity) {
                ActivityOptionsCompat options = ActivityOptionsCompat
                        .makeSceneTransitionAnimation((Activity) context, imgAppIcon, "transitionAppIcon");
                activityResultLauncher.launch(intent, options);
            } else {
                activityResultLauncher.launch(intent);
            }
        }
    }
}