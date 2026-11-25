package com.cappielloantonio.tempo.repository;

import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.database.AppDatabase;
import com.cappielloantonio.tempo.database.dao.DownloadDao;
import com.cappielloantonio.tempo.database.dao.DownloadedPlaylistInfo;
import com.cappielloantonio.tempo.database.dao.PlaylistDao;
import com.cappielloantonio.tempo.subsonic.base.ApiResponse;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.Playlist;
import com.cappielloantonio.tempo.util.NetworkUtil;
import com.cappielloantonio.tempo.util.PlaylistCoverCache;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class PlaylistRepository {
    private static final MutableLiveData<Boolean> playlistUpdateTrigger = new MutableLiveData<>();

    public LiveData<Boolean> getPlaylistUpdateTrigger() {
        return playlistUpdateTrigger;
    }

    public void notifyPlaylistChanged() {
        playlistUpdateTrigger.postValue(true);
        refreshAllPlaylists();
    }

    @androidx.media3.common.util.UnstableApi
    private final PlaylistDao playlistDao = AppDatabase.getInstance().playlistDao();
    private static final MutableLiveData<List<Playlist>> allPlaylistsLiveData = new MutableLiveData<>();

    public LiveData<List<Playlist>> getAllPlaylists(LifecycleOwner owner) {
        refreshAllPlaylists();
        return allPlaylistsLiveData;
    }

    public void refreshAllPlaylists() {
        if (NetworkUtil.isServerUnreachable()) {
            loadPlaylistsFromDownloads(null);
            return;
        }

        // Until the first ping fails, an unreachable server looks reachable and the request
        // below takes its full connect timeout (20s) to fail, so show downloads meanwhile.
        AtomicBoolean serverAnswered = new AtomicBoolean(false);
        if (allPlaylistsLiveData.getValue() == null) {
            loadPlaylistsFromDownloads(serverAnswered);
        }

        App.getSubsonicClientInstance(false)
                .getPlaylistClient()
                .getPlaylists()
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful() && response.body() != null
                                && response.body().getSubsonicResponse().getPlaylists() != null) {
                            List<Playlist> playlists = response.body().getSubsonicResponse().getPlaylists().getPlaylists();
                            for (Playlist p : playlists) {
                                PlaylistCoverCache.save(p.getId(), p.getCoverArtId());
                            }
                            serverAnswered.set(true);
                            allPlaylistsLiveData.postValue(playlists);
                        } else {
                            loadPlaylistsFromDownloads(null);
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        loadPlaylistsFromDownloads(null);
                    }
                });
    }

    @androidx.media3.common.util.UnstableApi
    private void loadPlaylistsFromDownloads(@Nullable AtomicBoolean unlessServerAnswered) {
        new Thread(() -> {
            DownloadDao downloadDao = AppDatabase.getInstance().downloadDao();
            List<DownloadedPlaylistInfo> infos = downloadDao.getDownloadedPlaylistsSync();
            List<Playlist> pinned = playlistDao.getAllSync();
            List<Playlist> playlists = new ArrayList<>();
            for (DownloadedPlaylistInfo info : infos) {
                String coverArtId = null;
                if (pinned != null) {
                    for (Playlist pp : pinned) {
                        if (pp.getId().equals(info.playlistId)) {
                            coverArtId = pp.getCoverArtId();
                            break;
                        }
                    }
                }
                if (coverArtId == null) {
                    coverArtId = PlaylistCoverCache.get(info.playlistId);
                }
                Playlist p = new Playlist(info.playlistId, info.playlistName, info.totalDuration, info.songCount, coverArtId);
                playlists.add(p);
            }
            if (unlessServerAnswered != null && unlessServerAnswered.get()) return;
            allPlaylistsLiveData.postValue(playlists);
        }).start();
    }

    public MutableLiveData<List<Playlist>> getPlaylists(boolean random, int size) {
        MutableLiveData<List<Playlist>> listLivePlaylists = new MutableLiveData<>(new ArrayList<>());

        App.getSubsonicClientInstance(false)
                .getPlaylistClient()
                .getPlaylists()
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getPlaylists() != null && response.body().getSubsonicResponse().getPlaylists().getPlaylists() != null) {
                            List<Playlist> playlists = response.body().getSubsonicResponse().getPlaylists().getPlaylists();

                            if (random) {
                                Collections.shuffle(playlists);
                                listLivePlaylists.setValue(playlists.subList(0, Math.min(playlists.size(), size)));
                            } else {
                                listLivePlaylists.setValue(playlists);
                            }
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                    }
                });

        return listLivePlaylists;
    }

    public MutableLiveData<List<Child>> getPlaylistSongs(String id) {
        MutableLiveData<List<Child>> listLivePlaylistSongs = new MutableLiveData<>();

        if (NetworkUtil.isServerUnreachable()) {
            loadPlaylistFromDownloads(id, listLivePlaylistSongs);
            return listLivePlaylistSongs;
        }

        App.getSubsonicClientInstance(false)
                .getPlaylistClient()
                .getPlaylist(id)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful() && response.body() != null
                                && response.body().getSubsonicResponse().getPlaylist() != null) {
                            List<Child> songs = response.body().getSubsonicResponse().getPlaylist().getEntries();
                            listLivePlaylistSongs.postValue(songs);
                        } else {
                            loadPlaylistFromDownloads(id, listLivePlaylistSongs);
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        loadPlaylistFromDownloads(id, listLivePlaylistSongs);
                    }
                });

        return listLivePlaylistSongs;
    }

    /** The playlist's downloaded tracks only, never waiting on the server. */
    @androidx.media3.common.util.UnstableApi
    public MutableLiveData<List<Child>> getDownloadedPlaylistSongs(String id) {
        MutableLiveData<List<Child>> songs = new MutableLiveData<>();
        loadPlaylistFromDownloads(id, songs);
        return songs;
    }

    @androidx.media3.common.util.UnstableApi
    private void loadPlaylistFromDownloads(String playlistId, MutableLiveData<List<Child>> target) {
        new Thread(() -> {
            DownloadDao downloadDao = AppDatabase.getInstance().downloadDao();
            List<Child> songs = new ArrayList<>(downloadDao.getByPlaylistIdSync(playlistId));
            target.postValue(songs);
        }).start();
    }

    public MutableLiveData<Playlist> getPlaylist(String id) {
        MutableLiveData<Playlist> playlistLiveData = new MutableLiveData<>();

        App.getSubsonicClientInstance(false)
                .getPlaylistClient()
                .getPlaylist(id)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful()
                                && response.body() != null
                                && response.body().getSubsonicResponse().getPlaylist() != null) {
                            playlistLiveData.setValue(response.body().getSubsonicResponse().getPlaylist());
                        } else {
                            playlistLiveData.setValue(null);
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        playlistLiveData.setValue(null);
                    }
                });

        return playlistLiveData;
    }

    /**
     * The server answers a refused change (a smart playlist, someone else's) with HTTP 200 and
     * status "failed", so a 200 alone doesn't mean the playlist changed.
     */
    public static boolean isOk(Response<ApiResponse> response) {
        return response.isSuccessful() && response.body() != null
                && response.body().getSubsonicResponse() != null
                && "ok".equals(response.body().getSubsonicResponse().getStatus());
    }

    /** The reason the server gave for refusing a change, if it gave one. */
    public static String refusal(Response<ApiResponse> response) {
        if (!response.isSuccessful() || response.body() == null || response.body().getSubsonicResponse() == null) return null;
        com.cappielloantonio.tempo.subsonic.models.Error error = response.body().getSubsonicResponse().getError();
        return error != null ? error.getMessage() : null;
    }

    public interface AddToPlaylistCallback {
        void onSuccess();
        void onFailure();

        /** The server answered but wouldn't make the change, saying [message] (may be null). */
        default void onRefused(String message) {
            onFailure();
        }

        void onAllSkipped();
    }

    public void addSongToPlaylist(String playlistId, ArrayList<String> songsId, Boolean playlistVisibilityIsPublic, AddToPlaylistCallback callback) {
        android.util.Log.d("PlaylistRepository", "addSongToPlaylist: id=" + playlistId + ", songs=" + songsId);
        if (songsId.isEmpty()) {
            if (callback != null) callback.onAllSkipped();
        } else{
            App.getSubsonicClientInstance(false)
                    .getPlaylistClient()
                    .updatePlaylist(playlistId, null, playlistVisibilityIsPublic, songsId, null)
                    .enqueue(new Callback<ApiResponse>() {
                        @Override
                        public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                            boolean ok = isOk(response);
                            if (ok) notifyPlaylistChanged();
                            if (callback != null) {
                                if (ok) callback.onSuccess();
                                else if (response.isSuccessful()) callback.onRefused(refusal(response));
                                else callback.onFailure();
                            }
                        }

                        @Override
                        public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                            if (callback != null) callback.onFailure();
                        }
                    });
        }
    }

    public void addSongToPlaylist(String playlistId, ArrayList<String> songsId, Boolean playlistVisibilityIsPublic) {
        addSongToPlaylist(playlistId, songsId, playlistVisibilityIsPublic, null);
    }

    public void removeSongFromPlaylist(String playlistId, int index, AddToPlaylistCallback callback) {
        ArrayList<Integer> indexes = new ArrayList<>();
        indexes.add(index);
        App.getSubsonicClientInstance(false)
                .getPlaylistClient()
                .updatePlaylist(playlistId, null, null, null, indexes)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        boolean ok = isOk(response);
                        if (ok) notifyPlaylistChanged();
                        if (callback != null) {
                            if (ok) callback.onSuccess();
                            else callback.onFailure();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        if (callback != null) callback.onFailure();
                    }
                });
    }

    public void createPlaylist(String playlistId, String name, ArrayList<String> songsId) {
        createPlaylist(playlistId, name, songsId, null);
    }

    public void createPlaylist(String playlistId, String name, ArrayList<String> songsId, AddToPlaylistCallback callback) {
        App.getSubsonicClientInstance(false)
                .getPlaylistClient()
                .createPlaylist(playlistId, name, songsId)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful()) {
                            notifyPlaylistChanged();
                            if (callback != null) callback.onSuccess();
                        } else if (callback != null) {
                            callback.onFailure();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        if (callback != null) callback.onFailure();
                    }
                });
    }

    public void updatePlaylist(String playlistId, String name, ArrayList<String> songsId) {
        App.getSubsonicClientInstance(false)
                .getPlaylistClient()
                .updatePlaylist(playlistId, name, null, null, null)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful()) {
                            // After renaming, we need to handle the song list update.
                            // Subsonic doesn't have a "replace all songs" in updatePlaylist.
                            // So we might still need to recreate if the songs changed significantly,
                            // but if we just renamed, we should update the local pinned database.
                            updateLocalPinnedPlaylistName(playlistId, name);
                            notifyPlaylistChanged();
                        }

                        // If songsId is provided, we might want to re-sync them.
                        // For now, let's at least fix the name duplication issue.
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                    }
                });
    }

    @androidx.media3.common.util.UnstableApi
    public void updateLocalPinnedPlaylistName(String id, String newName) {
        new Thread(() -> {
            List<Playlist> pinned = playlistDao.getAllSync();
            if (pinned != null) {
                for (Playlist p : pinned) {
                    if (p.getId().equals(id)) {
                        p.setName(newName);
                        playlistDao.insert(p); // Replace strategy will update it
                        break;
                    }
                }
            }
        }).start();
    }

    public void deletePlaylist(String playlistId) {
        App.getSubsonicClientInstance(false)
                .getPlaylistClient()
                .deletePlaylist(playlistId)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful()) notifyPlaylistChanged();
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {

                    }
                });
    }
    @androidx.media3.common.util.UnstableApi
    public LiveData<List<Playlist>> getPinnedPlaylists() {
        return playlistDao.getAll();
    }

    @androidx.media3.common.util.UnstableApi
    public void insert(Playlist playlist) {
        InsertThreadSafe insert = new InsertThreadSafe(playlistDao, playlist);
        Thread thread = new Thread(insert);
        thread.start();
    }

    @androidx.media3.common.util.UnstableApi
    public void delete(Playlist playlist) {
        DeleteThreadSafe delete = new DeleteThreadSafe(playlistDao, playlist);
        Thread thread = new Thread(delete);
        thread.start();
    }

    @androidx.media3.common.util.UnstableApi
    public void updatePinnedPlaylists() {
        updatePinnedPlaylists(null);
    }

    @androidx.media3.common.util.UnstableApi
    public void updatePinnedPlaylists(List<String> forceIds) {
        new Thread(() -> {
            List<Playlist> pinned = playlistDao.getAllSync();
            if (pinned != null && !pinned.isEmpty()) {
                App.getSubsonicClientInstance(false)
                        .getPlaylistClient()
                        .getPlaylists()
                        .enqueue(new Callback<ApiResponse>() {
                            @Override
                            public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                                if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getPlaylists() != null) {
                                    List<Playlist> remotes = response.body().getSubsonicResponse().getPlaylists().getPlaylists();
                                    new Thread(() -> {
                                        for (Playlist p : pinned) {
                                            Playlist match = null;
                                            if (remotes != null) {
                                                for (Playlist r : remotes) {
                                                    if (p.getId().equals(r.getId())) {
                                                        match = r;
                                                        break;
                                                    }
                                                }
                                            }
                                            if (match == null) {
                                                // Gone from the server (deleted, recreated with a new id, or pinned on another
                                                // server): it would only open as an empty page, so drop the pin.
                                                playlistDao.delete(p);
                                                continue;
                                            }
                                            p.setName(match.getName());
                                            p.setSongCount(match.getSongCount());
                                            p.setDuration(match.getDuration());
                                            p.setCoverArtId(match.getCoverArtId());
                                            // update, not insert: a pin removed while this ran must stay removed.
                                            playlistDao.update(p);
                                        }
                                    }).start();
                                }
                            }

                            @Override
                            public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                            }
                        });
            }
        }).start();
    }

    private static class InsertThreadSafe implements Runnable {
        private final PlaylistDao playlistDao;
        private final Playlist playlist;

        public InsertThreadSafe(PlaylistDao playlistDao, Playlist playlist) {
            this.playlistDao = playlistDao;
            this.playlist = playlist;
        }

        @Override
        public void run() {
            playlistDao.insert(playlist);
        }
    }

    private static class DeleteThreadSafe implements Runnable {
        private final PlaylistDao playlistDao;
        private final Playlist playlist;

        public DeleteThreadSafe(PlaylistDao playlistDao, Playlist playlist) {
            this.playlistDao = playlistDao;
            this.playlist = playlist;
        }

        @Override
        public void run() {
            playlistDao.delete(playlist);
        }
    }
}
