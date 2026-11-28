package com.cappielloantonio.tempo.ui.home

import android.content.Intent
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModelProvider
import androidx.media3.session.MediaBrowser
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.mix.MixKind
import com.cappielloantonio.tempo.mix.MixStore
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.model.PlayCount
import com.cappielloantonio.tempo.popinn.PopinnVideo
import com.cappielloantonio.tempo.repository.ArtistRepository
import com.cappielloantonio.tempo.repository.FavoriteRepository
import com.cappielloantonio.tempo.repository.QueueRepository
import com.cappielloantonio.tempo.repository.RadioRepository
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.subsonic.api.navidrome.NavidromeClient
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStation
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.subsonic.models.Share
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.activity.MusicVideoPlayerActivity
import com.cappielloantonio.tempo.ui.fragment.PlaylistActions
import com.cappielloantonio.tempo.ui.menu.TopToast
import com.cappielloantonio.tempo.ui.menu.TrackMenus
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.MusicUtil
import com.cappielloantonio.tempo.util.MusicVideoUtil
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.HomeViewModel
import com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.Calendar

/**
 * Builds Home's sections (Design/HOME_SPEC.md §4) into [container] in the order of
 * [HomeLayout.shown], and keeps them in that order as it changes, without a restart.
 * Each section hides itself while it has nothing to show.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class HomeSections(
    private val fragment: Fragment,
    private val container: LinearLayout,
    private val browser: () -> ListenableFuture<MediaBrowser>?,
) {
    /** Each background section's last result, by section and server; see [background]. */
    internal object Kept {
        val results = java.util.concurrent.ConcurrentHashMap<String, Any>()
    }

    private companion object {
        /** Cover sizes in dp: carousel albums, songs, playlists and artist circles; song rows. */
        const val CELL = 156
        const val ARTIST = CELL
        const val SONG = 52
        const val HISTORY_SONGS = 20
        /** How many of the most played artists Discovery draws similar artists from. */
        const val DISCOVERY_SEEDS = 5
        /** Sections built before the first frame; the rest come one per frame after. */
        const val FIRST_FRAME = 2
        const val TIMELINE = 136
    }

    private val context = fragment.requireContext()
    private val ui = HomeUi(context)
    private val owner get() = fragment.viewLifecycleOwner
    private val vm = ViewModelProvider(fragment.requireActivity())[HomeViewModel::class.java]
    private val main = Handler(Looper.getMainLooper())
    private val built = LinkedHashMap<HomeSection, Section>()
    private val dao get() = AppDatabase.getInstance().playLogDao()
    private val server get() = Preferences.getServerId()

    /** A section's outer view, header and body; [reload] refetches what changes as you listen. */
    private inner class Section(val kind: HomeSection) {
        val root = ui.vertical().apply { visibility = View.GONE; tag = kind.id }
        val header = ui.horizontal().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(12))
            ViewCompat.setAccessibilityHeading(this, true)
        }
        val title = ui.text(22f, R.font.inter_extra_bold, lines = 2, spacing = -0.02f).apply { setText(kind.title) }
        var reload: () -> Unit = {}

        init {
            header.addView(title, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            root.addView(header)
            root.setPadding(0, 0, 0, ui.dp(34))
        }

        fun seeAll(action: () -> Unit) {
            header.addView(ui.text(15f, R.font.inter_semi_bold, ui.accent).apply {
                setText(R.string.home_see_all)
                setPadding(ui.dp(8), ui.dp(6), 0, ui.dp(6))
                contentDescription = context.getString(R.string.home_pair, context.getString(R.string.home_see_all), context.getString(kind.title))
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
            })
        }

        fun show(visible: Boolean) { root.isVisible = visible }

        fun body(view: View, lp: LinearLayout.LayoutParams = ui.lp()) = root.addView(view, lp)
    }

    /** Shows Discovery's next artist; for tests. */
    internal var discoveryNext: (() -> Unit)? = null

    private var order: List<HomeSection> = emptyList()
    private var building = false

    /**
     * Puts the sections in [order], building any new ones and dropping the hidden. Only the
     * first [FIRST_FRAME] are built at once; the rest follow one per frame, so opening Home
     * from the dock shows straight away instead of waiting for every section to be made.
     */
    fun render(order: List<HomeSection>) {
        this.order = order
        order.filter { it !in built }.take(FIRST_FRAME).forEach { built[it] = build(it) }
        place()
        if (!building && order.any { it !in built }) {
            building = true
            container.post(::buildNext)
        }
    }

    private fun buildNext() {
        if (fragment.view == null) { building = false; return }
        val next = order.firstOrNull { it !in built }
        if (next == null) { building = false; return }
        built[next] = build(next)
        place()
        container.postOnAnimation(::buildNext)
    }

    /** Lays the built sections out in [order]. */
    private fun place() {
        val views = order.mapNotNull { built[it]?.root }
        views.forEachIndexed { i, view ->
            if (container.getChildAt(i) !== view) {
                (view.parent as? ViewGroup)?.removeView(view)
                container.addView(view, i)
            }
        }
        while (container.childCount > views.size) container.removeViewAt(views.size)
    }

    /** Refetches the sections that change as you listen (Last played, History, the play log ones). */
    fun refresh() = built.values.forEach { it.reload() }

    fun sectionView(kind: HomeSection): View? = built[kind]?.root

    private fun build(kind: HomeSection): Section = Section(kind).also { s ->
        when (kind) {
            HomeSection.LAST_PLAYED -> lastPlayed(s)
            HomeSection.HISTORY -> history(s)
            HomeSection.MADE_FOR_YOU -> madeForYou(s)
            HomeSection.NEW_RELEASES -> newReleases(s)
            HomeSection.DISCOVERY -> discovery(s)
            HomeSection.FLASHBACK -> flashback(s)
            HomeSection.TOP_ARTISTS -> topArtists(s)
            HomeSection.TOP_SONGS -> topSongs(s)
            HomeSection.STARRED_TRACKS -> starredTracks(s)
            HomeSection.RECENT_ARTISTS -> artists(s, vm.getRecentlyPlayedArtists(owner), starred = false)
            HomeSection.STARRED_ARTISTS -> artists(s, vm.getStarredArtists(owner), starred = true)
            HomeSection.RECENTLY_ADDED -> albumGrid(s, vm.getMostRecentlyAddedAlbums(owner), starred = false)
            HomeSection.STARRED_ALBUMS -> albumGrid(s, vm.getStarredAlbums(owner), starred = true)
            HomeSection.PLAYLISTS -> playlists(s)
            HomeSection.MOST_PLAYED -> mostPlayed(s)
            HomeSection.RECENT_VIDEOS -> videos(s)
            HomeSection.BEST_OF -> bestOf(s)
            HomeSection.RADIO -> radio(s)
            HomeSection.YOUR_TOP_SONGS -> yourTopSongs(s)
            HomeSection.SHARES -> shares(s)
        }
    }

    // Shared actions

    private fun <T> observe(data: LiveData<T>, block: (T?) -> Unit) = data.observe(owner) { if (fragment.view != null) block(it) }

    /** Runs [work] off the main thread and hands the result to [done] if Home is still there. */
    /**
     * Runs [work] off the main thread for section [s], then [done] with the result. The last
     * result is kept for the session and drawn straight away the next time Home is built, so
     * coming back to Home shows the section at once (and at its height, so the scroll position
     * holds) while it refreshes; [done] runs again only if the result changed.
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> background(s: Section, work: () -> T, done: (T) -> Unit) {
        val key = "${s.kind.id}@$server"
        val kept = Kept.results[key] as T?
        if (kept != null) done(kept)
        Thread {
            val result = runCatching(work).getOrNull()
            main.post {
                if (fragment.view == null || result == null || result == kept) return@post
                Kept.results[key] = result
                done(result)
            }
        }.start()
    }

    private fun play(songs: List<Child>, index: Int = 0) {
        if (songs.isEmpty()) return
        MediaManager.startQueue(browser(), ArrayList(songs), index)
        (fragment.activity as? MainActivity)?.setBottomSheetInPeek(true)
    }

    private fun playWhenReady(data: LiveData<List<Child>>, name: String) {
        TopToast.show(fragment.requireActivity(), context.getString(R.string.home_starting_mix, name))
        var started = false
        observe(data) { songs ->
            val list = songs?.toMutableList() ?: return@observe
            MusicUtil.ratingFilter(list)
            if (!started && list.isNotEmpty()) { started = true; play(list) }
        }
    }

    private fun navigate(id: Int, args: Bundle? = null) = runCatching { fragment.findNavController().navigate(id, args) }

    private fun openAlbum(album: AlbumID3) = navigate(R.id.albumPageFragment, bundleOf(Constants.ALBUM_OBJECT to album))
    private fun openArtist(artist: ArtistID3) = navigate(R.id.artistPageFragment, bundleOf(Constants.ARTIST_OBJECT to artist))
    private fun albumOf(id: String?, name: String?, artist: String?, artistId: String?, cover: String?) =
        AlbumID3(id = id, name = name, artist = artist, artistId = artistId, coverArtId = cover)

    private fun trackMenu(songs: List<Child>, index: Int) =
        TrackMenus.open(fragment, bundleOf(Constants.TRACK_OBJECT to songs[index], Constants.TRACKS_OBJECT to ArrayList(songs), Constants.ITEM_POSITION to index))

    private fun plays(n: Number) = context.resources.getQuantityString(R.plurals.home_plays, n.toInt(), n.toInt())

    private fun clickable(view: View, label: CharSequence?, long: (() -> Unit)? = null, action: () -> Unit) = with(ui) {
        view.tappable(label) { action() }
        if (long != null) view.setOnLongClickListener { long(); true }
    }

    private fun titleAndSub(title: String?, sub: String?, titleSp: Float = 14f, subSp: Float = 13f, width: Int = ViewGroup.LayoutParams.MATCH_PARENT) =
        ui.vertical().apply {
            addView(ui.text(titleSp, R.font.inter_semi_bold).apply { text = title }, ui.lp(width).apply { topMargin = ui.dp(6) })
            if (sub != null) addView(ui.text(subSp, R.font.inter_medium, ui.subtle).apply { text = sub }, ui.lp(width).apply { topMargin = ui.dp(3) })
        }

    // §4.1 Last played

    private fun lastPlayed(s: Section) {
        val column = ui.vertical().apply { setPadding(ui.dp(20), 0, ui.dp(20), 0) }
        val card = FrameLayout(context).apply {
            background = ui.rounded(ui.card, 22)
            clipToOutline = true
            visibility = View.GONE
        }
        val glow = View(context).apply {
            background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = ui.dp(130).toFloat()
                colors = intArrayOf(ui.fade(ui.accent, 0.45f), ui.fade(ui.accent, 0f))
            }
        }
        card.addView(glow, FrameLayout.LayoutParams(ui.dp(260), ui.dp(260)).apply { leftMargin = -ui.dp(60); topMargin = -ui.dp(80) })
        val row = ui.horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16)) }
        val cover = ui.cover(14).apply { elevation = ui.dp(8).toFloat() }
        val info = ui.vertical()
        val title = ui.text(20f, R.font.inter_extra_bold, spacing = -0.02f, lines = 2)
        val artist = ui.text(14f, R.font.inter_medium, ui.fade(ui.text, 0.72f))
        val bar = FrameLayout(context).apply { background = ui.rounded(ui.fade(ui.text, 0.18f), 2) }
        val fill = View(context).apply { background = ui.rounded(ui.text, 2) }
        bar.addView(fill, FrameLayout.LayoutParams(0, ui.dp(4)))
        val progress = ui.text(12f, R.font.inter_semi_bold, ui.fade(ui.text, 0.68f), lines = 2)
        val resume = ui.pill(context.getString(R.string.home_resume), ui.accent, ui.onAccent, icon = R.drawable.ic_home_play)
        info.addView(title)
        info.addView(artist, ui.lp().apply { topMargin = ui.dp(6) })
        info.addView(bar, ui.lp(h = ui.dp(4)).apply { topMargin = ui.dp(12) })
        info.addView(progress, ui.lp().apply { topMargin = ui.dp(6) })
        info.addView(resume, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)).apply { topMargin = ui.dp(10) })
        row.addView(cover, LinearLayout.LayoutParams(ui.dp(128), ui.dp(128)))
        row.addView(info, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(16) })
        card.addView(row)
        column.addView(card)

        s.body(column)
        val recent = ui.horizontal(14)
        s.body(ui.scroller(recent), ui.lp().apply { topMargin = ui.dp(14) })

        var hasCard = false
        var hasGrid = false
        fun update() = s.show(hasCard || hasGrid)

        s.reload = {
            background(s, {
                val queue = QueueRepository()
                val media = queue.media.orEmpty()
                Triple(media, queue.lastPlayedMediaIndex, queue.lastPlayedMediaTimestamp)
            }) { (media, index, position) ->
                hasCard = media.isNotEmpty()
                card.isVisible = hasCard
                update()
                if (!hasCard) return@background
                val i = index.coerceIn(0, media.size - 1)
                val song = media[i]
                val fromOneAlbum = media.all { it.albumId == song.albumId }
                title.text = if (fromOneAlbum) song.album ?: song.title else song.title
                artist.text = song.artist
                ui.load(cover, song.coverArtId)
                val left = media.drop(i + 1).sumOf { (it.duration ?: 0).toLong() } + ((song.duration ?: 0) - position / 1000).coerceAtLeast(0)
                progress.text = context.getString(R.string.home_resume_progress, i + 1, media.size, HomeData.duration(context, left))
                bar.post {
                    val done = (i + ((position / 1000f) / maxOf(1, song.duration ?: 1)).coerceIn(0f, 1f)) / media.size
                    fill.layoutParams = fill.layoutParams.apply { width = (bar.width * done).toInt() }
                }
                clickable(cover, context.getString(R.string.home_pair, title.text, artist.text?.toString().orEmpty())) {
                    song.albumId?.let { openAlbum(albumOf(it, song.album, song.artist, song.artistId, song.coverArtId)) }
                }
                resume.setOnClickListener { resume(media) }
            }
        }
        s.reload()

        // The songs played before the latest one, newest first.
        observe(vm.getHistory(owner)) { songs ->
            recent.removeAllViews()
            val list = songs.orEmpty().drop(1).take(10)
            hasGrid = list.isNotEmpty()
            update()
            list.forEachIndexed { i, song ->
                val cover = ui.cover(12).also { ui.load(it, song.coverArtId) }
                recent.addView(rowCell(song.title, song.artist, cover).also { cell ->
                    clickable(cell, context.getString(R.string.home_pair, song.title, song.artist.orEmpty()), { trackMenu(list, i) }) { play(list, i) }
                })
            }
        }
    }

    /** Carries on from the exact song and spot; if the player is empty, loads the saved queue first. */
    private fun resume(media: List<Child>) {
        val future = browser() ?: return
        future.addListener({
            val player = runCatching { future.get() }.getOrNull() ?: return@addListener
            if (player.mediaItemCount < 1) MediaManager.init(future, media)
            player.play()
            main.post { (fragment.activity as? MainActivity)?.setBottomSheetInPeek(true) }
        }, MoreExecutors.directExecutor())
    }

    // §4.2 History

    private fun history(s: Section) {
        s.seeAll { navigate(R.id.songListPageFragment, bundleOf(Constants.MEDIA_RECENTLY_PLAYED to Constants.MEDIA_RECENTLY_PLAYED)) }
        val row = ui.horizontal()
        s.body(ui.scroller(row))
        s.reload = {
            background(s, { recentPlays() }) { plays ->
                s.show(plays.isNotEmpty())
                row.removeAllViews()
                val songs = plays.map { it.toChild() }
                plays.forEachIndexed { i, p -> row.addView(timelineItem(p, songs, i, last = i == plays.size - 1)) }
            }
        }
        s.reload()
    }

    /**
     * One song on History's timeline: when it was played, a dot on a line running through the
     * row, then the cover, title and artist. Tapping plays it (and carries on through the rest).
     */
    private fun timelineItem(p: HomeData.Play, songs: List<Child>, i: Int, last: Boolean): View {
        val first = i == 0
        val gap = ui.dp(14)
        val item = ui.vertical()
        // The rail is a gap wider than the cover, so the line joins the next song's; the last one stops at its dot.
        val railWidth = if (last) ui.dp(TIMELINE) else ui.dp(TIMELINE) + gap
        val time = HomeData.playedAt(context, p.at)
        item.addView(ui.text(12f, R.font.inter_bold, if (first) ui.accent else ui.subtle).apply { text = time; fontFeatureSettings = "tnum" },
            LinearLayout.LayoutParams(ui.dp(TIMELINE), ViewGroup.LayoutParams.WRAP_CONTENT))
        val rail = FrameLayout(context)
        rail.addView(View(context).apply { setBackgroundColor(ui.fade(ui.text, 0.14f)) },
            FrameLayout.LayoutParams(if (last) ui.dp(10) else railWidth, ui.dp(2), Gravity.CENTER_VERTICAL))
        rail.addView(View(context).apply { background = ui.circle(if (first) ui.accent else ui.fade(ui.text, 0.4f)) },
            FrameLayout.LayoutParams(ui.dp(10), ui.dp(10), Gravity.CENTER_VERTICAL))
        item.addView(rail, LinearLayout.LayoutParams(railWidth, ui.dp(22)))
        item.addView(ui.cover(12).also { ui.load(it, p.coverArtId) }, LinearLayout.LayoutParams(ui.dp(TIMELINE), ui.dp(TIMELINE)))
        item.addView(titleAndSub(p.title, p.artist, width = ui.dp(TIMELINE)))
        clickable(item, context.getString(R.string.home_at_time, listOfNotNull(p.title, p.artist).joinToString(", "), time), { trackMenu(songs, i) }) { play(songs, i) }
        return item
    }

    /** The last songs played, from this device's log and the server's recently played. */
    private fun recentPlays(): List<HomeData.Play> {
        val local = dao.recent(server, HISTORY_SONGS * 2).map {
            HomeData.Play(it.songId, it.title, it.artist, it.album, it.albumId, it.coverArtId, it.duration, it.playedAt)
        }
        val remote = runCatching { NavidromeClient.getInstance().getRecentPlays(HISTORY_SONGS * 2) }.getOrDefault(emptyList()).map { (song, at) ->
            HomeData.Play(song.id, song.title, song.artist, song.album, song.albumId, song.coverArtId, song.duration ?: 0, at)
        }
        return HomeData.recentPlays(local + remote, HISTORY_SONGS)
    }

    // §4.3 Made for you

    private val mixColors = listOf(
        intArrayOf(0xFFFF7A5C.toInt(), 0xFFC2185B.toInt()), intArrayOf(0xFFFFC35C.toInt(), 0xFFE8590C.toInt()),
        intArrayOf(0xFF4DD4C6.toInt(), 0xFF1971C2.toInt()), intArrayOf(0xFFB197FC.toInt(), 0xFF5F3DC4.toInt()),
    )

    private fun madeForYou(s: Section) {
        val row = ui.horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(20), 0, ui.dp(20), 0); clipChildren = false; clipToPadding = false }
        val deck = HomeDeckView(context, ui)
        val side = ui.vertical()
        val name = ui.text(17f, R.font.inter_extra_bold, spacing = -0.01f, lines = 2)
        val desc = ui.text(13f, R.font.inter_medium, ui.fade(ui.text, 0.68f), lines = 3).apply { setLineSpacing(ui.dp(3).toFloat(), 1f) }
        val buttons = ui.horizontal(8)
        val playButton = ui.roundButton(R.drawable.ic_home_play, ui.accent, ui.onAccent, label = "")
        val next = ui.pill(context.getString(R.string.home_mix_next), ui.fade(ui.text, 0.1f), ui.text, heightDp = 44, padDp = 14)
        val position = ui.text(12f, R.font.inter_semi_bold, ui.fade(ui.text, 0.55f))
        buttons.addView(playButton)
        buttons.addView(next, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(44)))
        side.addView(name)
        side.addView(desc, ui.lp().apply { topMargin = ui.dp(8) })
        side.addView(buttons, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(14) })
        side.addView(position, ui.lp().apply { topMargin = ui.dp(8) })
        row.addView(deck, LinearLayout.LayoutParams(ui.dp(200), ui.dp(236)))
        row.addView(side, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(18) })
        s.body(row)

        class Entry(val mix: HomeDeckView.Mix, val start: () -> Unit)
        var entries: List<Entry> = emptyList()
        fun showFront() {
            val e = entries.getOrNull(deck.front) ?: return
            name.text = e.mix.name
            desc.text = e.mix.description
            playButton.contentDescription = context.getString(R.string.home_play_named, e.mix.name)
            position.text = context.getString(R.string.home_mix_position, deck.front + 1, entries.size)
            next.isVisible = entries.size > 1
        }
        deck.onChange = { showFront() }
        next.setOnClickListener { deck.next() }
        playButton.setOnClickListener { entries.getOrNull(deck.front)?.start?.invoke() }

        val shuffle = Entry(HomeDeckView.Mix(context.getString(R.string.home_mix_shuffle_name), context.getString(R.string.home_mix_shuffle_kind),
            context.getString(R.string.home_mix_shuffle_name).replace(' ', '\n'), context.getString(R.string.home_mix_shuffle_desc), mixColors[3])) {
            playWhenReady(vm.randomShuffleSample, context.getString(R.string.home_mix_shuffle_name))
        }
        s.reload = {
            background(s, { MixStore.today() }) { mixes ->
                entries = mixes.mapIndexed { i, mix ->
                    val (name, kind) = when (mix.kind) {
                        MixKind.DAILY -> context.getString(R.string.home_daily_mix_name, mix.number) to context.getString(R.string.home_daily_mix_kind)
                        MixKind.REDISCOVER -> context.getString(R.string.home_rediscover_name, mix.artist) to context.getString(R.string.home_rediscover_kind)
                        MixKind.DEEP_CUTS -> context.getString(R.string.home_deep_cuts_name) to context.getString(R.string.home_deep_cuts_kind)
                    }
                    val desc = when (mix.kind) {
                        MixKind.REDISCOVER -> context.getString(R.string.home_rediscover_desc, mix.artist)
                        MixKind.DEEP_CUTS -> context.getString(R.string.home_deep_cuts_desc)
                        MixKind.DAILY -> context.getString(R.string.home_mix_leads, mix.leads.joinToString(", "))
                    }
                    Entry(HomeDeckView.Mix(name, kind, name.replace(' ', '\n'), desc, mixColors[i % 3])) { play(mix.songs.toMutableList().also(MusicUtil::ratingFilter)) }
                } + shuffle
                deck.set(entries.map { it.mix })
                showFront()
            }
        }
        entries = listOf(shuffle)
        deck.set(entries.map { it.mix })
        showFront()
        s.show(true)
        s.reload()
    }

    // §4.4 New releases

    private fun newReleases(s: Section) {
        s.seeAll { navigate(R.id.albumListPageFragment, bundleOf(Constants.ALBUM_NEW_RELEASES to Constants.ALBUM_NEW_RELEASES)) }
        val days = ui.horizontal(22)
        s.body(ui.scroller(days))
        observe(vm.getRecentlyReleasedAlbums(owner)) { albums ->
            days.removeAllViews()
            val groups = HomeData.releaseDays(context, albums.orEmpty()).take(6)
            s.show(groups.isNotEmpty())
            groups.forEachIndexed { g, day ->
                val color = when (g) { 0 -> ui.accent; 1 -> ui.fade(ui.text, 0.7f); else -> ui.fade(ui.text, 0.55f) }
                val group = ui.vertical()
                group.addView(ui.text(13f, R.font.inter_bold, color).apply {
                    text = day.label
                    setCompoundDrawablesRelative(ui.circle(color).apply { setBounds(0, 0, ui.dp(8), ui.dp(8)) }, null, null, null)
                    compoundDrawablePadding = ui.dp(8)
                    gravity = Gravity.CENTER_VERTICAL
                })
                val cells = ui.horizontal(12)
                day.albums.take(4).forEach { a ->
                    val cell = ui.vertical()
                    cell.addView(ui.cover(12).apply { elevation = ui.dp(4).toFloat() }.also { ui.load(it, a.coverArtId) }, LinearLayout.LayoutParams(ui.dp(CELL), ui.dp(CELL)))
                    cell.addView(titleAndSub(a.name, HomeData.releaseKind(context, a), width = ui.dp(CELL)))
                    clickable(cell, context.getString(R.string.home_pair, a.name, HomeData.releaseKind(context, a)),
                        { navigate(R.id.albumBottomSheetDialog, bundleOf(Constants.ALBUM_OBJECT to a)) }) { openAlbum(a) }
                    cells.addView(cell)
                }
                group.addView(cells, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(10) })
                days.addView(group)
            }
        }
    }

    // §4.5 Discovery

    private fun discovery(s: Section) {
        val card = FrameLayout(context).apply { background = ui.rounded(ui.field, 22); clipToOutline = true }
        val image = ui.cover(0)
        val monogram = ui.text(200f, R.font.inter_extra_bold, Color.argb(18, 255, 255, 255), lines = 1, spacing = -0.08f)
        val shade = View(context).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(Color.argb(217, 10, 12, 30), Color.argb(90, 10, 12, 30), Color.argb(0, 10, 12, 30)))
        }
        card.addView(image, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        card.addView(monogram, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply { topMargin = -ui.dp(36); marginEnd = -ui.dp(24) })
        card.addView(shade, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val bottom = ui.horizontal().apply { gravity = Gravity.BOTTOM; setPadding(ui.dp(18), 0, ui.dp(18), ui.dp(16)) }
        val words = ui.vertical()
        val reason = ui.text(13f, R.font.inter_semi_bold, Color.argb(204, 255, 255, 255))
        val name = ui.text(32f, R.font.inter_extra_bold, Color.WHITE, lines = 2, spacing = -0.035f)
        val about = ui.text(13f, R.font.inter_medium, Color.argb(191, 255, 255, 255))
        words.addView(reason)
        words.addView(name, ui.lp().apply { topMargin = ui.dp(4) })
        words.addView(about, ui.lp().apply { topMargin = ui.dp(4) })
        val playButton = ui.roundButton(R.drawable.ic_home_play, Color.WHITE, 0xFF0E0E12.toInt(), label = "")
        bottom.addView(words, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(playButton)
        card.addView(bottom, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        s.body(FrameLayout(context).apply { setPadding(ui.dp(20), 0, ui.dp(20), 0); addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(230))) })

        // Artists like the ones played most, none already played a lot; a new one each time
        // Home is built, and a sideways swipe brings the next.
        val pool = ArrayList<Pair<ArtistID3, String?>>()
        var shown: ArtistID3? = null
        fun show(entry: Pair<ArtistID3, String?>) {
            val (pick, because) = entry
            shown = pick
            reason.text = context.getString(R.string.home_discovery_because, because)
            name.text = pick.name
            monogram.text = HomeData.initials(pick.name)
            about.text = context.resources.getQuantityString(R.plurals.home_discovery_albums, pick.albumCount, pick.albumCount)
            ui.load(image, pick.coverArtId ?: pick.id, CustomGlideRequest.ResourceType.Artist)
            playButton.contentDescription = context.getString(R.string.home_play_named, pick.name)
            playButton.setOnClickListener { playWhenReady(vm.getArtistBestOf(owner, pick), pick.name.orEmpty()) }
            card.setOnClickListener { openArtist(pick) }
            card.contentDescription = context.getString(R.string.home_pair, pick.name, reason.text)
            s.show(true)
        }
        fun next() {
            HomeData.nextDiscovery(pool.map { it.first.id }, shown?.id)?.let { id -> show(pool.first { it.first.id == id }) }
        }
        discoveryNext = ::next
        val swipe = android.view.GestureDetector(context, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, vx: Float, vy: Float): Boolean {
                if (kotlin.math.abs(vx) > 600 && kotlin.math.abs(vx) > kotlin.math.abs(vy)) { next(); return true }
                return false
            }
        })
        @Suppress("ClickableViewAccessibility")
        card.setOnTouchListener { _, e -> swipe.onTouchEvent(e) }
        ViewCompat.addAccessibilityAction(card, context.getString(R.string.home_discovery_next)) { _, _ -> next(); true }

        observe(vm.getTopPlayedArtists(owner)) { top ->
            val known = top.orEmpty()
            if (known.isEmpty()) { s.show(false); return@observe }
            val knownIds = known.mapNotNull { it.id }.toSet()
            pool.clear()
            known.take(DISCOVERY_SEEDS).forEach { seed ->
                observe(ArtistRepository().getArtistFullInfo(seed.id)) { info ->
                    val added = info?.similarArtists.orEmpty().filter { a -> a.id != null && a.id !in knownIds && pool.none { it.first.id == a.id } }
                    pool += added.map { it to seed.name }
                    if (shown == null || pool.none { it.first.id == shown?.id }) next()
                    if (pool.isEmpty() && shown == null) s.show(false)
                }
            }
        }
    }

    // §4.6 Flashback

    private fun flashback(s: Section) {
        val card = FrameLayout(context).apply { background = ui.rounded(ui.card, 22); clipToOutline = true }
        val year = ui.text(88f, R.font.inter_extra_bold, ui.fade(ui.warm, 0.08f), spacing = -0.06f)
        card.addView(year, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply { topMargin = -ui.dp(24); marginEnd = -ui.dp(10) })
        val column = ui.vertical().apply { setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18)) }
        val title = ui.text(18f, R.font.inter_extra_bold, spacing = -0.02f)
        val subtitle = ui.text(13f, R.font.inter_medium, ui.subtle, lines = 2)
        val rows = ui.vertical()
        val playWeek = ui.pill(context.getString(R.string.home_flashback_play), ui.fade(ui.warm, 0.16f), ui.warm, heightDp = 44)
        column.addView(title)
        column.addView(subtitle, ui.lp().apply { topMargin = ui.dp(4) })
        column.addView(rows, ui.lp().apply { topMargin = ui.dp(8) })
        column.addView(playWeek, ui.lp(h = ui.dp(44)).apply { topMargin = ui.dp(10) })
        card.addView(column)
        s.body(FrameLayout(context).apply { setPadding(ui.dp(20), 0, ui.dp(20), 0); addView(card) })

        s.reload = {
            background(s, {
                val now = System.currentTimeMillis()
                (1..2).asSequence().map { back ->
                    val week = HomeData.weekAgo(now, back)
                    Triple(back, week, dao.topSongs(server, week.first, week.last + 1, 50))
                }.firstOrNull { it.third.isNotEmpty() } ?: Triple(0, LongRange.EMPTY, emptyList())
            }) { (back, week, top) ->
                s.show(top.isNotEmpty())
                if (top.isEmpty()) return@background
                year.text = Calendar.getInstance().apply { timeInMillis = week.first }.get(Calendar.YEAR).toString()
                title.setText(if (back == 1) R.string.home_flashback_one_year else R.string.home_flashback_two_years)
                subtitle.text = context.getString(R.string.home_flashback_subtitle, HomeData.weekLabel(context, week))
                val songs = top.map(PlayCount::toChild)
                rows.removeAllViews()
                top.take(3).forEachIndexed { i, p ->
                    rows.addView(songRow(p.title, p.artist, p.coverArtId, trailing = plays(p.plays), trailingColor = ui.warm, desaturate = true).also { row ->
                        clickable(row, context.getString(R.string.home_pair, p.title, plays(p.plays)), { trackMenu(songs, i) }) { play(songs, i) }
                    })
                }
                playWeek.setOnClickListener { play(songs) }
            }
        }
        s.reload()
    }

    /** A 44 dp cover, title and artist, with something on the right. */
    private fun songRow(title: String?, artist: String?, cover: String?, trailing: String? = null, trailingColor: Int = ui.text, desaturate: Boolean = false) =
        ui.horizontal().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ui.dp(6), 0, ui.dp(6))
            val image = ui.cover(8).also { ui.load(it, cover) }
            if (desaturate) image.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.75f) })
            addView(image, LinearLayout.LayoutParams(ui.dp(SONG), ui.dp(SONG)))
            addView(ui.vertical().apply {
                addView(ui.text(15f, R.font.inter_semi_bold).apply { text = title })
                addView(ui.text(13f, R.font.inter_medium, ui.subtle).apply { text = artist }, ui.lp().apply { topMargin = ui.dp(2) })
            }, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(12); marginEnd = ui.dp(8) })
            if (trailing != null) addView(ui.text(12f, R.font.inter_bold, trailingColor).apply { text = trailing })
        }

    // §4.7 Top played artists

    private fun topArtists(s: Section) {
        s.seeAll { navigate(R.id.artistListPageFragment, bundleOf(Constants.ARTIST_TOP_PLAYED to Constants.ARTIST_TOP_PLAYED)) }
        val bubbles = HomeBubblesView(context, ui)
        s.body(FrameLayout(context).apply { setPadding(ui.dp(16), 0, ui.dp(16), 0); addView(bubbles, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(244))) })
        s.body(ui.text(13f, R.font.inter_medium, ui.subtle).apply { setText(R.string.home_top_artists_caption); setPadding(ui.dp(20), ui.dp(4), ui.dp(20), 0) })
        observe(vm.getTopPlayedArtists(owner)) { artists ->
            val list = artists.orEmpty().take(6)
            s.show(list.isNotEmpty())
            bubbles.set(list.mapIndexed { i, a ->
                HomeBubblesView.Artist(a.name.orEmpty(), a.coverArtId ?: a.id, a.playCount ?: (list.size - i).toLong()) { openArtist(a) }
            })
        }
    }

    // §4.8 Top played songs

    private fun topSongs(s: Section) {
        s.seeAll { navigate(R.id.songListPageFragment, bundleOf(Constants.MEDIA_TOP_PLAYED to Constants.MEDIA_TOP_PLAYED)) }
        val rows = ui.vertical()
        s.body(rows)
        observe(vm.getTopPlayedSongs(owner)) { songs ->
            rows.removeAllViews()
            val list = songs.orEmpty()
            val top = list.take(5)
            s.show(top.isNotEmpty())
            val max = maxOf(1L, top.maxOfOrNull { it.playCount ?: 0L } ?: 1L)
            top.forEachIndexed { i, song ->
                val row = ui.horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(20), ui.dp(6), ui.dp(12), ui.dp(6)) }
                row.addView(ui.text(15f, R.font.inter_extra_bold, ui.fade(ui.text, 0.5f)).apply { text = (i + 1).toString(); fontFeatureSettings = "tnum" }, LinearLayout.LayoutParams(ui.dp(16), ViewGroup.LayoutParams.WRAP_CONTENT))
                row.addView(ui.cover(8).also { ui.load(it, song.coverArtId) }, LinearLayout.LayoutParams(ui.dp(SONG), ui.dp(SONG)).apply { marginStart = ui.dp(12) })
                row.addView(ui.vertical().apply {
                    addView(ui.text(15f, R.font.inter_semi_bold).apply { text = song.title })
                    addView(ui.text(13f, R.font.inter_medium, ui.subtle).apply { text = song.artist }, ui.lp().apply { topMargin = ui.dp(2) })
                }, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(12); marginEnd = ui.dp(8) })
                val count = song.playCount ?: 0L
                row.addView(ui.vertical().apply {
                    gravity = Gravity.END
                    addView(ui.text(12f, R.font.inter_bold, ui.fade(ui.text, 0.8f)).apply { text = plays(count); fontFeatureSettings = "tnum" })
                    addView(FrameLayout(context).apply {
                        background = ui.rounded(ui.fade(ui.text, 0.1f), 2)
                        addView(View(context).apply { background = ui.rounded(ui.accent, 2) },
                            FrameLayout.LayoutParams((ui.dp(72) * count / max).toInt(), ui.dp(4), Gravity.END))
                    }, LinearLayout.LayoutParams(ui.dp(72), ui.dp(4)).apply { topMargin = ui.dp(4) })
                }, LinearLayout.LayoutParams(ui.dp(72), ViewGroup.LayoutParams.WRAP_CONTENT))
                val more = ImageView(context).apply {
                    setImageResource(R.drawable.ic_more_horiz)
                    imageTintList = android.content.res.ColorStateList.valueOf(ui.fade(ui.text, 0.7f))
                    scaleType = ImageView.ScaleType.CENTER
                    contentDescription = context.getString(R.string.playlist_more_options, song.title)
                    setOnClickListener { trackMenu(list, i) }
                    background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ripple_oval)
                }
                row.addView(more, LinearLayout.LayoutParams(ui.dp(32), ui.dp(44)))
                clickable(row, context.getString(R.string.home_chart_row, i + 1, song.title, song.artist, plays(count)), { trackMenu(list, i) }) { play(list, i) }
                rows.addView(row)
            }
        }
    }

    // §4.9 Starred tracks

    private fun starredTracks(s: Section) {
        s.seeAll { navigate(R.id.likedSongsFragment) }
        val grid = GridLayout(context).apply { rowCount = 2; orientation = GridLayout.VERTICAL }
        s.body(ui.scroller(grid))
        observe(vm.getStarredTracks(owner)) { songs ->
            grid.removeAllViews()
            val list = songs.orEmpty()
            s.show(list.isNotEmpty())
            list.take(12).forEachIndexed { i, song ->
                val chip = ui.horizontal().apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = ui.rounded(ui.card, 14)
                    setPadding(ui.dp(8), ui.dp(8), ui.dp(10), ui.dp(8))
                    addView(ui.cover(8).also { ui.load(it, song.coverArtId) }, LinearLayout.LayoutParams(ui.dp(SONG), ui.dp(SONG)))
                    addView(ui.vertical().apply {
                        addView(ui.text(15f, R.font.inter_semi_bold).apply { text = song.title })
                        addView(ui.text(13f, R.font.inter_medium, ui.subtle).apply { text = song.artist }, ui.lp().apply { topMargin = ui.dp(2) })
                    }, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(12); marginEnd = ui.dp(8) })
                    addView(ui.icon(R.drawable.ic_home_star, ui.accent, 16).apply { contentDescription = context.getString(R.string.home_starred); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES })
                }
                clickable(chip, context.getString(R.string.home_pair, song.title, song.artist.orEmpty()), { trackMenu(list, i) }) { play(list, i) }
                grid.addView(chip, GridLayout.LayoutParams().apply {
                    width = ui.dp(290)
                    if (i % 2 == 1) topMargin = ui.dp(10)
                    if (i >= 2) marginStart = ui.dp(12)
                })
            }
        }
    }

    // §4.10 Recently played / starred artists

    private fun artists(s: Section, data: LiveData<List<ArtistID3>>, starred: Boolean) {
        s.seeAll {
            val key = if (starred) Constants.ARTIST_STARRED else Constants.ARTIST_RECENTLY_PLAYED
            navigate(R.id.artistListPageFragment, bundleOf(key to key))
        }
        val row = ui.horizontal(14)
        s.body(ui.scroller(row))
        observe(data) { artists ->
            row.removeAllViews()
            val list = artists.orEmpty().take(12)
            s.show(list.isNotEmpty())
            list.forEach { a ->
                val item = ui.vertical().apply { gravity = Gravity.CENTER_HORIZONTAL }
                val circle = FrameLayout(context)
                circle.addView(ui.cover(circle = true).also { ui.load(it, a.coverArtId ?: a.id, CustomGlideRequest.ResourceType.Artist) }, FrameLayout.LayoutParams(ui.dp(ARTIST), ui.dp(ARTIST)))
                if (starred) circle.addView(FrameLayout(context).apply {
                    background = ui.circle(ui.surface)
                    addView(ui.icon(R.drawable.ic_home_star, ui.accent, 18), FrameLayout.LayoutParams(ui.dp(18), ui.dp(18), Gravity.CENTER))
                }, FrameLayout.LayoutParams(ui.dp(32), ui.dp(32), Gravity.END or Gravity.BOTTOM).apply { marginEnd = ui.dp(10); bottomMargin = ui.dp(10) })
                item.addView(circle, LinearLayout.LayoutParams(ui.dp(ARTIST), ui.dp(ARTIST)))
                item.addView(ui.text(14f, R.font.inter_semi_bold).apply { text = a.name; gravity = Gravity.CENTER }, LinearLayout.LayoutParams(ui.dp(ARTIST), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(8) })
                val sub = if (starred) context.getString(R.string.home_starred) else a.played?.let { HomeData.lastPlayed(context, it.time) }
                if (sub != null) item.addView(ui.text(12f, R.font.inter_medium, ui.fade(ui.text, 0.55f)).apply { text = sub; gravity = Gravity.CENTER }, LinearLayout.LayoutParams(ui.dp(ARTIST), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(2) })
                clickable(item, listOfNotNull(a.name, sub).joinToString(", "), { navigate(R.id.artistBottomSheetDialog, bundleOf(Constants.ARTIST_OBJECT to a)) }) { openArtist(a) }
                row.addView(item, LinearLayout.LayoutParams(ui.dp(ARTIST), ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
    }

    // §4.11 Recently added / starred albums

    private fun albumGrid(s: Section, data: LiveData<List<AlbumID3>>, starred: Boolean) {
        s.seeAll {
            val key = if (starred) Constants.ALBUM_STARRED else Constants.ALBUM_RECENTLY_ADDED
            navigate(R.id.albumListPageFragment, bundleOf(key to key))
        }
        if (!starred) {
            val row = ui.horizontal(14)
            s.body(ui.scroller(row))
            observe(data) { albums ->
                row.removeAllViews()
                val list = albums.orEmpty().take(12)
                s.show(list.isNotEmpty())
                list.forEach { a ->
                    // Album and artist below, and how long ago it was added on the cover.
                    val badge = a.created?.let { HomeData.addedBadge(context, it.time) }
                    val cover = ui.cover(12).also { ui.load(it, a.coverArtId) }
                    row.addView(rowCell(a.name, a.artist, cover, badge).also { cell ->
                        clickable(cell, listOfNotNull(a.name, a.artist, badge).joinToString(", "), { navigate(R.id.albumBottomSheetDialog, bundleOf(Constants.ALBUM_OBJECT to a)) }) { openAlbum(a) }
                    })
                }
            }
            return
        }
        val grid = GridLayout(context).apply { columnCount = 3 }
        s.body(FrameLayout(context).apply { setPadding(ui.dp(20), 0, ui.dp(20), 0); addView(grid, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) })
        observe(data) { albums ->
            grid.removeAllViews()
            val list = albums.orEmpty().take(6)
            s.show(list.isNotEmpty())
            grid.post {
                val cell = (grid.width - ui.dp(20)) / 3
                list.forEachIndexed { i, a ->
                    val item = ui.vertical()
                    val art = FrameLayout(context)
                    art.addView(ui.cover(10).also { ui.load(it, a.coverArtId) }, FrameLayout.LayoutParams(cell, cell))
                    if (starred) art.addView(ui.icon(R.drawable.ic_home_star, Color.WHITE, 16).apply { elevation = ui.dp(2).toFloat() },
                        FrameLayout.LayoutParams(ui.dp(16), ui.dp(16), Gravity.END or Gravity.BOTTOM).apply { marginEnd = ui.dp(6); bottomMargin = ui.dp(6) })
                    item.addView(art, LinearLayout.LayoutParams(cell, cell))
                    val sub = if (starred) a.artist else a.created?.let { HomeData.added(context, it.time) }
                    item.addView(ui.text(13f, R.font.inter_semi_bold).apply { text = a.name }, LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(6) })
                    if (sub != null) item.addView(ui.text(12f, R.font.inter_medium, ui.fade(ui.text, 0.55f)).apply { text = sub }, LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(2) })
                    clickable(item, listOfNotNull(a.name, sub).joinToString(", "), { navigate(R.id.albumBottomSheetDialog, bundleOf(Constants.ALBUM_OBJECT to a)) }) { openAlbum(a) }
                    grid.addView(item, GridLayout.LayoutParams().apply {
                        width = cell
                        if (i % 3 != 0) marginStart = ui.dp(10)
                        if (i >= 3) topMargin = ui.dp(16)
                    })
                }
            }
        }
    }

    // §4.12 Playlists / Most played

    private fun rowCell(title: String?, sub: String?, cover: View, badge: String? = null): LinearLayout {
        val cell = ui.vertical()
        val art = FrameLayout(context).apply { elevation = ui.dp(4).toFloat(); outlineProvider = android.view.ViewOutlineProvider.BOUNDS }
        art.addView(cover, FrameLayout.LayoutParams(ui.dp(CELL), ui.dp(CELL)))
        if (badge != null) art.addView(ui.text(11f, R.font.inter_bold, Color.WHITE).apply {
            text = badge
            background = ui.rounded(Color.argb(140, 0, 0, 0), 10)
            setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2))
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.BOTTOM).apply { marginStart = ui.dp(8); bottomMargin = ui.dp(8) })
        cell.addView(art, LinearLayout.LayoutParams(ui.dp(CELL), ui.dp(CELL)))
        cell.addView(titleAndSub(title, sub, width = ui.dp(CELL)))
        return cell
    }

    private fun playlists(s: Section) {
        s.seeAll { navigate(R.id.playlistCatalogueFragment) }
        val row = ui.horizontal(14)
        s.body(ui.scroller(row))
        val library = ViewModelProvider(fragment.requireActivity())[PlaylistLibraryViewModel::class.java]
        if (library.library.value == null) library.refresh()
        var likedCount: Int? = null
        var all: List<Playlist> = emptyList()
        var pinned: Set<String> = emptySet()
        fun draw() {
            val playlists = HomeData.sortPlaylists(all, pinned, Preferences.getHomeSortPlaylists())
            row.removeAllViews()
            val liked = View(context).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFFFF7A5C.toInt(), 0xFFFF5A45.toInt(), 0xFFC2185B.toInt())).apply { cornerRadius = ui.dp(12).toFloat() }
            }
            val likedSub = likedCount?.let { context.resources.getQuantityString(R.plurals.playlist_song_count_label, it, it) }
            row.addView(rowCell(context.getString(R.string.playlist_tile_liked), likedSub, liked).also { cell ->
                clickable(cell, context.getString(R.string.playlist_tile_liked)) { navigate(R.id.likedSongsFragment) }
            })
            playlists.take(10).forEach { p ->
                val sub = context.resources.getQuantityString(R.plurals.playlist_song_count_label, p.songCount, p.songCount)
                val cover = ui.cover(12).also { ui.load(it, p.coverArtId, CustomGlideRequest.ResourceType.Playlist) }
                row.addView(rowCell(p.name, sub, cover).also { cell ->
                    clickable(cell, context.getString(R.string.home_pair, p.name, sub), {
                        PlaylistActions(fragment, library, browser).playlistMenu(p, null)
                    }) { navigate(R.id.playlistPageFragment, bundleOf(Constants.PLAYLIST_OBJECT to p, "is_offline" to false)) }
                })
            }
            s.show(true)
        }
        observe(library.library) { lib ->
            lib ?: return@observe
            pinned = lib.pinnedIds
            all = lib.playlists
            draw()
        }
        observe(vm.getStarredTrackCount(owner)) { count -> likedCount = count; draw() }
        // Coming back from Settings picks up a new order.
        s.reload = { draw() }
    }

    private fun mostPlayed(s: Section) {
        s.seeAll { navigate(R.id.albumListPageFragment, bundleOf(Constants.ALBUM_MOST_PLAYED to Constants.ALBUM_MOST_PLAYED)) }
        val row = ui.horizontal(14)
        s.body(ui.scroller(row))
        observe(vm.getMostPlayedAlbums(owner)) { albums ->
            row.removeAllViews()
            val list = albums.orEmpty().take(10)
            s.show(list.isNotEmpty())
            list.forEach { a ->
                val badge = a.playCount?.takeIf { it > 0 }?.let { plays(it) }
                val cover = ui.cover(12).also { ui.load(it, a.coverArtId) }
                row.addView(rowCell(a.name, a.artist, cover, badge).also { cell ->
                    clickable(cell, listOfNotNull(a.name, a.artist, badge).joinToString(", "), { navigate(R.id.albumBottomSheetDialog, bundleOf(Constants.ALBUM_OBJECT to a)) }) { openAlbum(a) }
                })
            }
        }
    }

    // §4.13 Recently added videos

    private fun videos(s: Section) {
        s.seeAll { navigate(R.id.musicVideoCatalogueFragment) }
        val row = ui.horizontal(14)
        s.body(ui.scroller(row))
        observe(vm.getRecentlyAddedVideos(owner)) { videos ->
            row.removeAllViews()
            val list = videos.orEmpty().take(8)
            s.show(list.isNotEmpty())
            list.forEach { v -> row.addView(videoCell(v)) }
        }
    }

    private fun videoCell(v: PopinnVideo): View {
        val cell = ui.vertical()
        val frame = FrameLayout(context).apply { background = ui.rounded(ui.field, 14); clipToOutline = true }
        frame.addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; MusicVideoUtil.loadThumbnail(this, v) }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(FrameLayout(context).apply {
            background = ui.circle(Color.argb(61, 255, 255, 255))
            addView(ui.icon(R.drawable.ic_home_play, Color.WHITE, 18), FrameLayout.LayoutParams(ui.dp(18), ui.dp(18), Gravity.CENTER))
        }, FrameLayout.LayoutParams(ui.dp(46), ui.dp(46), Gravity.CENTER))
        MusicVideoUtil.formatDuration(v)?.let { d ->
            frame.addView(ui.text(12f, R.font.inter_bold, Color.WHITE).apply { text = d; background = ui.rounded(Color.argb(158, 0, 0, 0), 6); setPadding(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(2)) },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.BOTTOM).apply { marginEnd = ui.dp(8); bottomMargin = ui.dp(8) })
        }
        NavidromeClient.getInstance().parseDate(v.addedAt)?.let { added ->
            val days = HomeData.daysAgo(added.time, System.currentTimeMillis())
            val label = if (days <= 1) context.getString(R.string.home_video_new) else HomeData.added(context, added.time)
            frame.addView(ui.text(11f, R.font.inter_bold, ui.onAccent).apply { text = label; background = ui.rounded(ui.accent, 10); setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2)) },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.TOP).apply { marginStart = ui.dp(8); topMargin = ui.dp(8) })
        }
        cell.addView(frame, LinearLayout.LayoutParams(ui.dp(264), ui.dp(148)))
        cell.addView(titleAndSub(v.title, v.artistName, width = ui.dp(264)))
        clickable(cell, context.getString(R.string.home_play_named, v.title)) { MusicVideoPlayerActivity.start(context, v) }
        return cell
    }

    // §4.14 Best of

    private class YearTop(val year: Int, val album: PlayCount?, val albumPlays: Int, val top: List<PlayCount>)

    private fun bestOf(s: Section) {
        val column = ui.vertical().apply { setPadding(ui.dp(20), 0, ui.dp(20), 0) }
        val pills = ui.horizontal(8)
        val card = ui.horizontal().apply { gravity = Gravity.CENTER_VERTICAL; background = ui.rounded(ui.card, 20); setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14)) }
        val cover = ui.cover(12).apply { elevation = ui.dp(6).toFloat() }
        val words = ui.vertical()
        val label = ui.text(13f, R.font.inter_semi_bold, ui.accent)
        val name = ui.text(19f, R.font.inter_extra_bold, spacing = -0.02f, lines = 2)
        val sub = ui.text(13f, R.font.inter_medium, ui.subtle)
        val playTop = ui.pill("", ui.fade(ui.text, 0.12f), ui.text, heightDp = 34, sp = 13f, padDp = 14)
        words.addView(label)
        words.addView(name, ui.lp().apply { topMargin = ui.dp(4) })
        words.addView(sub, ui.lp().apply { topMargin = ui.dp(4) })
        words.addView(playTop, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(34)).apply { topMargin = ui.dp(10) })
        card.addView(cover, LinearLayout.LayoutParams(ui.dp(96), ui.dp(96)))
        card.addView(words, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(14) })
        column.addView(pills)
        column.addView(card, ui.lp().apply { topMargin = ui.dp(12) })
        s.body(column)

        var years: List<YearTop> = emptyList()
        var picked = 0
        fun show() {
            pills.removeAllViews()
            years.forEachIndexed { i, y ->
                val on = i == picked
                pills.addView(ui.pill(y.year.toString(), if (on) ui.text else ui.field, if (on) ui.surface else ui.fade(ui.text, 0.85f), heightDp = 34, padDp = 14).apply {
                    typeface = ui.font(R.font.inter_extra_bold)
                    fontFeatureSettings = "tnum"
                    isSelected = on
                    ViewCompat.setStateDescription(this, if (on) context.getString(R.string.menu_option_selected, y.year.toString()) else null)
                    setOnClickListener { picked = i; show() }
                })
            }
            val y = years.getOrNull(picked) ?: return
            label.text = context.getString(R.string.home_best_of_album, y.year.toString())
            name.text = y.album?.album
            sub.text = context.getString(R.string.home_pair, y.album?.artist.orEmpty(), plays(y.albumPlays))
            ui.load(cover, y.album?.coverArtId)
            playTop.text = context.getString(R.string.home_best_of_play, y.top.size, y.year.toString())
            playTop.setOnClickListener { play(y.top.map(PlayCount::toChild)) }
            card.setOnClickListener { y.album?.albumId?.let { openAlbum(albumOf(it, y.album.album, y.album.artist, y.album.artistId, y.album.coverArtId)) } }
        }
        s.reload = {
            background(s, {
                val first = dao.firstPlay(server) ?: return@background emptyList<YearTop>()
                val thisYear = Calendar.getInstance().get(Calendar.YEAR)
                val firstYear = Calendar.getInstance().apply { timeInMillis = first }.get(Calendar.YEAR)
                (thisYear downTo firstYear).mapNotNull { year ->
                    val range = HomeData.year(year)
                    val songs = dao.topSongs(server, range.first, range.last + 1, 1000)
                    if (songs.isEmpty()) return@mapNotNull null
                    val byAlbum = songs.filter { it.albumId != null }.groupBy { it.albumId }.maxByOrNull { (_, list) -> list.sumOf { it.plays } }
                    YearTop(year, byAlbum?.value?.first(), byAlbum?.value?.sumOf { it.plays } ?: 0, songs.take(50))
                }.filter { HomeData.enoughForAYear(it.top.size, it.albumPlays) }
            }) { list ->
                years = list.filter { it.album != null }
                if (picked >= years.size) picked = 0
                s.show(years.isNotEmpty())
                show()
            }
        }
        s.reload()
    }

    // §4.15 Radio stations

    private val radioColors = listOf(
        intArrayOf(0xFF3D3A6B.toInt(), 0xFF1B1B2E.toInt()), intArrayOf(0xFF8A3A2C.toInt(), 0xFF2A1410.toInt()),
        intArrayOf(0xFF8A5A14.toInt(), 0xFF2A1C08.toInt()), intArrayOf(0xFF1C4A5A.toInt(), 0xFF0C1A20.toInt()),
    )

    private fun radio(s: Section) {
        val row = ui.horizontal(10)
        s.body(ui.scroller(row))
        var stations: List<InternetRadioStation> = emptyList()
        var playing: String? = null
        fun draw() {
            row.removeAllViews()
            stations.forEachIndexed { i, st ->
                val on = st.id == playing
                val card = ui.vertical().apply {
                    background = GradientDrawable(GradientDrawable.Orientation.TL_BR, radioColors[i % radioColors.size]).apply {
                        cornerRadius = ui.dp(18).toFloat()
                        setStroke(ui.dp(2), if (on) ui.accent else Color.TRANSPARENT)
                    }
                    setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
                    val live = ui.horizontal().apply { gravity = Gravity.CENTER_VERTICAL }
                    if (on) repeat(3) { live.addView(View(context).apply { background = ui.rounded(ui.accent, 2) }, LinearLayout.LayoutParams(ui.dp(3), ui.dp(16)).apply { marginEnd = ui.dp(3) }) }
                    else {
                        live.addView(View(context).apply { background = ui.circle(0xFFFF5A45.toInt()) }, LinearLayout.LayoutParams(ui.dp(8), ui.dp(8)))
                        live.addView(ui.text(11f, R.font.inter_bold, Color.argb(179, 255, 255, 255)).apply { setText(R.string.home_radio_live) }, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = ui.dp(4) })
                    }
                    addView(live, ui.lp(h = ui.dp(16)))
                    addView(View(context), ui.lp(h = 0, weight = 1f))
                    addView(ui.text(15f, R.font.inter_extra_bold, Color.WHITE).apply { text = st.name })
                    addView(ui.text(12f, R.font.inter_medium, Color.argb(179, 255, 255, 255)).apply { text = Uri.parse(st.homePageUrl ?: st.streamUrl ?: "").host }, ui.lp().apply { topMargin = ui.dp(2) })
                }
                clickable(card, context.getString(if (on) R.string.home_radio_playing else R.string.home_radio_play, st.name)) {
                    if (on) {
                        playing = null
                        browser()?.let { f -> f.addListener({ runCatching { f.get().stop() } }, MoreExecutors.directExecutor()) }
                    } else {
                        playing = st.id
                        MediaManager.startRadio(browser(), st)
                        (fragment.activity as? MainActivity)?.setBottomSheetInPeek(true)
                    }
                    draw()
                }
                ViewCompat.setStateDescription(card, if (on) context.getString(R.string.home_resume_playing) else null)
                row.addView(card, LinearLayout.LayoutParams(ui.dp(150), ui.dp(96)))
            }
        }
        observe(RadioRepository().internetRadioStations) { list ->
            stations = list.orEmpty()
            s.show(stations.isNotEmpty())
            draw()
        }
    }

    // §4.16 Your top songs

    private fun yourTopSongs(s: Section) {
        val card = ui.horizontal().apply { background = ui.rounded(ui.card, 20); setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14)) }
        val cover = ui.vertical().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFFFF5A45.toInt(), 0xFF7B1FA2.toInt())).apply { cornerRadius = ui.dp(14).toFloat() }
            gravity = Gravity.BOTTOM
            setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val count = ui.text(44f, R.font.inter_extra_bold, Color.WHITE, spacing = -0.05f)
        cover.addView(count)
        cover.addView(ui.text(13f, R.font.inter_extra_bold, Color.WHITE).apply { setText(R.string.home_your_top_cover) })
        val words = ui.vertical().apply { gravity = Gravity.CENTER_VERTICAL }
        val title = ui.text(18f, R.font.inter_extra_bold, spacing = -0.02f, lines = 2)
        val buttons = ui.horizontal(8)
        val playButton = ui.pill(context.getString(R.string.home_play), ui.accent, ui.onAccent, sp = 13f, padDp = 14)
        val open = ui.pill(context.getString(R.string.home_open), ui.fade(ui.text, 0.1f), ui.text, sp = 13f, padDp = 14)
        buttons.addView(playButton, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)))
        buttons.addView(open, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)))
        words.addView(title)
        val subtitle = ui.text(13f, R.font.inter_medium, ui.subtle, lines = 3).apply { setLineSpacing(ui.dp(3).toFloat(), 1f) }
        words.addView(subtitle, ui.lp().apply { topMargin = ui.dp(6) })
        words.addView(buttons, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(10) })
        card.addView(cover, LinearLayout.LayoutParams(ui.dp(120), ui.dp(120)))
        card.addView(words, ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = ui.dp(14) })
        s.body(FrameLayout(context).apply { setPadding(ui.dp(20), 0, ui.dp(20), 0); addView(card) })

        s.reload = {
            background(s, {
                val year = Calendar.getInstance().get(Calendar.YEAR)
                val range = HomeData.year(year)
                // The log may have started part way through the year; say so rather than claim the whole year.
                val first = dao.firstPlay(server)?.takeIf { it > range.first }
                Triple(year, first, dao.topSongs(server, range.first, range.last + 1, 50))
            }) { (year, since, top) ->
                val enough = top.size >= HomeData.MIN_YEAR_SONGS
                s.show(enough)
                if (!enough) return@background
                subtitle.text = since?.let {
                    val pattern = android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "dMMM")
                    context.getString(R.string.home_your_top_since, java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.Date(it)))
                } ?: context.getString(R.string.home_your_top_subtitle)
                val songs = top.map(PlayCount::toChild)
                val name = context.getString(R.string.home_your_top_title, year)
                count.text = songs.size.toString()
                title.text = name
                playButton.contentDescription = context.getString(R.string.home_play_named, name)
                playButton.setOnClickListener { play(songs) }
                open.setOnClickListener {
                    navigate(R.id.songListPageFragment, bundleOf(Constants.TRACKS_OBJECT to ArrayList(songs), Constants.SONG_LIST_TITLE to name))
                }
            }
        }
        s.reload()
    }

    // §4.17 Shares

    private fun shares(s: Section) {
        val column = ui.vertical(8).apply { setPadding(ui.dp(20), 0, ui.dp(20), 0) }
        s.body(column)
        observe(vm.getShares(owner)) { shares ->
            column.removeAllViews()
            val list = shares.orEmpty().take(5)
            s.show(list.isNotEmpty())
            list.forEach { column.addView(shareCard(it)) }
        }
    }

    private fun shareCard(share: Share): View {
        val first = share.entries?.firstOrNull()
        val who = share.username.orEmpty()
        val card = ui.horizontal().apply { gravity = Gravity.CENTER_VERTICAL; background = ui.rounded(ui.card, 16); setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10)) }
        card.addView(ui.text(14f, R.font.inter_extra_bold, ui.onAccent).apply {
            text = HomeData.initials(who).take(1)
            gravity = Gravity.CENTER
            background = ui.circle(ui.accent)
        }, LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)))
        val words = ui.vertical()
        words.addView(ui.text(14f, R.font.inter_medium, ui.fade(ui.text, 0.8f)).apply {
            val line = context.getString(R.string.home_shared, who)
            text = SpannableStringBuilder(line).apply {
                val at = line.indexOf(who)
                if (at >= 0 && who.isNotEmpty()) setSpan(StyleSpan(android.graphics.Typeface.BOLD), at, at + who.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        })
        val title = share.description?.takeIf { it.isNotBlank() } ?: first?.title ?: first?.album
        words.addView(ui.text(15f, R.font.inter_bold).apply { text = title }, ui.lp().apply { topMargin = ui.dp(2) })
        val count = share.entries?.size ?: 0
        val kind = context.resources.getQuantityString(R.plurals.playlist_song_count_label, count, count)
        val sub = share.created?.let { context.getString(R.string.home_pair, kind, HomeData.added(context, it.time)) } ?: kind
        words.addView(ui.text(12f, R.font.inter_medium, ui.fade(ui.text, 0.55f)).apply { text = sub }, ui.lp().apply { topMargin = ui.dp(2) })
        card.addView(words, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(12); marginEnd = ui.dp(12) })
        card.addView(ui.cover(10).also { ui.load(it, first?.coverArtId) }, LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)))
        clickable(card, listOfNotNull(context.getString(R.string.home_shared, who), title, sub).joinToString(", "),
            { navigate(R.id.shareBottomSheetDialog, bundleOf(Constants.SHARE_OBJECT to share)) }) {
            share.url?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
        return card
    }
}
