package com.cappielloantonio.tempo.ui.fragment;

import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import android.content.ComponentName;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.HapticFeedbackConstants;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.viewpager2.widget.ViewPager2;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.FragmentPlayerBottomSheetBinding;
import com.cappielloantonio.tempo.glide.CustomGlideRequest;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.service.MediaService;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.PlayQueue;

import java.util.Date;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.fragment.pager.PlayerControllerVerticalPager;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.MusicUtil;
import com.cappielloantonio.tempo.util.PlayerBackgroundUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.util.UIUtil;
import com.cappielloantonio.tempo.viewmodel.PlayerBottomSheetViewModel;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.MoreExecutors;

import java.util.Objects;
import java.util.stream.IntStream;

@OptIn(markerClass = UnstableApi.class)
public class PlayerBottomSheetFragment extends Fragment {
    private FragmentPlayerBottomSheetBinding bind;

    private PlayerBottomSheetViewModel playerBottomSheetViewModel;
    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;

    private Handler progressBarHandler;
    private Runnable progressBarRunnable;

    private String backgroundCoverId;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        bind = FragmentPlayerBottomSheetBinding.inflate(inflater, container, false);
        View view = bind.getRoot();

        playerBottomSheetViewModel = new ViewModelProvider(requireActivity()).get(PlayerBottomSheetViewModel.class);

        customizeBottomSheetAction();
        initViewPager();
        setHeaderBookmarksButton();
        initFavoriteButton();
        applyPlayerBackgroundColor();
        applyPlayerTextColor();
        initCoverColours();

