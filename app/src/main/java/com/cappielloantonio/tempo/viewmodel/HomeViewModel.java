package com.cappielloantonio.tempo.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.interfaces.StarCallback;
import com.cappielloantonio.tempo.model.Chronology;
import com.cappielloantonio.tempo.model.Favorite;
import com.cappielloantonio.tempo.model.HomeSector;
import com.cappielloantonio.tempo.ui.home.HomeLayout;
import com.cappielloantonio.tempo.popinn.PopinnClient;
import com.cappielloantonio.tempo.popinn.PopinnRepository;
import com.cappielloantonio.tempo.popinn.PopinnVideo;
import com.cappielloantonio.tempo.repository.AlbumRepository;
import com.cappielloantonio.tempo.repository.ArtistRepository;
import com.cappielloantonio.tempo.repository.ChronologyRepository;
import com.cappielloantonio.tempo.repository.FavoriteRepository;
import com.cappielloantonio.tempo.repository.PlaylistRepository;
import com.cappielloantonio.tempo.repository.SharingRepository;
import com.cappielloantonio.tempo.repository.SongRepository;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.subsonic.models.AlbumID3;
import com.cappielloantonio.tempo.subsonic.models.ArtistID3;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.Playlist;
import com.cappielloantonio.tempo.subsonic.models.Share;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.Constants.SeedType;
import com.cappielloantonio.tempo.util.Preferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

public class HomeViewModel extends AndroidViewModel {
    private static final String TAG = "HomeViewModel";

    /** Videos in the home carousel. */
    private static final int RECENTLY_ADDED_VIDEOS_SIZE = 20;

    private final SongRepository songRepository;
    private final AlbumRepository albumRepository;
    private final ArtistRepository artistRepository;
    private final ChronologyRepository chronologyRepository;
    private final FavoriteRepository favoriteRepository;
    private final PlaylistRepository playlistRepository;
    private final SharingRepository sharingRepository;
    private final PopinnRepository popinnRepository;

    private final StarredAlbumsSyncViewModel albumsSyncViewModel;
    private final StarredArtistsSyncViewModel artistSyncViewModel;

    private final MutableLiveData<List<Child>> dicoverSongSample = new MutableLiveData<>(null);
    private final MutableLiveData<List<AlbumID3>> newReleasedAlbum = new MutableLiveData<>(null);
    private final MutableLiveData<List<Child>> starredTracksSample = new MutableLiveData<>(null);
    private final MutableLiveData<List<ArtistID3>> starredArtistsSample = new MutableLiveData<>(null);
    private final MutableLiveData<List<ArtistID3>> bestOfArtists = new MutableLiveData<>(null);
    private final MutableLiveData<List<Child>> starredTracks = new MutableLiveData<>(null);
    private final MutableLiveData<List<AlbumID3>> starredAlbums = new MutableLiveData<>(null);
    private final MutableLiveData<List<ArtistID3>> starredArtists = new MutableLiveData<>(null);
    private final MutableLiveData<List<AlbumID3>> mostPlayedAlbumSample = new MutableLiveData<>(null);
    private final MutableLiveData<List<AlbumID3>> recentlyPlayedAlbumSample = new MutableLiveData<>(null);
    private final MutableLiveData<List<Integer>> years = new MutableLiveData<>(null);
    private final MutableLiveData<List<AlbumID3>> recentlyAddedAlbumSample = new MutableLiveData<>(null);
    private final MutableLiveData<List<PopinnVideo>> recentlyAddedVideoSample = new MutableLiveData<>(null);

