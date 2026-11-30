package com.drhowdydoo.appinfo.fragment;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.drhowdydoo.appinfo.MainActivity;
import com.drhowdydoo.appinfo.R;
import com.drhowdydoo.appinfo.adapter.ApkRecyclerViewAdapter;
import com.drhowdydoo.appinfo.databinding.FragmentApkBinding;
import com.drhowdydoo.appinfo.interfaces.AdapterListener;
import com.drhowdydoo.appinfo.model.ApkInfo;
import com.drhowdydoo.appinfo.util.ApkInfoComparator;
import com.drhowdydoo.appinfo.util.ApkInfoManager;
import com.drhowdydoo.appinfo.util.Constants;
import com.drhowdydoo.appinfo.util.Utilities;
import com.drhowdydoo.appinfo.viewmodel.ApkListViewModel;
import com.drhowdydoo.appinfo.viewmodel.MainViewModel;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import me.zhanghai.android.fastscroll.FastScrollerBuilder;

public class ApkFragment extends Fragment implements View.OnClickListener, AdapterListener {

    private static final String KEY_EMPTY_PLACEHOLDER = "com.drhowdydoo.appinfo.empty-list-placeholder-visible";
    private static final String KEY_PROGRESS_INDICATOR = "com.drhowdydoo.appinfo.progress-indicator-visible";

    private FragmentApkBinding binding;
    private ApkRecyclerViewAdapter adapter;
    private ApkListViewModel apkListViewModel;
    private MainViewModel mainViewModel;
    private ApkInfoManager apkInfoManager;
    private MainActivity mainActivity;
    private SharedPreferences preferences;
    private ActivityResultLauncher<String> requestPermissionLauncher;

    private final CompositeDisposable disposables = new CompositeDisposable();
    private final List<ApkInfo> streamingBuffer = new ArrayList<>();

    private boolean isPaused = false;
    private boolean permissionAskedForFirstTime = true;
    private int scanMode;
    private int activeScanId = 0;

    public ApkFragment() {
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isGranted -> {
                    if (isGranted) {
                        getAllApks();
                    }
                }
        );
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentApkBinding.inflate(inflater, container, false);

        checkStoragePermission();
        if (savedInstanceState != null) {
            boolean isEmptyPlaceholderVisible = savedInstanceState.getBoolean(KEY_EMPTY_PLACEHOLDER, false);
            boolean isProgressIndicatorVisible = savedInstanceState.getBoolean(KEY_PROGRESS_INDICATOR, false);
            binding.notFound.setVisibility(isEmptyPlaceholderVisible ? View.VISIBLE : View.GONE);
            binding.progressGroup.setVisibility(isProgressIndicatorVisible ? View.VISIBLE : View.GONE);
        }

        binding.btnStorageAccess.setOnClickListener(this);

        apkListViewModel = new ViewModelProvider(this).get(ApkListViewModel.class);
        mainViewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        mainActivity = (MainActivity) requireActivity();
        apkInfoManager = new ApkInfoManager(requireContext());
        preferences = requireContext().getSharedPreferences("com.drhowdydoo.appinfo.preferences", Context.MODE_PRIVATE);
        scanMode = preferences.getInt("com.drhowdydoo.appinfo.scan-mode", 2);

        adapter = new ApkRecyclerViewAdapter(requireActivity(), apkListViewModel.getSavedApkInfoList(), this);
        binding.recyclerView.setHasFixedSize(true);
        binding.recyclerView.setLayoutManager(new LinearLayoutManager(requireActivity()));
        binding.recyclerView.setItemAnimator(null);
        binding.recyclerView.setAdapter(adapter);
        new FastScrollerBuilder(binding.recyclerView).useMd2Style().build();

        binding.swipeRefreshLayout.setOnRefreshListener(() -> {
            if (!hasStoragePermission()) {
                binding.swipeRefreshLayout.setRefreshing(false);
                checkStoragePermission();
                return;
            }
            startApkScan(false);
        });

        apkListViewModel.getBackgroundTaskStateLiveData().observe(getViewLifecycleOwner(), isRunning -> {
            boolean running = Boolean.TRUE.equals(isRunning);
            if (!running) {
                binding.swipeRefreshLayout.setRefreshing(false);
            }
            // Only show the full-screen loader while running AND no rows have streamed in yet
            binding.progressGroup.setVisibility(running && adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
            updateEmptyState();
        });

        mainViewModel.getShowSplitApks().observe(getViewLifecycleOwner(), showSplit -> {
            if (showSplit != null && !showSplit) {
                streamingBuffer.removeIf(apkInfo -> apkInfo != null && apkInfo.isSplitConfigApk());
                apkListViewModel.getApkInfoList()
                        .removeIf(apkInfo -> apkInfo != null && apkInfo.isSplitConfigApk());
                apkListViewModel.getSavedApkInfoList()
                        .removeIf(apkInfo -> apkInfo != null && apkInfo.isSplitConfigApk());
                adapter.submitList(apkListViewModel.getSavedApkInfoList(), this::refreshListUi);
            }
        });

        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        isPaused = false;
        checkStoragePermission();
        getAllApks();
    }

