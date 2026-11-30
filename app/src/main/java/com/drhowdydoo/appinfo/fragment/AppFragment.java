package com.drhowdydoo.appinfo.fragment;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.drhowdydoo.appinfo.adapter.AppRecyclerViewAdapter;
import com.drhowdydoo.appinfo.databinding.FragmentAppBinding;
import com.drhowdydoo.appinfo.interfaces.OnSortFilterListener;
import com.drhowdydoo.appinfo.model.AppInfo;
import com.drhowdydoo.appinfo.util.AppInfoComparator;
import com.drhowdydoo.appinfo.util.AppInfoManager;
import com.drhowdydoo.appinfo.util.Constants;
import com.drhowdydoo.appinfo.viewmodel.AppListViewModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import me.zhanghai.android.fastscroll.FastScrollerBuilder;

public class AppFragment extends Fragment {

    private static final String PREFS_NAME = "com.drhowdydoo.appinfo.preferences";
    private static final String KEY_SEARCH_TYPE = "com.drhowdydoo.appinfo.search-type";
    private static final String PLAY_STORE_PACKAGE = "com.android.vending";

    public volatile int sortedState;
    private FragmentAppBinding binding;
    private AppRecyclerViewAdapter adapter;
    private int filterState;
    private AppInfoManager appInfoManager;
    private OnSortFilterListener onSortFilterListener;
    private AppListViewModel appListViewModel;
    private SharedPreferences preferences;
    private boolean isPaused = false;
    private boolean isLoading = false;

