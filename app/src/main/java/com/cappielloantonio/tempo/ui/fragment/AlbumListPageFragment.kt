package com.cappielloantonio.tempo.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentSeeAllBinding
import com.cappielloantonio.tempo.interfaces.ClickCallback
import com.cappielloantonio.tempo.repository.DownloadRepository
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.ui.adapter.AlbumCatalogueAdapter
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.viewmodel.AlbumListPageViewModel

/**
 * A See all grid of albums (New releases, Most played, Recently added, Starred, an artist's…),
 * in the Albums page's style: back link, big title and count, find, sort pills, two columns.
 */
class AlbumListPageFragment : Fragment(), ClickCallback {
    private var bind: FragmentSeeAllBinding? = null
    private val model: AlbumListPageViewModel by activityViewModels()
    private lateinit var albums: AlbumCatalogueAdapter
    private var all: List<AlbumID3>? = null
    private var sort = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentSeeAllBinding.inflate(inflater, container, false)
        bind = b
        val title = readArguments()
        albums = AlbumCatalogueAdapter(this, model.title != Constants.ALBUM_FROM_ARTIST)
        b.seeAllList.adapter = albums
        SeeAll.bind(this, b.seeAllHeader, title, SORTS.map { getString(it.first) }, sort,
            onSort = { sort = it; show() },
            onQuery = { albums.setQuery(it); showMessage() })
        SeeAll.bindLayout(b.seeAllHeader, "albums", defaultList = false) { list ->
            albums.setList(list)
            SeeAll.applyLayout(b.seeAllList, list, 2)
        }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        model.getAlbumList(viewLifecycleOwner).observe(viewLifecycleOwner) { list ->
            all = list
            show()
        }
        DownloadRepository().liveDownload.observe(viewLifecycleOwner) { downloads ->
            albums.setDownloaded(downloads.mapNotNull { it.albumId }.toSet())
        }
    }

    override fun onDestroyView() {
        bind = null
        super.onDestroyView()
    }

    private fun show() {
        val b = bind ?: return
        val list = all ?: return
        SeeAll.count(b.seeAllHeader, resources.getQuantityString(R.plurals.album_count, list.size, list.size))
        albums.setItems(list, SORTS[sort].second, 0L)
        showMessage()
    }

    private fun showMessage() {
        val b = bind ?: return
        val list = all ?: return
        b.seeAllMessage.isVisible = albums.itemCount == 0
        b.seeAllMessage.setText(if (list.isEmpty()) R.string.see_all_empty else R.string.album_no_match)
    }

    /** Which albums this page shows, from the arguments it was opened with; returns its title. */
    private fun readArguments(): String {
        val args = requireArguments()
        fun has(key: String) = args.getString(key) != null
        val (title, label) = when {
            has(Constants.ALBUM_RECENTLY_PLAYED) -> Constants.ALBUM_RECENTLY_PLAYED to getString(R.string.album_list_page_recently_played)
            has(Constants.ALBUM_MOST_PLAYED) -> Constants.ALBUM_MOST_PLAYED to getString(R.string.album_list_page_most_played)
            has(Constants.ALBUM_RECENTLY_ADDED) -> Constants.ALBUM_RECENTLY_ADDED to getString(R.string.album_list_page_recently_added)
            has(Constants.ALBUM_STARRED) -> Constants.ALBUM_STARRED to getString(R.string.album_list_page_starred)
            has(Constants.ALBUM_NEW_RELEASES) -> Constants.ALBUM_NEW_RELEASES to getString(R.string.album_list_page_new_releases)
            has(Constants.ALBUM_DOWNLOADED) -> Constants.ALBUM_DOWNLOADED to getString(R.string.album_list_page_downloaded)
            args.getParcelable<ArtistID3>(Constants.ARTIST_OBJECT) != null -> {
                model.artist = args.getParcelable(Constants.ARTIST_OBJECT)
                Constants.ALBUM_FROM_ARTIST to model.artist?.name.orEmpty()
            }
            args.getParcelableArrayList<AlbumID3>(Constants.ALBUMS_OBJECT) != null -> {
                model.albums = args.getParcelableArrayList(Constants.ALBUMS_OBJECT)
                val name = args.getString(Constants.ALBUM_LIST_TITLE, "")
                name to name
            }
            else -> "" to ""
        }
        model.title = title
        return label
    }

    override fun onAlbumClick(bundle: Bundle) = findNavController().navigate(R.id.albumPageFragment, bundle)

    override fun onAlbumLongClick(bundle: Bundle) = findNavController().navigate(R.id.albumBottomSheetDialog, bundle)

    companion object {
        /** The sort pills: the list's own order (newest, most played…) first. */
        val SORTS = listOf(
            R.string.menu_sort_default to null,
            R.string.liked_sort_title to Constants.ALBUM_ORDER_BY_NAME,
            R.string.liked_sort_artist to Constants.ALBUM_ORDER_BY_ARTIST,
            R.string.menu_sort_year to Constants.ALBUM_ORDER_BY_YEAR,
        )
    }
}