    private final MutableLiveData<List<Chronology>> thisGridTopSong = new MutableLiveData<>(null);
    private final MutableLiveData<List<Child>> history = new MutableLiveData<>(null);
    private final MutableLiveData<List<Child>> mediaInstantMix = new MutableLiveData<>(null);
    private final MutableLiveData<List<Child>> artistInstantMix = new MutableLiveData<>(null);
    private final MutableLiveData<List<Child>> artistBestOf = new MutableLiveData<>(null);
    private final MutableLiveData<List<ArtistID3>> recentlyPlayedArtists = new MutableLiveData<>(null);
    private final MutableLiveData<List<ArtistID3>> topPlayedArtists = new MutableLiveData<>(null);
    private final MutableLiveData<List<Child>> topPlayedSongs = new MutableLiveData<>(null);
    private final MutableLiveData<List<Playlist>> pinnedPlaylists = new MutableLiveData<>(null);
    private final MutableLiveData<List<Share>> shares = new MutableLiveData<>(null);
    private final MutableLiveData<List<Child>> allStarredTracks = new MutableLiveData<>(null);
    private boolean fetchingAllStarred = false;

    public HomeViewModel(@NonNull Application application) {
        super(application);

        // A new activity starts from the stored layout (it may have been restored meanwhile).
        HomeLayout.reload();

        songRepository = new SongRepository();
        albumRepository = new AlbumRepository();
        artistRepository = new ArtistRepository();
        chronologyRepository = new ChronologyRepository();
        favoriteRepository = new FavoriteRepository();
        playlistRepository = new PlaylistRepository();
        sharingRepository = new SharingRepository();
        popinnRepository = new PopinnRepository();

        albumsSyncViewModel = new StarredAlbumsSyncViewModel(application);
        artistSyncViewModel = new StarredArtistsSyncViewModel(application);

        setOfflineFavorite();

        playlistRepository.getPlaylistUpdateTrigger().observeForever(needsRefresh -> {
            if (needsRefresh != null && needsRefresh) {
                playlistRepository.updatePinnedPlaylists();
            }
        });
    }

    public LiveData<List<Child>> getDiscoverSongSample(LifecycleOwner owner) {
        if (dicoverSongSample.getValue() == null) {
            songRepository.getRandomSample(10, null, null).observe(owner, dicoverSongSample::postValue);
        }

        return dicoverSongSample;
    }

    public LiveData<List<Child>> getRandomShuffleSample() {
        return songRepository.getRandomSample(100, null, null);
    }

    public LiveData<List<Chronology>> getChronologySample(LifecycleOwner owner) {
        if (thisGridTopSong.getValue() == null) {
            Calendar cal = Calendar.getInstance();
            String server = Preferences.getServerId();

            int currentWeek = cal.get(Calendar.WEEK_OF_YEAR);
            long start = cal.getTimeInMillis();

            cal.set(Calendar.WEEK_OF_YEAR, currentWeek - 1);
            long end = cal.getTimeInMillis();

            chronologyRepository.getChronology(server, start, end).observe(owner, thisGridTopSong::postValue);
        }
        return thisGridTopSong;
    }

    public LiveData<List<Child>> getHistory(LifecycleOwner owner) {
        if (history.getValue() == null) {
            songRepository.getRecentlyPlayedSongs(20).observe(owner, history::postValue);
        }
        return history;
    }

    public LiveData<List<ArtistID3>> getRecentlyPlayedArtists(LifecycleOwner owner) {
        if (recentlyPlayedArtists.getValue() == null) {
            artistRepository.getRecentlyPlayedArtists(20).observe(owner, recentlyPlayedArtists::postValue);
        }
        return recentlyPlayedArtists;
    }

    public LiveData<List<ArtistID3>> getTopPlayedArtists(LifecycleOwner owner) {
        if (topPlayedArtists.getValue() == null) {
            artistRepository.getTopPlayedArtists(20).observe(owner, topPlayedArtists::postValue);
        }
        return topPlayedArtists;
    }

    public LiveData<List<Child>> getTopPlayedSongs(LifecycleOwner owner) {
        if (topPlayedSongs.getValue() == null) {
            songRepository.getTopPlayedSongs(20).observe(owner, topPlayedSongs::postValue);
        }
        return topPlayedSongs;
    }

