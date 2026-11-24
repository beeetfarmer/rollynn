package com.cappielloantonio.tempo.repository;

import androidx.annotation.NonNull;
import androidx.lifecycle.MutableLiveData;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.database.AppDatabase;
import com.cappielloantonio.tempo.database.dao.DownloadDao;
import com.cappielloantonio.tempo.database.dao.RecentSearchDao;
import com.cappielloantonio.tempo.model.Download;
import com.cappielloantonio.tempo.model.RecentSearch;
import com.cappielloantonio.tempo.subsonic.base.ApiResponse;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.SearchResult3;
import com.cappielloantonio.tempo.util.NetworkUtil;
import com.cappielloantonio.tempo.util.Preferences;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class SearchingRepository {
    /** Recent searches kept and shown. */
    public static final int MAX_RECENTS = 10;

    private final RecentSearchDao recentSearchDao = AppDatabase.getInstance().recentSearchDao();

    public MutableLiveData<SearchResult3> search3(String query) {
        MutableLiveData<SearchResult3> result = new MutableLiveData<>();

        if (NetworkUtil.isServerUnreachable()) {
            searchDownloads(query, result);
            return result;
        }

        App.getSubsonicClientInstance(false)
                .getSearchingClient()
                .search3(query, 20, 20, 20)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            result.setValue(response.body().getSubsonicResponse().getSearchResult3());
                        } else {
                            searchDownloads(query, result);
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        searchDownloads(query, result);
                    }
                });

        return result;
    }

    @androidx.media3.common.util.UnstableApi
    private void searchDownloads(String query, MutableLiveData<SearchResult3> result) {
        new Thread(() -> {
            DownloadDao downloadDao = AppDatabase.getInstance().downloadDao();
            List<Download> downloads = downloadDao.searchSync(query);
            SearchResult3 localResult = new SearchResult3();
            List<Child> songs = new ArrayList<>(downloads);
            localResult.setSongs(songs);
            result.postValue(localResult);
        }).start();
    }

    /**
     * One more page of a single kind of result, for the filtered views. Posts an empty result
     * when the server can't be reached, which ends paging.
     */
    public MutableLiveData<SearchResult3> search3Page(String query, int songOffset, int albumOffset, int artistOffset, int songCount, int albumCount, int artistCount) {
        MutableLiveData<SearchResult3> result = new MutableLiveData<>();

        if (NetworkUtil.isServerUnreachable()) {
            result.setValue(new SearchResult3());
            return result;
        }

        App.getSubsonicClientInstance(false)
                .getSearchingClient()
                .search3(query, songCount, songOffset, albumCount, albumOffset, artistCount, artistOffset)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        SearchResult3 page = null;
                        if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse() != null) {
                            page = response.body().getSubsonicResponse().getSearchResult3();
                        }
                        result.setValue(page != null ? page : new SearchResult3());
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        result.setValue(new SearchResult3());
                    }
                });

        return result;
    }

    public void insert(RecentSearch recentSearch) {
        new Thread(() -> {
            recentSearchDao.insert(recentSearch);
            recentSearchDao.trim(MAX_RECENTS);
        }).start();
    }

    public void delete(String search) {
        new Thread(() -> recentSearchDao.delete(search)).start();
    }

    public void clearRecent() {
        new Thread(recentSearchDao::deleteAll).start();
    }

    public MutableLiveData<List<RecentSearch>> getRecent() {
        MutableLiveData<List<RecentSearch>> recent = new MutableLiveData<>();
        new Thread(() -> recent.postValue(Preferences.isSearchSortingChronologicallyEnabled()
                ? recentSearchDao.getRecent(MAX_RECENTS)
                : recentSearchDao.getAlpha(MAX_RECENTS))).start();
        return recent;
    }
}