    @Override
    public void onPause() {
        super.onPause();
        isPaused = true;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        activeScanId++;
        disposables.clear();
        binding = null;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (binding != null) {
            outState.putBoolean(KEY_EMPTY_PLACEHOLDER, binding.notFound.getVisibility() == View.VISIBLE);
            outState.putBoolean(KEY_PROGRESS_INDICATOR, binding.progressGroup.getVisibility() == View.VISIBLE);
        }
    }

    private File getApkSearchDir(int mode) {
        if (mode == 0) {
            return new File(Environment.getExternalStorageDirectory(), "Download");
        }
        return Environment.getExternalStorageDirectory();
    }

    private boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private void checkStoragePermission() {
        if (binding == null) return;
        if (hasStoragePermission()) {
            binding.groupStoragePermission.setVisibility(View.GONE);
        } else {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                binding.tvStoragePermission.setText("App needs storage access\nto search for all apks");
            }
            binding.groupStoragePermission.setVisibility(View.VISIBLE);
        }
    }

    private void getAllApks() {
        if (!hasStoragePermission()) return;

        binding.groupStoragePermission.setVisibility(View.GONE);
        if (apkListViewModel.getSavedApkInfoList().isEmpty() && Utilities.shouldSearchApks) {
            Utilities.shouldSearchApks = false;
            startApkScan(true);
        }

        mainActivity.onFilter(getFilterText());
        mainActivity.onSort(getSortText());
    }

    private void startApkScan(boolean showCenterProgress) {
        final int scanId = ++activeScanId;
        disposables.clear();
        streamingBuffer.clear();

        scanMode = preferences.getInt("com.drhowdydoo.appinfo.scan-mode", 2);
        apkListViewModel.setBackgroundTaskState(true);

        if (binding != null) {
            binding.notFound.setVisibility(View.GONE);
            if (showCenterProgress) {
                binding.progressGroup.setVisibility(View.VISIBLE);
            }
        }

        Disposable disposable = apkInfoManager.getAllApks(
                getApkSearchDir(scanMode),
                batch -> {
                    if (binding == null || !isAdded() || scanId != activeScanId) return;
                    binding.progressGroup.setVisibility(View.GONE);
                    streamingBuffer.addAll(batch);
                    apkListViewModel.setApkInfoList(new ArrayList<>(streamingBuffer));
                    dispatchData(false);
                },
                () -> {
                    if (scanId != activeScanId) return;
                    apkListViewModel.setBackgroundTaskState(false);
                    if (binding == null || !isAdded()) return;

                    binding.swipeRefreshLayout.setRefreshing(false);
                    binding.progressGroup.setVisibility(View.GONE);

                    // If a refresh found zero APKs, clear any previously displayed list
                    if (streamingBuffer.isEmpty()) {
                        apkListViewModel.setApkInfoList(new ArrayList<>());
                        dispatchData(false);
                    } else {
                        updateEmptyState();
                    }
                },
                Throwable::printStackTrace
        );
        disposables.add(disposable);
    }

    public void setData(List<ApkInfo> apkInfoList, boolean dispatch) {
        apkListViewModel.setApkInfoList(new ArrayList<>(apkInfoList));
        if (dispatch) dispatchData(true);
    }

    private void dispatchData(boolean scrollToTop) {
        if (binding == null) return;

        binding.progressGroup.setVisibility(View.GONE);
        List<ApkInfo> filteredList = getFilteredList(apkListViewModel.getFilterState());
        filteredList.sort(new ApkInfoComparator(apkListViewModel.getSortState()));
        apkListViewModel.setSavedApkInfoList(filteredList);

        adapter.submitList(filteredList, () -> {
            if (binding == null || !isAdded()) return;
            if (scrollToTop) {
                binding.recyclerView.scrollToPosition(0);
            }
            refreshListUi();
        });
    }

    private void refreshListUi() {
        if (binding == null || !isAdded()) return;
        if (!isPaused) {
            mainActivity.onFilter(getFilterText());
            mainActivity.onSort(getSortText());
        }
        updateEmptyState();
    }

    private void updateEmptyState() {
        if (binding == null) return;
        boolean showEmpty = adapter.getItemCount() == 0
                && binding.groupStoragePermission.getVisibility() != View.VISIBLE
                && binding.progressGroup.getVisibility() != View.VISIBLE;
        binding.notFound.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
    }

    private String getSortText() {
        if (apkListViewModel.getSortState() == Constants.SORT_BY_NAME) return "Name";
        else return "Size";
    }

    public String getFilterText() {
        int filter = apkListViewModel.getFilterState();
        int count = adapter != null ? adapter.getItemCount() : 0;
        String suffix = count > 0 ? "(" + count + ")" : "";
        if (filter == Constants.FILTER_INSTALLED_APKS) {
            return "Installed " + suffix;
        } else if (filter == Constants.FILTER_NOT_INSTALLED_APKS) {
            return "Not Installed " + suffix;
        } else {
            return "All Apks " + suffix;
        }
    }

    public void sort(int sortBy) {
        if (sortBy == apkListViewModel.getSortState()) return;
        apkListViewModel.setSortState(sortBy);
        dispatchData(true);
    }

    public void filter(int filter) {
        if (filter == apkListViewModel.getFilterState()) return;
        apkListViewModel.setFilterState(filter);
        dispatchData(true);
    }

    private List<ApkInfo> getFilteredList(int filter) {
        List<ApkInfo> source = apkListViewModel.getApkInfoList();
        if (filter == Constants.FILTER_INSTALLED_APKS) {
            return source.stream()
                    .filter(ApkInfo::isInstalled)
                    .collect(Collectors.toList());
        }
        if (filter == Constants.FILTER_NOT_INSTALLED_APKS) {
            return source.stream()
                    .filter(apkInfo -> !apkInfo.isInstalled())
                    .collect(Collectors.toList());
        }
        return new ArrayList<>(source);
    }

    public static final class ApkFilterCounts {
        public final int all;
        public final int installed;
        public final int notInstalled;

        public ApkFilterCounts(int all, int installed, int notInstalled) {
            this.all = all;
            this.installed = installed;
            this.notInstalled = notInstalled;
        }
    }

    public int getFilterState() {
        return apkListViewModel != null ? apkListViewModel.getFilterState() : Constants.NO_FILTER;
    }

    public ApkFilterCounts getFilterCounts() {
        if (apkListViewModel == null) {
            return new ApkFilterCounts(0, 0, 0);
        }
        List<ApkInfo> allApks = apkListViewModel.getApkInfoList();
        int total = 0;
        int installed = 0;
        int notInstalled = 0;

        for (ApkInfo apkInfo : allApks) {
            if (apkInfo == null) continue;
            total++;
            if (apkInfo.isInstalled()) {
                installed++;
            } else {
                notInstalled++;
            }
        }
        return new ApkFilterCounts(total, installed, notInstalled);
    }

    @Override
    public void onClick(View v) {
        if (v.getId() == R.id.btnStorageAccess) {
            String packageUri = "package:" + requireContext().getPackageName();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse(packageUri));
                startActivity(intent);
            } else {
                if (!shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        && !permissionAskedForFirstTime) {
                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    intent.setData(Uri.parse(packageUri));
                    startActivity(intent);
                } else {
                    permissionAskedForFirstTime = false;
                    requestPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                }
            }
        }
    }

    public void search(String input) {
        if (input == null || input.isEmpty()) {
            adapter.submitList(apkListViewModel.getSavedApkInfoList(), this::refreshListUi);
            return;
        }

        final String query = input.toLowerCase(Locale.ROOT);
        final int searchType = preferences.getInt("com.drhowdydoo.appinfo.search-type", 0);

        List<ApkInfo> searchResults = new ArrayList<>();
        for (ApkInfo apkInfo : apkListViewModel.getSavedApkInfoList()) {
            if (apkInfo == null) continue;
            String name = apkInfo.getApkName() != null
                    ? apkInfo.getApkName().toLowerCase(Locale.ROOT)
                    : "";
            String pkg = apkInfo.getPackageName().toLowerCase(Locale.ROOT);

            boolean matches = (searchType == 0)
                    ? (name.startsWith(query) || pkg.startsWith(query))
                    : (name.contains(query) || pkg.contains(query));

            if (matches) {
                searchResults.add(apkInfo);
            }
        }

        adapter.submitList(searchResults, this::refreshListUi);
    }

    @Override
    public void onItemLongClicked() {
        mainActivity.showContextualBar();
    }

    @Override
    public void removeContextualBar() {
        mainActivity.removeContextualBar();
    }

    @Override
    public void setContextualBarTitle(int count) {
        mainActivity.setContextualBarTitle(count);
    }

    @Override
    public boolean isContextualBarShown() {
        return mainActivity.isContextualBarShown();
    }

    public void contextualBarRemoved() {
        if (adapter != null) adapter.contextualBarRemoved();
    }

    public List<String> getSelectedApkPaths() {
        return adapter.getSelectedApkPaths();
    }

    public void updateList() {
        Set<String> deletedPaths = adapter.getSelectedPathSet();
        streamingBuffer.removeIf(apk -> deletedPaths.contains(apk.getApkAbsolutePath()));
        apkListViewModel.getApkInfoList().removeIf(apk -> deletedPaths.contains(apk.getApkAbsolutePath()));
        apkListViewModel.getSavedApkInfoList().removeIf(apk -> deletedPaths.contains(apk.getApkAbsolutePath()));

        adapter.clearSelectedAfterDelete();
        adapter.submitList(apkListViewModel.getSavedApkInfoList(), this::refreshListUi);
    }

    public void selectAllApk() {
        adapter.selectAllApk();
    }

    public void deselectAllApk() {
        adapter.deselectAllApk();
    }

    @Override
    public void allItemSelected() {
        mainActivity.allItemSelected();
    }
}