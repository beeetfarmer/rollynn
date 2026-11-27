package com.cappielloantonio.tempo.ui.fragment;

import android.content.ComponentName;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.SessionToken;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.FragmentHomeTabMusicBinding;
import com.cappielloantonio.tempo.model.Download;
import com.cappielloantonio.tempo.service.DownloaderManager;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.service.MediaService;
import com.cappielloantonio.tempo.subsonic.models.AlbumID3;
import com.cappielloantonio.tempo.subsonic.models.ArtistID3;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.home.HomeLayout;
import com.cappielloantonio.tempo.ui.home.HomeSection;
import com.cappielloantonio.tempo.ui.home.HomeSections;
import com.cappielloantonio.tempo.util.DownloadUtil;
import com.cappielloantonio.tempo.util.ExternalAudioReader;
import com.cappielloantonio.tempo.util.ExternalAudioWriter;
import com.cappielloantonio.tempo.util.MappingUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.HomeViewModel;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.List;

/**
 * Home's music tab (Design/HOME_SPEC.md): the offline banner and starred-sync cards, then the
 * sections in the order Edit Home keeps.
 */
@UnstableApi
public class HomeTabMusicFragment extends Fragment {
    private FragmentHomeTabMusicBinding bind;
    private MainActivity activity;
    private HomeViewModel homeViewModel;
    private HomeSections sections;

    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private boolean albumSyncObserverRegistered = false;
    private boolean artistSyncObserverRegistered = false;
    private boolean firstResume = true;

    // What changes as you listen: the resume card, today's timeline and the play log sections.
    private final Runnable refreshListening = () -> {
        LifecycleOwner owner = getViewLifecycleOwnerLiveData().getValue();
        if (owner == null || sections == null) return;
        if (HomeLayout.INSTANCE.current().contains(HomeSection.LAST_PLAYED)) {
            homeViewModel.refreshHistory(owner);
        }
        sections.refresh();
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();
        bind = FragmentHomeTabMusicBinding.inflate(inflater, container, false);
        homeViewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);
        return bind.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        homeViewModel.refreshPinnedPlaylists();
        initSyncStarredView();
        initSyncStarredAlbumsView();
        initSyncStarredArtistsView();
        initOfflineBanner();

        sections = new HomeSections(this, bind.homeSections, () -> mediaBrowserListenableFuture);
        HomeLayout.INSTANCE.getShown().observe(getViewLifecycleOwner(), sections::render);

        restoreScroll();