        return view;
    }

    private void initFavoriteButton() {
        playerBottomSheetViewModel.getLiveMedia().observe(getViewLifecycleOwner(), media -> {
            if (media != null && bind != null) {
                bind.playerHeaderLayout.buttonFavoriteMini.setChecked(media.getStarred() != null);
                bind.playerHeaderLayout.buttonFavoriteMini.setOnClickListener(v -> playerBottomSheetViewModel.setFavorite(requireContext(), media));
            }
        });

        MediaManager.getFavoriteEvent().observe(getViewLifecycleOwner(), event -> {
            if (event == null || bind == null) return;
            String songId = (String) event[0];
            Date starred = (Date) event[1];
            Child media = playerBottomSheetViewModel.getLiveMedia().getValue();
            if (media != null && media.getId().equals(songId)) {
                bind.playerHeaderLayout.buttonFavoriteMini.setChecked(starred != null);
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();

        // Stays connected while the app is in the background (released with the view),
        // so a track change there updates the player before the app is reopened.
        if (mediaBrowserListenableFuture == null) {
            initializeMediaBrowser();
            bindMediaController();
        }
    }

    @Override
    public void onDestroyView() {
        if (progressBarHandler != null) progressBarHandler.removeCallbacks(progressBarRunnable);
        coverColourHandler.removeCallbacksAndMessages(null);
        releaseMediaBrowser();
        mediaBrowserListenableFuture = null;
        player = null;
        super.onDestroyView();
        bind = null;
        lastOffsetX = Float.NaN;
    }

    private void customizeBottomSheetAction() {
        bind.playerHeaderLayout.getRoot().setOnClickListener(view -> ((MainActivity) requireActivity()).expandBottomSheet());
        // The minimized player opens the full player in one tap, like the mini player; a swipe still
        // drags the sheet. A long press plays or pauses without leaving the page.
        bind.playerCompactLayout.setOnClickListener(view -> ((MainActivity) requireActivity()).expandBottomSheet());
        bind.playerCompactLayout.setOnLongClickListener(view -> {
            if (player == null) return false;
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            togglePlayback(player);
            return true;
        });
        ViewCompat.replaceAccessibilityAction(bind.playerCompactLayout, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                getString(R.string.widget_content_desc_play_pause), null);
        setMiniPlayerCompact(((MainActivity) requireActivity()).isMiniPlayerCompact());
    }

    private void initViewPager() {
        bind.playerBodyLayout.playerBodyBottomSheetViewPager.setOrientation(ViewPager2.ORIENTATION_VERTICAL);
        // Edge to edge: each page keeps its own content clear of the navigation bar,
        // so the lyrics background can run under it.
        bind.playerBodyLayout.playerBodyBottomSheetViewPager.setAdapter(new PlayerControllerVerticalPager(this));
    }

    private void applyPlayerBackgroundColor() {
        if (bind == null) return;

        int playerBackgroundColor = UIUtil.getPlayerBackgroundColor(requireContext());
        bind.getRoot().setBackgroundColor(Color.TRANSPARENT);
        bind.playerBodyLayout.playerBodyBottomSheetViewPager.setBackgroundColor(playerBackgroundColor);
    }

    private void applyPlayerTextColor() {
        if (bind == null) return;

        int textColor = getPlayerTextColor();
        bind.playerHeaderLayout.playerHeaderMediaTitleLabel.setTextColor(textColor);
        bind.playerHeaderLayout.playerHeaderMediaArtistLabel.setTextColor(textColor);
    }

    private int getPlayerTextColor() {
        int mode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES ? Color.WHITE : Color.BLACK;
    }

    private void initializeMediaBrowser() {
        mediaBrowserListenableFuture = new MediaBrowser.Builder(requireContext(), new SessionToken(requireContext(), new ComponentName(requireContext(), MediaService.class))).buildAsync();
    }

    private void releaseMediaBrowser() {
        // The view can be destroyed before onStart ever connected (cold start on some OEMs).
        if (mediaBrowserListenableFuture != null) MediaController.releaseFuture(mediaBrowserListenableFuture);
    }

    private void bindMediaController() {
        mediaBrowserListenableFuture.addListener(() -> {
            try {
                MediaBrowser mediaBrowser = mediaBrowserListenableFuture.get();

                mediaBrowser.setShuffleModeEnabled(Preferences.isShuffleModeEnabled());
                mediaBrowser.setRepeatMode(Preferences.getRepeatMode());

                setMediaControllerListener(mediaBrowser);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, MoreExecutors.directExecutor());
    }

    private void setMediaControllerListener(MediaBrowser mediaBrowser) {
        defineProgressBarHandler(mediaBrowser);
        setMediaControllerUI(mediaBrowser);
        setMetadata(mediaBrowser.getMediaMetadata());
        setContentDuration(mediaBrowser.getContentDuration());
        setProgress(mediaBrowser);
        setPlayingState(mediaBrowser.isPlaying());
        setHeaderMediaController(mediaBrowser);
        setHeaderNextButtonState(mediaBrowser.hasNextMediaItem());

        mediaBrowser.addListener(new Player.Listener() {
            @Override
            public void onMediaMetadataChanged(@NonNull MediaMetadata mediaMetadata) {
                setMediaControllerUI(mediaBrowser);
                setMetadata(mediaMetadata);
                setContentDuration(mediaBrowser.getContentDuration());
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                setPlayingState(isPlaying);
            }

            @Override
            public void onSkipSilenceEnabledChanged(boolean skipSilenceEnabled) {
                Player.Listener.super.onSkipSilenceEnabledChanged(skipSilenceEnabled);
            }

            @Override
            public void onEvents(Player player, Player.Events events) {
                setHeaderNextButtonState(mediaBrowser.hasNextMediaItem());
                // The length is often unknown when the track changes, and the
                // ticker doesn't run while paused.
                setContentDuration(mediaBrowser.getContentDuration());
                setProgress(mediaBrowser);
            }

            @Override
            public void onShuffleModeEnabledChanged(boolean shuffleModeEnabled) {
                Preferences.setShuffleModeEnabled(shuffleModeEnabled);
            }

            @Override
            public void onRepeatModeChanged(int repeatMode) {
                Preferences.setRepeatMode(repeatMode);
            }
        });
    }

    private void setMetadata(MediaMetadata mediaMetadata) {
        if (mediaMetadata.extras != null) {
            playerBottomSheetViewModel.setLiveMedia(getViewLifecycleOwner(), mediaMetadata.extras.getString("type"), mediaMetadata.extras.getString("id"));
            playerBottomSheetViewModel.setLiveAlbum(getViewLifecycleOwner(), mediaMetadata.extras.getString("type"), mediaMetadata.extras.getString("albumId"));
            playerBottomSheetViewModel.setLiveArtist(getViewLifecycleOwner(), mediaMetadata.extras.getString("type"), mediaMetadata.extras.getString("artistId"));
            playerBottomSheetViewModel.setLiveDescription(mediaMetadata.extras.getString("description", null));

            String type = mediaMetadata.extras.getString("type");

            if (Objects.equals(type, Constants.MEDIA_TYPE_RADIO)) {
                // For radio: keep header consistent with full player
                String stationName = mediaMetadata.extras.getString(
                        "stationName",
                        mediaMetadata.artist != null ? String.valueOf(mediaMetadata.artist) : ""
                );

                String artist = mediaMetadata.extras.getString("radioArtist", "");
                String title = mediaMetadata.extras.getString("radioTitle", "");

                String mainTitle;
                if (!TextUtils.isEmpty(artist) && !TextUtils.isEmpty(title)) {
                    mainTitle = artist + " - " + title;
                } else if (!TextUtils.isEmpty(title)) {
                    mainTitle = title;
                } else if (!TextUtils.isEmpty(artist)) {
                    mainTitle = artist;
                } else {
                    mainTitle = stationName;
                }

                bind.playerHeaderLayout.playerHeaderMediaTitleLabel.setText(mainTitle);
                bind.playerHeaderLayout.playerHeaderMediaArtistLabel.setText(stationName);

                bind.playerHeaderLayout.playerHeaderMediaTitleLabel.setVisibility(!TextUtils.isEmpty(mainTitle) ? View.VISIBLE : View.GONE);
                bind.playerHeaderLayout.playerHeaderMediaArtistLabel.setVisibility(!TextUtils.isEmpty(stationName) ? View.VISIBLE : View.GONE);
            } else {
                // Default (music, podcast, etc.)
                bind.playerHeaderLayout.playerHeaderMediaTitleLabel.setText(mediaMetadata.extras.getString("title"));
                bind.playerHeaderLayout.playerHeaderMediaArtistLabel.setText(
                        mediaMetadata.artist != null
                                ? mediaMetadata.artist
                                : ""
                );

                bind.playerHeaderLayout.playerHeaderMediaTitleLabel.setVisibility(mediaMetadata.extras.getString("title") != null && !Objects.equals(mediaMetadata.extras.getString("title"), "") ? View.VISIBLE : View.GONE);
                bind.playerHeaderLayout.playerHeaderMediaArtistLabel.setVisibility(
                        mediaMetadata.extras.getString("artist") != null && !Objects.equals(mediaMetadata.extras.getString("artist"), "")
                                ? View.VISIBLE
                                : View.GONE);
            }

            CustomGlideRequest.Builder
                    .from(requireContext(), mediaMetadata.extras.getString("coverArtId"), CustomGlideRequest.ResourceType.Song)
                    .build()
                    .into(bind.playerHeaderLayout.playerHeaderMediaCoverImage);
            CustomGlideRequest.Builder
                    .from(requireContext(), mediaMetadata.extras.getString("coverArtId"), CustomGlideRequest.ResourceType.Song)
                    .build()
                    .into(bind.playerCompactCover);

            applyDynamicBackground(mediaMetadata.extras.getString("coverArtId"));
        }
    }

    /**
     * Paints the player body with an Apple Music style blurred-artwork background
     * derived from the current cover. Falls back to the flat colour when there is
     * no cover or the fetch fails.
     */
    private void applyDynamicBackground(String coverId) {
        if (bind == null) return;

        backgroundCoverId = coverId;

        if (coverId == null) {
            bind.playerBodyLayout.playerBodyBottomSheetViewPager.setBackgroundColor(UIUtil.getPlayerBackgroundColor(requireContext()));
            playerBottomSheetViewModel.setPlayerDominantColor(null);
            playerBottomSheetViewModel.setLyricsPalette(null);
            ((MainActivity) requireActivity()).clearPlayerDynamicBarColors();
            return;
        }

        // The cover's usual address, decoded small: the same cached copy the cover above
        // reads its colour from, so the two change together instead of one waiting on the server.
        CustomGlideRequest.loadAlbumArtBitmap(requireContext(), coverId, Preferences.getImageSize(),
                new com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap>(200, 200) {
                    @Override
                    public void onResourceReady(@NonNull android.graphics.Bitmap resource,
                                                @Nullable com.bumptech.glide.request.transition.Transition<? super android.graphics.Bitmap> transition) {
                        // Ignore late arrivals for a track that is no longer current.
                        if (bind == null || !coverId.equals(backgroundCoverId)) return;

                        int dominant = PlayerBackgroundUtil.edgeColor(resource);
                        // The lyrics background's colours; quick on this small bitmap.
                        playerBottomSheetViewModel.setLyricsPalette(com.cappielloantonio.tempo.util.LyricsPalette.from(
                                androidx.palette.graphics.Palette.from(resource).generate()));
                        // The colours below change when the cover's new art is on screen (see
                        // initCoverColours), not before it, or the old art sits on the new colour.
                        // Should the cover not report, these colours go on after a moment anyway.
                        coverColourHandler.removeCallbacksAndMessages(null);
                        coverColourHandler.postDelayed(() -> applyCoverColours(coverId, dominant), COVER_COLOUR_FALLBACK_MS);
                    }

                    @Override
                    public void onLoadFailed(@Nullable android.graphics.drawable.Drawable errorDrawable) {
                        if (bind == null || !coverId.equals(backgroundCoverId)) return;
                        bind.playerBodyLayout.playerBodyBottomSheetViewPager.setBackgroundColor(UIUtil.getPlayerBackgroundColor(requireContext()));
                    }

                    @Override
                    public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
                    }
                });
    }


    private final Handler coverColourHandler = new Handler(android.os.Looper.getMainLooper());
    static final long COVER_COLOUR_FALLBACK_MS = 1500;

    /** Colours the player when the cover reports its new art is on screen. */
    private void initCoverColours() {
        playerBottomSheetViewModel.getCoverShown().observe(getViewLifecycleOwner(), shown -> {
            if (shown == null) return;
            if (shown.first.equals(backgroundCoverId)) coverColourHandler.removeCallbacksAndMessages(null);
            applyCoverColours(shown.first, shown.second);
        });
    }

    /**
     * Paints the player body (and the controls, through the dominant colour) for {@code coverId}
     * with its art's edge colour; ignored once another track's cover is current.
     */
    private void applyCoverColours(String coverId, int dominant) {
        if (bind == null || coverId == null || !coverId.equals(backgroundCoverId)) return;
        playerBottomSheetViewModel.setPlayerDominantColor(dominant);
        // One solid colour (as on the album and artist pages) so the controls' white/black
        // picked from it reads everywhere.
        bind.playerBodyLayout.playerBodyBottomSheetViewPager.setBackgroundColor(
                PlayerBackgroundUtil.backgroundTopColor(requireContext(), dominant));
        // Both bars transparent so the album art shows under the status bar and the coloured
        // background flows under the navigation bar, edge to edge.
        ((MainActivity) requireActivity()).setPlayerDynamicBarColors(
                android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT);
    }

    private void setMediaControllerUI(MediaBrowser mediaBrowser) {
        if (mediaBrowser.getMediaMetadata().extras != null) {
            switch (mediaBrowser.getMediaMetadata().extras.getString("type", Constants.MEDIA_TYPE_MUSIC)) {
                case Constants.MEDIA_TYPE_PODCAST:
                    bind.playerHeaderLayout.playerHeaderFastForwardMediaButton.setVisibility(View.VISIBLE);
                    bind.playerHeaderLayout.playerHeaderRewindMediaButton.setVisibility(View.VISIBLE);
                    bind.playerHeaderLayout.playerHeaderNextMediaButton.setVisibility(View.GONE);
                    break;
                case Constants.MEDIA_TYPE_MUSIC:
                default:
                    bind.playerHeaderLayout.playerHeaderFastForwardMediaButton.setVisibility(View.GONE);
                    bind.playerHeaderLayout.playerHeaderRewindMediaButton.setVisibility(View.GONE);
                    bind.playerHeaderLayout.playerHeaderNextMediaButton.setVisibility(View.VISIBLE);
                    break;
            }
        }
    }

    private void setContentDuration(long duration) {
        bind.playerHeaderLayout.playerHeaderProgressBar.setMax(durationSeconds(duration));
        bind.playerCompactProgress.setMax(Math.max(1, durationSeconds(duration)));
    }

    static int durationSeconds(long durationMs) {
        // C.TIME_UNSET is negative, but truncated to an int it is a huge positive max.
        return durationMs > 0 ? (int) (durationMs / 1000) : 0;
    }

    private void setProgress(MediaBrowser mediaBrowser) {
        if (bind != null) {
            int seconds = (int) (mediaBrowser.getCurrentPosition() / 1000);
            bind.playerHeaderLayout.playerHeaderProgressBar.setProgress(seconds, true);
            bind.playerCompactProgress.setProgressCompat(seconds, true);
        }
    }

    private void setPlayingState(boolean isPlaying) {
        bind.playerHeaderLayout.playerHeaderButton.setChecked(isPlaying);
        runProgressBarHandler(isPlaying);
    }

    /** Set once connected; until then the minimized player's long press does nothing. */
    private Player player;

    private static void togglePlayback(Player player) {
        if (player.isPlaying()) {
            player.pause();
        } else {
            player.play();
        }
    }

    private void setHeaderMediaController(MediaBrowser mediaBrowser) {
        player = mediaBrowser;
        bind.playerHeaderLayout.playerHeaderButton.setOnClickListener(view -> togglePlayback(mediaBrowser));
        bind.playerHeaderLayout.playerHeaderNextMediaButton.setOnClickListener(view -> mediaBrowser.seekToNext());
        bind.playerHeaderLayout.playerHeaderRewindMediaButton.setOnClickListener(view -> mediaBrowser.seekBack());
        bind.playerHeaderLayout.playerHeaderFastForwardMediaButton.setOnClickListener(view -> mediaBrowser.seekForward());
    }

    private void setHeaderNextButtonState(boolean isEnabled) {
        bind.playerHeaderLayout.playerHeaderNextMediaButton.setEnabled(isEnabled);
        bind.playerHeaderLayout.playerHeaderNextMediaButton.setAlpha(isEnabled ? (float) 1.0 : (float) 0.3);
    }

    /** Whichever mini player is showing: the full pill or the minimized circle. */
    public View getPlayerHeader() {
        return compact ? bind.playerCompactLayout : bind.playerHeaderLayout.getRoot();
    }

    private boolean compact = false;

    public boolean isCompactShown() {
        return bind != null && bind.playerCompactLayout.getVisibility() == View.VISIBLE;
    }

    /** Swaps the pill for the round cover (or back). Only call while the sheet is collapsed. */
    public void setMiniPlayerCompact(boolean compact) {
        this.compact = compact;
        if (bind == null) return;
        bind.playerHeaderLayout.getRoot().setVisibility(compact ? View.GONE : View.VISIBLE);
        bind.playerCompactLayout.setVisibility(compact ? View.VISIBLE : View.GONE);
        bind.playerHeaderLayout.getRoot().setAlpha(1f);
        bind.playerCompactLayout.setAlpha(1f);
    }

    /** Sizes the minimized player to a circle matching the dock's height. */
    public void setCompactSize(int size) {
        if (bind == null || size <= 0) return;
        ViewGroup.LayoutParams params = bind.playerCompactLayout.getLayoutParams();
        if (params.width == size && params.height == size) return;
        params.width = size;
        params.height = size;
        bind.playerCompactLayout.setLayoutParams(params);
        bind.playerCompactProgress.setIndicatorSize(size - UIUtil.dpToPx(requireContext(), 6));
    }

    /** Shifts both mini players sideways from their centred position. */
    private float lastOffsetX = Float.NaN;

    public void setMiniPlayerOffsetX(float offset, boolean animate) {
        // Layout passes call this repeatedly; restarting a running slide each time
        // would keep it from ever settling.
        if (bind == null || offset == lastOffsetX) return;
        lastOffsetX = offset;
        for (View v : new View[]{bind.playerHeaderLayout.getRoot(), bind.playerCompactLayout}) {
            if (animate) v.animate().translationX(offset).setDuration(200).start();
            else {
                v.animate().cancel();
                v.setTranslationX(offset);
            }
        }
    }

    public void goBackToFirstPage() {
        bind.playerBodyLayout.playerBodyBottomSheetViewPager.setCurrentItem(0, false);
        goToControllerPage();
    }

    public void goToControllerPage() {
        PlayerControllerVerticalPager playerControllerVerticalPager = (PlayerControllerVerticalPager) bind.playerBodyLayout.playerBodyBottomSheetViewPager.getAdapter();
        if (playerControllerVerticalPager != null) {
            PlayerControllerFragment playerControllerFragment = (PlayerControllerFragment) playerControllerVerticalPager.getRegisteredFragment(0);
            if (playerControllerFragment != null) {
                playerControllerFragment.goToControllerPage();
            }
        }
    }

    public void goToLyricsPage() {
        PlayerControllerVerticalPager playerControllerVerticalPager = (PlayerControllerVerticalPager) bind.playerBodyLayout.playerBodyBottomSheetViewPager.getAdapter();
        if (playerControllerVerticalPager != null) {
            PlayerControllerFragment playerControllerFragment = (PlayerControllerFragment) playerControllerVerticalPager.getRegisteredFragment(0);
            if (playerControllerFragment != null) {
                playerControllerFragment.goToLyricsPage();
            }
        }
    }

    public void goToQueuePage() {
        bind.playerBodyLayout.playerBodyBottomSheetViewPager.setCurrentItem(1, true);
    }

    public void setPlayerControllerVerticalPagerDraggableState(Boolean isDraggable) {
        ViewPager2 playerControllerVerticalPager = (ViewPager2) bind.playerBodyLayout.playerBodyBottomSheetViewPager;
        playerControllerVerticalPager.setUserInputEnabled(isDraggable);
    }

    public void setBodyVisibility(boolean visible) {
        if (bind != null) {
            bind.playerBodyLayout.getRoot().setVisibility(visible ? View.VISIBLE : View.GONE);
            applySheetBackground();
        }
    }

    /** Fades the full player (album art etc.) so it cross-fades with the mini player during the drag. */
    public void setBodyAlpha(float alpha) {
        if (bind != null) {
            bind.playerBodyLayout.getRoot().setAlpha(alpha);
            applySheetBackground();
        }
    }

    /**
     * The sheet's background fades with the full player, or it shows as a solid block behind
     * the mini player while the player is dragged or settles closed.
     */
    private void applySheetBackground() {
        View body = bind.playerBodyLayout.getRoot();
        int color = UIUtil.getPlayerBackgroundColor(requireContext());
        bind.getRoot().setBackgroundColor(body.getVisibility() == View.VISIBLE
                ? androidx.core.graphics.ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * body.getAlpha()))
                : Color.TRANSPARENT);
    }

    public void setMiniPlayerWidth(int width) {
        if (bind != null) {
            ViewGroup.LayoutParams params = bind.playerHeaderLayout.getRoot().getLayoutParams();
            if (params.width == width) return;
            params.width = width;
            // The layout's 380dp minimum would stop it sharing a row with the dock.
            bind.playerHeaderLayout.getRoot().setMinWidth(0);
            bind.playerHeaderLayout.getRoot().setLayoutParams(params);
        }
    }

    public void setMiniPlayerHeight(int height) {
        if (bind != null) {
            ViewGroup.LayoutParams params = bind.playerHeaderLayout.getRoot().getLayoutParams();
            if (params.height == height) return;
            params.height = height;
            bind.playerHeaderLayout.getRoot().setLayoutParams(params);
        }
    }

    private void defineProgressBarHandler(MediaBrowser mediaBrowser) {
        progressBarHandler = new Handler();
        progressBarRunnable = () -> {
            setProgress(mediaBrowser);
            progressBarHandler.postDelayed(progressBarRunnable, 1000);
        };
    }

    private void runProgressBarHandler(boolean isPlaying) {
        progressBarHandler.removeCallbacks(progressBarRunnable);
        if (isPlaying) progressBarHandler.postDelayed(progressBarRunnable, 1000);
    }

    private void setHeaderBookmarksButton() {
        if (Preferences.isSyncronizationEnabled()) {
            playerBottomSheetViewModel.getPlayQueue().observeForever(new Observer<PlayQueue>() {
                @Override
                public void onChanged(PlayQueue playQueue) {
                    playerBottomSheetViewModel.getPlayQueue().removeObserver(this);

                    if (bind == null) return;

                    if (playQueue != null && !playQueue.getEntries().isEmpty()) {
                        int index = IntStream.range(0, playQueue.getEntries().size()).filter(ix -> playQueue.getEntries().get(ix).getId().equals(playQueue.getCurrent())).findFirst().orElse(-1);

                        if (index != -1) {
                            bind.playerHeaderLayout.playerHeaderBookmarkMediaButton.setVisibility(View.VISIBLE);
                            bind.playerHeaderLayout.playerHeaderBookmarkMediaButton.setOnClickListener(v -> {
                                MediaManager.startQueue(mediaBrowserListenableFuture, playQueue.getEntries(), index);
                                bind.playerHeaderLayout.playerHeaderBookmarkMediaButton.setVisibility(View.GONE);
                            });
                        }
                    } else {
                        bind.playerHeaderLayout.playerHeaderBookmarkMediaButton.setVisibility(View.GONE);
                        bind.playerHeaderLayout.playerHeaderBookmarkMediaButton.setOnClickListener(null);
                    }
                }
            });

            bind.playerHeaderLayout.playerHeaderBookmarkMediaButton.setOnLongClickListener(v -> {
                bind.playerHeaderLayout.playerHeaderBookmarkMediaButton.setVisibility(View.GONE);
                return true;
            });

            new Handler().postDelayed(() -> {
                if (bind != null)
                    bind.playerHeaderLayout.playerHeaderBookmarkMediaButton.setVisibility(View.GONE);
            }, Preferences.getSyncCountdownTimer() * 1000L);
        }
    }
}
