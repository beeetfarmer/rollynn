package com.cappielloantonio.tempo.ui.adapter

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.helper.recyclerview.CustomLinearSnapHelper
import com.cappielloantonio.tempo.popinn.PopinnVideo
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.util.MusicVideoUtil
import com.cappielloantonio.tempo.util.SearchFilter
import com.cappielloantonio.tempo.util.SearchItem
import com.cappielloantonio.tempo.util.SearchSections
import com.cappielloantonio.tempo.util.TopResult
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel

/** The search results: Top Results with its sections, or one filtered list. */
class SearchResultsAdapter(private val listener: Listener) : ListAdapter<SearchItem, RecyclerView.ViewHolder>(DIFF) {

    interface Listener {
        fun onSeeAll(filter: SearchFilter)
        fun onTopOpen(result: TopResult)
        fun onTopPlay(result: TopResult)
        /** Plays the results' songs from [index]. */
        fun onSong(index: Int)
        fun onSongMore(song: Child, index: Int)
        /** A long-press on a song: the quick menu. */
        fun onSongLongPress(song: Child, index: Int) = onSongMore(song, index)
        fun onArtist(artist: ArtistID3)
        fun onArtistMore(artist: ArtistID3)
        fun onAlbum(album: AlbumID3)
        fun onAlbumMore(album: AlbumID3)
        fun onVideo(video: PopinnVideo)
    }