    public LiveData<List<AlbumID3>> getRecentlyReleasedAlbums(LifecycleOwner owner) {
        if (newReleasedAlbum.getValue() == null) {
            int currentYear = Calendar.getInstance().get(Calendar.YEAR);

            albumRepository.getAlbums("byYear", 500, currentYear, currentYear).observe(owner, albums -> {
                if (albums != null) {
                    // Albums with a real release date first, then the rest by date added, each newest first.
                    albums.sort(Comparator.comparing((AlbumID3 a) -> !a.hasUsableReleaseDate())
                            .thenComparing(Comparator.comparingLong((AlbumID3 a) -> a.releaseOrAddedDate() != null ? a.releaseOrAddedDate().getTime() : 0).reversed()));
                    newReleasedAlbum.postValue(albums.subList(0, Math.min(20, albums.size())));
                }
            });
        }

        return newReleasedAlbum;
    }

    public LiveData<List<Child>> getStarredTracksSample(LifecycleOwner owner) {
        if (starredTracksSample.getValue() == null) {
            songRepository.getStarredSongs(true, 10).observe(owner, starredTracksSample::postValue);
        }

        return starredTracksSample;
    }

    public LiveData<List<ArtistID3>> getStarredArtistsSample(LifecycleOwner owner) {
        if (starredArtistsSample.getValue() == null) {
            artistRepository.getStarredArtists(true, 10).observe(owner, starredArtistsSample::postValue);
        }

        return starredArtistsSample;
    }

    public LiveData<List<ArtistID3>> getBestOfArtists(LifecycleOwner owner) {
        if (bestOfArtists.getValue() == null) {
            artistRepository.getStarredArtists(true, 20).observe(owner, bestOfArtists::postValue);
        }

        return bestOfArtists;
    }

    public LiveData<List<Child>> getStarredTracks(LifecycleOwner owner) {
        if (starredTracks.getValue() == null) {
            songRepository.getStarredSongs(false, -1).observe(owner, songs -> {
                if (songs == null) {
                    return;
                }

                List<Child> sampled = sampleRandomItems(songs, 20);
                if (!sampled.isEmpty() || starredTracks.getValue() == null || starredTracks.getValue().isEmpty()) {
                    starredTracks.postValue(sampled);
                }
            });
        }

        return starredTracks;
    }

    public LiveData<List<AlbumID3>> getStarredAlbums(LifecycleOwner owner) {
        if (starredAlbums.getValue() == null) {
            albumRepository.getStarredAlbums(true, 20).observe(owner, starredAlbums::postValue);
        }

        return starredAlbums;
    }

    public LiveData<List<Child>> getAllStarredAlbumSongs() {
        return albumsSyncViewModel.getAllStarredAlbumSongs();
    }

    public LiveData<List<Child>> getAllStarredArtistSongs() {
        return artistSyncViewModel.getAllStarredArtistSongs();
    }

    public LiveData<List<ArtistID3>> getStarredArtists(LifecycleOwner owner) {
        if (starredArtists.getValue() == null) {
            artistRepository.getStarredArtists(true, 20).observe(owner, starredArtists::postValue);
        }

        return starredArtists;
    }

    public LiveData<List<Integer>> getYearList(LifecycleOwner owner) {
        if (years.getValue() == null) {
            albumRepository.getDecades().observe(owner, years::postValue);
        }

        return years;
    }

    public LiveData<List<AlbumID3>> getMostPlayedAlbums(LifecycleOwner owner) {
        if (mostPlayedAlbumSample.getValue() == null) {
            albumRepository.getAlbums("frequent", 20, null, null).observe(owner, mostPlayedAlbumSample::postValue);
        }

        return mostPlayedAlbumSample;
    }

