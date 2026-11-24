package com.cappielloantonio.tempo.model

import android.os.Parcelable
import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.parcelize.Parcelize

/**
 * A recent search: a typed query, or an artist, album or music video opened from the results.
 * For a query [search] is its text; for an item it is "<type>:<id>" and [payload] holds the item
 * as JSON, so it can be shown and opened again without a trip to the server.
 */
@Keep
@Parcelize
@Entity(tableName = "recent_search")
data class RecentSearch(
    @PrimaryKey
    @ColumnInfo(name = "search")
    var search: String,

    @ColumnInfo(name = "timestamp", defaultValue = "0")
    var timestamp: Long,

    @ColumnInfo(name = "type", defaultValue = TYPE_QUERY)
    var type: String,

    @ColumnInfo(name = "payload")
    var payload: String?,
) : Parcelable {
    companion object {
        const val TYPE_QUERY = "query"
        const val TYPE_ARTIST = "artist"
        const val TYPE_ALBUM = "album"
        const val TYPE_VIDEO = "video"
    }
}
