package com.cappielloantonio.tempo.ui.fragment.bottomsheetdialog;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.SessionToken;
import androidx.navigation.fragment.NavHostFragment;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.glide.CustomGlideRequest;
import com.cappielloantonio.tempo.model.Download;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.service.MediaService;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.dialog.RatingDialog;
import com.cappielloantonio.tempo.ui.dialog.TrackInfoDialog;
import com.cappielloantonio.tempo.ui.menu.OptionPickerSheet;
import com.cappielloantonio.tempo.ui.menu.TopToast;
import com.cappielloantonio.tempo.ui.menu.TrackMenus;
import com.cappielloantonio.tempo.util.AssetLinkUtil;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.DownloadUtil;
import com.cappielloantonio.tempo.util.ExternalAudioReader;
import com.cappielloantonio.tempo.util.MappingUtil;
import com.cappielloantonio.tempo.util.MusicUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.HomeViewModel;
import com.cappielloantonio.tempo.viewmodel.SongBottomSheetViewModel;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.common.util.concurrent.ListenableFuture;

import com.cappielloantonio.tempo.util.ExternalAudioWriter;

import java.util.ArrayList;
import java.util.Collections;

@UnstableApi
public class SongBottomSheetDialog extends BottomSheetDialogFragment implements View.OnClickListener, OptionPickerSheet.Listener {
    private HomeViewModel homeViewModel;
    private SongBottomSheetViewModel songBottomSheetViewModel;
    private Child song;

    private TextView downloadButton;
    private TextView removeButton;
    private ChipGroup assetLinkChipGroup;
    private Chip songLinkChip;
    private Chip albumLinkChip;
    private Chip artistLinkChip;
    private AssetLinkUtil.AssetLink currentSongLink;
    private AssetLinkUtil.AssetLink currentAlbumLink;
    private AssetLinkUtil.AssetLink currentArtistLink;