    /**
     * The newest music videos on the Popinn server. Empty when none is
     * configured or it cannot be reached, which hides the section.
     */
    public LiveData<List<PopinnVideo>> getRecentlyAddedVideos(LifecycleOwner owner) {
        if (recentlyAddedVideoSample.getValue() == null) {
            popinnRepository.getVideoCataloguePage(
                    0,
                    RECENTLY_ADDED_VIDEOS_SIZE,
                    PopinnClient.SORT_LATEST,
                    PopinnClient.SORT_ORDER_DESC
            ).observe(owner, result -> recentlyAddedVideoSample.postValue(result.getVideos()));
        }

        return recentlyAddedVideoSample;
    }

    public LiveData<List<AlbumID3>> getMostRecentlyAddedAlbums(LifecycleOwner owner) {
        if (recentlyAddedAlbumSample.getValue() == null) {
            albumRepository.getAlbums("newest", 20, null, null).observe(owner, recentlyAddedAlbumSample::postValue);
        }

        return recentlyAddedAlbumSample;
    }

    public LiveData<List<AlbumID3>> getRecentlyPlayedAlbumList(LifecycleOwner owner) {
        if (recentlyPlayedAlbumSample.getValue() == null) {
            albumRepository.getAlbums("recent", 20, null, null).observe(owner, recentlyPlayedAlbumSample::postValue);
        }

        return recentlyPlayedAlbumSample;
    }

    public LiveData<List<Child>> getMediaInstantMix(LifecycleOwner owner, Child media) {
        mediaInstantMix.setValue(Collections.emptyList());

        songRepository.getInstantMix(media.getId(), SeedType.TRACK, 20).observe(owner, mediaInstantMix::postValue);

        return mediaInstantMix;
    }

    public LiveData<List<Child>> getArtistInstantMix(LifecycleOwner owner, ArtistID3 artist) {
        artistInstantMix.setValue(Collections.emptyList());

        artistRepository.getTopSongs(artist.getName(), 10).observe(owner, artistInstantMix::postValue);

        return artistInstantMix;
    }

    public LiveData<List<Child>> getArtistBestOf(LifecycleOwner owner, ArtistID3 artist) {
        artistBestOf.setValue(Collections.emptyList());

        artistRepository.getTopSongs(artist.getName(), 10).observe(owner, artistBestOf::postValue);

        return artistBestOf;
    }

    public LiveData<List<Playlist>> getPinnedPlaylists(LifecycleOwner owner) {
        return playlistRepository.getPinnedPlaylists();
    }

    public LiveData<List<Share>> getShares(LifecycleOwner owner) {
        if (shares.getValue() == null) {
            sharingRepository.getShares().observe(owner, shares::postValue);
        }

        return shares;
    }

    public LiveData<List<Child>> getAllStarredTracks() {
        if (!fetchingAllStarred && allStarredTracks.getValue() == null) {
            fetchingAllStarred = true;
            songRepository.getStarredSongs(false, -1).observeForever(new androidx.lifecycle.Observer<List<Child>>() {
                @Override
                public void onChanged(List<Child> songs) {
                    songRepository.getStarredSongs(false, -1).removeObserver(this);
                    allStarredTracks.postValue(songs);
                    fetchingAllStarred = false;
                }
            });
        }
        return allStarredTracks;
    }

    public void refreshAllStarredTracks() {
        fetchingAllStarred = false;
        allStarredTracks.setValue(null);
        getAllStarredTracks();
    }

    public void changeChronologyPeriod(LifecycleOwner owner, int period) {
        Calendar cal = Calendar.getInstance();
        String server = Preferences.getServerId();
        int currentWeek = cal.get(Calendar.WEEK_OF_YEAR);

        long start = 0;
        long end = 0;

        if (period == 0) {
            start = cal.getTimeInMillis();
            cal.set(Calendar.WEEK_OF_YEAR, currentWeek - 1);
            end = cal.getTimeInMillis();
        } else if (period == 1) {
            start = cal.getTimeInMillis();
            cal.set(Calendar.WEEK_OF_YEAR, currentWeek - 4);
            end = cal.getTimeInMillis();
        } else if (period == 2) {
            start = cal.getTimeInMillis();
            cal.set(Calendar.WEEK_OF_YEAR, currentWeek - 52);
            end = cal.getTimeInMillis();
        }

        chronologyRepository.getChronology(server, start, end).observe(owner, thisGridTopSong::postValue);
    }

