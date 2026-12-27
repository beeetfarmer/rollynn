package com.cappielloantonio.tempo.viewmodel;

import android.app.Application;
import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.media3.common.util.UnstableApi;

import com.cappielloantonio.tempo.interfaces.StarCallback;
import com.cappielloantonio.tempo.model.Download;
import com.cappielloantonio.tempo.model.LyricsCache;
import com.cappielloantonio.tempo.model.Queue;
import com.cappielloantonio.tempo.repository.AlbumRepository;
import com.cappielloantonio.tempo.repository.ArtistRepository;
import com.cappielloantonio.tempo.repository.FavoriteRepository;
import com.cappielloantonio.tempo.repository.BetterLyricsRepository;
import com.cappielloantonio.tempo.repository.LrcGetRepository;
import com.cappielloantonio.tempo.repository.LyricsRepository;
import com.cappielloantonio.tempo.repository.OpenRepository;
import com.cappielloantonio.tempo.repository.QueueRepository;
import com.cappielloantonio.tempo.repository.ScrobbleCountRepository;
import com.cappielloantonio.tempo.repository.SongRepository;
import com.cappielloantonio.tempo.subsonic.models.AlbumID3;
import com.cappielloantonio.tempo.subsonic.models.ArtistID3;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.LyricsList;
import com.cappielloantonio.tempo.subsonic.models.PlayQueue;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.DownloadUtil;
import com.cappielloantonio.tempo.util.MappingUtil;
import com.cappielloantonio.tempo.util.NetworkUtil;
import com.cappielloantonio.tempo.util.OpenSubsonicExtensionsUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.google.gson.Gson;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

@OptIn(markerClass = UnstableApi.class)
public class PlayerBottomSheetViewModel extends AndroidViewModel {
    private static final String TAG = "PlayerBottomSheetViewModel";
    public static final int LYRICS_SOURCE_SERVER = 0;
    public static final int LYRICS_SOURCE_LRCLIB = 1;
    public static final int LYRICS_SOURCE_BETTERLYRICS = 2;

    public static final int SWITCH_RESULT_SWITCHED = 0;
    public static final int SWITCH_RESULT_NO_OTHER_SOURCE = 1;
    public static final int SWITCH_RESULT_LOADING = 2;

    private final SongRepository songRepository;
    private final AlbumRepository albumRepository;
    private final ArtistRepository artistRepository;
    private final QueueRepository queueRepository;
    private final FavoriteRepository favoriteRepository;
    private final OpenRepository openRepository;
    private final LrcGetRepository lrcGetRepository;
    private final BetterLyricsRepository betterLyricsRepository;
    private final LyricsRepository lyricsRepository;
    private final ScrobbleCountRepository scrobbleCountRepository;
    private final MutableLiveData<String> lyricsLiveData = new MutableLiveData<>(null);
    private final MutableLiveData<LyricsList> lyricsListLiveData = new MutableLiveData<>(null);
    private final MutableLiveData<Boolean> lyricsCachedLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<Integer> lyricsSourceLiveData = new MutableLiveData<>(LYRICS_SOURCE_SERVER);
    private final MutableLiveData<Boolean> lyricsSourceSwitchAvailableLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<String> descriptionLiveData = new MutableLiveData<>(null);
    private final MutableLiveData<Child> liveMedia = new MutableLiveData<>(null);
    private String playingType;
    private String playingId;
    private String playingAlbumId;
    private String playingArtistId;
    private final MutableLiveData<List<Child>> instantMix = new MutableLiveData<>(null);
    private final MutableLiveData<Integer> playerDominantColor = new MutableLiveData<>(null);
    private final Gson gson = new Gson();

    /** The cover id and edge colour of the art the player's cover has just put on screen. */
    private final MutableLiveData<android.util.Pair<String, Integer>> coverShown = new MutableLiveData<>(null);

    public LiveData<android.util.Pair<String, Integer>> getCoverShown() {
        return coverShown;
    }

