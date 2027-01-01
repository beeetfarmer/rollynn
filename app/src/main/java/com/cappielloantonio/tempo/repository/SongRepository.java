package com.cappielloantonio.tempo.repository;

import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.lifecycle.MutableLiveData;
import androidx.media3.common.util.UnstableApi;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.database.AppDatabase;
import com.cappielloantonio.tempo.database.dao.DownloadDao;
import com.cappielloantonio.tempo.database.dao.ScrobbleDao;
import com.cappielloantonio.tempo.model.Download;
import com.cappielloantonio.tempo.model.Scrobble;
import com.cappielloantonio.tempo.subsonic.base.ApiResponse;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.SubsonicResponse;
import com.cappielloantonio.tempo.ui.home.HomeData;
import com.cappielloantonio.tempo.util.Constants.SeedType;
import com.cappielloantonio.tempo.util.NetworkUtil;
import com.cappielloantonio.tempo.util.Preferences;

import com.cappielloantonio.tempo.subsonic.api.navidrome.NavidromeClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class SongRepository {

    private static final String TAG = "SongRepository";
    private final ScrobbleDao scrobbleDao = AppDatabase.getInstance().scrobbleDao();
    private final AtomicBoolean pendingScrobbleSyncInProgress = new AtomicBoolean(false);

    public interface MediaCallbackInternal {
        void onSongsAvailable(List<Child> songs);
    }

    public MutableLiveData<List<Child>> getStarredSongs(boolean random, int size) {
        MutableLiveData<List<Child>> starredSongs = new MutableLiveData<>(null);

        App.getSubsonicClientInstance(false)
                .getAlbumSongListClient()
                .getStarred2()
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getStarred2() != null) {
                            List<Child> songs = response.body().getSubsonicResponse().getStarred2().getSongs();

                            if (songs != null) {
                                if (!random) {
                                    starredSongs.setValue(songs);
                                } else {
                                    Collections.shuffle(songs);
                                    starredSongs.setValue(songs.subList(0, Math.min(size, songs.size())));
                                }
                            }
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {}
                });

        return starredSongs;
    }

    /**
     * Used by ViewModels. Updates the LiveData list incrementally as songs are found.
     */
    public MutableLiveData<List<Child>> getInstantMix(String id, SeedType type, int count) {
        MutableLiveData<List<Child>> instantMix = new MutableLiveData<>(new ArrayList<>());
        Set<String> trackIds = new HashSet<>();

        performSmartMix(id, type, count, songs -> {
            List<Child> current = instantMix.getValue();
            if (current != null) {
                for (Child s : songs) {
                    if (!trackIds.contains(s.getId())) {
                        current.add(s);
                        trackIds.add(s.getId());
                    }
                }

                if (current.size() < count / 2) {
                    fetchSimilarOnly(id, count, remainder -> {
                        for (Child r : remainder) {
                            if (!trackIds.contains(r.getId())) {
                                current.add(r);
                                trackIds.add(r.getId());
                            }
                        }
                        instantMix.postValue(current);
                    });
                } else {
                    instantMix.postValue(current);
                }
            }
        });

        return instantMix;
    }

    /**
     * Overloaded method used by other Repositories
     */
    public void getInstantMix(String id, SeedType type, int count, MediaCallbackInternal callback) {
        new MediaCallbackAccumulator(callback, count).start(id, type);
    }

    private class MediaCallbackAccumulator {
        private final MediaCallbackInternal originalCallback;
        private final int targetCount;
        private final List<Child> accumulatedSongs = new ArrayList<>();
        private final Set<String> trackIds = new HashSet<>();
        private boolean isComplete = false;
        
        MediaCallbackAccumulator(MediaCallbackInternal callback, int count) {
            this.originalCallback = callback;
            this.targetCount = count;
        }
        
        void start(String id, SeedType type) {
            performSmartMix(id, type, targetCount, this::onBatchReceived);
        }
        
        private void onBatchReceived(List<Child> batch) {
            if (isComplete || batch == null || batch.isEmpty()) {
                return;
            }

            for (Child song : batch) {
                if (!trackIds.contains(song.getId()) && accumulatedSongs.size() < targetCount) {
                    trackIds.add(song.getId());
                    accumulatedSongs.add(song);
                }
            }

            // Every mix source answers once, so a short batch is all there will be.
            originalCallback.onSongsAvailable(new ArrayList<>(accumulatedSongs));
            isComplete = true;
        }

    }

    private void performSmartMix(final String id, final SeedType type, final int count, final MediaCallbackInternal callback) {
        switch (type) {
            case ARTIST:
                fetchSimilarByArtist(id, count, callback);
                break;
            case ALBUM:
                fetchAlbumSongs(id, count, callback);
                break;
            case TRACK:
                fetchSingleTrackThenSimilar(id, count, callback);
                break;
        }
    }

    private void fetchAlbumSongs(String albumId, int count, MediaCallbackInternal callback) {
        App.getSubsonicClientInstance(false).getBrowsingClient().getAlbum(albumId).enqueue(new Callback<ApiResponse>() {
            @Override
            public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                if (response.isSuccessful() && response.body() != null && 
                    response.body().getSubsonicResponse().getAlbum() != null) {
                    List<Child> albumSongs = response.body().getSubsonicResponse().getAlbum().getSongs();
                    if (albumSongs != null && !albumSongs.isEmpty()) {
                        int fromAlbum = Math.min(count, albumSongs.size());
                        List<Child> limitedAlbumSongs = albumSongs.subList(0, fromAlbum);
                        callback.onSongsAvailable(new ArrayList<>(limitedAlbumSongs));

                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                Log.e(TAG, "fetchAlbumSongsThenSimilar.onFailure()", t);
            }
        });
    }

    private void fetchSimilarByArtist(String artistId, final int count, final MediaCallbackInternal callback) {
        App.getSubsonicClientInstance(false)
                .getBrowsingClient()
                .getSimilarSongs2(artistId, count)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        List<Child> similar = extractSongs(response, "similarSongs2");
                        Log.d(TAG, "fetchSimilarByArtist.onResponse() - similar songs: " + similar.size());

                        if (!similar.isEmpty()) {
                            List<Child> limitedSimilar = similar.subList(0, Math.min(count, similar.size()));
                            callback.onSongsAvailable(limitedSimilar);
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        Log.e(TAG, "fetchSimilarByArtist.onFailure()", t);
                    }
                });
    }

    private void fetchSingleTrackThenSimilar(String trackId, int count, MediaCallbackInternal callback) {
        App.getSubsonicClientInstance(false).getBrowsingClient().getSong(trackId).enqueue(new Callback<ApiResponse>() {
            @Override
            public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    Child song = response.body().getSubsonicResponse().getSong();
                    if (song != null) {
                        callback.onSongsAvailable(Collections.singletonList(song));
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                Log.e(TAG, "fetchSingleTrackThenSimilar.onFailure()", t);
            }
        });
    }

    private void fetchSimilarOnly(String id, int count, MediaCallbackInternal callback) {
        App.getSubsonicClientInstance(false).getBrowsingClient().getSimilarSongs(id, count).enqueue(new Callback<ApiResponse>() {
            @Override
            public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                List<Child> songs = extractSongs(response, "similarSongs");
                if (!songs.isEmpty()) {
                    int limit = Math.min(count, songs.size());
                    callback.onSongsAvailable(songs.subList(0, limit));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                Log.e(TAG, "fetchSimilarOnly.onFailure()", t);
            }
        });
    }


    public MutableLiveData<List<Child>> getContinuousMix(String id, int count) {
        MutableLiveData<List<Child>> instantMix = new MutableLiveData<>();

        App.getSubsonicClientInstance(false)
                .getBrowsingClient()
                .getSimilarSongs(id, count)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getSimilarSongs() != null) {
                            instantMix.setValue(response.body().getSubsonicResponse().getSimilarSongs().getSongs());
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        instantMix.setValue(null);
                    }
                });

        return instantMix;
    }

    private List<Child> extractSongs(Response<ApiResponse> response, String type) {
        if (response.isSuccessful() && response.body() != null) {
            SubsonicResponse res = response.body().getSubsonicResponse();
            List<Child> list = null;
            if (type.equals("similarSongs") && res.getSimilarSongs() != null) {
                list = res.getSimilarSongs().getSongs();
            } else if (type.equals("similarSongs2") && res.getSimilarSongs2() != null) {
                list = res.getSimilarSongs2().getSongs();
            }
            return (list != null) ? list : new ArrayList<>();
        }

        return new ArrayList<>();
    }

    public MutableLiveData<List<Child>> getRandomSample(int number, Integer fromYear, Integer toYear) {
        MutableLiveData<List<Child>> randomSongsSample = new MutableLiveData<>();
        App.getSubsonicClientInstance(false).getAlbumSongListClient().getRandomSongs(number, fromYear, toYear).enqueue(new Callback<ApiResponse>() {
            @Override public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                List<Child> songs = new ArrayList<>();
                if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getRandomSongs() != null) {
                    List<Child> returned = response.body().getSubsonicResponse().getRandomSongs().getSongs();
                    if (returned != null) {
                        songs.addAll(returned);
                    }
                }
                randomSongsSample.setValue(songs);
            }
            @Override public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {}
        });
        return randomSongsSample;
    }

    public MutableLiveData<List<Child>> getRecentlyPlayedSongs(int count) {
        MutableLiveData<List<Child>> recentlyPlayedSongs = new MutableLiveData<>();
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<Child> songs = NavidromeClient.getInstance().getRecentlyPlayedSongs(count);
                Log.d(TAG, "getRecentlyPlayedSongs: returning " + songs.size() + " songs");
                recentlyPlayedSongs.postValue(songs);
            } catch (Exception e) {
                Log.e(TAG, "getRecentlyPlayedSongs: exception", e);
                recentlyPlayedSongs.postValue(null);
            }
        });
        return recentlyPlayedSongs;
    }

    /** The last songs played, each with when, from this device's play log and the server's recently played. */
    @OptIn(markerClass = UnstableApi.class)
    public MutableLiveData<List<Child>> getHistory(int count) {
        MutableLiveData<List<Child>> history = new MutableLiveData<>();
        new Thread(() -> {
            try {
                history.postValue(HomeData.lastPlayedSongs(
                        AppDatabase.getInstance().playLogDao().recentSongs(Preferences.getServerId(), count),
                        NavidromeClient.getInstance().getRecentPlays(count), count,
                        !TextUtils.isEmpty(Preferences.getActiveMusicFolderId()), this::likedSongs));
            } catch (Exception e) {
                Log.e(TAG, "getHistory: exception", e);
                history.postValue(null);
            }
        }).start();
        return history;
    }

    /** The liked songs; when the server can't say, the downloaded ones that were liked when downloaded. Not for the main thread. */
    @OptIn(markerClass = UnstableApi.class)
    private List<Child> likedSongs() {
        if (!NetworkUtil.isServerUnreachable()) {
            try {
                ApiResponse body = App.getSubsonicClientInstance(false).getAlbumSongListClient().getStarred2().execute().body();
                if (body != null && body.getSubsonicResponse().getStarred2() != null) {
                    List<Child> songs = body.getSubsonicResponse().getStarred2().getSongs();
                    return songs != null ? songs : Collections.emptyList();
                }
            } catch (Exception e) {
                Log.e(TAG, "likedSongs: exception", e);
            }
        }
        List<Child> liked = new ArrayList<>();
        for (Child song : AppDatabase.getInstance().downloadDao().getAllSync()) {
            if (song.getStarred() != null) liked.add(song);
        }
        return liked;
    }

    public MutableLiveData<List<Child>> getTopPlayedSongs(int count) {
        MutableLiveData<List<Child>> topPlayedSongs = new MutableLiveData<>();
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<Child> songs = NavidromeClient.getInstance().getTopPlayedSongs(count);
                Log.d(TAG, "getTopPlayedSongs: returning " + songs.size() + " songs");
                topPlayedSongs.postValue(songs);
            } catch (Exception e) {
                Log.e(TAG, "getTopPlayedSongs: exception", e);
                topPlayedSongs.postValue(null);
            }
        });
        return topPlayedSongs;
    }

    public MutableLiveData<List<Child>> getRandomSampleWithGenre(int number, Integer fromYear, Integer toYear, String genre) {
        MutableLiveData<List<Child>> randomSongsSample = new MutableLiveData<>();

        App.getSubsonicClientInstance(false).getAlbumSongListClient().getRandomSongs(number, fromYear, toYear, genre).enqueue(new Callback<ApiResponse>() {
            @Override public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                List<Child> songs = new ArrayList<>();
                if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getRandomSongs() != null) {
                    List<Child> returned = response.body().getSubsonicResponse().getRandomSongs().getSongs();
                    if (returned != null) {
                        songs.addAll(returned);
                    }
                }
                randomSongsSample.setValue(songs);
            }
            @Override public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {}
        });
        return randomSongsSample;
    }

    @androidx.media3.common.util.UnstableApi
    public void scrobble(String id, boolean submission) {
        scrobble(id, submission, null);
    }

    @androidx.media3.common.util.UnstableApi
    public void scrobble(String id, boolean submission, Long time) {
        String server = Preferences.getServerId();
        long scrobbleTime = time != null ? time : System.currentTimeMillis();

        if (submission) {
            incrementDownloadPlayCount(id);
        }

        App.getSubsonicClientInstance(false).getMediaAnnotationClient().scrobble(id, submission, time).enqueue(new Callback<ApiResponse>() {
            @Override
            public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                if (response.isSuccessful()) {
                    submitPendingScrobbles();
                } else {
                    saveScrobbleLocally(id, submission, scrobbleTime, server);
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                saveScrobbleLocally(id, submission, scrobbleTime, server);
            }
        });
    }

    private void saveScrobbleLocally(String id, boolean submission, long time, String server) {
        if (server == null) return;
        new Thread(() -> {
            scrobbleDao.insert(new Scrobble(0, id, time, submission, server));
        }).start();
    }

    public void submitPendingScrobbles() {
        String server = Preferences.getServerId();
        if (server == null) return;
        if (!pendingScrobbleSyncInProgress.compareAndSet(false, true)) return;

        new Thread(() -> {
            try {
                List<Scrobble> pending = scrobbleDao.getPendingScrobbles(server);
                if (pending.isEmpty()) return;

                for (Scrobble scrobble : pending) {
                    try {
                        Response<ApiResponse> response = App.getSubsonicClientInstance(false)
                                .getMediaAnnotationClient()
                                .scrobble(scrobble.getId(), scrobble.getSubmission(), scrobble.getTimestamp())
                                .execute();

                        if (response.isSuccessful()) {
                            scrobbleDao.delete(scrobble);
                        } else {
                            Log.w(TAG, "Pending scrobble sync failed with HTTP " + response.code());
                            break;
                        }
                    } catch (Exception e) {
                        Log.w(TAG, "Pending scrobble sync failed", e);
                        break;
                    }
                }
            } finally {
                pendingScrobbleSyncInProgress.set(false);
            }
        }).start();
    }

    @androidx.media3.common.util.UnstableApi
    public void setRating(String id, int rating) {
        App.getSubsonicClientInstance(false).getMediaAnnotationClient().setRating(id, rating).enqueue(new Callback<ApiResponse>() {
            @Override public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {}
            @Override public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {}
        });
        updateDownloadField(id, download -> download.setUserRating(rating));
    }

    public MutableLiveData<List<Child>> getSongsByGenre(String id, int page) {
        MutableLiveData<List<Child>> songsByGenre = new MutableLiveData<>();
        App.getSubsonicClientInstance(false).getAlbumSongListClient().getSongsByGenre(id, 100, 100 * page).enqueue(new Callback<ApiResponse>() {
            @Override public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getSongsByGenre() != null) {
                    songsByGenre.setValue(response.body().getSubsonicResponse().getSongsByGenre().getSongs());
                }
            }
            @Override public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {}
        });
        return songsByGenre;
    }

    public MutableLiveData<List<Child>> getSongsByGenres(ArrayList<String> genresId) {
        MutableLiveData<List<Child>> songsByGenre = new MutableLiveData<>();
        for (String id : genresId) {
            App.getSubsonicClientInstance(false).getAlbumSongListClient().getSongsByGenre(id, 500, 0).enqueue(new Callback<ApiResponse>() {
                @Override public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                    List<Child> songs = new ArrayList<>();
                    if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getSongsByGenre() != null) {
                        List<Child> returned = response.body().getSubsonicResponse().getSongsByGenre().getSongs();
                        if (returned != null) {
                            songs.addAll(returned);
                        }
                    }
                    songsByGenre.setValue(songs);
                }
                @Override public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {}
            });
        }
        return songsByGenre;
    }

    /** The server's own copy of a song, with its credits and current ids; null when it has no answer. */
    public MutableLiveData<Child> getServerSong(String id) {
        MutableLiveData<Child> song = new MutableLiveData<>();
        Call<ApiResponse> request = App.getSubsonicClientInstance(false).getBrowsingClient().getSong(id);
        // The page asked for loads after this, and callers have a stored id to go on with.
        request.timeout().timeout(5, java.util.concurrent.TimeUnit.SECONDS);
        request.enqueue(new Callback<ApiResponse>() {
            @Override public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                song.setValue(response.isSuccessful() && response.body() != null ? response.body().getSubsonicResponse().getSong() : null);
            }
            @Override public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                song.setValue(null);
            }
        });
        return song;
    }

    @androidx.media3.common.util.UnstableApi
    public MutableLiveData<Child> getSong(String id) {
        MutableLiveData<Child> song = new MutableLiveData<>();

        if (NetworkUtil.isServerUnreachable()) {
            loadSongFromDownloads(id, song);
            return song;
        }

        App.getSubsonicClientInstance(false).getBrowsingClient().getSong(id).enqueue(new Callback<ApiResponse>() {
            @Override public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getSong() != null) {
                    Child serverSong = response.body().getSubsonicResponse().getSong();
                    song.setValue(serverSong);
                    updateDownloadRecord(serverSong);
                } else {
                    loadSongFromDownloads(id, song);
                }
            }
            @Override public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                loadSongFromDownloads(id, song);
            }
        });
        return song;
    }

    @androidx.media3.common.util.UnstableApi
    private void loadSongFromDownloads(String id, MutableLiveData<Child> target) {
        new Thread(() -> {
            DownloadDao downloadDao = AppDatabase.getInstance().downloadDao();
            Download download = downloadDao.getOne(id);
            if (download != null) {
                target.postValue(download);
            }
        }).start();
    }

    @androidx.media3.common.util.UnstableApi
    private void updateDownloadRecord(Child serverSong) {
        new Thread(() -> {
            DownloadDao downloadDao = AppDatabase.getInstance().downloadDao();
            Download download = downloadDao.getOne(serverSong.getId());
            if (download != null) {
                download.setPlayCount(serverSong.getPlayCount());
                download.setUserRating(serverSong.getUserRating());
                download.setStarred(serverSong.getStarred());
                downloadDao.insert(download);
            }
        }).start();
    }

    @androidx.media3.common.util.UnstableApi
    private void updateDownloadField(String id, java.util.function.Consumer<Download> updater) {
        new Thread(() -> {
            DownloadDao downloadDao = AppDatabase.getInstance().downloadDao();
            Download download = downloadDao.getOne(id);
            if (download != null) {
                updater.accept(download);
                downloadDao.insert(download);
            }
        }).start();
    }

    @androidx.media3.common.util.UnstableApi
    public void updateDownloadStarred(String id, java.util.Date starred) {
        updateDownloadField(id, download -> download.setStarred(starred));
    }

    @androidx.media3.common.util.UnstableApi
    private void incrementDownloadPlayCount(String id) {
        updateDownloadField(id, download -> {
            Long count = download.getPlayCount();
            download.setPlayCount(count != null ? count + 1 : 1);
        });
    }

    public MutableLiveData<String> getSongLyrics(Child song) {
        MutableLiveData<String> lyrics = new MutableLiveData<>(null);
        App.getSubsonicClientInstance(false).getMediaRetrievalClient().getLyrics(song.getArtist(), song.getTitle()).enqueue(new Callback<ApiResponse>() {
            @Override public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getLyrics() != null) {
                    lyrics.setValue(response.body().getSubsonicResponse().getLyrics().getValue());
                }
            }
            @Override public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {}
        });
        return lyrics;
    }
}
