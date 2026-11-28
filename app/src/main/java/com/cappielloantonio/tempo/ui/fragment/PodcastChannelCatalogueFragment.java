package com.cappielloantonio.tempo.ui.fragment;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.SearchView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.subsonic.models.PodcastChannel;
import java.util.List;
import java.util.ArrayList;
import com.cappielloantonio.tempo.databinding.FragmentPodcastChannelCatalogueBinding;
import com.cappielloantonio.tempo.helper.recyclerview.GridItemDecoration;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.adapter.PodcastChannelCatalogueAdapter;
import com.cappielloantonio.tempo.viewmodel.PodcastChannelCatalogueViewModel;

@OptIn(markerClass = UnstableApi.class)
public class PodcastChannelCatalogueFragment extends Fragment implements ClickCallback {
    private static final String TAG = "PodcastChannelCatalogue";

    private FragmentPodcastChannelCatalogueBinding bind;
    private MainActivity activity;
    private PodcastChannelCatalogueViewModel podcastChannelCatalogueViewModel;

    private PodcastChannelCatalogueAdapter podcastChannelCatalogueAdapter;
    private List<PodcastChannel> channels = new ArrayList<>();
    private String query = "";

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();

        bind = FragmentPodcastChannelCatalogueBinding.inflate(inflater, container, false);
        View view = bind.getRoot();
        podcastChannelCatalogueViewModel = new ViewModelProvider(requireActivity()).get(PodcastChannelCatalogueViewModel.class);

        initPodcastChannelCatalogueView();
        initAppBar();

        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }

    private void initAppBar() {
        ImmersivePage.INSTANCE.padBelowStatusBar(bind.getRoot());
        SeeAll.INSTANCE.bind(this, bind.podcastHeader, getString(R.string.podcast_channel_catalogue_title),
                java.util.Collections.emptyList(), 0,
                i -> kotlin.Unit.INSTANCE,
                q -> { query = q; showChannels(); return kotlin.Unit.INSTANCE; });
    }

    @SuppressLint("ClickableViewAccessibility")
    private void initPodcastChannelCatalogueView() {
        bind.podcastChannelCatalogueRecyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        bind.podcastChannelCatalogueRecyclerView.addItemDecoration(new com.cappielloantonio.tempo.ui.adapter.GridGap((int) (12 * getResources().getDisplayMetrics().density)));
        bind.podcastChannelCatalogueRecyclerView.setHasFixedSize(true);

        podcastChannelCatalogueAdapter = new PodcastChannelCatalogueAdapter(this);
        podcastChannelCatalogueAdapter.setStateRestorationPolicy(RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        bind.podcastChannelCatalogueRecyclerView.setAdapter(podcastChannelCatalogueAdapter);
        podcastChannelCatalogueViewModel.getPodcastChannels(getViewLifecycleOwner()).observe(getViewLifecycleOwner(), albums -> {
            if (albums != null) {
                channels = new ArrayList<>(albums);
                showChannels();
            }
        });

        bind.podcastChannelCatalogueRecyclerView.setOnTouchListener((v, event) -> {
            hideKeyboard(v);
            return false;
        });
    }

    /** The channels whose title matches the find text. */
    private void showChannels() {
        List<PodcastChannel> shown = new ArrayList<>();
        for (PodcastChannel channel : channels) {
            if (SeeAll.INSTANCE.matches(query, channel.getTitle())) shown.add(channel);
        }
        podcastChannelCatalogueAdapter.setItems(shown);
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm = (InputMethodManager) requireActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    @Override
    public void onPodcastChannelClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.podcastChannelPageFragment, bundle);
        hideKeyboard(requireView());
    }

    @Override
    public void onPodcastChannelLongClick(Bundle bundle) {
        // Navigation.findNavController(requireView()).navigate(R.id.albumBottomSheetDialog, bundle);
    }
}