    /** Called by the cover once its art is on screen, so the colours below change with it. */
    public void setCoverShown(String coverId, int edge) {
        coverShown.setValue(new android.util.Pair<>(coverId, edge));
    }

    public LiveData<Integer> getPlayerDominantColor() {
        return playerDominantColor;
    }

    public void setPlayerDominantColor(Integer color) {
        playerDominantColor.setValue(color);
    }

    private final MutableLiveData<int[]> lyricsPalette = new MutableLiveData<>(null);
    private final MutableLiveData<Boolean> lyricsImmersive = new MutableLiveData<>(false);

    /** The lyrics background colours from the album art (see LyricsPalette), or null for the default. */
    public LiveData<int[]> getLyricsPalette() {
        return lyricsPalette;
    }

    public void setLyricsPalette(int[] colors) {
        lyricsPalette.setValue(colors);
    }

    /** Whether the lyrics are shown with the player controls hidden. */
    public LiveData<Boolean> getLyricsImmersive() {
        return lyricsImmersive;
    }

    public void setLyricsImmersive(boolean immersive) {
        if (!Boolean.valueOf(immersive).equals(lyricsImmersive.getValue())) lyricsImmersive.setValue(immersive);
    }

    private boolean lyricsSyncState = true;
    private LiveData<LyricsCache> cachedLyricsSource;
    private String currentSongId;
    private final Observer<LyricsCache> cachedLyricsObserver = this::onCachedLyricsChanged;
    private int preferredLyricsSource = LYRICS_SOURCE_SERVER;
    private String serverLyrics;
    private LyricsList serverLyricsList;
    private String lrcGetLyrics;
    private LyricsList lrcGetLyricsList;
    private LyricsList betterLyricsList;
    /**
     * Lyrics saved on the phone. Kept apart from the server's: the saved copy is often LRCLIB's
     * (auto-download keeps whatever answered first), so it only stands in for the server when
     * no source has live lyrics, such as offline.
     */
    private String cachedLyrics;
    private LyricsList cachedLyricsList;
    private boolean pendingServer;
    private boolean pendingLrcGet;
    private boolean pendingBetter;
    private boolean autoSwitchPending;


    public PlayerBottomSheetViewModel(@NonNull Application application) {
        super(application);

        songRepository = new SongRepository();
        albumRepository = new AlbumRepository();
        artistRepository = new ArtistRepository();
        queueRepository = new QueueRepository();
        favoriteRepository = new FavoriteRepository();
        openRepository = new OpenRepository();
        lrcGetRepository = new LrcGetRepository();
        betterLyricsRepository = new BetterLyricsRepository();
        lyricsRepository = new LyricsRepository();
        scrobbleCountRepository = new ScrobbleCountRepository();
    }

    public LiveData<List<Queue>> getQueueSong() {
        return queueRepository.getLiveQueue();
    }

    public void setFavorite(Context context, Child media) {
        if (media != null) {
            if (media.getStarred() != null) {
                if (NetworkUtil.isOffline()) {
                    removeFavoriteOffline(media);
                } else {
                    removeFavoriteOnline(media);
                }
            } else {
                if (NetworkUtil.isOffline()) {
                    setFavoriteOffline(media);
                } else {
                    setFavoriteOnline(context, media);
                }
            }
        }
    }

    private void removeFavoriteOffline(Child media) {
        favoriteRepository.starLater(media.getId(), null, null, false);
        media.setStarred(null);
        liveMedia.postValue(media);
        MediaManager.postFavoriteEvent(media.getId(), null);
        songRepository.updateDownloadStarred(media.getId(), null);
    }

    private void removeFavoriteOnline(Child media) {
        favoriteRepository.unstar(media.getId(), null, null, new StarCallback() {
            @Override
            public void onError() {
                favoriteRepository.starLater(media.getId(), null, null, false);
            }
        });
        media.setStarred(null);
        liveMedia.postValue(media);
        MediaManager.postFavoriteEvent(media.getId(), null);
        songRepository.updateDownloadStarred(media.getId(), null);
    }