    private boolean isFirstBatch = true;
    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;
    private static final String TAG = "SongBottomSheetDialog";

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.bottom_sheet_song_dialog, container, false);

        song = requireArguments().getParcelable(Constants.TRACK_OBJECT);

        homeViewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);
        songBottomSheetViewModel = new ViewModelProvider(requireActivity()).get(SongBottomSheetViewModel.class);
        songBottomSheetViewModel.setSong(song);

        init(view);

        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        MappingUtil.observeExternalAudioRefresh(getViewLifecycleOwner(), this::updateDownloadButtons);
    }

    @Override
    public void onStart() {
        super.onStart();

        initializeMediaBrowser();
    }

    @Override
    public void onStop() {
        releaseMediaBrowser();
        super.onStop();
    }

    private void init(View view) {
        ImageView coverSong = view.findViewById(R.id.song_cover_image_view);
        CustomGlideRequest.Builder
                .from(requireContext(), songBottomSheetViewModel.getSong().getCoverArtId(), CustomGlideRequest.ResourceType.Song)
                .build()
                .into(coverSong);

        TextView titleSong = view.findViewById(R.id.song_title_text_view);
        titleSong.setText(songBottomSheetViewModel.getSong().getTitle());

        titleSong.setSelected(true);

        TextView artistSong = view.findViewById(R.id.song_artist_text_view);
        artistSong.setText(songBottomSheetViewModel.getSong().getArtist());

        initAssetLinkChips(view);
        bindAssetLinkView(coverSong, currentSongLink);
        bindAssetLinkView(titleSong, currentSongLink);
        bindAssetLinkView(artistSong, currentArtistLink != null ? currentArtistLink : currentSongLink);

        ToggleButton favoriteToggle = view.findViewById(R.id.button_favorite);
        favoriteToggle.setChecked(songBottomSheetViewModel.getSong().getStarred() != null);
        favoriteToggle.setOnClickListener(v -> {
            songBottomSheetViewModel.setFavorite(requireContext());
            boolean liked = songBottomSheetViewModel.getSong().getStarred() != null;
            favoriteToggle.setChecked(liked);
            favoriteToggle.setContentDescription(getString(liked ? R.string.menu_unlike : R.string.menu_like));
            TopToast.show(view, getString(liked ? R.string.menu_toast_liked : R.string.menu_toast_unliked));
        });
        favoriteToggle.setContentDescription(getString(favoriteToggle.isChecked() ? R.string.menu_unlike : R.string.menu_like));
        TrackMenus.bindQualityBadge(view.findViewById(R.id.song_quality_badge), song);
        favoriteToggle.setOnLongClickListener(v -> {
            Bundle bundle = new Bundle();
            bundle.putParcelable(Constants.TRACK_OBJECT, song);

            RatingDialog dialog = new RatingDialog();
            dialog.setArguments(bundle);
            dialog.show(requireActivity().getSupportFragmentManager(), null);

            dismissBottomSheet();
            return true;
        });

        TextView playRadio = view.findViewById(R.id.play_radio_text_view);
        playRadio.setOnClickListener(v -> {
            MainActivity activity = (MainActivity) getActivity();
            if (activity == null) return;

            ListenableFuture<MediaBrowser> activityBrowserFuture = activity.getMediaBrowserListenableFuture();
            if (activityBrowserFuture == null) {
                Log.e(TAG, "MediaBrowser Future is null in MainActivity");
                return;
            }

            isFirstBatch = true;
            Toast.makeText(requireContext(), R.string.bottom_sheet_generating_instant_mix, Toast.LENGTH_SHORT).show();

            songBottomSheetViewModel.getInstantMix(activity, song).observe(activity, media -> {

                if (media == null || media.isEmpty()) return;
                if (getActivity() == null) return;

                MusicUtil.ratingFilter(media);

                if (isFirstBatch) {
                    isFirstBatch = false;
                    MediaManager.startQueue(activityBrowserFuture, media, 0);
                    activity.setBottomSheetInPeek(true);
                    if (isAdded()) {
                        dismissBottomSheet();
                    }
                } else {
                    MediaManager.enqueue(activityBrowserFuture, media, true);
                }
            });
        });

        TextView playNext = view.findViewById(R.id.play_next_text_view);
        playNext.setOnClickListener(v -> {
            MediaManager.enqueue(mediaBrowserListenableFuture, song, true);
            ((MainActivity) requireActivity()).setBottomSheetInPeek(true);
            TopToast.show(requireActivity(), getString(R.string.menu_toast_playing_next));
            dismissBottomSheet();
        });

        TextView addToQueue = view.findViewById(R.id.add_to_queue_text_view);
        addToQueue.setOnClickListener(v -> {
            MediaManager.enqueue(mediaBrowserListenableFuture, song, false);
            ((MainActivity) requireActivity()).setBottomSheetInPeek(true);
            TopToast.show(requireActivity(), getString(R.string.menu_toast_added_to_queue));
            dismissBottomSheet();
        });

        TextView rate = view.findViewById(R.id.rate_text_view);
        rate.setOnClickListener(v -> {
            Bundle bundle = new Bundle();
            bundle.putParcelable(Constants.TRACK_OBJECT, song);

            RatingDialog dialog = new RatingDialog();
            dialog.setArguments(bundle);
            dialog.show(requireActivity().getSupportFragmentManager(), null);

            dismissBottomSheet();
        });

        downloadButton = view.findViewById(R.id.download_text_view);
        downloadButton.setOnClickListener(v -> {
            TrackMenus.download(requireContext(), song);
            TopToast.show(requireActivity(), getString(R.string.menu_toast_downloading));
            dismissBottomSheet();
        });

        removeButton = view.findViewById(R.id.remove_text_view);
        removeButton.setOnClickListener(v -> {
            TrackMenus.removeDownload(requireContext(), song);
            TopToast.show(requireActivity(), getString(R.string.menu_toast_download_removed));
            dismissBottomSheet();
        });

        updateDownloadButtons();
        
        String playlistId = requireArguments().getString(Constants.PLAYLIST_ID);
        int itemPosition = requireArguments().getInt(Constants.ITEM_POSITION, -1);

        TextView removeFromPlaylist = view.findViewById(R.id.remove_from_playlist_text_view);
        if (playlistId != null && itemPosition != -1) {
            removeFromPlaylist.setVisibility(View.VISIBLE);
            removeFromPlaylist.setOnClickListener(v -> {
                songBottomSheetViewModel.removeFromPlaylist(playlistId, itemPosition, new com.cappielloantonio.tempo.repository.PlaylistRepository.AddToPlaylistCallback() {
                    @Override
                    public void onSuccess() {
                        TopToast.show(requireActivity(), getString(R.string.playlist_chooser_dialog_toast_remove_success));
                        dismissBottomSheet();
                    }

                    @Override
                    public void onFailure() {
                        Toast.makeText(requireContext(), R.string.playlist_chooser_dialog_toast_remove_failure, Toast.LENGTH_SHORT).show();
                        dismissBottomSheet();
                    }

                    @Override
                    public void onAllSkipped() {
                        dismissBottomSheet();
                    }
                });
            });
        }

        TextView addToPlaylist = view.findViewById(R.id.add_to_playlist_text_view);
        addToPlaylist.setOnClickListener(v -> {
            TrackMenus.addToPlaylist(requireActivity(), Collections.singletonList(song));
            dismissBottomSheet();
        });

        TextView goToAlbum = view.findViewById(R.id.go_to_album_text_view);
        TextView goToArtist = view.findViewById(R.id.go_to_artist_text_view);
        goToAlbum.setOnClickListener(v -> {
            v.setEnabled(false); // one lookup at a time
            goToArtist.setEnabled(true); // its lookup, if any, is dropped
            TrackMenus.lookUp(getViewLifecycleOwner(), songBottomSheetViewModel.getAlbum(), album -> {
                if (album != null) {
                    Bundle bundle = new Bundle();
                    bundle.putParcelable(Constants.ALBUM_OBJECT, album);
                    NavHostFragment.findNavController(this).navigate(R.id.albumPageFragment, bundle);
                } else
                    Toast.makeText(requireContext(), getString(R.string.song_bottom_sheet_error_retrieving_album), Toast.LENGTH_SHORT).show();

                dismissBottomSheet();
            });
        });

        goToAlbum.setVisibility(songBottomSheetViewModel.getSong().getAlbumId() != null ? View.VISIBLE : View.GONE);

        goToArtist.setOnClickListener(v -> {
            v.setEnabled(false);
            goToAlbum.setEnabled(true);
            TrackMenus.lookUp(getViewLifecycleOwner(), songBottomSheetViewModel.getCredits(), credits -> {
                if (credits != null && credits.getLinkedArtists().size() > 1) {
                    v.setEnabled(true);
                    OptionPickerSheet.showArtists(this, credits.getLinkedArtists());
                } else {
                    openArtist(credits != null && credits.getArtistId() != null ? credits.getArtistId() : song.getArtistId());
                }
            });
        });

        goToArtist.setVisibility(songBottomSheetViewModel.getSong().getArtistId() != null ? View.VISIBLE : View.GONE);

        TextView share = view.findViewById(R.id.share_text_view);
        share.setOnClickListener(v -> TrackMenus.share(requireActivity(), getViewLifecycleOwner(), songBottomSheetViewModel, shared -> {
            if (shared) refreshShares();
            dismissBottomSheet();
            return kotlin.Unit.INSTANCE;
        }));

        share.setVisibility(Preferences.isSharingEnabled() ? View.VISIBLE : View.GONE);

        TextView trackInfo = view.findViewById(R.id.track_info_text_view);
        trackInfo.setOnClickListener(v -> {
            TrackInfoDialog dialog = new TrackInfoDialog(MappingUtil.mapMediaItem(song).mediaMetadata);
            dialog.show(requireActivity().getSupportFragmentManager(), null);
            dismissBottomSheet();
        });

        TrackMenus.tidyCards(view);
    }

    @Override
    public void onClick(View v) {
        dismissBottomSheet();
    }

    private void dismissBottomSheet() {
        dismiss();
    }

    private void updateDownloadButtons() {
        if (downloadButton == null || removeButton == null) {
            return;
        }

        boolean downloaded = TrackMenus.isDownloaded(requireContext(), song);
        downloadButton.setVisibility(downloaded ? View.GONE : View.VISIBLE);
        removeButton.setVisibility(downloaded ? View.VISIBLE : View.GONE);
    }

    private void initAssetLinkChips(View root) {
        assetLinkChipGroup = root.findViewById(R.id.asset_link_chip_group);
        songLinkChip = root.findViewById(R.id.asset_link_song_chip);
        albumLinkChip = root.findViewById(R.id.asset_link_album_chip);
        artistLinkChip = root.findViewById(R.id.asset_link_artist_chip);

        currentSongLink = bindAssetLinkChip(songLinkChip, AssetLinkUtil.TYPE_SONG, song.getId());
        currentAlbumLink = bindAssetLinkChip(albumLinkChip, AssetLinkUtil.TYPE_ALBUM, song.getAlbumId());
        currentArtistLink = bindAssetLinkChip(artistLinkChip, AssetLinkUtil.TYPE_ARTIST, song.getArtistId());
        syncAssetLinkGroupVisibility();
    }

    private AssetLinkUtil.AssetLink bindAssetLinkChip(@Nullable Chip chip, String type, @Nullable String id) {
        if (chip == null) return null;
        if (id == null || id.isEmpty()) {
            clearAssetLinkChip(chip);
            return null;
        }

        String label = getString(AssetLinkUtil.getLabelRes(type));
        AssetLinkUtil.AssetLink assetLink = AssetLinkUtil.buildAssetLink(type, id, song.getId());
        if (assetLink == null) {
            clearAssetLinkChip(chip);
            return null;
        }

        chip.setText(getString(R.string.asset_link_chip_text, label, assetLink.id));
        chip.setVisibility(View.VISIBLE);

        chip.setOnClickListener(v -> {
            ((MainActivity) requireActivity()).openAssetLink(assetLink);
        });

        chip.setOnLongClickListener(v -> {
            AssetLinkUtil.copyToClipboard(requireContext(), assetLink);
            Toast.makeText(requireContext(), getString(R.string.asset_link_copied_toast, id), Toast.LENGTH_SHORT).show();
            return true;
        });

        return assetLink;
    }

    @Override
    public void onOptionPicked(@NonNull String requestKey, int index, @Nullable String id) {
        if (id != null) openArtist(id);
    }

    private void openArtist(String id) {
        requireView().findViewById(R.id.go_to_artist_text_view).setEnabled(false);
        TrackMenus.lookUp(getViewLifecycleOwner(), songBottomSheetViewModel.getArtist(id), artist -> {
            if (artist != null) {
                Bundle bundle = new Bundle();
                bundle.putParcelable(Constants.ARTIST_OBJECT, artist);
                NavHostFragment.findNavController(this).navigate(R.id.artistPageFragment, bundle);
            } else
                Toast.makeText(requireContext(), getString(R.string.song_bottom_sheet_error_retrieving_artist), Toast.LENGTH_SHORT).show();

            dismissBottomSheet();
        });
    }

    private void clearAssetLinkChip(@Nullable Chip chip) {
        if (chip == null) return;
        chip.setVisibility(View.GONE);
        chip.setText("");
        chip.setOnClickListener(null);
        chip.setOnLongClickListener(null);
    }

    private void syncAssetLinkGroupVisibility() {
        if (assetLinkChipGroup == null) return;
        boolean hasVisible = false;
        for (int i = 0; i < assetLinkChipGroup.getChildCount(); i++) {
            View child = assetLinkChipGroup.getChildAt(i);
            if (child.getVisibility() == View.VISIBLE) {
                hasVisible = true;
                break;
            }
        }
        assetLinkChipGroup.setVisibility(hasVisible ? View.VISIBLE : View.GONE);
    }

    private void bindAssetLinkView(@Nullable View view, @Nullable AssetLinkUtil.AssetLink assetLink) {
        if (view == null) return;
        if (assetLink == null) {
            AssetLinkUtil.clearLinkAppearance(view);
            view.setOnClickListener(null);
            view.setOnLongClickListener(null);
            view.setClickable(false);
            view.setLongClickable(false);
            return;
        }

        view.setClickable(true);
        view.setLongClickable(true);
        AssetLinkUtil.applyLinkAppearance(view);
        view.setOnClickListener(v -> ((MainActivity) requireActivity()).openAssetLink(assetLink, !AssetLinkUtil.TYPE_SONG.equals(assetLink.type)));
        view.setOnLongClickListener(v -> {
            AssetLinkUtil.copyToClipboard(requireContext(), assetLink);
            Toast.makeText(requireContext(), getString(R.string.asset_link_copied_toast, assetLink.id), Toast.LENGTH_SHORT).show();
            return true;
        });
    }

    private void initializeMediaBrowser() {
        mediaBrowserListenableFuture = new MediaBrowser.Builder(requireContext(), new SessionToken(requireContext(), new ComponentName(requireContext(), MediaService.class))).buildAsync();
    }

    private void releaseMediaBrowser() {
        MediaBrowser.releaseFuture(mediaBrowserListenableFuture);
    }

    private void refreshShares() {
        homeViewModel.refreshShares(requireActivity());
    }

}
