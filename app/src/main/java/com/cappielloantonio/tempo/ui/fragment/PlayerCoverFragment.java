package com.cappielloantonio.tempo.ui.fragment;

import android.content.ComponentName;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.SessionToken;

import com.cappielloantonio.tempo.databinding.InnerFragmentPlayerCoverBinding;
import com.cappielloantonio.tempo.glide.CustomGlideRequest;
import com.cappielloantonio.tempo.service.MediaService;
import com.cappielloantonio.tempo.viewmodel.PlayerBottomSheetViewModel;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.MoreExecutors;

@UnstableApi
public class PlayerCoverFragment extends Fragment {
    private PlayerBottomSheetViewModel playerBottomSheetViewModel;
    private InnerFragmentPlayerCoverBinding bind;
    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        bind = InnerFragmentPlayerCoverBinding.inflate(inflater, container, false);
        View view = bind.getRoot();

        playerBottomSheetViewModel = new ViewModelProvider(requireActivity()).get(PlayerBottomSheetViewModel.class);

        // A long-press on the artwork opens the same options as the player's ⋯.
        view.setOnLongClickListener(v -> {
            for (Fragment f = getParentFragment(); f != null; f = f.getParentFragment()) {
                if (f instanceof PlayerControllerFragment) {
                    ((PlayerControllerFragment) f).showOptions();
                    return true;
                }
            }
            return false;
        });
        view.setLongClickable(true);

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        // Stays connected while the app is in the background (released with the view),
        // so a track change there loads the new cover before the app is reopened.
        if (mediaBrowserListenableFuture == null) {
            initializeBrowser();
            bindMediaController();
        }
    }

    @Override
    public void onDestroyView() {
        releaseBrowser();
        mediaBrowserListenableFuture = null;
        super.onDestroyView();
        bind = null;
    }

    private void initializeBrowser() {
        mediaBrowserListenableFuture = new MediaBrowser.Builder(requireContext(), new SessionToken(requireContext(), new ComponentName(requireContext(), MediaService.class))).buildAsync();
    }

    private void releaseBrowser() {
        MediaBrowser.releaseFuture(mediaBrowserListenableFuture);
    }

    private void bindMediaController() {
        mediaBrowserListenableFuture.addListener(() -> {
            try {
                MediaBrowser mediaBrowser = mediaBrowserListenableFuture.get();
                setMediaBrowserListener(mediaBrowser);
            } catch (Exception exception) {
                exception.printStackTrace();
            }
        }, MoreExecutors.directExecutor());
    }

    private void setMediaBrowserListener(MediaBrowser mediaBrowser) {
        setCover(mediaBrowser.getMediaMetadata());

        mediaBrowser.addListener(new Player.Listener() {
            @Override
            public void onMediaMetadataChanged(@NonNull MediaMetadata mediaMetadata) {
                setCover(mediaMetadata);
            }
        });
    }

    /**
     * Whether {@code metadata} is the empty stand-in the player reports for a moment while it
     * switches tracks or queues, before the new song's details arrive. Every real song carries
     * extras (a song without art just has no coverArtId in them).
     */
    static boolean isInterim(MediaMetadata metadata) {
        return metadata == null || metadata.extras == null;
    }

    private void setCover(MediaMetadata mediaMetadata) {
        if (bind == null) return;
        // Keep the current art until the new song's details arrive: drawing the empty stand-in
        // showed the plain placeholder, and the new art then faded in from that dark block.
        if (isInterim(mediaMetadata)) return;
        // Blurred and dissolved into its edge colour, which the player sheet also
        // uses for the background below, so the art melts into it (Apple Music style).
        // The cover overhangs the title, so the art stays sharp almost down to it and
        // the fade happens behind the text.
        String coverId = mediaMetadata.extras.getString("coverArtId");
        CustomGlideRequest.loadFadedArt(requireContext(), coverId,
                CustomGlideRequest.ResourceType.Song, bind.nowPlayingSongCoverImageView, edge -> {
                    if (coverId != null) playerBottomSheetViewModel.setCoverShown(coverId, edge);
                }, null, 0.95f, getResources().getDimensionPixelSize(com.cappielloantonio.tempo.R.dimen.player_cover_overhang));
    }
}