    private void setFavoriteOffline(Child media) {
        favoriteRepository.starLater(media.getId(), null, null, true);
        media.setStarred(new Date());
        liveMedia.postValue(media);
        MediaManager.postFavoriteEvent(media.getId(), media.getStarred());
        songRepository.updateDownloadStarred(media.getId(), media.getStarred());
    }

    private void setFavoriteOnline(Context context, Child media) {
        favoriteRepository.star(media.getId(), null, null, new StarCallback() {
            @Override
            public void onError() {
                favoriteRepository.starLater(media.getId(), null, null, true);
            }
        });

        media.setStarred(new Date());
        liveMedia.postValue(media);
        MediaManager.postFavoriteEvent(media.getId(), media.getStarred());
        songRepository.updateDownloadStarred(media.getId(), media.getStarred());

        if (Preferences.isStarredSyncEnabled() && Preferences.getDownloadDirectoryUri() == null) {
            DownloadUtil.getDownloadTracker(context).download(
                    MappingUtil.mapDownload(media),
                    new Download(media)
            );
        }
    }

     public LiveData<String> getLiveLyrics() {
        return lyricsLiveData;
    }

    public LiveData<LyricsList> getLiveLyricsList() {
        return lyricsListLiveData;
    }

    public LiveData<Integer> getLyricsSource() {
        return lyricsSourceLiveData;
    }

    public int getActiveLyricsSource() {
        boolean hasServer = hasAnyServerLyrics();
        boolean hasLrcGet = hasAnyLrcGetLyrics();
        boolean hasBetter = hasAnyBetterLyrics();

        if (sourceAvailable(preferredLyricsSource, hasServer, hasLrcGet, hasBetter)) {
            return preferredLyricsSource;
        }
        if (hasBetter) return LYRICS_SOURCE_BETTERLYRICS;
        if (hasLrcGet) return LYRICS_SOURCE_LRCLIB;
        if (hasServer) return LYRICS_SOURCE_SERVER;
        return preferredLyricsSource;
    }

    public LiveData<Boolean> getLyricsSourceSwitchAvailable() {
        return lyricsSourceSwitchAvailableLiveData;
    }

    public int switchLyricsSource() {
        if (!canSwitchLyricsSource()) {
            if (isAnyLyricsSourceLoading()) {
                autoSwitchPending = true;
                return SWITCH_RESULT_LOADING;
            }
            return SWITCH_RESULT_NO_OTHER_SOURCE;
        }

        boolean hasServer = hasAnyServerLyrics();
        boolean hasLrcGet = hasAnyLrcGetLyrics();
        boolean hasBetter = hasAnyBetterLyrics();

        int next = preferredLyricsSource;
        do {
            next = (next + 1) % 3;
        } while (next != preferredLyricsSource && !sourceAvailable(next, hasServer, hasLrcGet, hasBetter));

        if (next == preferredLyricsSource) return SWITCH_RESULT_NO_OTHER_SOURCE;
        preferredLyricsSource = next;
        autoSwitchPending = false;
        publishLyricsByPreferredSource();
        return SWITCH_RESULT_SWITCHED;
    }

    private boolean isAnyLyricsSourceLoading() {
        return pendingServer || pendingLrcGet || pendingBetter;
    }

    private boolean sourceAvailable(int source, boolean hasServer, boolean hasLrcGet, boolean hasBetter) {
        switch (source) {
            case LYRICS_SOURCE_SERVER: return hasServer;
            case LYRICS_SOURCE_LRCLIB: return hasLrcGet;
            case LYRICS_SOURCE_BETTERLYRICS: return hasBetter;
            default: return false;
        }
    }