        MediaManager.getScrobbledSongId().observe(getViewLifecycleOwner(), scrobbledId -> {
            if (scrobbledId == null || scrobbledId.isEmpty()) return;
            refreshHandler.removeCallbacks(refreshListening);
            refreshHandler.postDelayed(refreshListening, 400);
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        mediaBrowserListenableFuture = new MediaBrowser.Builder(requireContext(), new SessionToken(requireContext(), new ComponentName(requireContext(), MediaService.class))).buildAsync();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (Preferences.isSharingEnabled()) homeViewModel.refreshShares(getViewLifecycleOwner());
        // The sections fetched their data as they were built; coming back refreshes what changed.
        if (firstResume) {
            firstResume = false;
            return;
        }
        refreshHandler.removeCallbacks(refreshListening);
        refreshHandler.postDelayed(refreshListening, 100);
    }

    @Override
    public void onStop() {
        MediaBrowser.releaseFuture(mediaBrowserListenableFuture);
        super.onStop();
    }

    /**
     * Back from a page opened on Home: scrolls to where it was. The sections arrive over a few
     * frames, so this follows the content as it grows until the spot fits, or for 1.5 seconds.
     */
    private void restoreScroll() {
        if (!(getParentFragment() instanceof HomeFragment)) return;
        int target = ((HomeFragment) getParentFragment()).musicScrollY;
        if (target <= 0) return;
        androidx.core.widget.NestedScrollView scroll = bind.fragmentHomeNestedScrollView;
        View content = bind.homeLinearLayoutContainer;
        long until = android.os.SystemClock.uptimeMillis() + 1500;
        content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                int room = Math.max(0, content.getHeight() - scroll.getHeight());
                scroll.scrollTo(0, Math.min(target, room));
                if (room >= target || android.os.SystemClock.uptimeMillis() > until) content.removeOnLayoutChangeListener(this);
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (bind != null && getParentFragment() instanceof HomeFragment) {
            ((HomeFragment) getParentFragment()).musicScrollY = bind.fragmentHomeNestedScrollView.getScrollY();
        }
        super.onDestroyView();
        refreshHandler.removeCallbacks(refreshListening);
        bind = null;
        sections = null;
        firstResume = true;
        albumSyncObserverRegistered = false;
        artistSyncObserverRegistered = false;
    }

    private void initOfflineBanner() {
        activity.getServerReachable().observe(getViewLifecycleOwner(), reachable -> {
            if (bind != null) {
                boolean offline = Boolean.FALSE.equals(reachable);
                bind.homeOfflineBanner.setVisibility(offline ? View.VISIBLE : View.GONE);
                if (offline && bind.homeOfflineBanner.getParent() == null) {
                    bind.homeLinearLayoutContainer.addView(bind.homeOfflineBanner, 0);
                } else if (!offline && bind.homeOfflineBanner.getParent() != null) {
                    bind.homeLinearLayoutContainer.removeView(bind.homeOfflineBanner);
                }
            }
        });
    }

    private void initSyncStarredView() {
        if (Preferences.isStarredSyncEnabled()) {
            homeViewModel.getAllStarredTracks().observe(getViewLifecycleOwner(), songs -> {
                if (bind == null) return;
                if (songs != null && !songs.isEmpty()) {
                    int songsToSyncCount = 0;
                    List<String> toSyncSample = new ArrayList<>();

                    if (Preferences.getDownloadDirectoryUri() == null) {
                        DownloaderManager manager = DownloadUtil.getDownloadTracker(requireContext());
                        for (Child song : songs) {
                            if (!manager.isDownloaded(song.getId())) {
                                songsToSyncCount++;
                                if (toSyncSample.size() < 3) {
                                    toSyncSample.add(song.getTitle());
                                }
                            }
                        }
                    } else {
                        for (Child song : songs) {
                            if (ExternalAudioReader.getUri(song) == null) {
                                songsToSyncCount++;
                                if (toSyncSample.size() < 3) {
                                    toSyncSample.add(song.getTitle());
                                }
                            }
                        }
                    }

                    if (songsToSyncCount > 0) {
                        bind.homeSyncStarredCard.setVisibility(View.VISIBLE);

                        StringBuilder displayText = new StringBuilder();
                        if (!toSyncSample.isEmpty()) {
                            displayText.append(String.join(", ", toSyncSample));
                            if (songsToSyncCount > 3) {
                                displayText.append("...");
                            }
                        }

                        String countText = getResources().getQuantityString(
                                R.plurals.home_sync_starred_songs_count,
                                songsToSyncCount,
                                songsToSyncCount
                        );

                        if (displayText.length() > 0) {
                            bind.homeSyncStarredTracksToSync.setText(displayText.toString() + "\n" + countText);
                        } else {
                            bind.homeSyncStarredTracksToSync.setText(countText);
                        }

                    } else {
                        bind.homeSyncStarredCard.setVisibility(View.GONE);
                    }
                }
            });
        }

        bind.homeSyncStarredCancel.setOnClickListener(v -> {
            bind.homeSyncStarredCard.setVisibility(View.GONE);
        });

        bind.homeSyncStarredDownload.setOnClickListener(v -> {
            List<Child> songs = homeViewModel.getAllStarredTracks().getValue();
            if (songs != null && !songs.isEmpty()) {
                int downloadedCount = 0;

                if (Preferences.getDownloadDirectoryUri() == null) {
                    DownloaderManager manager = DownloadUtil.getDownloadTracker(requireContext());
                    for (Child song : songs) {
                        if (!manager.isDownloaded(song.getId())) {
                            manager.download(MappingUtil.mapDownload(song), new Download(song));
                            downloadedCount++;
                        }
                    }
                } else {
                    for (Child song : songs) {
                        if (ExternalAudioReader.getUri(song) == null) {
                            ExternalAudioWriter.downloadToUserDirectory(requireContext(), song);
                            downloadedCount++;
                        }
                    }
                }

                if (downloadedCount > 0) {
                    Toast.makeText(requireContext(),
                            getResources().getQuantityString(R.plurals.songs_download_started, downloadedCount, downloadedCount),
                            Toast.LENGTH_SHORT).show();
                }
            }

            bind.homeSyncStarredCard.setVisibility(View.GONE);
        });
    }

    private void initSyncStarredAlbumsView() {
        if (Preferences.isStarredAlbumsSyncEnabled()) {
            homeViewModel.getStarredAlbums(getViewLifecycleOwner()).observe(getViewLifecycleOwner(), albums -> {
                if (albums != null && !albums.isEmpty()) {
                    checkIfAlbumsNeedSync(albums);
                }
            });
        }

        bind.homeSyncStarredAlbumsCancel.setOnClickListener(v -> {
            bind.homeSyncStarredAlbumsCard.setVisibility(View.GONE);
        });

        bind.homeSyncStarredAlbumsDownload.setOnClickListener(v -> {
            List<Child> allSongs = homeViewModel.getAllStarredAlbumSongs().getValue();
            if (allSongs != null && !allSongs.isEmpty()) {
                int songsToDownload = 0;

                if (Preferences.getDownloadDirectoryUri() == null) {
                    DownloaderManager manager = DownloadUtil.getDownloadTracker(requireContext());
                    for (Child song : allSongs) {
                        if (!manager.isDownloaded(song.getId())) {
                            manager.download(MappingUtil.mapDownload(song), new Download(song));
                            songsToDownload++;
                        }
                    }
                } else {
                    for (Child song : allSongs) {
                        if (ExternalAudioReader.getUri(song) == null) {
                            ExternalAudioWriter.downloadToUserDirectory(requireContext(), song);
                            songsToDownload++;
                        }
                    }
                }

                if (songsToDownload > 0) {
                    Toast.makeText(requireContext(),
                        getResources().getQuantityString(R.plurals.songs_download_started, songsToDownload, songsToDownload),
                        Toast.LENGTH_SHORT).show();
                }
            }

            bind.homeSyncStarredAlbumsCard.setVisibility(View.GONE);
        });
    }

    private void checkIfAlbumsNeedSync(List<AlbumID3> albums) {
        if (albumSyncObserverRegistered) return;
        albumSyncObserverRegistered = true;

        homeViewModel.getAllStarredAlbumSongs().observe(getViewLifecycleOwner(), allSongs -> {
            if (bind == null || allSongs == null) return;

            int songsToDownload = 0;
            List<String> albumsNeedingSync = new ArrayList<>();

            if (Preferences.getDownloadDirectoryUri() == null) {
                DownloaderManager manager = DownloadUtil.getDownloadTracker(requireContext());

                for (AlbumID3 album : albums) {
                    boolean albumNeedsSync = false;
                    for (Child song : allSongs) {
                        if (song.getAlbumId() != null && song.getAlbumId().equals(album.getId()) &&
                                !manager.isDownloaded(song.getId())) {
                            songsToDownload++;
                            albumNeedsSync = true;
                        }
                    }
                    if (albumNeedsSync) {
                        albumsNeedingSync.add(album.getName());
                    }
                }
            } else {
                for (AlbumID3 album : albums) {
                    boolean albumNeedsSync = false;
                    for (Child song : allSongs) {
                        if (song.getAlbumId() != null && song.getAlbumId().equals(album.getId()) &&
                                ExternalAudioReader.getUri(song) == null) {
                            songsToDownload++;
                            albumNeedsSync = true;
                        }
                    }
                    if (albumNeedsSync) {
                        albumsNeedingSync.add(album.getName());
                    }
                }
            }

            if (songsToDownload > 0) {
                bind.homeSyncStarredAlbumsCard.setVisibility(View.VISIBLE);

                StringBuilder displayText = new StringBuilder();
                List<String> sampleAlbums = new ArrayList<>();

                for (int i = 0; i < Math.min(albumsNeedingSync.size(), 3); i++) {
                    sampleAlbums.add(albumsNeedingSync.get(i));
                }

                if (!sampleAlbums.isEmpty()) {
                    displayText.append(String.join(", ", sampleAlbums));
                    if (albumsNeedingSync.size() > 3) {
                        displayText.append("...");
                    }
                }

                String countText = getResources().getQuantityString(
                    R.plurals.home_sync_starred_albums_count,
                    albumsNeedingSync.size(),
                    albumsNeedingSync.size()
                );

                if (displayText.length() > 0) {
                    bind.homeSyncStarredAlbumsToSync.setText(displayText.toString() + "\n" + countText);
                } else {
                    bind.homeSyncStarredAlbumsToSync.setText(countText);
                }

            } else {
                bind.homeSyncStarredAlbumsCard.setVisibility(View.GONE);
            }
        });
    }

    private void initSyncStarredArtistsView() {
        if (Preferences.isStarredArtistsSyncEnabled()) {
            homeViewModel.getStarredArtists(getViewLifecycleOwner()).observe(getViewLifecycleOwner(), artists -> {
                if (artists != null && !artists.isEmpty()) {
                    checkIfArtistsNeedSync(artists);
                }
            });
        }

        bind.homeSyncStarredArtistsCancel.setOnClickListener(v -> {
            bind.homeSyncStarredArtistsCard.setVisibility(View.GONE);
        });

        bind.homeSyncStarredArtistsDownload.setOnClickListener(v -> {
            List<Child> allSongs = homeViewModel.getAllStarredArtistSongs().getValue();
            if (allSongs != null && !allSongs.isEmpty()) {
                int songsToDownload = 0;

                if (Preferences.getDownloadDirectoryUri() == null) {
                    DownloaderManager manager = DownloadUtil.getDownloadTracker(requireContext());
                    for (Child song : allSongs) {
                        if (!manager.isDownloaded(song.getId())) {
                            manager.download(MappingUtil.mapDownload(song), new Download(song));
                            songsToDownload++;
                        }
                    }
                } else {
                    for (Child song : allSongs) {
                        if (ExternalAudioReader.getUri(song) == null) {
                            ExternalAudioWriter.downloadToUserDirectory(requireContext(), song);
                            songsToDownload++;
                        }
                    }
                }

                if (songsToDownload > 0) {
                    Toast.makeText(requireContext(),
                        getResources().getQuantityString(R.plurals.songs_download_started, songsToDownload, songsToDownload),
                        Toast.LENGTH_SHORT).show();
                }
            }

            bind.homeSyncStarredArtistsCard.setVisibility(View.GONE);
        });
    }

    private void checkIfArtistsNeedSync(List<ArtistID3> artists) {
        if (artistSyncObserverRegistered) return;
        artistSyncObserverRegistered = true;

        homeViewModel.getAllStarredArtistSongs().observe(getViewLifecycleOwner(), allSongs -> {
            if (bind == null || allSongs == null) return;

            int songsToDownload = 0;
            List<String> artistsNeedingSync = new ArrayList<>();

            if (Preferences.getDownloadDirectoryUri() == null) {
                DownloaderManager manager = DownloadUtil.getDownloadTracker(requireContext());

                for (ArtistID3 artist : artists) {
                    boolean artistNeedsSync = false;
                    for (Child song : allSongs) {
                        if (song.getArtistId() != null && song.getArtistId().equals(artist.getId()) &&
                                !manager.isDownloaded(song.getId())) {
                            songsToDownload++;
                            artistNeedsSync = true;
                        }
                    }
                    if (artistNeedsSync) {
                        artistsNeedingSync.add(artist.getName());
                    }
                }
            } else {
                for (ArtistID3 artist : artists) {
                    boolean artistNeedsSync = false;
                    for (Child song : allSongs) {
                        if (song.getArtistId() != null && song.getArtistId().equals(artist.getId()) &&
                                ExternalAudioReader.getUri(song) == null) {
                            songsToDownload++;
                            artistNeedsSync = true;
                        }
                    }
                    if (artistNeedsSync) {
                        artistsNeedingSync.add(artist.getName());
                    }
                }
            }

            if (songsToDownload > 0) {
                bind.homeSyncStarredArtistsCard.setVisibility(View.VISIBLE);

                StringBuilder displayText = new StringBuilder();
                List<String> sampleArtists = new ArrayList<>();

                for (int i = 0; i < Math.min(artistsNeedingSync.size(), 3); i++) {
                    sampleArtists.add(artistsNeedingSync.get(i));
                }

                if (!sampleArtists.isEmpty()) {
                    displayText.append(String.join(", ", sampleArtists));
                    if (artistsNeedingSync.size() > 3) {
                        displayText.append("...");
                    }
                }

                String countText = getResources().getQuantityString(
                    R.plurals.home_sync_starred_artists_count,
                    artistsNeedingSync.size(),
                    artistsNeedingSync.size()
                );

                if (displayText.length() > 0) {
                    bind.homeSyncStarredArtistsToSync.setText(displayText.toString() + "\n" + countText);
                } else {
                    bind.homeSyncStarredArtistsToSync.setText(countText);
                }

            } else {
                bind.homeSyncStarredArtistsCard.setVisibility(View.GONE);
            }
        });
    }
}
