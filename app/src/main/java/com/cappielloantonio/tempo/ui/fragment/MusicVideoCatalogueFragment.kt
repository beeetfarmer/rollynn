package com.cappielloantonio.tempo.ui.fragment

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentSeeAllBinding
import com.cappielloantonio.tempo.interfaces.ClickCallback
import com.cappielloantonio.tempo.popinn.PopinnClient
import com.cappielloantonio.tempo.popinn.PopinnVideoResult
import com.cappielloantonio.tempo.ui.activity.MusicVideoPlayerActivity
import com.cappielloantonio.tempo.ui.adapter.MusicVideoHorizontalAdapter
import com.cappielloantonio.tempo.ui.menu.ArtistPickerSheet
import com.google.android.material.chip.Chip
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.MusicVideoCatalogueViewModel

/**
 * The whole music video library, with a title search and an artist filter picked from a
 * searchable sheet (see [ArtistPickerSheet]).
 *
 * Built for a catalogue far larger than fits in memory: rows arrive a page at a time as you
 * scroll, never more than one request is in flight, and the list grows by range insert. The
 * server sorts, searches and filters, so changing any of them restarts paging; a page that
 * arrives after a restart belongs to the old list and is dropped.
 */
@OptIn(UnstableApi::class)
class MusicVideoCatalogueFragment : Fragment(), ClickCallback {
    private var bind: FragmentSeeAllBinding? = null
    private val model: MusicVideoCatalogueViewModel by activityViewModels()
    private lateinit var videos: MusicVideoHorizontalAdapter
    private var loading = false

    /** Bumped on every restart, so a late page from before it can be told apart. */
    private var generation = 0
    private val handler = Handler(Looper.getMainLooper())
    private val search = Runnable { restartPaging() }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentSeeAllBinding.inflate(inflater, container, false)
        bind = b
        videos = MusicVideoHorizontalAdapter(this)
        b.seeAllList.adapter = videos
        val sorts = listOf(Preferences.MUSIC_VIDEO_SORT_DATE_ADDED, Preferences.MUSIC_VIDEO_SORT_ALPHABETICAL)
        SeeAll.bind(this, b.seeAllHeader, getString(R.string.music_video_catalogue_title),
            listOf(getString(R.string.music_video_catalogue_sort_date_added), getString(R.string.music_video_catalogue_sort_alphabetical)),
            sorts.indexOf(model.sort).coerceAtLeast(0),
            onSort = { if (model.setSort(sorts[it])) restartPaging() },
            onQuery = { text ->
                if (text.trim() != model.query) {
                    model.query = text.trim()
                    // Wait for a pause in typing rather than asking the server on every key.
                    handler.removeCallbacks(search)
                    handler.postDelayed(search, SEARCH_DELAY_MS)
                }
            })
        b.seeAllHeader.seeAllFind.libraryFind.setText(model.query)
        SeeAll.bindLayout(b.seeAllHeader, "videos", defaultList = false) { list ->
            videos.setList(list)
            SeeAll.applyLayout(b.seeAllList, list, 2)
        }
        b.seeAllList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loading) return
                // A grid is a LinearLayoutManager too.
                val last = (rv.layoutManager as? LinearLayoutManager ?: return).findLastVisibleItemPosition()
                if (last >= videos.loadedCount - PREFETCH_DISTANCE) loadNextPage()
            }
        })
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        childFragmentManager.setFragmentResultListener(ArtistPickerSheet.REQUEST, viewLifecycleOwner) { _, result ->
            setArtist(result.getString(ArtistPickerSheet.ARTIST_ID), result.getString(ArtistPickerSheet.ARTIST_NAME))
        }
        showArtistPill()
        // A fresh adapter starts empty, so paging restarts from the top rather than trusting a
        // total left over from a previous visit.
        model.total = -1
        loadNextPage()
    }

    override fun onDestroyView() {
        handler.removeCallbacks(search)
        bind = null
        super.onDestroyView()
    }

    /**
     * One pill for the artist filter: "Artist ▾" opens the picker; once one is picked it reads
     * "Name ✕", and ✕ goes back to every artist. Only shown with a video server.
     */
    private fun showArtistPill() {
        val b = bind ?: return
        val group = b.seeAllHeader.seeAllFilters
        group.removeAllViews()
        b.seeAllHeader.seeAllFilterRow.isVisible = PopinnClient.getApi() != null
        val picked = model.artistId != null
        val chip = layoutInflater.inflate(R.layout.item_sort_pill, group, false) as Chip
        chip.id = R.id.music_video_artist_pill
        chip.text = if (picked) model.artistName.orEmpty() else getString(R.string.music_video_artist_pill)
        chip.isChecked = picked
        chip.isCloseIconVisible = true
        chip.setCloseIconResource(if (picked) R.drawable.ic_close else R.drawable.ic_home_chevron_down)
        chip.closeIconContentDescription = getString(if (picked) R.string.music_video_clear_artist else R.string.music_video_pick_artist)
        chip.setOnClickListener {
            chip.isChecked = picked
            ArtistPickerSheet.show(this, model.artistId)
        }
        chip.setOnCloseIconClickListener { if (picked) setArtist(null, null) else ArtistPickerSheet.show(this, null) }
        group.addView(chip)
    }

    private fun setArtist(id: String?, name: String?) {
        if (id == model.artistId) return
        model.artistId = id
        model.artistName = name
        showArtistPill()
        restartPaging()
    }

    /** Drops everything loaded and starts again under the new sort, search or artist. */
    private fun restartPaging() {
        val b = bind ?: return
        generation++
        loading = false
        model.total = -1
        videos.clear()
        b.seeAllList.scrollToPosition(0)
        loadNextPage()
    }

    private fun loadNextPage() {
        val loaded = videos.loadedCount
        if (loading || !model.hasMore(loaded)) return
        loading = true
        bind?.seeAllProgress?.isVisible = loaded == 0
        val asked = generation
        // Each page is a one-shot LiveData; the observer goes as soon as it fires.
        val source = model.loadPage(loaded)
        source.observe(viewLifecycleOwner, object : androidx.lifecycle.Observer<PopinnVideoResult?> {
            override fun onChanged(value: PopinnVideoResult?) {
                source.removeObserver(this)
                if (asked == generation) onPageLoaded(value)
            }
        })
    }

    private fun onPageLoaded(result: PopinnVideoResult?) {
        loading = false
        val b = bind ?: return
        b.seeAllProgress.isVisible = false
        if (result == null) return
        model.total = result.total
        videos.addItems(result.videos)
        SeeAll.count(b.seeAllHeader, resources.getQuantityString(R.plurals.music_video_count, result.total, result.total))
        val searching = model.query.isNotEmpty() || model.artistId != null
        b.seeAllMessage.setText(if (searching) R.string.music_video_no_match else R.string.see_all_empty)
        b.seeAllMessage.isVisible = videos.itemCount == 0
        // An empty page while more was expected would otherwise loop forever.
        if (result.videos.isEmpty()) model.total = videos.loadedCount
    }

    override fun onMusicVideoClick(bundle: Bundle) {
        MusicVideoPlayerActivity.start(requireContext(), bundle.getParcelable(Constants.MUSIC_VIDEO_OBJECT))
    }

    companion object {
        /** Start the next page this many rows before the end. */
        private const val PREFETCH_DISTANCE = 15
        const val SEARCH_DELAY_MS = 350L
    }
}