    public void refreshMediaInfo(LifecycleOwner owner, Child media) {
        resetLyricsSources();
        lyricsCachedLiveData.postValue(false);

        clearCachedLyricsObserver();

        String songId = media != null ? media.getId() : currentSongId;

        if (TextUtils.isEmpty(songId) || owner == null) {
            return;
        }

        currentSongId = songId;

        observeCachedLyrics(owner, songId);

        LyricsCache cachedLyrics = lyricsRepository.getLyrics(songId);
        if (cachedLyrics != null) {
            onCachedLyricsChanged(cachedLyrics);
        }

        if (NetworkUtil.isOffline() || media == null) {
            return;
        }

        final String requestSongId = media.getId();
        pendingServer = true;
        pendingLrcGet = true;
        pendingBetter = true;

        if (OpenSubsonicExtensionsUtil.isSongLyricsExtensionAvailable()) {
            openRepository.getLyricsBySongId(media.getId()).observe(owner, lyricsList -> {
                if (!TextUtils.equals(currentSongId, requestSongId)) return;
                pendingServer = false;
                serverLyricsList = hasStructuredLyrics(lyricsList) ? lyricsList : null;
                serverLyrics = null;
                publishLyricsByPreferredSource();

                if (shouldAutoDownloadLyrics() && hasStructuredLyrics(serverLyricsList)) {
                    saveLyricsToCache(media, null, lyricsList);
                } else {
                    saveLrcGetIfServerHasNone(media);
                }
            });
        } else {
            songRepository.getSongLyrics(media).observe(owner, lyrics -> {
                if (!TextUtils.equals(currentSongId, requestSongId)) return;
                pendingServer = false;
                serverLyrics = lyrics;
                serverLyricsList = null;
                publishLyricsByPreferredSource();

                if (shouldAutoDownloadLyrics() && !TextUtils.isEmpty(lyrics)) {
                    saveLyricsToCache(media, lyrics, null);
                } else {
                    saveLrcGetIfServerHasNone(media);
                }
            });
        }

        lrcGetRepository.getLyrics(media).observe(owner, result -> {
            if (!TextUtils.equals(currentSongId, requestSongId)) return;
            pendingLrcGet = false;
            if (result != null) {
                lrcGetLyrics = result.getPlainLyrics();
                lrcGetLyricsList = hasStructuredLyrics(result.getSyncedLyrics()) ? result.getSyncedLyrics() : null;
            }
            publishLyricsByPreferredSource();

            // Only keep LRCLIB's copy once the server has answered without lyrics of its own.
            if (result != null && shouldAutoDownloadLyrics() && !pendingServer && !hasLiveServerLyrics()) {
                saveLyricsToCache(media, lrcGetLyrics, lrcGetLyricsList);
            }
        });

        betterLyricsRepository.getLyrics(media).observe(owner, lyricsList -> {
            if (!TextUtils.equals(currentSongId, requestSongId)) return;
            pendingBetter = false;
            betterLyricsList = hasStructuredLyrics(lyricsList) ? lyricsList : null;
            publishLyricsByPreferredSource();
        });
    }

    public LiveData<Child> getLiveMedia() {
        return liveMedia;
    }

    public void setLiveMedia(LifecycleOwner owner, String mediaType, String mediaId) {
        currentSongId = mediaId;

        if (!TextUtils.isEmpty(mediaId)) {
            refreshMediaInfo(owner, null);
        } else {
            clearCachedLyricsObserver();
            resetLyricsSources();
            lyricsCachedLiveData.postValue(false);
        }

        if (mediaType != null) {
            switch (mediaType) {
                case Constants.MEDIA_TYPE_MUSIC:
                    songRepository.getSong(mediaId).observe(owner, liveMedia::postValue);
                    descriptionLiveData.postValue(null);
                    break;
                case Constants.MEDIA_TYPE_PODCAST:
                    liveMedia.postValue(null);
                    break;
                default:
                    liveMedia.postValue(null);
                    break;
            }
        } else {
            liveMedia.postValue(null);
        }
    }

    /** What is playing, with the album and artist ids it was queued with. */
    public void setPlaying(String mediaType, String mediaId, String albumId, String artistId) {
        playingType = mediaType;
        playingId = mediaId;
        playingAlbumId = albumId;
        playingArtistId = artistId;
    }

    public boolean isMusicPlaying() {
        return Constants.MEDIA_TYPE_MUSIC.equals(playingType);
    }

