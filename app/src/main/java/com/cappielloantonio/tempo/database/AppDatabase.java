package com.cappielloantonio.tempo.database;

import androidx.media3.common.util.UnstableApi;
import androidx.room.AutoMigration;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.database.converter.DateConverters;
import com.cappielloantonio.tempo.database.dao.ChronologyDao;
import com.cappielloantonio.tempo.database.dao.DownloadDao;
import com.cappielloantonio.tempo.database.dao.FavoriteDao;
import com.cappielloantonio.tempo.database.dao.LyricsDao;
import com.cappielloantonio.tempo.database.dao.PlaylistDao;
import com.cappielloantonio.tempo.database.dao.PlaylistFolderDao;
import com.cappielloantonio.tempo.database.dao.PlayLogDao;
import com.cappielloantonio.tempo.database.dao.QueueDao;
import com.cappielloantonio.tempo.database.dao.RecentSearchDao;
import com.cappielloantonio.tempo.database.dao.ScrobbleDao;
import com.cappielloantonio.tempo.database.dao.ServerDao;
import com.cappielloantonio.tempo.database.dao.SessionMediaItemDao;
import com.cappielloantonio.tempo.model.Chronology;
import com.cappielloantonio.tempo.model.Download;
import com.cappielloantonio.tempo.model.DownloadPlaylistEntry;
import com.cappielloantonio.tempo.model.Favorite;
import com.cappielloantonio.tempo.model.LyricsCache;
import com.cappielloantonio.tempo.model.Queue;
import com.cappielloantonio.tempo.model.RecentSearch;
import com.cappielloantonio.tempo.model.PlaylistFolder;
import com.cappielloantonio.tempo.model.PlaylistFolderEntry;
import com.cappielloantonio.tempo.model.PlayLog;
import com.cappielloantonio.tempo.model.Scrobble;
import com.cappielloantonio.tempo.model.Server;
import com.cappielloantonio.tempo.model.SessionMediaItem;
import com.cappielloantonio.tempo.subsonic.models.Playlist;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@UnstableApi
@Database(
        version = 23,
        entities = {Queue.class, Server.class, RecentSearch.class, Download.class, Chronology.class, Favorite.class, SessionMediaItem.class, Playlist.class, LyricsCache.class, Scrobble.class, PlaylistFolder.class, PlaylistFolderEntry.class, DownloadPlaylistEntry.class, PlayLog.class},
        autoMigrations = {@AutoMigration(from = 10, to = 11), @AutoMigration(from = 11, to = 12)}
)
@TypeConverters({DateConverters.class})
public abstract class AppDatabase extends RoomDatabase {
    private final static String DB_NAME = "tempo_db";
    private static AppDatabase instance;

