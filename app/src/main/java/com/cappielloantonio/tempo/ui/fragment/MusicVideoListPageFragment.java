package com.cappielloantonio.tempo.ui.fragment;

import android.os.Bundle;
import java.util.Collections;
import kotlin.Unit;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.FragmentSeeAllBinding;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.popinn.PopinnVideoResult;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.activity.MusicVideoPlayerActivity;
import com.cappielloantonio.tempo.ui.adapter.MusicVideoHorizontalAdapter;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.viewmodel.MusicVideoListPageViewModel;

/** Every music video a Popinn artist has, newest first, paged as you scroll. */
@OptIn(markerClass = UnstableApi.class)
public class MusicVideoListPageFragment extends Fragment implements ClickCallback {
    /** Start the next page this many rows before the end. */
    private static final int PREFETCH_DISTANCE = 10;

    private FragmentSeeAllBinding bind;

    private MainActivity activity;
    private MusicVideoListPageViewModel musicVideoListPageViewModel;
    private MusicVideoHorizontalAdapter musicVideoAdapter;

    private boolean isLoading;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();

        bind = FragmentSeeAllBinding.inflate(inflater, container, false);
        View view = bind.getRoot();
        musicVideoListPageViewModel = new ViewModelProvider(requireActivity()).get(MusicVideoListPageViewModel.class);

        init();
        initMusicVideoListView();
        initAppBar();

        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }

    private void init() {
        String artistId = requireArguments().getString(Constants.MUSIC_VIDEO_ARTIST_ID);
        String artistName = requireArguments().getString(Constants.MUSIC_VIDEO_ARTIST_NAME);

        // A different artist than last time means the paging state must not carry over.
        if (artistId != null && !artistId.equals(musicVideoListPageViewModel.artistId)) {
            musicVideoListPageViewModel.total = -1;
        }

        musicVideoListPageViewModel.artistId = artistId;
        musicVideoListPageViewModel.artistName = artistName;

    }

    /** The shared See all header: back link, the artist's name and the count; newest first, so no pills or find. */
    private void initAppBar() {
        String artistName = musicVideoListPageViewModel.artistName;
        SeeAll.INSTANCE.bind(this, bind.seeAllHeader, artistName != null ? artistName : getString(R.string.music_video_list_page_title),
                Collections.emptyList(), 0, index -> Unit.INSTANCE, query -> Unit.INSTANCE);
        bind.seeAllHeader.seeAllFind.getRoot().setVisibility(View.GONE);
        SeeAll.INSTANCE.bindLayout(bind.seeAllHeader, "videos", false, list -> {
            musicVideoAdapter.setList(list);
            SeeAll.applyLayout(bind.seeAllList, list, 2);
            return Unit.INSTANCE;
        });
    }

    private void initMusicVideoListView() {

        musicVideoAdapter = new MusicVideoHorizontalAdapter(this);
        bind.seeAllList.setAdapter(musicVideoAdapter);

        bind.seeAllList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy <= 0 || isLoading) return;

                // A grid is a LinearLayoutManager too.
                int lastVisible = ((LinearLayoutManager) recyclerView.getLayoutManager()).findLastVisibleItemPosition();
                if (lastVisible >= musicVideoAdapter.getLoadedCount() - PREFETCH_DISTANCE) {
                    loadNextPage();
                }
            }
        });

        loadNextPage();
    }

    private void loadNextPage() {
        int loaded = musicVideoAdapter.getLoadedCount();
        if (isLoading || !musicVideoListPageViewModel.hasMore(loaded)) return;

        isLoading = true;
        if (bind != null && loaded == 0) bind.seeAllProgress.setVisibility(View.VISIBLE);

        // Each page is a one-shot LiveData. The observer is removed as soon as it
        // fires, so a long scroll does not leave one behind per page.
        LiveData<PopinnVideoResult> source = musicVideoListPageViewModel.loadPage(loaded);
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

        musicVideoListPageViewModel.total = result.getTotal();
        musicVideoAdapter.addItems(result.getVideos());
        bind.seeAllMessage.setText(R.string.see_all_empty);
        bind.seeAllMessage.setVisibility(musicVideoAdapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        SeeAll.INSTANCE.count(bind.seeAllHeader, getResources().getQuantityString(R.plurals.music_video_count, result.getTotal(), result.getTotal()));

        // An empty page while more was expected would otherwise loop forever.
        if (result.getVideos().isEmpty()) {
            musicVideoListPageViewModel.total = musicVideoAdapter.getLoadedCount();
        }
    }

    @Override
    public void onMusicVideoClick(Bundle bundle) {
        MusicVideoPlayerActivity.start(requireContext(), bundle.getParcelable(Constants.MUSIC_VIDEO_OBJECT));
    }
}