    /** Looks up the playing song's album; answers once, with null when it cannot be found. */
    public LiveData<AlbumID3> getPlayingAlbum() {
        Child song = getPlayingSong();
        String id = song != null && !TextUtils.isEmpty(song.getAlbumId()) ? song.getAlbumId() : playingAlbumId;
        // Only the server's copy has the current id: a download has the one it was saved with.
        boolean fromServer = song != null && !(song instanceof Download) && !TextUtils.isEmpty(song.getAlbumId());
        if (fromServer) return albumRepository.getAlbum(id);
        return TextUtils.isEmpty(playingId) ? new MutableLiveData<>(null) : albumRepository.getAlbumOfSong(playingId, id);
    }

    public String getPlayingArtistId() {
        Child song = getPlayingSong();
        return song != null && !TextUtils.isEmpty(song.getArtistId()) ? song.getArtistId() : playingArtistId;
    }

    /** The playing song with its credits, asked from the server unless they are loaded; null when it cannot say. */
    public LiveData<Child> getPlayingCredits() {
        Child song = getPlayingSong();
        if (song != null && song.getArtists() != null) return new MutableLiveData<>(song);
        return TextUtils.isEmpty(playingId) ? new MutableLiveData<>(null) : songRepository.getServerSong(playingId);
    }

    /** Looks up an artist; answers once, with null when it cannot be found. */
    public LiveData<ArtistID3> getArtist(String id) {
        return TextUtils.isEmpty(id) ? new MutableLiveData<>(null) : artistRepository.getArtist(id);
    }

    /**
     * The server's copy of the song playing (the download when the server gave none), or null
     * while the one loaded is still another song's. Its ids are preferred: retagging an album can
     * change them after it was queued.
     */
    private Child getPlayingSong() {
        Child song = liveMedia.getValue();
        return song != null && TextUtils.equals(song.getId(), playingId) ? song : null;
    }

    public void setLiveDescription(String description) {
        descriptionLiveData.postValue(description);
    }

    public LiveData<String> getLiveDescription() {
        return descriptionLiveData;
    }

    public LiveData<List<Child>> getMediaInstantMix(LifecycleOwner owner, Child media) {
        instantMix.setValue(Collections.emptyList());

        songRepository.getInstantMix(media.getId(), Constants.SeedType.TRACK, 20).observe(owner, instantMix::postValue);

        return instantMix;
    }

    public LiveData<PlayQueue> getPlayQueue() {
        return queueRepository.getPlayQueue();
    }

    public boolean savePlayQueue() {
        Child media = getLiveMedia().getValue();
        List<Child> queue = queueRepository.getMedia();
        List<String> ids = queue.stream().map(Child::getId).collect(Collectors.toList());

        if (media != null) {
            // TODO: We need to get the actual playback position here
            Log.d(TAG, "Saving play queue - Current: " + media.getId() + ", Items: " + ids.size());
            queueRepository.savePlayQueue(ids, media.getId(), 0); // Still hardcoded to 0 for now
            return true;
        }
        return false;
    }
    private void observeCachedLyrics(LifecycleOwner owner, String songId) {
        if (TextUtils.isEmpty(songId)) {
            return;
        }

        cachedLyricsSource = lyricsRepository.observeLyrics(songId);
        cachedLyricsSource.observe(owner, cachedLyricsObserver);
    }

    private void clearCachedLyricsObserver() {
        if (cachedLyricsSource != null) {
            cachedLyricsSource.removeObserver(cachedLyricsObserver);
            cachedLyricsSource = null;
        }
    }

    private void onCachedLyricsChanged(LyricsCache lyricsCache) {
        if (lyricsCache == null) {
            lyricsCachedLiveData.postValue(false);
            return;
        }

        lyricsCachedLiveData.postValue(true);

        cachedLyricsList = null;
        cachedLyrics = lyricsCache.getLyrics();
        if (!TextUtils.isEmpty(lyricsCache.getStructuredLyrics())) {
            try {
                cachedLyricsList = gson.fromJson(lyricsCache.getStructuredLyrics(), LyricsList.class);
                cachedLyrics = null;
            } catch (Exception ignored) {
                // Unreadable structured copy: fall back to the plain text.
            }
        }

        publishLyricsByPreferredSource();
    }

