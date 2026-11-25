package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.os.Looper
import android.view.View
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.ui.adapter.SongRowAdapter
import com.cappielloantonio.tempo.util.NetworkUtil
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** Starting the app, opening a playlist or Liked Songs, and reading its rows, for both screens' tests. */
class SongPageTestSupport {
    lateinit var controller: ActivityController<MainActivity>
    val activity: MainActivity get() = controller.get()

    fun start() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        AppTestEnv.setOnline()
        NetworkUtil.setServerReachable(true)
    }

    fun stop() {
        controller.pause().stop().destroy()
        AppTestEnv.uninstall()
    }

    fun idle() = shadowOf(Looper.getMainLooper()).idle()

    fun settle() {
        idle()
        AppTestEnv.settle()
        idle()
    }

    fun current(): Fragment {
        val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        return host.childFragmentManager.primaryNavigationFragment!!
    }

    fun <T : View> view(id: Int): T = current().requireView().findViewById(id)

    val recycler get() = view<RecyclerView>(R.id.song_page_recycler)
    val songs get() = (recycler.adapter as ConcatAdapter).adapters[1] as SongRowAdapter

    /** The list diffs on a background thread, so its rows land a moment after the data. */
    fun rows(check: (List<SongRow>) -> Boolean): List<SongRow> {
        val deadline = System.currentTimeMillis() + 5_000
        while (true) {
            settle()
            val list = songs.currentList
            if (check(list)) return list
            if (System.currentTimeMillis() > deadline) throw AssertionError("the list is $list")
            Thread.sleep(5)
        }
    }

    fun titles(rows: List<SongRow>) = rows.mapNotNull {
        when (it) {
            is SongRow.Header -> "#${it.label}"
            is SongRow.Track -> it.song.title
            is SongRow.Recommendation -> "+${it.song.title}"
            else -> null
        }
    }

    fun track(rows: List<SongRow>, title: String) = rows.filterIsInstance<SongRow.Track>().single { it.song.title == title }

    /** Lays the list out so its rows have views. */
    fun layOut() {
        recycler.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(20000, View.MeasureSpec.EXACTLY))
        recycler.layout(0, 0, 1080, 20000)
    }

    fun snackbarAction(): View? = activity.findViewById(com.google.android.material.R.id.snackbar_action)
    fun snackbarText(): String? = activity.findViewById<android.widget.TextView>(com.google.android.material.R.id.snackbar_text)?.text?.toString()
}
