package com.cappielloantonio.tempo.service;

import android.content.ComponentName;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.SessionToken;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.interfaces.MediaIndexCallback;
import com.cappielloantonio.tempo.model.Chronology;
import com.cappielloantonio.tempo.repository.ChronologyRepository;
import com.cappielloantonio.tempo.repository.QueueRepository;
import com.cappielloantonio.tempo.repository.SongRepository;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStation;
import com.cappielloantonio.tempo.subsonic.models.PodcastEpisode;
import com.cappielloantonio.tempo.util.Constants.SeedType;
import com.cappielloantonio.tempo.util.MappingUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.PlaybackViewModel;
import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.MoreExecutors;

import java.lang.ref.WeakReference;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class MediaManager {
    private static final String TAG = "MediaManager";
    private static WeakReference<MediaBrowser> attachedBrowserRef = new WeakReference<>(null);
    public static AtomicBoolean justStarted = new AtomicBoolean(false);
    private static int lastPlayNextInsertedIndex = -1;

    private static final ExecutorService backgroundExecutor = Executors.newSingleThreadExecutor();

    /** Waits for queued background work, such as a queue being mapped. */
    @androidx.annotation.VisibleForTesting
    public static void awaitBackground() throws Exception {
        backgroundExecutor.submit(() -> { }).get();
    }
    private static final MutableLiveData<String> scrobbledSongId = new MutableLiveData<>();
    private static final AtomicLong scrobbleVersion = new AtomicLong(0);
    private static final Map<String, Integer> playCountIncrements = new ConcurrentHashMap<>();

    public static LiveData<String> getScrobbledSongId() {
        return scrobbledSongId;
    }

    public static long getScrobbleVersion() {
        return scrobbleVersion.get();
    }

    public static int getPlayCountIncrement(String songId) {
        if (songId == null) return 0;
        return playCountIncrements.getOrDefault(songId, 0);
    }

    public static void resetPlayCountIncrement(String songId) {
        if (songId != null) playCountIncrements.remove(songId);
    }

    public static void postScrobbleEvent(String songId) {
        scrobbleVersion.incrementAndGet();
        playCountIncrements.merge(songId, 1, Integer::sum);
        scrobbledSongId.postValue(songId);
    }

    private static final MutableLiveData<Object[]> favoriteEvent = new MutableLiveData<>();

    public static LiveData<Object[]> getFavoriteEvent() {
        return favoriteEvent;
    }

    public static void postFavoriteEvent(String songId, Date starred) {
        favoriteEvent.postValue(new Object[]{songId, starred});
    }

    private static final MutableLiveData<Object[]> ratingEvent = new MutableLiveData<>();

    public static LiveData<Object[]> getRatingEvent() {
        return ratingEvent;
    }

    public static void postRatingEvent(String songId, int rating) {
        ratingEvent.postValue(new Object[]{songId, rating});
    }

    public static void registerPlaybackObserver(
            ListenableFuture<MediaBrowser> browserFuture,
            PlaybackViewModel playbackViewModel
    ) {
        if (browserFuture == null) return;

        Futures.addCallback(browserFuture, new FutureCallback<MediaBrowser>() {
            @Override
            public void onSuccess(MediaBrowser browser) {
                MediaBrowser current = attachedBrowserRef.get();
                if (current != browser) {
                    browser.addListener(new Player.Listener() {
                        @Override
                        public void onEvents(@NonNull Player player, @NonNull Player.Events events) {
                            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                                lastPlayNextInsertedIndex = -1;
                            }

                            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)
                                    || events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)
                                    || events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {

                                String mediaId = player.getCurrentMediaItem() != null
                                        ? player.getCurrentMediaItem().mediaId
                                        : null;

                                boolean playing = player.getPlaybackState() == Player.STATE_READY
                                        && player.getPlayWhenReady();

                                playbackViewModel.update(mediaId, playing);
                            }
                        }
                    });

                    String mediaId = browser.getCurrentMediaItem() != null
                            ? browser.getCurrentMediaItem().mediaId
                            : null;
                    boolean playing = browser.getPlaybackState() == Player.STATE_READY && browser.getPlayWhenReady();
                    playbackViewModel.update(mediaId, playing);

                    attachedBrowserRef = new WeakReference<>(browser);
                } else {
                    String mediaId = browser.getCurrentMediaItem() != null
                            ? browser.getCurrentMediaItem().mediaId
                            : null;
                    boolean playing = browser.getPlaybackState() == Player.STATE_READY && browser.getPlayWhenReady();
                    playbackViewModel.update(mediaId, playing);
                }
            }

            @Override
            public void onFailure(@NonNull Throwable t) {
                Log.e(TAG, "Failed to get MediaBrowser instance", t);
            }
        }, MoreExecutors.directExecutor());
    }

    public static void onBrowserReleased(@Nullable MediaBrowser released) {
        MediaBrowser attached = attachedBrowserRef.get();
        if (attached == released) {
            attachedBrowserRef.clear();
        }
    }

    public static void reset(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        if (mediaBrowserListenableFuture.get().isPlaying()) {
                            mediaBrowserListenableFuture.get().pause();
                        }

                        mediaBrowserListenableFuture.get().stop();
                        mediaBrowserListenableFuture.get().clearMediaItems();
                        clearDatabase();
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void hide(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        if (mediaBrowserListenableFuture.get().isPlaying()) {
                            mediaBrowserListenableFuture.get().pause();
                        }
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void check(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        if (mediaBrowserListenableFuture.get().getMediaItemCount() < 1) {
                            List<Child> media = getQueueRepository().getMedia();
                            if (media != null && media.size() >= 1) {
                                init(mediaBrowserListenableFuture, media);
                            }
                        }
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void init(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, List<Child> media) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        mediaBrowserListenableFuture.get().clearMediaItems();
                        mediaBrowserListenableFuture.get().setMediaItems(MappingUtil.mapMediaItems(media));
                        mediaBrowserListenableFuture.get().seekTo(getQueueRepository().getLastPlayedMediaIndex(), getQueueRepository().getLastPlayedMediaTimestamp());
                        mediaBrowserListenableFuture.get().prepare();
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    @OptIn(markerClass = UnstableApi.class)
    public static void startQueue(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, List<Child> media, int startIndex) {
        if (mediaBrowserListenableFuture != null) {

            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        final MediaBrowser browser = mediaBrowserListenableFuture.get();
                        // Mapping a long list reads the downloads table, so it stays off the main thread.
                        backgroundExecutor.execute(() -> {
                        final List<MediaItem> items = MappingUtil.mapMediaItems(media);
                        new Handler(Looper.getMainLooper()).post(() -> {
                            justStarted.set(true);
                            browser.setMediaItems(items, startIndex, 0);
                            browser.prepare();

                            Player.Listener timelineListener = new Player.Listener() {
                                @Override
                                public void onTimelineChanged(Timeline timeline, int reason) {
                                    
                                    int itemCount = browser.getMediaItemCount();
                                    if (itemCount > 0 && startIndex >= 0 && startIndex < itemCount) {
                                        browser.seekTo(startIndex, 0);
                                        browser.play();
                                        browser.removeListener(this);
                                    } else {
                                        Log.d(TAG, "Cannot start playback: itemCount=" + itemCount + ", startIndex=" + startIndex);
                                    }
                                }
                            };
                            
                            browser.addListener(timelineListener);
                        });
                        getQueueRepository().insertAll(media, true, 0, startIndex);
                        });
                    }
                } catch (ExecutionException | InterruptedException e) {
                    Log.e(TAG, "Error in startQueue: " + e.getMessage(), e);
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void startQueue(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, Child media) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        MediaBrowser browser = mediaBrowserListenableFuture.get();
                        justStarted.set(true);
                        browser.setMediaItem(MappingUtil.mapMediaItem(media));
                        browser.prepare();
                        browser.play();
                        enqueueDatabase(media, true, 0);
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void playDownloadedMediaItem(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, MediaItem mediaItem) {
        if (mediaBrowserListenableFuture != null && mediaItem != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        MediaBrowser mediaBrowser = mediaBrowserListenableFuture.get();
                        justStarted.set(true);
                        mediaBrowser.setMediaItem(mediaItem);
                        mediaBrowser.prepare();
                        mediaBrowser.play();
                        clearDatabase();
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void startRadio(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, InternetRadioStation internetRadioStation) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        MediaBrowser browser = mediaBrowserListenableFuture.get();
                        justStarted.set(true);
                        browser.setMediaItem(MappingUtil.mapInternetRadioStation(internetRadioStation));
                        browser.prepare();
                        browser.play();
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void startPodcast(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, PodcastEpisode podcastEpisode) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        MediaBrowser browser = mediaBrowserListenableFuture.get();
                        justStarted.set(true);
                        browser.setMediaItem(MappingUtil.mapMediaItem(podcastEpisode));
                        browser.prepare();
                        browser.play();
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void enqueue(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, List<Child> media, boolean playImmediatelyAfter) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        Log.e(TAG, "enqueue");
                        MediaBrowser browser = mediaBrowserListenableFuture.get();
                        // Insert straight after the current track: with shuffle on the "next"
                        // index can be anywhere in the queue, and with repeat-one it is the
                        // current track itself.
                        if (playImmediatelyAfter && browser.getNextMediaItemIndex() != -1) {
                            int insertIndex;
                            if (Preferences.getPlayNextBehavior().equals(Preferences.PLAY_NEXT_BEHAVIOR_SEQUENTIAL)) {
                                if (lastPlayNextInsertedIndex == -1) {
                                    insertIndex = browser.getCurrentMediaItemIndex() + 1;
                                } else {
                                    insertIndex = Math.min(lastPlayNextInsertedIndex, browser.getMediaItemCount());
                                }
                                lastPlayNextInsertedIndex = insertIndex + media.size();
                            } else {
                                insertIndex = browser.getCurrentMediaItemIndex() + 1;
                                lastPlayNextInsertedIndex = insertIndex + media.size();
                            }
                            enqueueDatabase(media, false, insertIndex);
                            browser.addMediaItems(insertIndex, MappingUtil.mapMediaItems(media));
                        } else {
                            enqueueDatabase(media, false, mediaBrowserListenableFuture.get().getMediaItemCount());
                            mediaBrowserListenableFuture.get().addMediaItems(MappingUtil.mapMediaItems(media));
                        }
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void enqueue(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, Child media, boolean playImmediatelyAfter) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        Log.e(TAG, "enqueue");
                        MediaBrowser browser = mediaBrowserListenableFuture.get();
                        // Insert straight after the current track: with shuffle on the "next"
                        // index can be anywhere in the queue, and with repeat-one it is the
                        // current track itself.
                        if (playImmediatelyAfter && browser.getNextMediaItemIndex() != -1) {
                            int insertIndex;
                            if (Preferences.getPlayNextBehavior().equals(Preferences.PLAY_NEXT_BEHAVIOR_SEQUENTIAL)) {
                                if (lastPlayNextInsertedIndex == -1) {
                                    insertIndex = browser.getCurrentMediaItemIndex() + 1;
                                } else {
                                    insertIndex = Math.min(lastPlayNextInsertedIndex, browser.getMediaItemCount());
                                }
                                lastPlayNextInsertedIndex = insertIndex + 1;
                            } else {
                                insertIndex = browser.getCurrentMediaItemIndex() + 1;
                                lastPlayNextInsertedIndex = insertIndex + 1;
                            }
                            enqueueDatabase(media, false, insertIndex);
                            browser.addMediaItem(insertIndex, MappingUtil.mapMediaItem(media));
                        } else {
                            enqueueDatabase(media, false, mediaBrowserListenableFuture.get().getMediaItemCount());
                            mediaBrowserListenableFuture.get().addMediaItem(MappingUtil.mapMediaItem(media));
                        }
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void shuffle(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, List<Child> media, int startIndex, int endIndex) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        Log.e(TAG, "shuffle");
                        MediaBrowser browser = mediaBrowserListenableFuture.get();
                        browser.removeMediaItems(startIndex, endIndex + 1);
                        browser.addMediaItems(MappingUtil.mapMediaItems(media).subList(startIndex, endIndex + 1));
                        saveQueue(browser, media);
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void swap(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, List<Child> media, int from, int to) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        Log.e(TAG, "swap");
                        mediaBrowserListenableFuture.get().moveMediaItem(from, to);
                        saveQueue(mediaBrowserListenableFuture.get(), media);
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void remove(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, List<Child> media, int toRemove) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        Log.e(TAG, "remove");
                        if (mediaBrowserListenableFuture.get().getMediaItemCount() > 1 && mediaBrowserListenableFuture.get().getCurrentMediaItemIndex() != toRemove) {
                            mediaBrowserListenableFuture.get().removeMediaItem(toRemove);
                            media.remove(toRemove);
                            saveQueue(mediaBrowserListenableFuture.get(), media);
                        }
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void removeRange(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, List<Child> media, int fromItem, int toItem) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        Log.e(TAG, "remove range");
                        mediaBrowserListenableFuture.get().removeMediaItems(fromItem, toItem);
                        media.subList(fromItem, toItem).clear();
                        saveQueue(mediaBrowserListenableFuture.get(), media);
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void getCurrentIndex(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture, MediaIndexCallback callback) {
        if (mediaBrowserListenableFuture != null) {
            mediaBrowserListenableFuture.addListener(() -> {
                try {
                    if (mediaBrowserListenableFuture.isDone()) {
                        callback.onRecovery(mediaBrowserListenableFuture.get().getCurrentMediaItemIndex());
                    }
                } catch (ExecutionException | InterruptedException e) {
                    e.printStackTrace();
                }
            }, MoreExecutors.directExecutor());
        }
    }

    public static void setLastPlayedTimestamp(MediaItem mediaItem, int position) {
        if (mediaItem != null) getQueueRepository().setLastPlayedTimestamp(mediaItem.mediaId, position);
    }

    public static void setPlayingPausedTimestamp(MediaItem mediaItem, int position, long ms) {
        if (mediaItem != null)
            getQueueRepository().setPlayingPausedTimestamp(mediaItem.mediaId, position, ms);
    }

    public static void scrobble(MediaItem mediaItem, boolean submission) {
        scrobble(mediaItem, submission, null);
    }

    public static void scrobble(MediaItem mediaItem, boolean submission, Long time) {
        if (mediaItem != null && Preferences.isScrobblingEnabled()) {
            getSongRepository().scrobble(mediaItem.mediaMetadata.extras.getString("id"), submission, time);
        }
    }

    public static void submitPendingScrobbles() {
        getSongRepository().submitPendingScrobbles();
    }

    @OptIn(markerClass = UnstableApi.class)
    public static void continuousPlay(MediaItem mediaItem,
                                    ListenableFuture<MediaBrowser> existingBrowserFuture) {
        if (mediaItem == null
                || !Preferences.isContinuousPlayEnabled()
                || !Preferences.isInstantMixUsable()) {
            return;
        }

        Preferences.setLastInstantMix();

        LiveData<List<Child>> instantMix =
                getSongRepository().getContinuousMix(mediaItem.mediaId, 25);

        instantMix.observeForever(new Observer<List<Child>>() {
            @Override
            public void onChanged(List<Child> media) {
                if (media == null || media.isEmpty()) {
                    return;
                }

                if (existingBrowserFuture != null) {
                    Log.d(TAG, "Continuous play: adding " + media.size() + " tracks");
                    enqueue(existingBrowserFuture, media, true);
                }
                instantMix.removeObserver(this);
            }
        });
    }

    public static void saveChronology(MediaItem mediaItem) {
        if (mediaItem != null) {
            getChronologyRepository().insert(new Chronology(mediaItem));
        }
    }

    /** Notes a counted play of a song in the local play log. */
    @OptIn(markerClass = UnstableApi.class)
    public static void logPlay(MediaItem mediaItem) {
        if (mediaItem == null || mediaItem.mediaMetadata.extras == null) return;
        android.os.Bundle e = mediaItem.mediaMetadata.extras;
        String id = e.getString("id");
        // Only songs count; radio and podcasts aren't part of Flashback or Best of.
        if (id == null || !com.cappielloantonio.tempo.util.Constants.MEDIA_TYPE_MUSIC.equals(e.getString("type"))) return;
        com.cappielloantonio.tempo.model.PlayLog play = new com.cappielloantonio.tempo.model.PlayLog(0, id,
                e.getString("title"), e.getString("artist"), e.getString("artistId"), e.getString("album"),
                e.getString("albumId"), e.getString("coverArtId"), e.getInt("duration"), System.currentTimeMillis(),
                Preferences.getServerId());
        new Thread(() -> com.cappielloantonio.tempo.database.AppDatabase.getInstance().playLogDao().insert(play)).start();
    }

    private static QueueRepository getQueueRepository() {
        return new QueueRepository();
    }

    private static SongRepository getSongRepository() {
        return new SongRepository();
    }

    private static ChronologyRepository getChronologyRepository() {
        return new ChronologyRepository();
    }

    private static void enqueueDatabase(List<Child> media, boolean reset, int afterIndex) {
        getQueueRepository().insertAll(media, reset, afterIndex);
    }

    private static void enqueueDatabase(Child media, boolean reset, int afterIndex) {
        getQueueRepository().insert(media, reset, afterIndex);
    }

    /** Saves the queue after the player's was reordered or trimmed, with the song it is on now. */
    private static void saveQueue(MediaBrowser browser, List<Child> media) {
        MediaItem current = browser.getCurrentMediaItem();
        int index = browser.getCurrentMediaItemIndex();
        // The player can be on something else, such as a radio station, while the queue is edited.
        boolean inQueue = current != null && index < media.size() && media.get(index).getId().equals(current.mediaId);
        getQueueRepository().replaceAll(media, inQueue ? index : -1);
    }

    public static void clearDatabase() {
        getQueueRepository().deleteAll();
    }
}