    private void resetLyricsSources() {
        preferredLyricsSource = LYRICS_SOURCE_BETTERLYRICS;
        serverLyrics = null;
        serverLyricsList = null;
        lrcGetLyrics = null;
        lrcGetLyricsList = null;
        betterLyricsList = null;
        cachedLyrics = null;
        cachedLyricsList = null;
        pendingServer = false;
        pendingLrcGet = false;
        pendingBetter = false;
        autoSwitchPending = false;

        lyricsSourceLiveData.postValue(LYRICS_SOURCE_BETTERLYRICS);
        lyricsSourceSwitchAvailableLiveData.postValue(false);
        lyricsLiveData.postValue(null);
        lyricsListLiveData.postValue(null);
    }

    private void publishLyricsByPreferredSource() {
        boolean hasServer = hasAnyServerLyrics();
        boolean hasLrcGet = hasAnyLrcGetLyrics();
        boolean hasBetter = hasAnyBetterLyrics();

        int availableCount = (hasServer ? 1 : 0) + (hasLrcGet ? 1 : 0) + (hasBetter ? 1 : 0);
        lyricsSourceSwitchAvailableLiveData.postValue(availableCount >= 2);

        if (autoSwitchPending) {
            if (availableCount >= 2) {
                int next = preferredLyricsSource;
                do {
                    next = (next + 1) % 3;
                } while (next != preferredLyricsSource && !sourceAvailable(next, hasServer, hasLrcGet, hasBetter));
                if (next != preferredLyricsSource) preferredLyricsSource = next;
                autoSwitchPending = false;
            } else if (!isAnyLyricsSourceLoading()) {
                autoSwitchPending = false;
            }
        }

        int effectiveSource = preferredLyricsSource;
        if (!sourceAvailable(effectiveSource, hasServer, hasLrcGet, hasBetter)) {
            if (hasBetter) effectiveSource = LYRICS_SOURCE_BETTERLYRICS;
            else if (hasLrcGet) effectiveSource = LYRICS_SOURCE_LRCLIB;
            else if (hasServer) effectiveSource = LYRICS_SOURCE_SERVER;
            else effectiveSource = LYRICS_SOURCE_BETTERLYRICS;
        }

        lyricsSourceLiveData.postValue(effectiveSource);

        switch (effectiveSource) {
            case LYRICS_SOURCE_LRCLIB:
                lyricsListLiveData.postValue(lrcGetLyricsList);
                lyricsLiveData.postValue(lrcGetLyrics);
                return;
            case LYRICS_SOURCE_BETTERLYRICS:
                lyricsListLiveData.postValue(betterLyricsList);
                lyricsLiveData.postValue(null);
                return;
            case LYRICS_SOURCE_SERVER:
            default:
                if (hasServer) {
                    boolean live = hasLiveServerLyrics();
                    lyricsListLiveData.postValue(live ? serverLyricsList : cachedLyricsList);
                    lyricsLiveData.postValue(live ? serverLyrics : cachedLyrics);
                    return;
                }
                break;
        }

        if (hasBetter) {
            lyricsListLiveData.postValue(betterLyricsList);
            lyricsLiveData.postValue(null);
            return;
        }

        if (hasLrcGet) {
            lyricsListLiveData.postValue(lrcGetLyricsList);
            lyricsLiveData.postValue(lrcGetLyrics);
            return;
        }

        lyricsListLiveData.postValue(null);
        lyricsLiveData.postValue(null);
    }

    private boolean canSwitchLyricsSource() {
        int count = (hasAnyServerLyrics() ? 1 : 0) + (hasAnyLrcGetLyrics() ? 1 : 0) + (hasAnyBetterLyrics() ? 1 : 0);
        return count >= 2;
    }

