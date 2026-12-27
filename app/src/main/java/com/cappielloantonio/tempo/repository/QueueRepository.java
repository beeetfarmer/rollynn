package com.cappielloantonio.tempo.repository;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.database.AppDatabase;
import com.cappielloantonio.tempo.database.dao.QueueDao;
import com.cappielloantonio.tempo.model.Queue;
import com.cappielloantonio.tempo.subsonic.base.ApiResponse;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.PlayQueue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class QueueRepository {
    private static final String TAG = "QueueRepository";

    private final QueueDao queueDao = AppDatabase.getInstance().queueDao();

    public LiveData<List<Queue>> getLiveQueue() {
        return queueDao.getAll();
    }

    public List<Child> getMedia() {
        List<Child> media = new ArrayList<>();

        GetMediaThreadSafe getMedia = new GetMediaThreadSafe(queueDao);
        Thread thread = new Thread(getMedia);
        thread.start();

        try {
            thread.join();
            media = getMedia.getMedia().stream()
                    .map(Child.class::cast)
                    .collect(Collectors.toList());

        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        return media;
    }

    public MutableLiveData<PlayQueue> getPlayQueue() {
        MutableLiveData<PlayQueue> playQueue = new MutableLiveData<>();

        Log.d(TAG, "Getting play queue from server...");

        App.getSubsonicClientInstance(false)
                .getBookmarksClient()
                .getPlayQueue()
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().getSubsonicResponse().getPlayQueue() != null) {
                            PlayQueue serverQueue = response.body().getSubsonicResponse().getPlayQueue();
                            Log.d(TAG, "Server returned play queue with " +
                                    (serverQueue.getEntries() != null ? serverQueue.getEntries().size() : 0) + " items");
                            playQueue.setValue(serverQueue);
                        } else {
                            Log.d(TAG, "Server returned no play queue");
                            playQueue.setValue(null);
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        Log.e(TAG, "Failed to get play queue", t);
                        playQueue.setValue(null);
                    }
                });

        return playQueue;
    }

    public void savePlayQueue(List<String> ids, String current, long position) {
        Log.d(TAG, "Saving play queue to server - Items: " + ids.size() + ", Current: " + current);

        App.getSubsonicClientInstance(false)
                .getBookmarksClient()
                .savePlayQueue(ids, current, position)
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (response.isSuccessful()) {
                            Log.d(TAG, "Play queue saved successfully");
                        } else {
                            Log.d(TAG, "Play queue save failed with code: " + response.code());
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        Log.e(TAG, "Play queue save failed", t);
                    }
                });
    }

    public void insert(Child media, boolean reset, int afterIndex) {
        try {
            List<Queue> mediaList = new ArrayList<>();

            if (!reset) {
                GetMediaThreadSafe getMediaThreadSafe = new GetMediaThreadSafe(queueDao);
                Thread getMediaThread = new Thread(getMediaThreadSafe);
                getMediaThread.start();
                getMediaThread.join();

                mediaList = getMediaThreadSafe.getMedia();
            }

            Queue queueItem = new Queue(media);
            // A queue saved by an older version can be shorter than the player's.
            mediaList.add(Math.min(afterIndex, mediaList.size()), queueItem);

            for (int i = 0; i < mediaList.size(); i++) {
                mediaList.get(i).setTrackOrder(i);
            }

            Thread delete = new Thread(new DeleteAllThreadSafe(queueDao));
            delete.start();
            delete.join();

            Thread insertAll = new Thread(new InsertAllThreadSafe(queueDao, mediaList));
            insertAll.start();
            insertAll.join();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    public void insertAll(List<Child> toAdd, boolean reset, int afterIndex) {
        insertAll(toAdd, reset, afterIndex, -1, reset);
    }

    /** Saves a new queue, which marks the song it starts on. */
    public void insertAll(List<Child> toAdd, boolean reset, int afterIndex, int playingIndex) {
        insertAll(toAdd, reset, afterIndex, playingIndex, false);
    }

    /**
     * Saves the queue after songs were moved or removed. {@code playingIndex} is where the playing
     * song is now, which tells it from other copies of the same song; -1 when it is not known.
     */
    public void replaceAll(List<Child> media, int playingIndex) {
        insertAll(media, true, 0, playingIndex, true);
    }

    /**
     * Saves the queue. The playing song is the row with the latest last_play, which Home's Last
     * played card and the player after a restart both resume from. A new queue marks the song it
     * starts on; a reordered or trimmed one keeps each song's marks. Otherwise every row would be
     * 0 and an arbitrary song would come back.
     */
    private void insertAll(List<Child> toAdd, boolean reset, int afterIndex, int playingIndex, boolean keepMarks) {
        try {
            List<Queue> media = new ArrayList<>();

            GetMediaThreadSafe getMediaThreadSafe = new GetMediaThreadSafe(queueDao);
            Thread getMediaThread = new Thread(getMediaThreadSafe);
            getMediaThread.start();
            getMediaThread.join();
            List<Queue> saved = getMediaThreadSafe.getMedia();

            if (!reset) media = saved;

            // A queue saved by an older version can be shorter than the player's.
            int start = Math.min(afterIndex, media.size());
            for (int i = 0; i < toAdd.size(); i++) {
                Queue queueItem = new Queue(toAdd.get(i));
                media.add(start + i, queueItem);
            }

            for (int i = 0; i < media.size(); i++) {
                media.get(i).setTrackOrder(i);
            }

            Queue playing = playingIndex >= 0 && playingIndex < media.size() ? media.get(playingIndex) : null;

            if (keepMarks && saved != null) {
                java.util.Map<String, Queue> marks = new java.util.HashMap<>();
                for (Queue q : saved) {
                    Queue seen = marks.get(q.getId());
                    if (seen == null || q.getLastPlay() > seen.getLastPlay()) marks.put(q.getId(), q);
                }
                // Only one copy of a repeated song gets its marks: the playing one, else the one that
                // had them, which the queue screen's rows tell by their old place.
                java.util.Map<String, Queue> marked = new java.util.HashMap<>();
                for (int i = 0; i < media.size(); i++) {
                    Queue q = media.get(i);
                    Queue mark = marks.get(q.getId());
                    if (mark == null) continue;
                    boolean sameRow = toAdd.get(i) instanceof Queue && ((Queue) toAdd.get(i)).getTrackOrder() == mark.getTrackOrder();
                    if (sameRow) marked.put(q.getId(), q);
                    else marked.putIfAbsent(q.getId(), q);
                }
                if (playing != null) marked.put(playing.getId(), playing);
                for (Queue q : marked.values()) {
                    Queue mark = marks.get(q.getId());
                    if (mark != null) {
                        q.setLastPlay(mark.getLastPlay());
                        q.setPlayingChanged(mark.getPlayingChanged());
                    }
                }
            }

            if (playing != null) playing.setLastPlay(System.currentTimeMillis());

            Thread delete = new Thread(new DeleteAllThreadSafe(queueDao));
            delete.start();
            delete.join();

            Thread insertAll = new Thread(new InsertAllThreadSafe(queueDao, media));
            insertAll.start();
            insertAll.join();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    public void delete(int position) {
        DeleteThreadSafe delete = new DeleteThreadSafe(queueDao, position);
        Thread thread = new Thread(delete);
        thread.start();
    }

    public void deleteAll() {
        DeleteAllThreadSafe deleteAll = new DeleteAllThreadSafe(queueDao);
        Thread thread = new Thread(deleteAll);
        thread.start();
    }

    public int count() {
        int count = 0;

        CountThreadSafe countThread = new CountThreadSafe(queueDao);
        Thread thread = new Thread(countThread);
        thread.start();

        try {
            thread.join();
            count = countThread.getCount();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        return count;
    }

    public void setLastPlayedTimestamp(String id, int position) {
        SetLastPlayedTimestampThreadSafe timestamp = new SetLastPlayedTimestampThreadSafe(queueDao, id, position);
        Thread thread = new Thread(timestamp);
        thread.start();
    }

    public void setPlayingPausedTimestamp(String id, int position, long ms) {
        SetPlayingPausedTimestampThreadSafe timestamp = new SetPlayingPausedTimestampThreadSafe(queueDao, id, position, ms);
        Thread thread = new Thread(timestamp);
        thread.start();
    }

    public int getLastPlayedMediaIndex() {
        int index = 0;

        GetLastPlayedMediaThreadSafe getLastPlayedMediaThreadSafe = new GetLastPlayedMediaThreadSafe(queueDao);
        Thread thread = new Thread(getLastPlayedMediaThreadSafe);
        thread.start();

        try {
            thread.join();
            Queue lastMediaPlayed = getLastPlayedMediaThreadSafe.getQueueItem();
            index = lastMediaPlayed.getTrackOrder();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        return index;
    }

    public long getLastPlayedMediaTimestamp() {
        long timestamp = 0;

        GetLastPlayedMediaThreadSafe getLastPlayedMediaThreadSafe = new GetLastPlayedMediaThreadSafe(queueDao);
        Thread thread = new Thread(getLastPlayedMediaThreadSafe);
        thread.start();

        try {
            thread.join();
            Queue lastMediaPlayed = getLastPlayedMediaThreadSafe.getQueueItem();
            timestamp = lastMediaPlayed.getPlayingChanged();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        return timestamp;
    }

    private static class GetMediaThreadSafe implements Runnable {
        private final QueueDao queueDao;
        private List<Queue> media;

        public GetMediaThreadSafe(QueueDao queueDao) {
            this.queueDao = queueDao;
        }

        @Override
        public void run() {
            media = queueDao.getAllSimple();
        }

        public List<Queue> getMedia() {
            return media;
        }
    }

    private static class InsertAllThreadSafe implements Runnable {
        private final QueueDao queueDao;
        private final List<Queue> media;

        public InsertAllThreadSafe(QueueDao queueDao, List<Queue> media) {
            this.queueDao = queueDao;
            this.media = media;
        }

        @Override
        public void run() {
            queueDao.insertAll(media);
        }
    }

    private static class DeleteThreadSafe implements Runnable {
        private final QueueDao queueDao;
        private final int position;

        public DeleteThreadSafe(QueueDao queueDao, int position) {
            this.queueDao = queueDao;
            this.position = position;
        }

        @Override
        public void run() {
            queueDao.delete(position);
        }
    }

    private static class DeleteAllThreadSafe implements Runnable {
        private final QueueDao queueDao;

        public DeleteAllThreadSafe(QueueDao queueDao) {
            this.queueDao = queueDao;
        }

        @Override
        public void run() {
            queueDao.deleteAll();
        }
    }

    private static class CountThreadSafe implements Runnable {
        private final QueueDao queueDao;
        private int count = 0;

        public CountThreadSafe(QueueDao queueDao) {
            this.queueDao = queueDao;
        }

        @Override
        public void run() {
            count = queueDao.count();
        }

        public int getCount() {
            return count;
        }
    }

    private static class SetLastPlayedTimestampThreadSafe implements Runnable {
        private final QueueDao queueDao;
        private final String mediaId;
        private final int position;

        public SetLastPlayedTimestampThreadSafe(QueueDao queueDao, String mediaId, int position) {
            this.queueDao = queueDao;
            this.mediaId = mediaId;
            this.position = position;
        }

        @Override
        public void run() {
            long now = System.currentTimeMillis();
            // By position, since a repeated track has several rows. A queue saved by an older version can differ.
            if (queueDao.setLastPlayAt(position, mediaId, now) == 0) queueDao.setLastPlay(mediaId, now);
        }
    }

    private static class SetPlayingPausedTimestampThreadSafe implements Runnable {
        private final QueueDao queueDao;
        private final String mediaId;
        private final int position;
        private final long ms;

        public SetPlayingPausedTimestampThreadSafe(QueueDao queueDao, String mediaId, int position, long ms) {
            this.queueDao = queueDao;
            this.mediaId = mediaId;
            this.position = position;
            this.ms = ms;
        }

        @Override
        public void run() {
            if (queueDao.setPlayingChangedAt(position, mediaId, ms) == 0) queueDao.setPlayingChanged(mediaId, ms);
        }
    }

    private static class GetLastPlayedMediaThreadSafe implements Runnable {
        private final QueueDao queueDao;
        private Queue lastMediaPlayed;

        public GetLastPlayedMediaThreadSafe(QueueDao queueDao) {
            this.queueDao = queueDao;
        }

        @Override
        public void run() {
            lastMediaPlayed = queueDao.getLastPlayed();
        }

        public Queue getQueueItem() {
            return lastMediaPlayed;
        }
    }
}