    static final Migration MIGRATION_12_13 = new Migration(12, 13) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `recent_search` ADD COLUMN `timestamp` INTEGER NOT NULL DEFAULT 0");
        }
    };

    static final Migration MIGRATION_13_14 = new Migration(13, 14) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `playlist` ADD COLUMN `songCount` INTEGER NOT NULL DEFAULT 0");
        }
    };

    // The tables did not change, but without a step here Room would wipe the database.
    static final Migration MIGRATION_14_15 = new Migration(14, 15) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
        }
    };

    static final Migration MIGRATION_15_16 = new Migration(15, 16) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `scrobble` (" +
                    "`dbId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`id` TEXT NOT NULL, " +
                    "`timestamp` INTEGER NOT NULL, " +
                    "`submission` INTEGER NOT NULL, " +
                    "`server` TEXT NOT NULL)");
        }
    };

    static final Migration MIGRATION_16_17 = new Migration(16, 17) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_folder` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`parent_id` INTEGER, " +
                    "`sort_order` INTEGER NOT NULL DEFAULT 0, " +
                    "`created_at` INTEGER NOT NULL DEFAULT 0, " +
                    "FOREIGN KEY(`parent_id`) REFERENCES `playlist_folder`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_folder_parent_id` ON `playlist_folder` (`parent_id`)");

            db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_folder_entry` (" +
                    "`playlist_id` TEXT NOT NULL, " +
                    "`folder_id` INTEGER, " +
                    "`sort_order` INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(`playlist_id`), " +
                    "FOREIGN KEY(`folder_id`) REFERENCES `playlist_folder`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_folder_entry_folder_id` ON `playlist_folder_entry` (`folder_id`)");
        }
    };

    static final Migration MIGRATION_17_18 = new Migration(17, 18) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `server_new` (" +
                    "`id` TEXT NOT NULL, " +
                    "`server_name` TEXT NOT NULL, " +
                    "`username` TEXT NOT NULL, " +
                    "`address` TEXT NOT NULL, " +
                    "`local_address` TEXT, " +
                    "`timestamp` INTEGER NOT NULL, " +
                    "`low_security` INTEGER NOT NULL DEFAULT false, " +
                    "PRIMARY KEY(`id`))");
            db.execSQL("INSERT INTO `server_new` (`id`, `server_name`, `username`, `address`, `local_address`, `timestamp`, `low_security`) " +
                    "SELECT `id`, `server_name`, `username`, `address`, `local_address`, `timestamp`, `low_security` FROM `server`");
            db.execSQL("DROP TABLE `server`");
            db.execSQL("ALTER TABLE `server_new` RENAME TO `server`");
        }
    };

    static final Migration MIGRATION_18_19 = new Migration(18, 19) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `download` ADD COLUMN `playlist_position` INTEGER NOT NULL DEFAULT -1");
        }
    };

    // Playlist membership moves out of the download row so a track can belong to several playlists.
    static final Migration MIGRATION_19_20 = new Migration(19, 20) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `download_playlist` (" +
                    "`download_id` TEXT NOT NULL, " +
                    "`playlist_id` TEXT NOT NULL, " +
                    "`playlist_name` TEXT, " +
                    "`position` INTEGER NOT NULL DEFAULT -1, " +
                    "PRIMARY KEY(`download_id`, `playlist_id`))");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_playlist_playlist_id` ON `download_playlist` (`playlist_id`)");
            db.execSQL("INSERT OR IGNORE INTO `download_playlist` (`download_id`, `playlist_id`, `playlist_name`, `position`) " +
                    "SELECT `id`, `playlist_id`, `playlist_name`, `playlist_position` FROM `download` WHERE `playlist_id` IS NOT NULL");
        }
    };

    // Recent searches can also be an artist, album or music video opened from the results.
    static final Migration MIGRATION_20_21 = new Migration(20, 21) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `recent_search` ADD COLUMN `type` TEXT NOT NULL DEFAULT 'query'");
            db.execSQL("ALTER TABLE `recent_search` ADD COLUMN `payload` TEXT");
        }
    };

    // Playlist folders can be pinned to the top of the Playlists tab.
    static final Migration MIGRATION_21_22 = new Migration(21, 22) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `playlist_folder` ADD COLUMN `pinned` INTEGER NOT NULL DEFAULT 0");
        }
    };

    // A log of every counted play, for the Home screen's Flashback, Best of and Your top songs.
    static final Migration MIGRATION_22_23 = new Migration(22, 23) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `play_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`song_id` TEXT NOT NULL, `title` TEXT, `artist` TEXT, `artist_id` TEXT, `album` TEXT, `album_id` TEXT, " +
                    "`cover_art_id` TEXT, `duration` INTEGER NOT NULL, `played_at` INTEGER NOT NULL, `server` TEXT)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_log_played_at` ON `play_log` (`played_at`)");
        }
    };

    public static synchronized AppDatabase getInstance() {
        if (instance == null) {
            instance = Room.databaseBuilder(App.getContext(), AppDatabase.class, DB_NAME)
                    .addMigrations(MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23)
                    .fallbackToDestructiveMigration()
                    .build();
        }

        return instance;
    }

    public abstract QueueDao queueDao();

    public abstract ServerDao serverDao();

    public abstract RecentSearchDao recentSearchDao();

    public abstract DownloadDao downloadDao();

    public abstract ChronologyDao chronologyDao();

    public abstract FavoriteDao favoriteDao();

    public abstract SessionMediaItemDao sessionMediaItemDao();

    public abstract PlaylistDao playlistDao();

    public abstract LyricsDao lyricsDao();

    public abstract ScrobbleDao scrobbleDao();

    public abstract PlaylistFolderDao playlistFolderDao();

    public abstract PlayLogDao playLogDao();
}