    /** Albums and videos sit two to a row in their own views; everything else spans the list. */
    fun spanSize(position: Int) = when (getItem(position)) {
        is SearchItem.AlbumTile, is SearchItem.VideoTile -> 1
        else -> SPANS
    }

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is SearchItem.Header -> R.layout.item_search_header
        is SearchItem.Top -> R.layout.item_search_top_result
        is SearchItem.Song -> R.layout.item_search_song
        is SearchItem.Artists, is SearchItem.Albums, is SearchItem.Videos -> R.layout.item_search_carousel
        is SearchItem.ArtistRow -> R.layout.item_search_artist_row
        is SearchItem.AlbumTile -> R.layout.item_search_album_tile
        is SearchItem.VideoTile -> R.layout.item_search_video_tile
        SearchItem.Skeleton -> R.layout.item_search_skeleton
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(viewType, parent, false)
        return when (viewType) {
            R.layout.item_search_header -> HeaderHolder(view)
            R.layout.item_search_top_result -> TopHolder(view)
            R.layout.item_search_song -> SongHolder(view)
            R.layout.item_search_carousel -> CarouselHolder(view as RecyclerView)
            R.layout.item_search_skeleton -> SkeletonHolder(view)
            else -> CardHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is SearchItem.Header -> (holder as HeaderHolder).bind(item, position == 0)
            is SearchItem.Top -> (holder as TopHolder).bind(item.result)
            is SearchItem.Song -> (holder as SongHolder).bind(item)
            is SearchItem.Artists -> (holder as CarouselHolder).bind(R.layout.item_search_artist_card, item.artists, ::bindArtistCard)
            is SearchItem.Albums -> (holder as CarouselHolder).bind(R.layout.item_search_album_card, item.albums, ::bindAlbumCard)
            is SearchItem.Videos -> (holder as CarouselHolder).bind(R.layout.item_search_video_card, item.videos, ::bindVideoCard)
            is SearchItem.ArtistRow -> bindArtistCard(holder.itemView, item.artist)
            is SearchItem.AlbumTile -> {
                bindAlbumCard(holder.itemView, item.album)
                inColumn(holder.itemView, position)
            }
            is SearchItem.VideoTile -> {
                bindVideoCard(holder.itemView, item.video)
                inColumn(holder.itemView, position)
            }
            SearchItem.Skeleton -> (holder as SkeletonHolder).pulse()
        }
    }

    /** Two columns 16dp apart inside 20dp margins; tiles only appear in their own view, from the top. */
    private fun inColumn(view: View, position: Int) {
        val first = position % 2 == 0
        view.setPaddingRelative(dp(view, if (first) 20 else 8), view.paddingTop, dp(view, if (first) 8 else 20), view.paddingBottom)
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is SkeletonHolder) holder.stop()
    }

    private inner class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.search_header_title)
        private val seeAll: TextView = view.findViewById(R.id.search_header_see_all)

        fun bind(item: SearchItem.Header, first: Boolean) {
            title.setText(item.title)
            itemView.setPadding(itemView.paddingLeft, dp(itemView, if (first) 4 else 24), itemView.paddingRight, itemView.paddingBottom)
            seeAll.visibility = if (item.seeAll != null) View.VISIBLE else View.INVISIBLE
            seeAll.setOnClickListener { item.seeAll?.let(listener::onSeeAll) }
        }
    }

    private inner class TopHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val card: View = view.findViewById(R.id.search_top_card)
        private val art: ShapeableImageView = view.findViewById(R.id.search_top_art)
        private val title: TextView = view.findViewById(R.id.search_top_title)
        private val subtitle: TextView = view.findViewById(R.id.search_top_subtitle)
        private val play: ImageView = view.findViewById(R.id.search_top_play)

        fun bind(result: TopResult) {
            val ctx = itemView.context
            val (name, kind, detail) = when (result) {
                is TopResult.Artist -> Triple(result.artist.name, R.string.search_kind_artist, albumCount(itemView, result.artist.albumCount))
                is TopResult.Album -> Triple(result.album.name, R.string.search_kind_album, result.album.artist)
                is TopResult.Song -> Triple(result.song.title, R.string.search_kind_song, result.song.artist)
                is TopResult.Video -> Triple(result.video.title, R.string.search_kind_video, result.video.artistName)
            }
            title.text = name
            subtitle.text = SearchSections.joined(ctx.getString(kind), detail)
            // Circle for an artist, a rounded square for covers, 16:9 for a video.
            val size = dp(itemView, 112)
            art.layoutParams = art.layoutParams.apply {
                width = if (result is TopResult.Video) dp(itemView, 160) else size
                height = if (result is TopResult.Video) dp(itemView, 90) else size
            }
            art.shapeAppearanceModel = if (result is TopResult.Artist) {
                ShapeAppearanceModel.builder().setAllCornerSizes(com.google.android.material.shape.RelativeCornerSize(0.5f)).build()
            } else {
                ShapeAppearanceModel.builder().setAllCornerSizes(dp(itemView, 12).toFloat()).build()
            }
            when (result) {
                is TopResult.Artist -> load(art, result.artist.coverArtId, CustomGlideRequest.ResourceType.Artist)
                is TopResult.Album -> load(art, result.album.coverArtId, CustomGlideRequest.ResourceType.Album)
                is TopResult.Song -> load(art, result.song.coverArtId, CustomGlideRequest.ResourceType.Song)
                is TopResult.Video -> MusicVideoUtil.loadThumbnail(art, result.video)
            }
            card.contentDescription = subtitle.text.let { "$name, $it" }
            play.contentDescription = ctx.getString(R.string.search_play_content_description, name)
            card.setOnClickListener { listener.onTopOpen(result) }
            play.setOnClickListener { listener.onTopPlay(result) }
        }
    }

    private inner class SongHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val art: ImageView = view.findViewById(R.id.search_song_art)
        private val title: TextView = view.findViewById(R.id.search_song_title)
        private val explicit: View = view.findViewById(R.id.search_song_explicit)
        private val subtitle: TextView = view.findViewById(R.id.search_song_subtitle)
        private val more: View = view.findViewById(R.id.search_song_more)

        fun bind(item: SearchItem.Song) {
            val ctx = itemView.context
            val song = item.song
            title.text = song.title
            explicit.visibility = if (song.isExplicit) View.VISIBLE else View.GONE
            subtitle.text = if (item.withAlbum) SearchSections.joined(song.artist, song.album)
            else SearchSections.joined(ctx.getString(R.string.search_kind_song), song.artist)
            load(art, song.coverArtId, CustomGlideRequest.ResourceType.Song)
            itemView.contentDescription = listOfNotNull(song.title, ctx.getString(R.string.search_kind_song).lowercase(), song.artist,
                ctx.getString(R.string.search_explicit).lowercase().takeIf { song.isExplicit }).joinToString(", ")
            more.contentDescription = ctx.getString(R.string.search_more_content_description, song.title)
            itemView.setOnClickListener { listener.onSong(item.index) }
            itemView.setOnLongClickListener { listener.onSongLongPress(song, item.index); true }
            more.setOnClickListener { listener.onSongMore(song, item.index) }
        }
    }

    private class CarouselHolder(val list: RecyclerView) : RecyclerView.ViewHolder(list) {
        init {
            list.layoutManager = LinearLayoutManager(list.context, LinearLayoutManager.HORIZONTAL, false)
            CustomLinearSnapHelper().attachToRecyclerView(list)
        }

        fun <T> bind(layout: Int, items: List<T>, bind: (View, T) -> Unit) {
            val gap = dp(list, if (layout == R.layout.item_search_artist_card) 16 else 14)
            if (list.itemDecorationCount == 0) list.addItemDecoration(GapDecoration())
            (list.getItemDecorationAt(0) as GapDecoration).gap = gap
            list.adapter = CardAdapter(layout, items, bind)
        }
    }

    private class CardAdapter<T>(val layout: Int, val items: List<T>, val bind: (View, T) -> Unit) : RecyclerView.Adapter<CardHolder>() {
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            CardHolder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
        override fun onBindViewHolder(holder: CardHolder, position: Int) = bind(holder.itemView, items[position])
    }

    private class CardHolder(view: View) : RecyclerView.ViewHolder(view)

    private class GapDecoration : RecyclerView.ItemDecoration() {
        var gap = 0
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val last = parent.getChildAdapterPosition(view) == (parent.adapter?.itemCount ?: 0) - 1
            outRect.set(0, 0, if (last) 0 else gap, 0)
        }
    }

    private class SkeletonHolder(view: View) : RecyclerView.ViewHolder(view) {
        private var animator: ObjectAnimator? = null

        fun pulse() {
            if (animator != null) return
            animator = ObjectAnimator.ofFloat(itemView, View.ALPHA, 0.5f, 1f).apply {
                duration = 700
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                start()
            }
        }

        fun stop() {
            animator?.cancel()
            animator = null
            itemView.alpha = 1f
        }
    }

    private fun bindArtistCard(view: View, artist: ArtistID3) {
        view.findViewById<TextView>(R.id.search_card_title).text = artist.name
        view.findViewById<TextView?>(R.id.search_card_subtitle)?.text =
            SearchSections.joined(view.context.getString(R.string.search_kind_artist), albumCount(view, artist.albumCount))
        load(view.findViewById(R.id.search_card_art), artist.coverArtId, CustomGlideRequest.ResourceType.Artist)
        view.contentDescription = SearchSections.joined(artist.name, view.context.getString(R.string.search_kind_artist).lowercase())
        view.setOnClickListener { listener.onArtist(artist) }
        view.setOnLongClickListener { listener.onArtistMore(artist); true }
    }

    private fun bindAlbumCard(view: View, album: AlbumID3) {
        view.findViewById<TextView>(R.id.search_card_title).text = album.name
        view.findViewById<TextView>(R.id.search_card_subtitle).text =
            SearchSections.joined(album.artist, album.year.takeIf { it > 0 }?.toString())
        load(view.findViewById(R.id.search_card_art), album.coverArtId, CustomGlideRequest.ResourceType.Album)
        view.contentDescription = SearchSections.joined(album.name, view.context.getString(R.string.search_kind_album).lowercase(), album.artist)
        view.setOnClickListener { listener.onAlbum(album) }
        view.setOnLongClickListener { listener.onAlbumMore(album); true }
    }

    private fun bindVideoCard(view: View, video: PopinnVideo) {
        view.findViewById<TextView>(R.id.search_card_title).text = video.title
        val subtitle = view.findViewById<TextView>(R.id.search_card_subtitle)
        MusicVideoUtil.bindSubtitle(subtitle, video, true)
        val duration = view.findViewById<TextView>(R.id.search_card_duration)
        val time = MusicVideoUtil.formatDuration(video)
        duration.text = time
        duration.visibility = if (time != null) View.VISIBLE else View.GONE
        MusicVideoUtil.loadThumbnail(view.findViewById(R.id.search_card_art), video)
        view.contentDescription = view.context.getString(R.string.search_play_content_description, video.title)
        view.setOnClickListener { listener.onVideo(video) }
    }

    companion object {
        const val SPANS = 2

        private fun dp(view: View, value: Int) = (value * view.resources.displayMetrics.density).toInt()

        private fun albumCount(view: View, count: Int): String? =
            if (count > 0) view.resources.getQuantityString(R.plurals.search_album_count, count, count) else null

        private fun load(view: ImageView, coverArtId: String?, type: CustomGlideRequest.ResourceType) {
            CustomGlideRequest.Builder.from(view.context, coverArtId, type).build().into(view)
        }

        /** What a row shows, by ids, as the server's objects don't compare by value. */
        private fun key(item: SearchItem): String = when (item) {
            is SearchItem.Header -> "header:${item.title}:${item.seeAll}"
            SearchItem.Skeleton -> "skeleton"
            is SearchItem.Top -> when (val r = item.result) {
                is TopResult.Artist -> "artist:${r.artist.id}"
                is TopResult.Album -> "album:${r.album.id}"
                is TopResult.Song -> "song:${r.song.id}:${r.index}"
                is TopResult.Video -> "video:${r.video.id}"
            }
            is SearchItem.Song -> "song:${item.song.id}:${item.index}:${item.withAlbum}"
            is SearchItem.Artists -> item.artists.joinToString { it.id.orEmpty() }
            is SearchItem.Albums -> item.albums.joinToString { it.id.orEmpty() }
            is SearchItem.Videos -> item.videos.joinToString { it.id.orEmpty() }
            is SearchItem.ArtistRow -> item.artist.id.orEmpty()
            is SearchItem.AlbumTile -> item.album.id.orEmpty()
            is SearchItem.VideoTile -> item.video.id.orEmpty()
        }

        private val DIFF = object : DiffUtil.ItemCallback<SearchItem>() {
            // A song row or a tile is the same row while it shows the same item; sections by kind.
            override fun areItemsTheSame(old: SearchItem, new: SearchItem): Boolean = when (old) {
                is SearchItem.Song -> new is SearchItem.Song && old.song.id == new.song.id
                is SearchItem.ArtistRow, is SearchItem.AlbumTile, is SearchItem.VideoTile, is SearchItem.Header ->
                    old.javaClass == new.javaClass && key(old) == key(new)
                else -> old.javaClass == new.javaClass
            }

            override fun areContentsTheSame(old: SearchItem, new: SearchItem) = key(old) == key(new)
        }
    }
}
