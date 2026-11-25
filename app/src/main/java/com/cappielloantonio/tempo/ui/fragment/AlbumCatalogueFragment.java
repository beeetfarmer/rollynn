package com.cappielloantonio.tempo.ui.fragment;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.FragmentAlbumCatalogueBinding;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.adapter.AlbumCatalogueAdapter;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.AlbumCatalogueViewModel;
import com.cappielloantonio.tempo.model.Download;
import com.cappielloantonio.tempo.repository.DownloadRepository;
import com.cappielloantonio.tempo.subsonic.models.AlbumID3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import kotlin.Unit;

@OptIn(markerClass = UnstableApi.class)
public class AlbumCatalogueFragment extends Fragment implements ClickCallback {
    private FragmentAlbumCatalogueBinding bind;
    private MainActivity activity;
    private AlbumCatalogueViewModel albumCatalogueViewModel;

    private AlbumCatalogueAdapter albumAdapter;
    private int spanCount = 2;
    private String currentSortOrder;
    private long shuffleSeed = System.nanoTime();

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        currentSortOrder = Preferences.getAlbumSortOrder();

        initData();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        albumCatalogueViewModel.stopLoading();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();

        bind = FragmentAlbumCatalogueBinding.inflate(inflater, container, false);
        View view = bind.getRoot();

        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            spanCount = Preferences.getLandscapeItemsPerRow();
        }

        initAppBar();
        initAlbumCatalogueView();
        initProgressLoader();

        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }

    private void initData() {
        albumCatalogueViewModel = new ViewModelProvider(this).get(AlbumCatalogueViewModel.class);
        albumCatalogueViewModel.loadAlbums();
    }

    /** The sorts the pills offer, in order: the design's four, then the ones the app had already. */
    static final String[] SORTS = {
            Constants.ALBUM_ORDER_BY_RECENTLY_ADDED,
            Constants.ALBUM_ORDER_BY_NAME,
            Constants.ALBUM_ORDER_BY_ARTIST,
            Constants.ALBUM_ORDER_BY_YEAR,
            Constants.ALBUM_ORDER_BY_RECENTLY_PLAYED,
            Constants.ALBUM_ORDER_BY_MOST_PLAYED,
            Constants.ALBUM_ORDER_BY_RANDOM,
    };
    private static final int[] SORT_LABELS = {
            R.string.album_sort_recently_added,
            R.string.album_sort_title,
            R.string.album_sort_artist,
            R.string.album_sort_year,
            R.string.album_sort_recently_played,
            R.string.album_sort_most_played,
            R.string.menu_sort_random,
    };

    private void initAppBar() {
        bind.albumHeader.libraryTitle.setText(R.string.library_title_album);
        LibraryPage.bindBackLink(this, bind.albumHeader.libraryBack);
        bind.albumFind.libraryFind.setHint(R.string.album_find_hint);
        bind.albumFind.libraryFind.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (albumAdapter != null) {
                    albumAdapter.setQuery(s);
                    updateEmpty();
                }
            }

            @Override
            public void afterTextChanged(android.text.Editable s) { }
        });
        bindSorts();
    }

    private void bindSorts() {
        List<String> labels = new ArrayList<>();
        for (int label : SORT_LABELS) labels.add(getString(label));
        int selected = Math.max(0, Arrays.asList(SORTS).indexOf(currentSortOrder));
        LibraryPage.bindPills(bind.albumSorts, labels, selected, i -> {
            currentSortOrder = SORTS[i];
            Preferences.setAlbumSortOrder(currentSortOrder);
            shuffleSeed = System.nanoTime();
            showAlbums();
            return Unit.INSTANCE;
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    private void initAlbumCatalogueView() {
        bind.albumCatalogueRecyclerView.setHasFixedSize(true);

        albumAdapter = new AlbumCatalogueAdapter(this, true);
        albumAdapter.setStateRestorationPolicy(RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        bind.albumCatalogueRecyclerView.setAdapter(albumAdapter);
        bind.albumCatalogueRecyclerView.setLayoutManager(new GridLayoutManager(requireContext(), spanCount));

        albumCatalogueViewModel.getAlbumList().observe(getViewLifecycleOwner(), albums -> {
            if (isLoading()) showAlbums();
        });

        new DownloadRepository().getLiveDownload().observe(getViewLifecycleOwner(), downloads -> {
            Set<String> ids = new HashSet<>();
            for (Download d : downloads) if (d.getAlbumId() != null) ids.add(d.getAlbumId());
            albumAdapter.setDownloaded(ids);
        });

        bind.albumCatalogueRecyclerView.setOnTouchListener((v, event) -> {
            hideKeyboard(v);
            return false;
        });
    }

    private boolean isLoading() {
        return Boolean.TRUE.equals(albumCatalogueViewModel.getLoadingStatus().getValue());
    }

    /** Pages are shown in the server's order while loading, and sorted once they are all in. */
    private void showAlbums() {
        List<AlbumID3> all = albumCatalogueViewModel.getAlbumList().getValue();
        albumAdapter.setItems(all, isLoading() ? null : currentSortOrder, shuffleSeed);
        int count = all != null ? all.size() : 0;
        if (bind != null) bind.albumHeader.libraryCount.setText(getResources().getQuantityString(R.plurals.album_count, count, count));
        updateEmpty();
    }

    private void updateEmpty() {
        if (bind == null) return;
        boolean filtering = bind.albumFind.libraryFind.getText().toString().trim().length() > 0;
        bind.albumNoMatch.setVisibility(filtering && albumAdapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private void initProgressLoader() {
        albumCatalogueViewModel.getLoadingStatus().observe(getViewLifecycleOwner(), isLoading -> {
            bind.albumListProgressLoader.setVisibility(isLoading ? View.VISIBLE : View.GONE);
            if (!isLoading) showAlbums();
        });
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm = (InputMethodManager) requireActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    @Override
    public void onAlbumClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.albumPageFragment, bundle);
        hideKeyboard(requireView());
    }

    @Override
    public void onAlbumLongClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.albumBottomSheetDialog, bundle);
    }
}