    private final ActivityResultLauncher<Intent> uninstallLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() != Constants.RESULT_CODE_UNINSTALL || result.getData() == null) {
                    return;
                }
                String uninstalledPackage = result.getData().getStringExtra("appUninstalled");
                if (uninstalledPackage == null || appListViewModel == null) {
                    return;
                }

                List<AppInfo> updatedAll = new ArrayList<>(appListViewModel.getAppInfoList());
                updatedAll.removeIf(appInfo -> uninstalledPackage.equalsIgnoreCase(appInfo.getPackageName()));
                appListViewModel.setAppInfoList(updatedAll);

                List<AppInfo> updatedSaved = new ArrayList<>(appListViewModel.getSavedAppInfoList());
                updatedSaved.removeIf(appInfo -> uninstalledPackage.equalsIgnoreCase(appInfo.getPackageName()));
                appListViewModel.setSavedAppInfoList(updatedSaved);

                if (adapter != null) {
                    adapter.updateData(updatedSaved);
                    if (!isPaused && onSortFilterListener != null) {
                        onSortFilterListener.onFilter(getFilterButtonText(filterState, adapter.getItemCount()));
                    }
                }
                updateNotFoundVisibility();
            }
    );

    public AppFragment() {
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof OnSortFilterListener) {
            onSortFilterListener = (OnSortFilterListener) context;
        }
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        appListViewModel = new ViewModelProvider(this).get(AppListViewModel.class);
        preferences = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        appInfoManager = new AppInfoManager(requireContext());
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentAppBinding.inflate(inflater, container, false);

        sortedState = appListViewModel.getSortedState();
        filterState = appListViewModel.getFilterState();

        adapter = new AppRecyclerViewAdapter(
                requireActivity(),
                new ArrayList<>(appListViewModel.getSavedAppInfoList()),
                uninstallLauncher
        );
        applyAdapterFlagsForSort(sortedState);

        binding.recyclerView.setHasFixedSize(true);
        binding.recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerView.setItemAnimator(null);
        binding.recyclerView.setAdapter(adapter);
        new FastScrollerBuilder(binding.recyclerView).useMd2Style().build();

        if (appListViewModel.getAppInfoList().isEmpty()) {
            loadApps(true);
        } else {
            binding.progressGroup.setVisibility(View.GONE);
            updateNotFoundVisibility();
            notifySortFilterListeners(adapter.getItemCount());
        }

        binding.fabScrollBack.setOnClickListener(v -> {
            binding.recyclerView.scrollToPosition(0);
            binding.fabScrollBack.hide();
        });

        binding.recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                if (binding == null) return;
                if (dy > 0) {
                    binding.fabScrollBack.show();
                }
                if (!recyclerView.canScrollVertically(-1)) {
                    binding.fabScrollBack.hide();
                }
            }
        });

        binding.swipeRefreshLayout.setOnRefreshListener(() -> loadApps(false));

        return binding.getRoot();
    }

    private void loadApps(boolean showInitialProgress) {
        isLoading = true;
        if (binding != null && showInitialProgress) {
            binding.notFound.setVisibility(View.GONE);
            binding.progressGroup.setVisibility(View.VISIBLE);
        }
        appInfoManager.getAllApps(this);
    }

    public void setData(List<AppInfo> appInfoList, boolean dispatch) {
        isLoading = false;
        if (appListViewModel == null) return;
        appListViewModel.setAppInfoList(appInfoList);
        if (dispatch) dispatchData();
    }

    public void dispatchData() {
        if (binding == null || adapter == null || appListViewModel == null) return;

        binding.progressGroup.setVisibility(View.GONE);
        List<AppInfo> filteredList = getFilteredList(filterState);
        AppInfoComparator appInfoComparator = new AppInfoComparator(sortedState);
        filteredList.sort(appListViewModel.isReverseSort() ? appInfoComparator.reversed() : appInfoComparator);

        appListViewModel.setSavedAppInfoList(filteredList);
        notifySortFilterListeners(filteredList.size());

        adapter.setData(new ArrayList<>(filteredList));
        binding.recyclerView.scheduleLayoutAnimation();
        binding.recyclerView.scrollToPosition(0);
        updateNotFoundVisibility();
    }

    public void hideProgressIndicators() {
        isLoading = false;
        if (binding == null) return;
        binding.progressGroup.setVisibility(View.GONE);
        binding.swipeRefreshLayout.setRefreshing(false);
    }

    public void filter(int filterKey) {
        if (filterKey == filterState) return;
        filterState = filterKey;
        appListViewModel.setFilterState(filterState);
        if (!isLoading) {
            dispatchData();
        }
    }

    public static final class FilterCounts {
        public final int all;
        public final int system;
        public final int nonSystem;
        public final int aiAgentReady;
        public final int archived;
        public final int sideloaded;

        public FilterCounts(int all, int system, int nonSystem, int aiAgentReady, int archived, int sideloaded) {
            this.all = all;
            this.system = system;
            this.nonSystem = nonSystem;
            this.aiAgentReady = aiAgentReady;
            this.archived = archived;
            this.sideloaded = sideloaded;
        }
    }

    public int getFilterState() {
        return filterState;
    }

    public FilterCounts getFilterCounts() {
        if (appListViewModel == null) {
            return new FilterCounts(0, 0, 0, 0, 0, 0);
        }
        List<AppInfo> allApps = appListViewModel.getAppInfoList();
        int system = 0;
        int nonSystem = 0;
        int aiAgentReady = 0;
        int archived = 0;
        int sideloaded = 0;

        for (AppInfo appInfo : allApps) {
            if (appInfo.isSystemApp()) {
                system++;
            } else {
                nonSystem++;
                if (!PLAY_STORE_PACKAGE.equalsIgnoreCase(appInfo.getInstallSource())) {
                    sideloaded++;
                }
            }
            if (appInfo.isAiAgentReady()) {
                aiAgentReady++;
            }
            if (appInfo.isArchived()) {
                archived++;
            }
        }
        return new FilterCounts(allApps.size(), system, nonSystem, aiAgentReady, archived, sideloaded);
    }

    private List<AppInfo> getFilteredList(int filter) {
        List<AppInfo> allApps = appListViewModel.getAppInfoList();
        if (filter == Constants.NO_FILTER) {
            return new ArrayList<>(allApps);
        }

        List<AppInfo> result = new ArrayList<>(allApps.size());
        for (AppInfo appInfo : allApps) {
            switch (filter) {
                case Constants.FILTER_SYSTEM_APPS:
                    if (appInfo.isSystemApp()) result.add(appInfo);
                    break;
                case Constants.FILTER_NON_SYSTEM_APPS:
                    if (!appInfo.isSystemApp()) result.add(appInfo);
                    break;
                case Constants.FILTER_NON_PLAYSTORE_APPS:
                    if (!appInfo.isSystemApp()
                            && !PLAY_STORE_PACKAGE.equalsIgnoreCase(appInfo.getInstallSource())) {
                        result.add(appInfo);
                    }
                    break;
                case Constants.FILTER_ARCHIVED_APPS:
                    if (appInfo.isArchived()) result.add(appInfo);
                    break;
                case Constants.FILTER_AI_AGENT_READY:
                    if (appInfo.isAiAgentReady()) result.add(appInfo);
                    break;
                default:
                    result.add(appInfo);
                    break;
            }
        }
        return result;
    }

    public void sort(int sortBy, boolean isReverseSort) {
        if (sortBy == sortedState && isReverseSort == appListViewModel.isReverseSort()) return;
        appListViewModel.setReverseSort(isReverseSort);
        sortedState = sortBy;
        appListViewModel.setSortedState(sortedState);
        applyAdapterFlagsForSort(sortBy);

        if (isLoading) return;

        if (sortBy == Constants.SORT_BY_LAST_USED) {
            appInfoManager.addLastUsedTimeToAppInfo(appListViewModel.getAppInfoList(), this);
        } else if (sortBy == Constants.SORT_BY_MOST_USED) {
            appInfoManager.addForegroundTimeToAppInfo(appListViewModel.getAppInfoList(), this);
        } else {
            dispatchData();
        }
    }

    private void applyAdapterFlagsForSort(int sortBy) {
        if (adapter == null) return;
        if (sortBy == Constants.SORT_BY_LAST_USED) {
            adapter.setFlags(Constants.SHOW_LAST_USED_TIME);
        } else if (sortBy == Constants.SORT_BY_INSTALL_DATE) {
            adapter.setFlags(Constants.SHOW_INSTALL_DATE);
        } else if (sortBy == Constants.SORT_BY_MOST_USED) {
            adapter.setFlags(Constants.HIDE_APP_STATS);
        } else {
            adapter.setFlags(Constants.SHOW_LAST_UPDATED_TIME);
        }
    }

    private String getSortButtonText(int sortedState) {
        switch (sortedState) {
            case Constants.DEFAULT_SORT:
                return "Last updated";
            case Constants.SORT_BY_NAME:
                return "Name";
            case Constants.SORT_BY_SIZE:
                return "Size";
            case Constants.SORT_BY_LAST_USED:
                return "Last used";
            case Constants.SORT_BY_INSTALL_DATE:
                return "Install date";
            case Constants.SORT_BY_MOST_USED:
                return appListViewModel.isReverseSort() ? "Least used" : "Most used";
            default:
                return "Sort By";
        }
    }

    private String getFilterButtonText(int filterState, int size) {
        String label;
        switch (filterState) {
            case Constants.NO_FILTER:
                label = "All Apps";
                break;
            case Constants.FILTER_SYSTEM_APPS:
                label = "System Apps";
                break;
            case Constants.FILTER_NON_SYSTEM_APPS:
                label = "Non System Apps";
                break;
            case Constants.FILTER_NON_PLAYSTORE_APPS:
                label = "Sideloaded";
                break;
            case Constants.FILTER_ARCHIVED_APPS:
                label = "Archived";
                break;
            case Constants.FILTER_AI_AGENT_READY:
                label = "AI Agent Ready";
                break;
            default:
                return "Filter";
        }
        return size > 0 ? String.format(Locale.getDefault(), "%s (%d) ", label, size) : label;
    }

    private void notifySortFilterListeners(int count) {
        if (!isPaused && onSortFilterListener != null) {
            onSortFilterListener.onSort(getSortButtonText(sortedState));
            onSortFilterListener.onFilter(getFilterButtonText(filterState, count));
        }
    }

    private void updateNotFoundVisibility() {
        if (binding == null || adapter == null) return;
        boolean showNotFound = adapter.getItemCount() == 0
                && binding.progressGroup.getVisibility() != View.VISIBLE;
        binding.notFound.setVisibility(showNotFound ? View.VISIBLE : View.GONE);
    }

    public boolean isReversedSort() {
        return appListViewModel.isReverseSort();
    }

    public int getSortedState() {
        return appListViewModel.getSortedState();
    }

    public void search(String input) {
        if (binding == null || adapter == null || appListViewModel == null) return;

        List<AppInfo> savedList = appListViewModel.getSavedAppInfoList();
        if (input != null && !input.isEmpty()) {
            String query = input.toLowerCase(Locale.getDefault());
            int searchType = preferences.getInt(KEY_SEARCH_TYPE, 0);
            List<AppInfo> searchResults = new ArrayList<>();

            for (AppInfo appInfo : savedList) {
                String appName = appInfo.getAppName();
                String packageName = appInfo.getPackageName();
                boolean matchesName = appName != null && matchesQuery(query, appName.toLowerCase(Locale.getDefault()), searchType);
                boolean matchesPkg = !matchesName && packageName != null
                        && matchesQuery(query, packageName.toLowerCase(Locale.getDefault()), searchType);
                if (matchesName || matchesPkg) {
                    searchResults.add(appInfo);
                }
            }
            adapter.updateData(searchResults);
        } else {
            adapter.setData(new ArrayList<>(savedList));
        }

        if (onSortFilterListener != null) {
            onSortFilterListener.onFilter(getFilterButtonText(filterState, adapter.getItemCount()));
        }
        updateNotFoundVisibility();
    }

    private boolean matchesQuery(String query, String target, int searchType) {
        return searchType == 0 ? target.startsWith(query) : target.contains(query);
    }

    @Override
    public void onResume() {
        super.onResume();
        isPaused = false;
        if (adapter != null) {
            notifySortFilterListeners(adapter.getItemCount());
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        isPaused = true;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (appInfoManager != null) {
            appInfoManager.dispose();
        }
        if (binding != null) {
            binding.recyclerView.setAdapter(null);
            binding = null;
        }
        adapter = null;
    }

    @Override
    public void onDetach() {
        super.onDetach();
        onSortFilterListener = null;
    }
}