package com.drhowdydoo.appinfo.adapter;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.recyclerview.widget.AsyncListDiffer;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.drhowdydoo.appinfo.AppDetailsActivity;
import com.drhowdydoo.appinfo.R;
import com.drhowdydoo.appinfo.databinding.ApkListItemBinding;
import com.drhowdydoo.appinfo.glide.ApkIconModel;
import com.drhowdydoo.appinfo.glide.ApkIconModelLoader;
import com.drhowdydoo.appinfo.interfaces.AdapterListener;
import com.drhowdydoo.appinfo.model.ApkInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ApkRecyclerViewAdapter extends RecyclerView.Adapter<ApkRecyclerViewAdapter.ViewHolder> {

    private static final Object PAYLOAD_SELECTION = new Object();

    private final Context context;
    private final AdapterListener adapterListener;
    private final Set<String> selectedPaths = new HashSet<>();
    private static volatile boolean isGlideLoaderRegistered = false;

    private final AsyncListDiffer<ApkInfo> differ = new AsyncListDiffer<>(this, new DiffUtil.ItemCallback<ApkInfo>() {
        @Override
        public boolean areItemsTheSame(@NonNull ApkInfo oldItem, @NonNull ApkInfo newItem) {
            return oldItem.getApkAbsolutePath().equals(newItem.getApkAbsolutePath());
        }

        @Override
        public boolean areContentsTheSame(@NonNull ApkInfo oldItem, @NonNull ApkInfo newItem) {
            return oldItem.equals(newItem);
        }
    });

    public ApkRecyclerViewAdapter(Context context, List<ApkInfo> initialList, AdapterListener adapterListener) {
        this.context = context;
        this.adapterListener = adapterListener;
        registerGlideLoaderIfNeeded(context.getApplicationContext());
        differ.submitList(new ArrayList<>(initialList));
    }

    private static void registerGlideLoaderIfNeeded(Context appContext) {
        if (!isGlideLoaderRegistered) {
            synchronized (ApkRecyclerViewAdapter.class) {
                if (!isGlideLoaderRegistered) {
                    Glide.get(appContext).getRegistry()
                            .prepend(ApkIconModel.class, Bitmap.class, new ApkIconModelLoader.Factory(appContext));
                    isGlideLoaderRegistered = true;
                }
            }
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ApkListItemBinding binding = ApkListItemBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_SELECTION)) {
            bindSelectionState(holder, differ.getCurrentList().get(position));
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ApkInfo apkInfo = differ.getCurrentList().get(position);

        bindSelectionState(holder, apkInfo);

        holder.packageIcon.setVisibility(apkInfo.isBundleApk() ? View.VISIBLE : View.INVISIBLE);
        holder.tvApkName.setText(apkInfo.getApkName());
        holder.tvApkSize.setText(apkInfo.getFormattedSize());

        String apkVersion = apkInfo.getApkVersion();
        holder.tvApkVersion.setText((apkVersion == null || apkVersion.trim().isEmpty()) ? "" : "v" + apkVersion);

        holder.tvApkPath.setText(apkInfo.getApkPath());
        holder.tvApkStatus.setText(apkInfo.isInstalled() ? "installed" : "not installed");

        if (apkInfo.isSplitConfigApk()) {
            // Cancel any in-flight Glide load from a recycled row before setting a static drawable
            Glide.with(holder.imgApkIcon).clear(holder.imgApkIcon);
            holder.imgApkIcon.setImageDrawable(
                    AppCompatResources.getDrawable(context, R.drawable.ic_split_config_apk)
            );
        } else {
            Glide.with(holder.imgApkIcon)
                    .load(new ApkIconModel(apkInfo))
                    .placeholder(R.drawable.empty_icon_placeholder)
                    .error(R.drawable.round_pest_24)
                    .circleCrop()
                    .into(holder.imgApkIcon);
        }
    }

    private void bindSelectionState(@NonNull ViewHolder holder, @NonNull ApkInfo apkInfo) {
        boolean isSelected = adapterListener.isContextualBarShown()
                && selectedPaths.contains(apkInfo.getApkAbsolutePath());
        holder.checkbox.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        holder.parent.setActivated(isSelected);
    }

    @Override
    public int getItemCount() {
        return differ.getCurrentList().size();
    }

    public void submitList(List<ApkInfo> newList, Runnable onCommitted) {
        differ.submitList(new ArrayList<>(newList), onCommitted);
    }

    public void submitList(List<ApkInfo> newList) {
        differ.submitList(new ArrayList<>(newList));
    }

    public List<String> getSelectedApkPaths() {
        return new ArrayList<>(selectedPaths);
    }

    public Set<String> getSelectedPathSet() {
        return new HashSet<>(selectedPaths);
    }

    public void contextualBarRemoved() {
        selectedPaths.clear();
        notifyItemRangeChanged(0, getItemCount(), PAYLOAD_SELECTION);
    }

    public void selectAllApk() {
        selectedPaths.clear();
        for (ApkInfo item : differ.getCurrentList()) {
            selectedPaths.add(item.getApkAbsolutePath());
        }
        adapterListener.setContextualBarTitle(selectedPaths.size());
        notifyItemRangeChanged(0, getItemCount(), PAYLOAD_SELECTION);
    }

    public void deselectAllApk() {
        selectedPaths.clear();
        adapterListener.setContextualBarTitle(0);
        notifyItemRangeChanged(0, getItemCount(), PAYLOAD_SELECTION);
    }

    public void clearSelectedAfterDelete() {
        selectedPaths.clear();
    }

    public class ViewHolder extends RecyclerView.ViewHolder implements View.OnClickListener, View.OnLongClickListener {

        public final ImageView imgApkIcon;
        public final TextView tvApkName, tvApkSize, tvApkVersion, tvApkPath, tvApkStatus;
        public final ImageView checkbox, packageIcon;
        public final ConstraintLayout parent;

        public ViewHolder(@NonNull ApkListItemBinding binding) {
            super(binding.getRoot());
            binding.getRoot().setOnClickListener(this);
            binding.getRoot().setOnLongClickListener(this);
            imgApkIcon = binding.imgApkIcon;
            tvApkName = binding.tvApkName;
            tvApkSize = binding.tvApkSize;
            tvApkVersion = binding.tvApkVersion;
            tvApkPath = binding.tvApkPath;
            tvApkStatus = binding.tvApkStatus;
            checkbox = binding.checkbox;
            packageIcon = binding.icPackage;
            parent = binding.getRoot();
        }

        @Override
        public void onClick(View v) {
            int position = getBindingAdapterPosition();
            if (position == RecyclerView.NO_POSITION) return;

            ApkInfo apkInfo = differ.getCurrentList().get(position);
            if (adapterListener.isContextualBarShown()) {
                String path = apkInfo.getApkAbsolutePath();
                if (!selectedPaths.remove(path)) {
                    selectedPaths.add(path);
                }
                adapterListener.setContextualBarTitle(selectedPaths.size());
                notifyItemChanged(position, PAYLOAD_SELECTION);

                if (selectedPaths.isEmpty()) {
                    adapterListener.removeContextualBar();
                } else if (selectedPaths.size() == getItemCount()) {
                    adapterListener.allItemSelected();
                }
            } else {
                openApkInfo(apkInfo);
            }
        }

        private void openApkInfo(ApkInfo apkInfo) {
            Intent intent = new Intent(context, AppDetailsActivity.class);
            intent.putExtra("isApk", true);
            intent.putExtra("appName", apkInfo.getApkName());
            intent.putExtra("appVersion", apkInfo.getApkVersion());
            intent.putExtra("appSize", apkInfo.getApkSize());
            intent.putExtra("apkAbsolutePath", apkInfo.getApkAbsolutePath());
            intent.putExtra("isInstalled", apkInfo.isInstalled());
            intent.putExtra("packageName", apkInfo.getPackageName());
            context.startActivity(intent);
        }

        @Override
        public boolean onLongClick(View v) {
            if (adapterListener.isContextualBarShown()) return false;
            int position = getBindingAdapterPosition();
            if (position == RecyclerView.NO_POSITION) return false;

            adapterListener.onItemLongClicked();
            ApkInfo apkInfo = differ.getCurrentList().get(position);
            selectedPaths.add(apkInfo.getApkAbsolutePath());
            notifyItemChanged(position, PAYLOAD_SELECTION);
            adapterListener.setContextualBarTitle(selectedPaths.size());
            return true;
        }
    }
}