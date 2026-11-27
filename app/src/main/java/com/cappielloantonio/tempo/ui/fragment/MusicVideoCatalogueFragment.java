package com.cappielloantonio.tempo.ui.fragment;

import android.os.Bundle;
import java.util.Arrays;
import java.util.List;
import kotlin.Unit;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.FragmentSeeAllBinding;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.popinn.PopinnVideoResult;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.activity.MusicVideoPlayerActivity;
import com.cappielloantonio.tempo.ui.adapter.MusicVideoHorizontalAdapter;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.MusicVideoCatalogueViewModel;

/**
 * The whole music video library.
 *
 * Built for a catalogue far larger than fits in memory: rows arrive a page at a
 * time as you scroll, never more than one request is in flight, and the list
 * grows by range insert rather than being rebuilt. Sorting is done by the
 * server, so changing it restarts paging instead of reordering anything held
 * locally — a client-side sort would only ever order the part already fetched.
 */
@OptIn(markerClass = UnstableApi.class)
public class MusicVideoCatalogueFragment extends Fragment implements ClickCallback {
    /** Start the next page this many rows before the end. */
    private static final int PREFETCH_DISTANCE = 15;

    private FragmentSeeAllBinding bind;

    private MainActivity activity;
    private MusicVideoCatalogueViewModel musicVideoCatalogueViewModel;
    private MusicVideoHorizontalAdapter musicVideoAdapter;

    private boolean isLoading;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();

        bind = FragmentSeeAllBinding.inflate(inflater, container, false);
        View view = bind.getRoot();
        musicVideoCatalogueViewModel = new ViewModelProvider(requireActivity()).get(MusicVideoCatalogueViewModel.class);

        initAppBar();
        initMusicVideoCatalogueView();

        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }

    /** The shared See all header: back link, title, count and the sort pills (the server sorts, so no find). */
    private void initAppBar() {
        List<String> sorts = Arrays.asList(Preferences.MUSIC_VIDEO_SORT_DATE_ADDED, Preferences.MUSIC_VIDEO_SORT_ALPHABETICAL);
        SeeAll.INSTANCE.bind(this, bind.seeAllHeader, getString(R.string.music_video_catalogue_title),
                Arrays.asList(getString(R.string.music_video_catalogue_sort_date_added), getString(R.string.music_video_catalogue_sort_alphabetical)),
                Math.max(0, sorts.indexOf(musicVideoCatalogueViewModel.getSort())),
                index -> {
                    if (musicVideoCatalogueViewModel.setSort(sorts.get(index))) restartPaging();
                    return Unit.INSTANCE;
                },
                query -> Unit.INSTANCE);
        bind.seeAllHeader.seeAllFind.getRoot().setVisibility(View.GONE);
    }

    private void initMusicVideoCatalogueView() {
        GridLayoutManager layoutManager = new GridLayoutManager(requireContext(), 2);
        bind.seeAllList.setLayoutManager(layoutManager);
        bind.seeAllList.setHasFixedSize(true);

        musicVideoAdapter = new MusicVideoHorizontalAdapter(this);
        bind.seeAllList.setAdapter(musicVideoAdapter);

        bind.seeAllList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy <= 0 || isLoading) return;

                if (layoutManager.findLastVisibleItemPosition() >= musicVideoAdapter.getLoadedCount() - PREFETCH_DISTANCE) {
                    loadNextPage();
                }
            }
        });

        // A fresh adapter starts empty, so paging always restarts from the top
        // rather than trusting a total left over from a previous visit.
        musicVideoCatalogueViewModel.total = -1;
        loadNextPage();
    }

    /** Drops everything loaded and starts again under the new sort. */
    private void restartPaging() {
        if (bind == null) return;

        isLoading = false;
        musicVideoAdapter.clear();
        bind.seeAllList.scrollToPosition(0);
        loadNextPage();
    }

    private void loadNextPage() {
        int loaded = musicVideoAdapter.getLoadedCount();
        if (isLoading || !musicVideoCatalogueViewModel.hasMore(loaded)) return;

        isLoading = true;
        if (bind != null && loaded == 0) bind.seeAllProgress.setVisibility(View.VISIBLE);

        // Each page is a one-shot LiveData. The observer is removed as soon as it
        // fires, so a long scroll does not leave one behind per page.
        LiveData<PopinnVideoResult> source = musicVideoCatalogueViewModel.loadPage(loaded);
        source.observe(getViewLifecycleOwner(), new Observer<PopinnVideoResult>() {
            @Override
            public void onChanged(@Nullable PopinnVideoResult result) {
                source.removeObserver(this);
                onPageLoaded(result);
            }
        });
    }

    private void onPageLoaded(@Nullable PopinnVideoResult result) {
        isLoading = false;
        if (bind == null) return;

        bind.seeAllProgress.setVisibility(View.GONE);
        if (result == null) return;

        musicVideoCatalogueViewModel.total = result.getTotal();
        musicVideoAdapter.addItems(result.getVideos());
        bind.seeAllMessage.setText(R.string.see_all_empty);
        bind.seeAllMessage.setVisibility(musicVideoAdapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        SeeAll.INSTANCE.count(bind.seeAllHeader, getResources().getQuantityString(R.plurals.music_video_count, result.getTotal(), result.getTotal()));

        // An empty page while more was expected would otherwise loop forever.
        if (result.getVideos().isEmpty()) {
            musicVideoCatalogueViewModel.total = musicVideoAdapter.getLoadedCount();
        }
    }

    @Override
    public void onMusicVideoClick(Bundle bundle) {
        MusicVideoPlayerActivity.start(requireContext(), bundle.getParcelable(Constants.MUSIC_VIDEO_OBJECT));
    }
}