    public void refreshDiscoverySongSample(LifecycleOwner owner) {
        songRepository.getRandomSample(10, null, null).observe(owner, dicoverSongSample::postValue);
    }

    public void refreshSimilarSongSample(LifecycleOwner owner) {
        songRepository.getStarredSongs(true, 10).observe(owner, starredTracksSample::postValue);
    }

    public void refreshRadioArtistSample(LifecycleOwner owner) {
        artistRepository.getStarredArtists(true, 10).observe(owner, starredArtistsSample::postValue);
    }

    public void refreshBestOfArtist(LifecycleOwner owner) {
        artistRepository.getStarredArtists(true, 20).observe(owner, bestOfArtists::postValue);
    }

    public void refreshStarredTracks(LifecycleOwner owner) {
        songRepository.getStarredSongs(false, -1).observe(owner, songs -> {
            if (songs == null) {
                return;
            }

            List<Child> sampled = sampleRandomItems(songs, 20);
            if (!sampled.isEmpty() || starredTracks.getValue() == null || starredTracks.getValue().isEmpty()) {
                starredTracks.postValue(sampled);
            }
        });
    }

    private List<Child> sampleRandomItems(List<Child> source, int size) {
        if (source == null || source.isEmpty() || size <= 0) {
            return Collections.emptyList();
        }

        List<Child> shuffled = new ArrayList<>(source);
        Collections.shuffle(shuffled);

        return new ArrayList<>(shuffled.subList(0, Math.min(size, shuffled.size())));
    }

    public void refreshStarredAlbums(LifecycleOwner owner) {
        albumRepository.getStarredAlbums(true, 20).observe(owner, starredAlbums::postValue);
    }

    public void refreshStarredArtists(LifecycleOwner owner) {
        artistRepository.getStarredArtists(true, 20).observe(owner, starredArtists::postValue);
    }

    public void refreshMostPlayedAlbums(LifecycleOwner owner) {
        albumRepository.getAlbums("frequent", 20, null, null).observe(owner, mostPlayedAlbumSample::postValue);
    }

    public void refreshMostRecentlyAddedAlbums(LifecycleOwner owner) {
        albumRepository.getAlbums("newest", 20, null, null).observe(owner, recentlyAddedAlbumSample::postValue);
    }

    public void refreshRecentlyPlayedAlbumList(LifecycleOwner owner) {
        albumRepository.getAlbums("recent", 20, null, null).observe(owner, recentlyPlayedAlbumSample::postValue);
    }

    public void refreshHistory(LifecycleOwner owner) {
        songRepository.getRecentlyPlayedSongs(20).observe(owner, history::postValue);
    }

    public void refreshRecentlyPlayedArtists(LifecycleOwner owner) {
        artistRepository.getRecentlyPlayedArtists(20).observe(owner, recentlyPlayedArtists::postValue);
    }

    public void refreshTopPlayedArtists(LifecycleOwner owner) {
        artistRepository.getTopPlayedArtists(20).observe(owner, topPlayedArtists::postValue);
    }

    public void refreshTopPlayedSongs(LifecycleOwner owner) {
        songRepository.getTopPlayedSongs(20).observe(owner, topPlayedSongs::postValue);
    }

    public void refreshPinnedPlaylists() {
        playlistRepository.updatePinnedPlaylists();
    }

    public void refreshShares(LifecycleOwner owner) {
        sharingRepository.getShares().observe(owner, this.shares::postValue);
    }

