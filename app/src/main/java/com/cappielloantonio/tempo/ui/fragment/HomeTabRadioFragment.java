package com.cappielloantonio.tempo.ui.fragment;

import android.content.ComponentName;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.SessionToken;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.FragmentHomeTabRadioBinding;
import com.cappielloantonio.tempo.glide.CustomGlideRequest;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.interfaces.RadioCallback;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.service.MediaService;
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStation;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.adapter.InternetRadioStationAdapter;
import com.cappielloantonio.tempo.ui.dialog.RadioEditorDialog;
import com.cappielloantonio.tempo.ui.menu.OptionsSheet;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.LikedSongs;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.RadioViewModel;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import kotlin.Unit;

@UnstableApi
public class HomeTabRadioFragment extends Fragment implements ClickCallback, RadioCallback {
    private static final String TAG = "HomeTabRadioFragment";

    private FragmentHomeTabRadioBinding bind;
    private MainActivity activity;
    private RadioViewModel radioViewModel;

    private InternetRadioStationAdapter internetRadioStationAdapter;

    /** Every station on the server; null until it answers. */
    @Nullable
    private List<InternetRadioStation> internetRadioStations;

    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();

        bind = FragmentHomeTabRadioBinding.inflate(inflater, container, false);
        View view = bind.getRoot();
        radioViewModel = new ViewModelProvider(requireActivity()).get(RadioViewModel.class);

        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        init();
        initRadioStationView();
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

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }

    private void init() {
        bind.radioAddButton.setOnClickListener(v -> {
            RadioEditorDialog dialog = new RadioEditorDialog(this);
            dialog.show(activity.getSupportFragmentManager(), null);
        });

        bind.internetRadioStationTitleTextView.setOnLongClickListener(v -> {
            radioViewModel.getInternetRadioStations(getViewLifecycleOwner());
            return true;
        });

        bind.radioFindClear.setOnClickListener(v -> bind.radioFind.setText(null));

        bind.hideSectionButton.setOnClickListener(v -> Preferences.setRadioSectionHidden());
    }

    private void initRadioStationView() {
        bind.internetRadioStationRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        bind.internetRadioStationRecyclerView.setHasFixedSize(true);

        internetRadioStationAdapter = new InternetRadioStationAdapter(this);
        bind.internetRadioStationRecyclerView.setAdapter(internetRadioStationAdapter);
        // Also runs when the field's text is restored, so the list always agrees with it.
        bind.radioFind.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                bind.radioFindClear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                render();
            }
        });
        radioViewModel.getInternetRadioStations(getViewLifecycleOwner()).observe(getViewLifecycleOwner(), stations -> {
            internetRadioStations = stations;
            render();
        });
    }

    /** Shows the stations matching the search field, pinned ones first and otherwise in the server's order. */
    private void render() {
        if (bind == null) return;
        boolean loaded = internetRadioStations != null;
        Set<String> pinned = Preferences.getPinnedRadioStations();
        String query = LikedSongs.normalize(bind.radioFind.getText().toString().trim());

        List<InternetRadioStation> shown = new ArrayList<>();
        if (loaded) {
            for (InternetRadioStation station : internetRadioStations) {
                if (LikedSongs.normalize(station.getName()).contains(query)) shown.add(station);
            }
        }
        shown.sort(Comparator.comparing(station -> !pinned.contains(station.getId())));

        boolean empty = loaded && internetRadioStations.isEmpty();
        bind.homeRadioStationSector.setVisibility(shown.isEmpty() ? View.GONE : View.VISIBLE);
        bind.emptyRadioStationLayout.setVisibility(empty ? View.VISIBLE : View.GONE);
        bind.radioNoMatches.setVisibility(loaded && !empty && shown.isEmpty() ? View.VISIBLE : View.GONE);
        internetRadioStationAdapter.setItems(shown, pinned);
    }

    private void initializeMediaBrowser() {
        mediaBrowserListenableFuture = new MediaBrowser.Builder(requireContext(), new SessionToken(requireContext(), new ComponentName(requireContext(), MediaService.class))).buildAsync();
    }

    private void releaseMediaBrowser() {
        MediaBrowser.releaseFuture(mediaBrowserListenableFuture);
    }

    @Override
    public void onInternetRadioStationClick(Bundle bundle) {
        MediaManager.startRadio(mediaBrowserListenableFuture, bundle.getParcelable(Constants.INTERNET_RADIO_STATION_OBJECT));
        activity.setBottomSheetInPeek(true);
    }

    @Override
    public void onInternetRadioStationLongClick(Bundle bundle) {
        InternetRadioStation station = bundle.getParcelable(Constants.INTERNET_RADIO_STATION_OBJECT);
        boolean pinned = Preferences.getPinnedRadioStations().contains(station.getId());
        new OptionsSheet(requireContext())
                .header(station.getName(), station.getStreamUrl(), station.getStreamUrl(), null, CustomGlideRequest.ResourceType.Radio)
                .tile(pinned ? R.string.playlist_unpin : R.string.playlist_pin, pinned ? R.drawable.ic_menu_unpin : R.drawable.ic_menu_pin, () -> pin(station, !pinned))
                .row(R.string.menu_edit, R.drawable.ic_menu_edit, () -> edit(bundle))
                .show();
    }

    private void pin(InternetRadioStation station, boolean pinned) {
        setPinned(station, pinned);
        PlaylistActions.Companion.snackbarOn(this, getString(pinned ? R.string.playlist_pinned : R.string.playlist_unpinned, station.getName()), () -> {
            setPinned(station, !pinned);
            return Unit.INSTANCE;
        });
    }

    private void setPinned(InternetRadioStation station, boolean pinned) {
        Preferences.setRadioStationPinned(station.getId(), pinned);
        render();
    }

    private void edit(Bundle bundle) {
        RadioEditorDialog dialog = new RadioEditorDialog(new RadioCallback() {
            @Override
            public void onDismiss() {
                radioViewModel.getInternetRadioStations(getViewLifecycleOwner());
            }
        });
        dialog.setArguments(bundle);
        dialog.show(activity.getSupportFragmentManager(), null);
    }

    @Override
    public void onDismiss() {
        new Handler().postDelayed(() -> {
            if (radioViewModel != null)
                radioViewModel.refreshInternetRadioStations(getViewLifecycleOwner());
        }, 1000);
    }
}