    /** Server lyrics, or the saved copy standing in for them when no source has live lyrics. */
    private boolean hasAnyServerLyrics() {
        if (hasLiveServerLyrics()) return true;
        boolean otherLive = hasAnyLrcGetLyrics() || hasAnyBetterLyrics();
        return !otherLive && (hasStructuredLyrics(cachedLyricsList) || hasText(cachedLyrics));
    }

    /** Auto-download keeps LRCLIB's lyrics when the server answered without any (LRCLIB may answer first). */
    private void saveLrcGetIfServerHasNone(Child media) {
        if (shouldAutoDownloadLyrics() && !hasLiveServerLyrics() && hasAnyLrcGetLyrics()) {
            saveLyricsToCache(media, lrcGetLyrics, lrcGetLyricsList);
        }
    }

    private boolean hasLiveServerLyrics() {
        return hasStructuredLyrics(serverLyricsList) || hasText(serverLyrics);
    }

    private boolean hasAnyLrcGetLyrics() {
        return hasStructuredLyrics(lrcGetLyricsList) || hasText(lrcGetLyrics);
    }

    private boolean hasAnyBetterLyrics() {
        return hasStructuredLyrics(betterLyricsList);
    }

    private boolean hasText(String value) {
        return !TextUtils.isEmpty(value) && !value.trim().isEmpty();
    }

    private void saveLyricsToCache(Child media, String lyrics, LyricsList lyricsList) {
        if (media == null) {
            return;
        }

        if ((lyricsList == null || !hasStructuredLyrics(lyricsList)) && TextUtils.isEmpty(lyrics)) {
            return;
        }

        LyricsCache lyricsCache = new LyricsCache(media.getId());
        lyricsCache.setArtist(media.getArtist());
        lyricsCache.setTitle(media.getTitle());
        lyricsCache.setUpdatedAt(System.currentTimeMillis());

        if (lyricsList != null && hasStructuredLyrics(lyricsList)) {
            lyricsCache.setStructuredLyrics(gson.toJson(lyricsList));
            lyricsCache.setLyrics(null);
        } else {
            lyricsCache.setLyrics(lyrics);
            lyricsCache.setStructuredLyrics(null);
        }

        lyricsRepository.insert(lyricsCache);
        lyricsCachedLiveData.postValue(true);
    }

    private boolean hasStructuredLyrics(LyricsList lyricsList) {
        return lyricsList != null
                && lyricsList.getStructuredLyrics() != null
                && !lyricsList.getStructuredLyrics().isEmpty()
                && lyricsList.getStructuredLyrics().get(0) != null
                && lyricsList.getStructuredLyrics().get(0).getLine() != null
                && !lyricsList.getStructuredLyrics().get(0).getLine().isEmpty();
    }

    private boolean shouldAutoDownloadLyrics() {
        return Preferences.isAutoDownloadLyricsEnabled();
    }

    public boolean downloadCurrentLyrics() {
        Child media = getLiveMedia().getValue();
        if (media == null) {
            return false;
        }

        LyricsList lyricsList = lyricsListLiveData.getValue();
        String lyrics = lyricsLiveData.getValue();

        if ((lyricsList == null || !hasStructuredLyrics(lyricsList)) && TextUtils.isEmpty(lyrics)) {
            return false;
        }

        saveLyricsToCache(media, lyrics, lyricsList);
        return true;
    }

    public LiveData<Boolean> getLyricsCachedState() {
        return lyricsCachedLiveData;
    }

    public void changeSyncLyricsState() {
        lyricsSyncState = !lyricsSyncState;
    }

    public boolean getSyncLyricsState() {
        return lyricsSyncState;
    }

    public LiveData<Long> getScrobbleCount(String artist, String track) {
        return scrobbleCountRepository.getCount(artist, track);
    }

    private final com.cappielloantonio.tempo.koito.KoitoRepository koitoRepository = new com.cappielloantonio.tempo.koito.KoitoRepository();

    public LiveData<Long> getKoitoTrackCount(String artist, String title, String album) {
        return koitoRepository.getTrackCount(artist, title, album);
    }
}