    /** Rereads Home's layout, e.g. after a settings backup is restored. */
    public void refreshHomeSectorList() {
        HomeLayout.reload();
    }

    /** Every section in the stored format: the ones on Home first, in order, flagged visible. */
    public List<HomeSector> getHomeSectorList() {
        return HomeLayout.INSTANCE.toStored(HomeLayout.INSTANCE.current());
    }

    public void setOfflineFavorite() {
        MediaManager.submitPendingScrobbles();
        ArrayList<Favorite> favorites = getFavorites();
        ArrayList<Favorite> favoritesToSave = getFavoritesToSave(favorites);
        ArrayList<Favorite> favoritesToDelete = getFavoritesToDelete(favorites, favoritesToSave);

        manageFavoriteToSave(favoritesToSave);
        manageFavoriteToDelete(favoritesToDelete);
    }

    private ArrayList<Favorite> getFavorites() {
        return new ArrayList<>(favoriteRepository.getFavorites());
    }

    private ArrayList<Favorite> getFavoritesToSave(ArrayList<Favorite> favorites) {
        HashMap<String, Favorite> filteredMap = new HashMap<>();

        for (Favorite favorite : favorites) {
            String key = favorite.toString();

            if (!filteredMap.containsKey(key) || favorite.getTimestamp() > filteredMap.get(key).getTimestamp()) {
                filteredMap.put(key, favorite);
            }
        }

        return new ArrayList<>(filteredMap.values());
    }

    private ArrayList<Favorite> getFavoritesToDelete(ArrayList<Favorite> favorites, ArrayList<Favorite> favoritesToSave) {
        ArrayList<Favorite> favoritesToDelete = new ArrayList<>();

        for (Favorite favorite : favorites) {
            if (!favoritesToSave.contains(favorite)) {
                favoritesToDelete.add(favorite);
            }
        }

        return favoritesToDelete;
    }

    private void manageFavoriteToSave(ArrayList<Favorite> favoritesToSave) {
        for (Favorite favorite : favoritesToSave) {
            if (favorite.getToStar()) {
                favoriteToStar(favorite);
            } else {
                favoriteToUnstar(favorite);
            }
        }
    }

    private void manageFavoriteToDelete(ArrayList<Favorite> favoritesToDelete) {
        for (Favorite favorite : favoritesToDelete) {
            favoriteRepository.delete(favorite);
        }
    }

    private void favoriteToStar(Favorite favorite) {
        if (favorite.getSongId() != null) {
            favoriteRepository.star(favorite.getSongId(), null, null, new StarCallback() {
                @Override
                public void onSuccess() {
                    favoriteRepository.delete(favorite);
                }
            });
        } else if (favorite.getAlbumId() != null) {
            favoriteRepository.star(null, favorite.getAlbumId(), null, new StarCallback() {
                @Override
                public void onSuccess() {
                    favoriteRepository.delete(favorite);
                }
            });
        } else if (favorite.getArtistId() != null) {
            favoriteRepository.star(null, null, favorite.getArtistId(), new StarCallback() {
                @Override
                public void onSuccess() {
                    favoriteRepository.delete(favorite);
                }
            });
        }
    }

    private void favoriteToUnstar(Favorite favorite) {
        if (favorite.getSongId() != null) {
            favoriteRepository.unstar(favorite.getSongId(), null, null, new StarCallback() {
                @Override
                public void onSuccess() {
                    favoriteRepository.delete(favorite);
                }
            });
        } else if (favorite.getAlbumId() != null) {
            favoriteRepository.unstar(null, favorite.getAlbumId(), null, new StarCallback() {
                @Override
                public void onSuccess() {
                    favoriteRepository.delete(favorite);
                }
            });
        } else if (favorite.getArtistId() != null) {
            favoriteRepository.unstar(null, null, favorite.getArtistId(), new StarCallback() {
                @Override
                public void onSuccess() {
                    favoriteRepository.delete(favorite);
                }
            });
        }
    }
}
