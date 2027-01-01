package com.cappielloantonio.tempo.util

import androidx.media3.common.Player
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.model.HomeSector
import com.cappielloantonio.tempo.subsonic.models.OpenSubsonicExtension
import com.google.gson.Gson


object Preferences {
    const val THEME = "theme"
    private const val SERVER = "server"
    private const val USER = "user"
    private const val PASSWORD = "password"
    private const val TOKEN = "token"
    private const val SALT = "salt"
    private const val LOW_SECURITY = "low_security"
    private const val BATTERY_OPTIMIZATION = "battery_optimization"
    private const val SERVER_ID = "server_id"
    private const val ACTIVE_MUSIC_FOLDER = "active_music_folder"
    private const val TOP_SONGS_DEFAULT_HIDDEN = "top_songs_default_hidden_applied"
    private const val ARTIST_TAB_ALL_ARTISTS = "artist_tab_all_artists"
    private const val OPEN_SUBSONIC = "open_subsonic"
    private const val SHOW_SONG_PLAY_COUNT = "show_song_play_count"
    private const val SHOW_TOP_SONG_INDICATOR = "show_top_song_indicator"
    private const val SLEEP_TIMER_END = "sleep_timer_end"
    private const val SLEEP_TIMER_MINUTES = "sleep_timer_minutes"
    private const val KOITO_SERVER_URL = "koito_server_url"
    private const val KOITO_API_KEY = "koito_api_key"
    private const val USE_KOITO_STATS = "use_koito_stats"
    private const val AUDIOMUSE_SERVER_URL = "audiomuse_server_url"
    private const val AUDIOMUSE_API_TOKEN = "audiomuse_api_token"
    private const val SIMILAR_ARTISTS_SOURCE = "similar_artists_source"
    private const val REWIND_TAB_ENABLED = "rewind_tab_enabled"
    private const val OPEN_SUBSONIC_EXTENSIONS = "open_subsonic_extensions"
    private const val LOCAL_ADDRESS = "local_address"
    private const val IN_USE_SERVER_ADDRESS = "in_use_server_address"
    private const val NEXT_SERVER_SWITCH = "next_server_switch"
    private const val PLAYBACK_SPEED = "playback_speed"
    private const val SKIP_SILENCE = "skip_silence"
    private const val SHUFFLE_MODE = "shuffle_mode"
    private const val REPEAT_MODE = "repeat_mode"
    private const val IMAGE_CACHE_SIZE = "image_cache_size"
    private const val STREAMING_CACHE_SIZE = "streaming_cache_size"
    private const val LANDSCAPE_ITEMS_PER_ROW = "landscape_items_per_row"
    private const val IMAGE_SIZE = "image_size"
    private const val MAX_BITRATE_WIFI = "max_bitrate_wifi"
    private const val MAX_BITRATE_MOBILE = "max_bitrate_mobile"
    private const val AUDIO_TRANSCODE_FORMAT_WIFI = "audio_transcode_format_wifi"
    private const val AUDIO_TRANSCODE_FORMAT_MOBILE = "audio_transcode_format_mobile"
    private const val WIFI_ONLY = "wifi_only"
    private const val DATA_SAVING_MODE = "data_saving_mode"
    private const val SERVER_UNREACHABLE = "server_unreachable"
    private const val SYNC_STARRED_ARTISTS_FOR_OFFLINE_USE = "sync_starred_artists_for_offline_use"
    private const val SYNC_STARRED_ALBUMS_FOR_OFFLINE_USE = "sync_starred_albums_for_offline_use"
    private const val SYNC_STARRED_TRACKS_FOR_OFFLINE_USE = "sync_starred_tracks_for_offline_use"
    private const val QUEUE_SYNCING = "queue_syncing"
    private const val QUEUE_SYNCING_COUNTDOWN = "queue_syncing_countdown"
    private const val ROUNDED_CORNER = "rounded_corner"
    private const val ROUNDED_CORNER_SIZE = "rounded_corner_size"
    private const val PODCAST_SECTION_VISIBILITY = "podcast_section_visibility"
    private const val RADIO_SECTION_VISIBILITY = "radio_section_visibility"
    private const val AUTO_DOWNLOAD_LYRICS = "auto_download_lyrics"
    private const val LYRICS_ROMANIZATION = "lyrics_romanization"
    private const val LYRICS_IMMERSIVE_DELAY = "lyrics_immersive_delay"
    const val LYRICS_IMMERSIVE_DELAY_DEFAULT = 4
    const val LYRICS_IMMERSIVE_DELAY_MAX = 10
    private const val TRANSLATION_PROVIDER = "translation_provider"
    private const val TRANSLATION_API_KEY = "translation_api_key"
    private const val TRANSLATION_TARGET_LANGUAGE = "translation_target_language"
    private const val TRANSLATION_MODEL = "translation_model"
    private const val TRANSLATION_API_URL = "translation_api_url"
    private const val MUSIC_DIRECTORY_SECTION_VISIBILITY = "music_directory_section_visibility"
    private const val REPLAY_GAIN_MODE = "replay_gain_mode"
    private const val AUDIO_TRANSCODE_PRIORITY = "audio_transcode_priority"
    private const val STREAMING_CACHE_STORAGE = "streaming_cache_storage"
    private const val DOWNLOAD_STORAGE = "download_storage"
    private const val DOWNLOAD_DIRECTORY_URI = "download_directory_uri"
    private const val DEFAULT_DOWNLOAD_VIEW_TYPE = "default_download_view_type"
    private const val AUDIO_TRANSCODE_DOWNLOAD = "audio_transcode_download"
    private const val AUDIO_TRANSCODE_DOWNLOAD_PRIORITY = "audio_transcode_download_priority"
    private const val MAX_BITRATE_DOWNLOAD = "max_bitrate_download"
    private const val AUDIO_TRANSCODE_FORMAT_DOWNLOAD = "audio_transcode_format_download"
    private const val SHARE = "share"
    private const val SCROBBLING = "scrobbling"
    private const val SCROBBLE_THRESHOLD = "scrobble_threshold"
    private const val ESTIMATE_CONTENT_LENGTH = "estimate_content_length"
    private const val BUFFERING_STRATEGY = "buffering_strategy"
    private const val SKIP_MIN_STAR_RATING = "skip_min_star_rating"
    private const val MIN_STAR_RATING = "min_star_rating"
    private const val ALWAYS_ON_DISPLAY = "always_on_display"
    private const val AUDIO_QUALITY_PER_ITEM = "audio_quality_per_item"
    private const val HOME_SECTOR_LIST = "home_sector_list"
    private const val SONG_RATING_PER_ITEM = "song_rating_per_item"
    private const val RATING_PER_ITEM = "rating_per_item"
    private const val NEXT_UPDATE_CHECK = "next_update_check"
    private const val GITHUB_UPDATE_CHECK = "github_update_check"
    private const val CONTINUOUS_PLAY = "continuous_play"
    private const val LAST_INSTANT_MIX = "last_instant_mix"
    private const val ALLOW_PLAYLIST_DUPLICATES = "allow_playlist_duplicates"
    private const val HOME_SORT_PLAYLISTS = "home_sort_playlists"
    private const val PLAYLISTS_SORT = "playlists_sort"
    private const val PLAYLISTS_GRID = "playlists_grid"
    private const val LIKED_SORT = "liked_sort"
    private const val DEFAULT_HOME_SORT_PLAYLISTS_SORT_ORDER = Constants.PLAYLIST_ORDER_BY_NAME
    private const val EQUALIZER_ENABLED = "equalizer_enabled"
    private const val EQUALIZER_BAND_LEVELS = "equalizer_band_levels"
    private const val EQUALIZER_CUSTOM_PRESETS = "equalizer_custom_presets"
    private const val RECENT_PLAYLISTS = "recent_playlists"
    /** Enough for Add to Playlist's "Recently updated" row. */
    private const val RECENT_PLAYLISTS_KEPT = 10
    private const val ADD_TO_PLAYLIST_OPEN_FOLDERS = "add_to_playlist_open_folders"
    /** Followed by the server id. */
    private const val PINNED_RADIO_STATIONS = "pinned_radio_stations_"
    private const val EQUALIZER_ACTIVE_PRESET = "equalizer_active_preset"
    private const val EQUALIZER_CAPABILITIES = "equalizer_capabilities"
    private const val EQUALIZER_AUTO_BY_GENRE = "equalizer_auto_by_genre"
    private const val EQUALIZER_DEFAULT_PRESET = "equalizer_default_preset"
    private const val ALBUM_DETAIL = "album_detail"
    private const val ALBUM_SORT_ORDER = "album_sort_order"
    private const val DEFAULT_ALBUM_SORT_ORDER = Constants.ALBUM_ORDER_BY_NAME
    private const val ARTIST_SORT_BY_ALBUM_COUNT= "artist_sort_by_album_count"
    private const val SORT_SEARCH_CHRONOLOGICALLY= "sort_search_chronologically"
    private const val ARTIST_DISPLAY_BIOGRAPHY= "artist_display_biography"
    private const val NETWORK_PING_TIMEOUT = "network_ping_timeout_base"
    private const val DOCK_ITEMS = "dock_items"
    private const val DOCK_COLLAPSIBLE_NAV = "dock_collapsible_nav"
    private const val DOCK_COLLAPSIBLE_PLAYER = "dock_collapsible_player"
    private const val ACCENT_COLOR = "accent_color"
    private const val NOW_PLAYING_METADATA = "now_playing_metadata"
    private const val PLAY_NEXT_BEHAVIOR = "play_next_behavior"
    const val PLAY_NEXT_BEHAVIOR_TOP = "top"
    const val PLAY_NEXT_BEHAVIOR_SEQUENTIAL = "sequential"
    private const val METADATA_ALIGNMENT = "metadata_alignment"
    const val METADATA_ALIGNMENT_LEFT = "left"
    const val METADATA_ALIGNMENT_CENTER = "center"
    const val METADATA_ALIGNMENT_RIGHT = "right"
    private const val HOME_SCREEN_TITLE = "home_screen_title"
    private const val HOME_SCREEN_TITLE_ENABLED = "home_screen_title_enabled"
    private const val ARTIST_CATALOGUE_LIST_MODE = "artist_catalogue_list_mode"
    const val POPINN_SERVER_URL = "popinn_server_url"
    const val POPINN_EMAIL = "popinn_email"
    const val POPINN_PASSWORD = "popinn_password"
    const val POPINN_TEST_CONNECTION = "popinn_test_connection"
    private const val MUSIC_VIDEO_CATALOGUE_SORT = "music_video_catalogue_sort"
    const val MUSIC_VIDEO_SORT_ALPHABETICAL = "alphabetical"
    const val MUSIC_VIDEO_SORT_DATE_ADDED = "date_added"


    /** The library (music folder) the whole app is scoped to, or null for all. */
    @JvmStatic
    fun getActiveMusicFolderId(): String? {
        return App.getInstance().preferences.getString(ACTIVE_MUSIC_FOLDER, null)
    }

    @JvmStatic
    fun setActiveMusicFolderId(id: String?) {
        App.getInstance().preferences.edit().putString(ACTIVE_MUSIC_FOLDER, id).apply()
    }

    /** When true, the Artists tab lists all artists (incl. track/featured), not just album artists. */
    @JvmStatic
    fun isArtistTabAllArtists(): Boolean {
        return App.getInstance().preferences.getBoolean(ARTIST_TAB_ALL_ARTISTS, false)
    }

    /** One-time flag so "This week's top songs" is hidden once for existing installs. */
    @JvmStatic
    fun isTopSongsDefaultHiddenApplied(): Boolean {
        return App.getInstance().preferences.getBoolean(TOP_SONGS_DEFAULT_HIDDEN, false)
    }

    @JvmStatic
    fun setTopSongsDefaultHiddenApplied(applied: Boolean) {
        App.getInstance().preferences.edit().putBoolean(TOP_SONGS_DEFAULT_HIDDEN, applied).apply()
    }

    @JvmStatic
    fun getServer(): String? {
        return App.getInstance().preferences.getString(SERVER, null)
    }

    @JvmStatic
    fun setServer(server: String?) {
        App.getInstance().preferences.edit().putString(SERVER, server).apply()
    }

    @JvmStatic
    fun getPopinnServerUrl(): String? {
        return App.getInstance().preferences.getString(POPINN_SERVER_URL, null)
    }

    @JvmStatic
    fun setPopinnServerUrl(url: String?) {
        App.getInstance().preferences.edit().putString(POPINN_SERVER_URL, url).apply()
    }

    @JvmStatic
    fun getPopinnEmail(): String? {
        return App.getInstance().preferences.getString(POPINN_EMAIL, null)
    }

    @JvmStatic
    fun setPopinnEmail(email: String?) {
        App.getInstance().preferences.edit().putString(POPINN_EMAIL, email).apply()
    }

    @JvmStatic
    fun getPopinnPassword(): String? {
        return App.getInstance().encryptedPreferences.getString(POPINN_PASSWORD, null)
    }

    @JvmStatic
    fun setPopinnPassword(password: String?) {
        App.getInstance().encryptedPreferences.edit().putString(POPINN_PASSWORD, password).apply()
    }

    @JvmStatic
    fun getMusicVideoCatalogueSort(): String {
        return App.getInstance().preferences
            .getString(MUSIC_VIDEO_CATALOGUE_SORT, MUSIC_VIDEO_SORT_ALPHABETICAL)
            ?: MUSIC_VIDEO_SORT_ALPHABETICAL
    }

    @JvmStatic
    fun setMusicVideoCatalogueSort(sort: String) {
        App.getInstance().preferences.edit().putString(MUSIC_VIDEO_CATALOGUE_SORT, sort).apply()
    }

    @JvmStatic
    fun getNetworkPingTimeout(): Int {
        val timeoutString = App.getInstance().preferences.getString(NETWORK_PING_TIMEOUT, "2") ?: "2"
        return (timeoutString.toIntOrNull() ?: 2).coerceAtLeast(1)
    }

    @JvmStatic
    fun setNetworkPingTimeout(pingTimeout: String?) {
        App.getInstance().preferences.edit().putString(NETWORK_PING_TIMEOUT, pingTimeout).apply()
    }

    

    @JvmStatic
    fun getUser(): String? {
        return App.getInstance().preferences.getString(USER, null)
    }

    @JvmStatic
    fun setUser(user: String?) {
        App.getInstance().preferences.edit().putString(USER, user).apply()
    }

    @JvmStatic
    fun getPassword(): String? {
        return App.getInstance().encryptedPreferences.getString(PASSWORD, null)
    }

    @JvmStatic
    fun setPassword(password: String?) {
        App.getInstance().encryptedPreferences.edit().putString(PASSWORD, password).apply()
        val serverId = getServerId()
        if (serverId != null && password != null) {
            App.getInstance().encryptedPreferences.edit()
                .putString("password_$serverId", password).apply()
        }
    }

    @JvmStatic
    fun getPasswordForServer(serverId: String): String? {
        return App.getInstance().encryptedPreferences.getString("password_$serverId", null)
    }

    @JvmStatic
    fun removePasswordForServer(serverId: String) {
        App.getInstance().encryptedPreferences.edit().remove("password_$serverId").apply()
    }

    @JvmStatic
    fun getToken(): String? {
        return App.getInstance().encryptedPreferences.getString(TOKEN, null)
    }

    @JvmStatic
    fun setToken(token: String?) {
        App.getInstance().encryptedPreferences.edit().putString(TOKEN, token).apply()
    }

    @JvmStatic
    fun getSalt(): String? {
        return App.getInstance().encryptedPreferences.getString(SALT, null)
    }

    @JvmStatic
    fun setSalt(salt: String?) {
        App.getInstance().encryptedPreferences.edit().putString(SALT, salt).apply()
    }

    @JvmStatic
    fun isLowScurity(): Boolean {
        return App.getInstance().preferences.getBoolean(LOW_SECURITY, false)
    }

    @JvmStatic
    fun setLowSecurity(isLowSecurity: Boolean) {
        App.getInstance().preferences.edit().putBoolean(LOW_SECURITY, isLowSecurity).apply()
    }

    @JvmStatic
    fun getServerId(): String? {
        return App.getInstance().preferences.getString(SERVER_ID, null)
    }

    @JvmStatic
    fun setServerId(serverId: String?) {
        App.getInstance().preferences.edit().putString(SERVER_ID, serverId).apply()
    }

    @JvmStatic
    fun isOpenSubsonic(): Boolean {
        return App.getInstance().preferences.getBoolean(OPEN_SUBSONIC, false)
    }

    @JvmStatic
    fun showSongPlayCount(): Boolean {
        return App.getInstance().preferences.getBoolean(SHOW_SONG_PLAY_COUNT, true)
    }

    @JvmStatic
    fun showTopSongIndicator(): Boolean {
        return App.getInstance().preferences.getBoolean(SHOW_TOP_SONG_INDICATOR, true)
    }

    /** Epoch millis at which the sleep timer pauses playback, or 0 when no timer is set. */
    @JvmStatic
    fun getSleepTimerEnd(): Long {
        return App.getInstance().preferences.getLong(SLEEP_TIMER_END, 0)
    }

    @JvmStatic
    fun setSleepTimerEnd(endMillis: Long) {
        App.getInstance().preferences.edit().putLong(SLEEP_TIMER_END, endMillis).apply()
    }

    /** The duration in minutes the active sleep timer was set to, or 0 when none is set. */
    @JvmStatic
    fun getSleepTimerMinutes(): Int {
        return App.getInstance().preferences.getInt(SLEEP_TIMER_MINUTES, 0)
    }

    @JvmStatic
    fun setSleepTimerMinutes(minutes: Int) {
        App.getInstance().preferences.edit().putInt(SLEEP_TIMER_MINUTES, minutes).apply()
    }

    @JvmStatic
    fun getKoitoServerUrl(): String? {
        return App.getInstance().preferences.getString(KOITO_SERVER_URL, null)
    }

    @JvmStatic
    fun getKoitoApiKey(): String? {
        return App.getInstance().encryptedPreferences.getString(KOITO_API_KEY, null)
    }

    @JvmStatic
    fun setKoitoApiKey(apiKey: String?) {
        App.getInstance().encryptedPreferences.edit().putString(KOITO_API_KEY, apiKey).apply()
    }

    @JvmStatic
    fun getAudioMuseServerUrl(): String? {
        return App.getInstance().preferences.getString(AUDIOMUSE_SERVER_URL, null)
    }

    @JvmStatic
    fun getAudioMuseApiToken(): String? {
        return App.getInstance().encryptedPreferences.getString(AUDIOMUSE_API_TOKEN, null)
    }

    @JvmStatic
    fun setAudioMuseApiToken(apiToken: String?) {
        App.getInstance().encryptedPreferences.edit().putString(AUDIOMUSE_API_TOKEN, apiToken).apply()
    }

    /** True when similar artists should come from AudioMuse-AI rather than the music server. */
    @JvmStatic
    fun useAudioMuseSimilarArtists(): Boolean {
        return App.getInstance().preferences.getString(SIMILAR_ARTISTS_SOURCE, "server") == "audiomuse"
    }

    /** When true (and Koito is configured), album/artist play stats come from Koito instead of the server. */
    @JvmStatic
    fun useKoitoStats(): Boolean {
        return App.getInstance().preferences.getBoolean(USE_KOITO_STATS, false)
    }

    @JvmStatic
    fun isRewindTabEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(REWIND_TAB_ENABLED, false)
    }

    @JvmStatic
    fun isNavDockCollapsible(): Boolean {
        return App.getInstance().preferences.getBoolean(DOCK_COLLAPSIBLE_NAV, false)
    }

    @JvmStatic
    fun isMiniPlayerCollapsible(): Boolean {
        return App.getInstance().preferences.getBoolean(DOCK_COLLAPSIBLE_PLAYER, false)
    }

    @JvmStatic
    fun setOpenSubsonic(isOpenSubsonic: Boolean) {
        App.getInstance().preferences.edit().putBoolean(OPEN_SUBSONIC, isOpenSubsonic).apply()
    }

    @JvmStatic
    fun getOpenSubsonicExtensions(): String? {
        return App.getInstance().preferences.getString(OPEN_SUBSONIC_EXTENSIONS, null)
    }

    @JvmStatic
    fun setOpenSubsonicExtensions(extension: List<OpenSubsonicExtension>) {
        App.getInstance().preferences.edit().putString(OPEN_SUBSONIC_EXTENSIONS, Gson().toJson(extension)).apply()
    }

    @JvmStatic
    fun isAutoDownloadLyricsEnabled(): Boolean {
        val preferences = App.getInstance().preferences

        if (preferences.contains(AUTO_DOWNLOAD_LYRICS)) {
            return preferences.getBoolean(AUTO_DOWNLOAD_LYRICS, false)
        }

        return false
    }

    @JvmStatic
    fun setAutoDownloadLyricsEnabled(isEnabled: Boolean) {
        App.getInstance().preferences.edit()
            .putBoolean(AUTO_DOWNLOAD_LYRICS, isEnabled)
            .apply()
    }

    @JvmStatic
    fun isLyricsRomanizationEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(LYRICS_ROMANIZATION, false)
    }

    @JvmStatic
    fun setLyricsRomanizationEnabled(isEnabled: Boolean) {
        App.getInstance().preferences.edit()
            .putBoolean(LYRICS_ROMANIZATION, isEnabled)
            .apply()
    }

    /** Seconds without a touch before the lyrics hide the player controls; 0 never hides them. */
    @JvmStatic
    fun getLyricsImmersiveDelaySeconds(): Int =
        App.getInstance().preferences.getInt(LYRICS_IMMERSIVE_DELAY, LYRICS_IMMERSIVE_DELAY_DEFAULT)
            .coerceIn(0, LYRICS_IMMERSIVE_DELAY_MAX)

    @JvmStatic
    fun setLyricsImmersiveDelaySeconds(seconds: Int) {
        App.getInstance().preferences.edit()
            .putInt(LYRICS_IMMERSIVE_DELAY, seconds.coerceIn(0, LYRICS_IMMERSIVE_DELAY_MAX))
            .apply()
    }

    @JvmStatic
    fun getTranslationProvider(): String {
        return App.getInstance().preferences.getString(TRANSLATION_PROVIDER, "openrouter") ?: "openrouter"
    }

    @JvmStatic
    fun setTranslationProvider(provider: String) {
        App.getInstance().preferences.edit().putString(TRANSLATION_PROVIDER, provider).apply()
    }

    @JvmStatic
    fun getTranslationApiKey(): String? {
        val app = App.getInstance()
        val encrypted = app.encryptedPreferences.getString(TRANSLATION_API_KEY, null)
        if (!encrypted.isNullOrEmpty()) return encrypted
        val plain = app.preferences.getString(TRANSLATION_API_KEY, null)
        if (!plain.isNullOrEmpty() && app.encryptedPreferences !== app.preferences) {
            app.encryptedPreferences.edit().putString(TRANSLATION_API_KEY, plain).apply()
            app.preferences.edit().remove(TRANSLATION_API_KEY).apply()
        }
        return plain
    }

    @JvmStatic
    fun setTranslationApiKey(apiKey: String?) {
        val app = App.getInstance()
        app.encryptedPreferences.edit().putString(TRANSLATION_API_KEY, apiKey).apply()
        if (app.encryptedPreferences !== app.preferences) {
            app.preferences.edit().remove(TRANSLATION_API_KEY).apply()
        }
    }

    @JvmStatic
    fun getTranslationTargetLanguage(): String? {
        return App.getInstance().preferences.getString(TRANSLATION_TARGET_LANGUAGE, "en")
    }

    @JvmStatic
    fun setTranslationTargetLanguage(language: String) {
        App.getInstance().preferences.edit().putString(TRANSLATION_TARGET_LANGUAGE, language).apply()
    }

    @JvmStatic
    fun getTranslationModel(): String? {
        return App.getInstance().preferences.getString(TRANSLATION_MODEL, null)
    }

    @JvmStatic
    fun setTranslationModel(model: String?) {
        App.getInstance().preferences.edit().putString(TRANSLATION_MODEL, model).apply()
    }

    @JvmStatic
    fun getTranslationApiUrl(): String? {
        return App.getInstance().preferences.getString(TRANSLATION_API_URL, null)
    }

    @JvmStatic
    fun setTranslationApiUrl(url: String?) {
        App.getInstance().preferences.edit().putString(TRANSLATION_API_URL, url).apply()
    }

    @JvmStatic
    fun getLocalAddress(): String? {
        return App.getInstance().preferences.getString(LOCAL_ADDRESS, null)
    }

    @JvmStatic
    fun setLocalAddress(address: String?) {
        App.getInstance().preferences.edit().putString(LOCAL_ADDRESS, address).apply()
    }

    @JvmStatic
    fun getInUseServerAddress(): String? {
        return App.getInstance().preferences.getString(IN_USE_SERVER_ADDRESS, null)
            ?.takeIf { it.isNotBlank() }
            ?: getServer()
    }

    @JvmStatic
    fun isInUseServerAddressLocal(): Boolean {
        return getInUseServerAddress() == getLocalAddress()
    }

    @JvmStatic
    fun switchInUseServerAddress() {
        val inUseAddress = if (getInUseServerAddress() == getServer()) getLocalAddress() else getServer()
        App.getInstance().preferences.edit().putString(IN_USE_SERVER_ADDRESS, inUseAddress).apply()
    }

    @JvmStatic
    fun isServerSwitchable(): Boolean {
        return App.getInstance().preferences.getLong(
                NEXT_SERVER_SWITCH, 0
        ) + 15000 < System.currentTimeMillis() && !getServer().isNullOrEmpty() && !getLocalAddress().isNullOrEmpty()
    }

    @JvmStatic
    fun setServerSwitchableTimer() {
        App.getInstance().preferences.edit().putLong(NEXT_SERVER_SWITCH, System.currentTimeMillis()).apply()
    }

    @JvmStatic
    fun askForOptimization(): Boolean {
        return App.getInstance().preferences.getBoolean(BATTERY_OPTIMIZATION, true)
    }

    @JvmStatic
    fun dontAskForOptimization() {
        App.getInstance().preferences.edit().putBoolean(BATTERY_OPTIMIZATION, false).apply()
    }

    @JvmStatic
    fun getPlaybackSpeed(): Float {
        return App.getInstance().preferences.getFloat(PLAYBACK_SPEED, 1f)
    }

    @JvmStatic
    fun setPlaybackSpeed(playbackSpeed: Float) {
        App.getInstance().preferences.edit().putFloat(PLAYBACK_SPEED, playbackSpeed).apply()
    }

    @JvmStatic
    fun isSkipSilenceMode(): Boolean {
        return App.getInstance().preferences.getBoolean(SKIP_SILENCE, false)
    }

    @JvmStatic
    fun setSkipSilenceMode(isSkipSilenceMode: Boolean) {
        App.getInstance().preferences.edit().putBoolean(SKIP_SILENCE, isSkipSilenceMode).apply()
    }

    @JvmStatic
    fun isShuffleModeEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(SHUFFLE_MODE, false)
    }

    @JvmStatic
    fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        App.getInstance().preferences.edit().putBoolean(SHUFFLE_MODE, shuffleModeEnabled).apply()
    }

    @JvmStatic
    fun getRepeatMode(): Int {
        return App.getInstance().preferences.getInt(REPEAT_MODE, Player.REPEAT_MODE_OFF)
    }

    @JvmStatic
    fun setRepeatMode(repeatMode: Int) {
        App.getInstance().preferences.edit().putInt(REPEAT_MODE, repeatMode).apply()
    }

    @JvmStatic
    fun getImageCacheSize(): Int {
        return App.getInstance().preferences.getString(IMAGE_CACHE_SIZE, "500")!!.toInt()
    }

    @JvmStatic
    fun getLandscapeItemsPerRow(): Int {
        return App.getInstance().preferences.getString(LANDSCAPE_ITEMS_PER_ROW, "4")!!.toInt()
    }

    @JvmStatic
    fun getImageSize(): Int {
        return App.getInstance().preferences.getString(IMAGE_SIZE, "-1")!!.toInt()
    }

    @JvmStatic
    fun getStreamingCacheSize(): Long {
        return App.getInstance().preferences.getString(STREAMING_CACHE_SIZE, "256")!!.toLong()
    }

    @JvmStatic
    fun getMaxBitrateWifi(): String {
        return App.getInstance().preferences.getString(MAX_BITRATE_WIFI, "0")!!
    }

    @JvmStatic
    fun getMaxBitrateMobile(): String {
        return App.getInstance().preferences.getString(MAX_BITRATE_MOBILE, "0")!!
    }

    @JvmStatic
    fun getAudioTranscodeFormatWifi(): String {
        return App.getInstance().preferences.getString(AUDIO_TRANSCODE_FORMAT_WIFI, "raw")!!
    }

    @JvmStatic
    fun getAudioTranscodeFormatMobile(): String {
        return App.getInstance().preferences.getString(AUDIO_TRANSCODE_FORMAT_MOBILE, "raw")!!
    }

    @JvmStatic
    fun isWifiOnly(): Boolean {
        return App.getInstance().preferences.getBoolean(WIFI_ONLY, false)
    }

    @JvmStatic
    fun isDataSavingMode(): Boolean {
        return App.getInstance().preferences.getBoolean(DATA_SAVING_MODE, false)
    }

    @JvmStatic
    fun setDataSavingMode(isDataSavingModeEnabled: Boolean) {
        App.getInstance().preferences.edit().putBoolean(DATA_SAVING_MODE, isDataSavingModeEnabled)
                .apply()
    }

    @JvmStatic
    fun isStarredArtistsSyncEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(SYNC_STARRED_ARTISTS_FOR_OFFLINE_USE, false)
    }

    @JvmStatic
    fun setStarredArtistsSyncEnabled(isStarredSyncEnabled: Boolean) {
        App.getInstance().preferences.edit().putBoolean(
                SYNC_STARRED_ARTISTS_FOR_OFFLINE_USE, isStarredSyncEnabled
        ).apply()
    }

    @JvmStatic
    fun isStarredAlbumsSyncEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(SYNC_STARRED_ALBUMS_FOR_OFFLINE_USE, false)
    }

    @JvmStatic
    fun setStarredAlbumsSyncEnabled(isStarredSyncEnabled: Boolean) {
        App.getInstance().preferences.edit().putBoolean(
                SYNC_STARRED_ALBUMS_FOR_OFFLINE_USE, isStarredSyncEnabled
        ).apply()
    }

    @JvmStatic
    fun isStarredSyncEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(SYNC_STARRED_TRACKS_FOR_OFFLINE_USE, false)
    }

    @JvmStatic
    fun setStarredSyncEnabled(isStarredSyncEnabled: Boolean) {
        App.getInstance().preferences.edit().putBoolean(
                SYNC_STARRED_TRACKS_FOR_OFFLINE_USE, isStarredSyncEnabled
        ).apply()
    }

    @JvmStatic
    fun showServerUnreachableDialog(): Boolean {
        return App.getInstance().preferences.getLong(
                SERVER_UNREACHABLE, 0
        ) + 86400000 < System.currentTimeMillis()
    }

    @JvmStatic
    fun setServerUnreachableDatetime() {
        App.getInstance().preferences.edit().putLong(SERVER_UNREACHABLE, System.currentTimeMillis()).apply()
    }

    @JvmStatic
    fun isSyncronizationEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(QUEUE_SYNCING, false)
    }

    @JvmStatic
    fun getSyncCountdownTimer(): Int {
        return App.getInstance().preferences.getString(QUEUE_SYNCING_COUNTDOWN, "5")!!.toInt()
    }

    @JvmStatic
    fun isCornerRoundingEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(ROUNDED_CORNER, false)
    }

    @JvmStatic
    fun getRoundedCornerSize(): Int {
        return App.getInstance().preferences.getString(ROUNDED_CORNER_SIZE, "12")!!.toInt()
    }

    @JvmStatic
    fun isPodcastSectionVisible(): Boolean {
        return App.getInstance().preferences.getBoolean(PODCAST_SECTION_VISIBILITY, true)
    }

    @JvmStatic
    fun setPodcastSectionHidden() {
        App.getInstance().preferences.edit().putBoolean(PODCAST_SECTION_VISIBILITY, false).apply()
    }

    @JvmStatic
    fun isRadioSectionVisible(): Boolean {
        return App.getInstance().preferences.getBoolean(RADIO_SECTION_VISIBILITY, true)
    }

    @JvmStatic
    fun setRadioSectionHidden() {
        App.getInstance().preferences.edit().putBoolean(RADIO_SECTION_VISIBILITY, false).apply()
    }

    @JvmStatic
    fun isMusicDirectorySectionVisible(): Boolean {
        return App.getInstance().preferences.getBoolean(MUSIC_DIRECTORY_SECTION_VISIBILITY, true)
    }

    @JvmStatic
    fun getReplayGainMode(): String? {
        return App.getInstance().preferences.getString(REPLAY_GAIN_MODE, "disabled")
    }

    @JvmStatic
    fun isServerPrioritized(): Boolean {
        return App.getInstance().preferences.getBoolean(AUDIO_TRANSCODE_PRIORITY, false)
    }

    @JvmStatic
    fun getStreamingCacheStoragePreference(): Int {
        return App.getInstance().preferences.getString(STREAMING_CACHE_STORAGE, "0")!!.toInt()
    }

    @JvmStatic
    fun setStreamingCacheStoragePreference(streamingCachePreference: Int) {
        return App.getInstance().preferences.edit().putString(
                STREAMING_CACHE_STORAGE,
                streamingCachePreference.toString()
        ).apply()
    }

    @JvmStatic
    fun getDownloadStoragePreference(): Int {
        return App.getInstance().preferences.getString(DOWNLOAD_STORAGE, "0")!!.toInt()
    }

    @JvmStatic
    fun setDownloadStoragePreference(storagePreference: Int) {
        return App.getInstance().preferences.edit().putString(
                DOWNLOAD_STORAGE,
                storagePreference.toString()
        ).apply()
    }

    @JvmStatic
    fun getDownloadDirectoryUri(): String? {
        return App.getInstance().preferences.getString(DOWNLOAD_DIRECTORY_URI, null)
    }

    @JvmStatic
    fun setDownloadDirectoryUri(uri: String?) {
        val current = App.getInstance().preferences.getString(DOWNLOAD_DIRECTORY_URI, null)
        if (current != uri) {
            ExternalDownloadMetadataStore.clear()
        }
        App.getInstance().preferences.edit().putString(DOWNLOAD_DIRECTORY_URI, uri).apply()
    }

    @JvmStatic
    fun getDefaultDownloadViewType(): String {
        return App.getInstance().preferences.getString(
                DEFAULT_DOWNLOAD_VIEW_TYPE,
                Constants.DOWNLOAD_TYPE_TRACK
        )!!
    }

    @JvmStatic
    fun setDefaultDownloadViewType(viewType: String) {
        return App.getInstance().preferences.edit().putString(
                DEFAULT_DOWNLOAD_VIEW_TYPE,
                viewType
        ).apply()
    }

    @JvmStatic
    fun preferTranscodedDownload(): Boolean {
        return App.getInstance().preferences.getBoolean(AUDIO_TRANSCODE_DOWNLOAD, false)
    }

    @JvmStatic
    fun isServerPrioritizedInTranscodedDownload(): Boolean {
        return App.getInstance().preferences.getBoolean(AUDIO_TRANSCODE_DOWNLOAD_PRIORITY, false)
    }

    @JvmStatic
    fun getBitrateTranscodedDownload(): String {
        return App.getInstance().preferences.getString(MAX_BITRATE_DOWNLOAD, "0")!!
    }

    @JvmStatic
    fun getAudioTranscodeFormatTranscodedDownload(): String {
        return App.getInstance().preferences.getString(AUDIO_TRANSCODE_FORMAT_DOWNLOAD, "raw")!!
    }

    @JvmStatic
    fun isSharingEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(SHARE, false)
    }

    @JvmStatic
    fun isScrobblingEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(SCROBBLING, true)
    }

    @JvmStatic
    fun getScrobbleThreshold(): Int {
        return App.getInstance().preferences.getInt(SCROBBLE_THRESHOLD, 90)
    }

    @JvmStatic
    fun setScrobbleThreshold(threshold: Int) {
        App.getInstance().preferences.edit().putInt(SCROBBLE_THRESHOLD, threshold).apply()
    }

    @JvmStatic
    fun askForEstimateContentLength(): Boolean {
        return App.getInstance().preferences.getBoolean(ESTIMATE_CONTENT_LENGTH, false)
    }

    @JvmStatic
    fun getBufferingStrategy(): Double {
        return App.getInstance().preferences.getString(BUFFERING_STRATEGY, "1")!!.toDouble()
    }

    @JvmStatic
    fun getMinStarRatingAccepted(): Int {
        return App.getInstance().preferences.getInt(MIN_STAR_RATING, 0)
    }

    @JvmStatic
    fun isDisplayAlwaysOn(): Boolean {
        return App.getInstance().preferences.getBoolean(ALWAYS_ON_DISPLAY, false)
    }

    @JvmStatic
    fun showAudioQuality(): Boolean {
        return App.getInstance().preferences.getBoolean(AUDIO_QUALITY_PER_ITEM, false)
    }

    @JvmStatic
    fun getHomeSectorList(): String? {
        return App.getInstance().preferences.getString(HOME_SECTOR_LIST, null)
    }

    @JvmStatic
    fun setHomeSectorList(extension: List<HomeSector>?) {
        App.getInstance().preferences.edit().putString(HOME_SECTOR_LIST, Gson().toJson(extension)).apply()
    }

    @JvmStatic
    fun showItemStarRating(): Boolean {
        return App.getInstance().preferences.getBoolean(SONG_RATING_PER_ITEM, false)
    }

    @JvmStatic
    fun showItemRating(): Boolean {
        return App.getInstance().preferences.getBoolean(RATING_PER_ITEM, false)
    }

    
    @JvmStatic
    fun isGithubUpdateEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(GITHUB_UPDATE_CHECK, true)
    }

    @JvmStatic
    fun showTempusUpdateDialog(): Boolean {
        return App.getInstance().preferences.getLong(
                NEXT_UPDATE_CHECK, 0
        ) + 86400000 < System.currentTimeMillis()
    }

    @JvmStatic
    fun setTempusUpdateReminder() {
        App.getInstance().preferences.edit().putLong(NEXT_UPDATE_CHECK, System.currentTimeMillis()).apply()
    }

    @JvmStatic
    fun isContinuousPlayEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(CONTINUOUS_PLAY, true)
    }

    @JvmStatic
    fun setLastInstantMix() {
        App.getInstance().preferences.edit().putLong(LAST_INSTANT_MIX, System.currentTimeMillis()).apply()
    }

    @JvmStatic
    fun isInstantMixUsable(): Boolean {
        return App.getInstance().preferences.getLong(
                LAST_INSTANT_MIX, 0
        ) + 5000 < System.currentTimeMillis()
    }

    @JvmStatic
    fun setAllowPlaylistDuplicates(allowDuplicates: Boolean) {
        return App.getInstance().preferences.edit().putString(
            ALLOW_PLAYLIST_DUPLICATES,
            allowDuplicates.toString()
        ).apply()
    }

    @JvmStatic
    fun allowPlaylistDuplicates(): Boolean {
        return App.getInstance().preferences.getBoolean(ALLOW_PLAYLIST_DUPLICATES, false)
    }

    @JvmStatic
    fun getHomeSortPlaylists(): String {
        return App.getInstance().preferences.getString(HOME_SORT_PLAYLISTS, DEFAULT_HOME_SORT_PLAYLISTS_SORT_ORDER) ?: DEFAULT_HOME_SORT_PLAYLISTS_SORT_ORDER
    }

        @JvmStatic
    fun getHomeSortPlaylists(sortOrder: String) {
        App.getInstance().preferences.edit().putString(HOME_SORT_PLAYLISTS, sortOrder).apply()
    }

    /** The Playlists tab's sort, by [PlaylistSort] name. */
    @JvmStatic
    fun getPlaylistsSort(): String? = App.getInstance().preferences.getString(PLAYLISTS_SORT, null)

    @JvmStatic
    fun setPlaylistsSort(sort: String) {
        App.getInstance().preferences.edit().putString(PLAYLISTS_SORT, sort).apply()
    }

    /** Liked Songs' sort, by [LikedSort] name. */
    @JvmStatic
    fun getLikedSort(): String? = App.getInstance().preferences.getString(LIKED_SORT, null)

    @JvmStatic
    fun setLikedSort(sort: String) {
        App.getInstance().preferences.edit().putString(LIKED_SORT, sort).apply()
    }

    @JvmStatic
    fun isPlaylistsGrid(): Boolean = App.getInstance().preferences.getBoolean(PLAYLISTS_GRID, false)

    @JvmStatic
    fun setPlaylistsGrid(grid: Boolean) {
        App.getInstance().preferences.edit().putBoolean(PLAYLISTS_GRID, grid).apply()
    }

    @JvmStatic
    fun setEqualizerEnabled(enabled: Boolean) {
        App.getInstance().preferences.edit().putBoolean(EQUALIZER_ENABLED, enabled).apply()
    }

    @JvmStatic
    fun isEqualizerEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(EQUALIZER_ENABLED, false)
    }

    @JvmStatic
    fun setEqualizerBandLevels(bandLevels: ShortArray) {
        val asString = bandLevels.joinToString(",")
        App.getInstance().preferences.edit().putString(EQUALIZER_BAND_LEVELS, asString).apply()
    }

    @JvmStatic
    fun getEqualizerBandLevels(bandCount: Short): ShortArray {
        val str = App.getInstance().preferences.getString(EQUALIZER_BAND_LEVELS, null)
        if (str.isNullOrBlank()) {
            return ShortArray(bandCount.toInt())
        }
        val parts = str.split(",")
        if (parts.size < bandCount) return ShortArray(bandCount.toInt())
        return ShortArray(bandCount.toInt()) { i -> parts[i].toShortOrNull() ?: 0 }
    }

    @JvmStatic
    fun getCustomEqualizerPresets(): MutableList<com.cappielloantonio.tempo.model.EqualizerPreset> {
        val json = App.getInstance().preferences.getString(EQUALIZER_CUSTOM_PRESETS, null)
        if (json.isNullOrBlank()) return mutableListOf()
        return try {
            // Array class instead of a TypeToken: R8 strips the token's generic signature in
            // release builds, which left the list full of LinkedTreeMaps.
            Gson().fromJson(json, Array<com.cappielloantonio.tempo.model.EqualizerPreset>::class.java)
                ?.toMutableList() ?: mutableListOf()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    @JvmStatic
    fun setCustomEqualizerPresets(presets: List<com.cappielloantonio.tempo.model.EqualizerPreset>) {
        App.getInstance().preferences.edit().putString(EQUALIZER_CUSTOM_PRESETS, Gson().toJson(presets)).apply()
    }

    /** Ids of the playlists tracks were last added to, most recent first (at most two). */
    @JvmStatic
    fun getRecentPlaylistIds(): List<String> {
        return App.getInstance().preferences.getString(RECENT_PLAYLISTS, null)
            ?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()
    }

    @JvmStatic
    fun addRecentPlaylistId(id: String) {
        val ids = (listOf(id) + getRecentPlaylistIds().filter { it != id }).take(RECENT_PLAYLISTS_KEPT)
        App.getInstance().preferences.edit().putString(RECENT_PLAYLISTS, ids.joinToString("\n")).apply()
    }

    /** The folders left open on Add to Playlist. */
    @JvmStatic
    fun getAddToPlaylistOpenFolders(): Set<Long> =
        App.getInstance().preferences.getStringSet(ADD_TO_PLAYLIST_OPEN_FOLDERS, null)
            ?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()

    @JvmStatic
    fun setAddToPlaylistOpenFolders(ids: Set<Long>) {
        App.getInstance().preferences.edit().putStringSet(ADD_TO_PLAYLIST_OPEN_FOLDERS, ids.map { it.toString() }.toSet()).apply()
    }

    /** The ids of the radio stations pinned on the server in use. */
    @JvmStatic
    fun getPinnedRadioStations(): Set<String> =
        App.getInstance().preferences.getStringSet(PINNED_RADIO_STATIONS + getServerId(), null) ?: emptySet()

    @JvmStatic
    fun setRadioStationPinned(id: String, pinned: Boolean) {
        val ids = getPinnedRadioStations()
        App.getInstance().preferences.edit()
            .putStringSet(PINNED_RADIO_STATIONS + getServerId(), if (pinned) ids + id else ids - id).apply()
    }

    @JvmStatic
    fun getActiveEqualizerPresetId(): String? {
        return App.getInstance().preferences.getString(EQUALIZER_ACTIVE_PRESET, null)
    }

    @JvmStatic
    fun setActiveEqualizerPresetId(id: String?) {
        App.getInstance().preferences.edit().putString(EQUALIZER_ACTIVE_PRESET, id).apply()
    }

    @JvmStatic
    fun setEqualizerCapabilitiesJson(json: String) {
        App.getInstance().preferences.edit().putString(EQUALIZER_CAPABILITIES, json).apply()
    }

    @JvmStatic
    fun getEqualizerCapabilitiesJson(): String? {
        return App.getInstance().preferences.getString(EQUALIZER_CAPABILITIES, null)
    }

    @JvmStatic
    fun isEqualizerAutoByGenre(): Boolean {
        return App.getInstance().preferences.getBoolean(EQUALIZER_AUTO_BY_GENRE, false)
    }

    @JvmStatic
    fun setEqualizerAutoByGenre(enabled: Boolean) {
        App.getInstance().preferences.edit().putBoolean(EQUALIZER_AUTO_BY_GENRE, enabled).apply()
    }

    @JvmStatic
    fun getDefaultEqualizerPresetId(): String? {
        return App.getInstance().preferences.getString(EQUALIZER_DEFAULT_PRESET, null)
    }

    @JvmStatic
    fun setDefaultEqualizerPresetId(id: String?) {
        App.getInstance().preferences.edit().putString(EQUALIZER_DEFAULT_PRESET, id).apply()
    }

    @JvmStatic
    fun showAlbumDetail(): Boolean {
        return App.getInstance().preferences.getBoolean(ALBUM_DETAIL, false)
    }
    
    @JvmStatic
    fun getAlbumSortOrder(): String {
        return App.getInstance().preferences.getString(ALBUM_SORT_ORDER, DEFAULT_ALBUM_SORT_ORDER) ?: DEFAULT_ALBUM_SORT_ORDER
    }

    @JvmStatic
    fun setAlbumSortOrder(sortOrder: String) {
        App.getInstance().preferences.edit().putString(ALBUM_SORT_ORDER, sortOrder).apply()
    }

    @JvmStatic
    fun getArtistSortOrder(): String {
        val sortByAlbumCount = App.getInstance().preferences.getBoolean(ARTIST_SORT_BY_ALBUM_COUNT, false)
        return if (sortByAlbumCount) Constants.ARTIST_ORDER_BY_ALBUM_COUNT
        else Constants.ARTIST_ORDER_BY_NAME
    }

    @JvmStatic
    fun isSearchSortingChronologicallyEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(SORT_SEARCH_CHRONOLOGICALLY, false)
    }

    @JvmStatic
    fun getArtistDisplayBiography(): Boolean {
        return App.getInstance().preferences.getBoolean(ARTIST_DISPLAY_BIOGRAPHY, true)
    }

    @JvmStatic
    fun setArtistDisplayBiography(displayBiographyEnabled: Boolean) {
        App.getInstance().preferences.edit().putBoolean(ARTIST_DISPLAY_BIOGRAPHY, displayBiographyEnabled).apply()
    }

    @JvmStatic
    fun getDockItems(): List<String> {
        val json = App.getInstance().preferences.getString(DOCK_ITEMS, null)
        if (json == null) {
            return listOf(
                Constants.DOCK_ITEM_HOME,
                Constants.DOCK_ITEM_SEARCH,
                Constants.DOCK_ITEM_SETTINGS
            )
        }
        return Gson().fromJson(json, object : com.google.gson.reflect.TypeToken<List<String>>() {}.type)
    }

    @JvmStatic
    fun setDockItems(items: List<String>) {
        App.getInstance().preferences.edit().putString(DOCK_ITEMS, Gson().toJson(items)).apply()
    }

    @JvmStatic
    fun getAccentColor(): Int {
        return App.getInstance().preferences.getInt(ACCENT_COLOR, -1)
    }

    @JvmStatic
    fun setAccentColor(color: Int) {
        App.getInstance().preferences.edit().putInt(ACCENT_COLOR, color).apply()
    }

    @JvmStatic
    fun getNowPlayingMetadata(): List<String> {
        val json = App.getInstance().preferences.getString(NOW_PLAYING_METADATA, null)
        if (json == null) {
            return listOf(
                Constants.METADATA_TITLE,
                Constants.METADATA_ARTIST,
                Constants.METADATA_ALBUM
            )
        }
        return Gson().fromJson(json, object : com.google.gson.reflect.TypeToken<List<String>>() {}.type)
    }

    @JvmStatic
    fun setNowPlayingMetadata(items: List<String>) {
        App.getInstance().preferences.edit().putString(NOW_PLAYING_METADATA, Gson().toJson(items)).apply()
    }

    @JvmStatic
    fun getPlayNextBehavior(): String {
        return App.getInstance().preferences.getString(PLAY_NEXT_BEHAVIOR, PLAY_NEXT_BEHAVIOR_TOP) ?: PLAY_NEXT_BEHAVIOR_TOP
    }

    @JvmStatic
    fun setPlayNextBehavior(behavior: String) {
        App.getInstance().preferences.edit().putString(PLAY_NEXT_BEHAVIOR, behavior).apply()
    }

    @JvmStatic
    fun getLastFmUser(): String? {
        return App.getInstance().preferences.getString(Constants.LAST_FM_USER, null)
    }

    @JvmStatic
    fun setLastFmUser(user: String?) {
        App.getInstance().preferences.edit().putString(Constants.LAST_FM_USER, user).apply()
    }

    @JvmStatic
    fun getLastFmApiKey(): String? {
        val app = App.getInstance()
        val encryptedPrefs = app.encryptedPreferences
        val plainPrefs = app.preferences

        val encryptedValue = encryptedPrefs.getString(Constants.LAST_FM_API_KEY, null)
        if (!encryptedValue.isNullOrEmpty()) {
            return encryptedValue
        }

        val plainValue = plainPrefs.getString(Constants.LAST_FM_API_KEY, null)
        if (!plainValue.isNullOrEmpty() && encryptedPrefs !== plainPrefs) {
            encryptedPrefs.edit().putString(Constants.LAST_FM_API_KEY, plainValue).apply()
            plainPrefs.edit().remove(Constants.LAST_FM_API_KEY).apply()
        }

        return plainValue
    }

    @JvmStatic
    fun setLastFmApiKey(apiKey: String?) {
        val app = App.getInstance()
        val encryptedPrefs = app.encryptedPreferences
        val plainPrefs = app.preferences

        encryptedPrefs.edit().putString(Constants.LAST_FM_API_KEY, apiKey).apply()
        setLastFmRejectedAt(0)

        if (encryptedPrefs !== plainPrefs) {
            plainPrefs.edit().remove(Constants.LAST_FM_API_KEY).apply()
        }
    }

    /** The app version whose "What's new" notes were last handled. */
    @JvmStatic
    fun getWhatsNewSeenVersion(): String? {
        return App.getInstance().preferences.getString(Constants.WHATS_NEW_SEEN_VERSION, null)
    }

    @JvmStatic
    fun setWhatsNewSeenVersion(version: String) {
        App.getInstance().preferences.edit().putString(Constants.WHATS_NEW_SEEN_VERSION, version).apply()
    }

    /** When Last.fm last refused the API key, or 0 while it accepts it. */
    @JvmStatic
    fun getLastFmRejectedAt(): Long {
        return App.getInstance().preferences.getLong(Constants.LAST_FM_REJECTED_AT, 0)
    }

    @JvmStatic
    fun setLastFmRejectedAt(time: Long) {
        val editor = App.getInstance().preferences.edit()
        // Not stored while accepted, so it doesn't look like a setting the user changed.
        if (time == 0L) editor.remove(Constants.LAST_FM_REJECTED_AT) else editor.putLong(Constants.LAST_FM_REJECTED_AT, time)
        editor.apply()
    }

    /** Null until ListenBrainz is set up; the username is all it needs. */
    @JvmStatic
    fun getListenBrainzUser(): String? {
        return App.getInstance().preferences.getString(Constants.LISTENBRAINZ_USER, null)?.trim()?.ifEmpty { null }
    }

    /** The source the user picked. Last.fm hands over to ListenBrainz while it can't be used. */
    @JvmStatic
    fun getScrobbleSource(): String {
        return App.getInstance().preferences.getString(Constants.SCROBBLE_SOURCE, null) ?: Constants.SCROBBLE_SOURCE_LASTFM
    }

    @JvmStatic
    fun getMetadataAlignment(): String {
        return App.getInstance().preferences.getString(METADATA_ALIGNMENT, METADATA_ALIGNMENT_CENTER) ?: METADATA_ALIGNMENT_CENTER
    }

    @JvmStatic
    fun setMetadataAlignment(alignment: String) {
        App.getInstance().preferences.edit().putString(METADATA_ALIGNMENT, alignment).apply()
    }

    @JvmStatic
    fun getHomeScreenTitle(): String {
        return App.getInstance().preferences.getString(HOME_SCREEN_TITLE, "Welcome Back, Sailor!") ?: "Welcome Back, Sailor!"
    }

    @JvmStatic
    fun isHomeScreenTitleEnabled(): Boolean {
        return App.getInstance().preferences.getBoolean(HOME_SCREEN_TITLE_ENABLED, true)
    }

    /** A title the user wrote for Home, or null for the stock greeting (Home then says "Home"). */
    @JvmStatic
    fun getCustomHomeTitle(): String? {
        if (!isHomeScreenTitleEnabled()) return null
        val title = getHomeScreenTitle().trim()
        return title.takeIf { it.isNotEmpty() && it != "Welcome Back, Sailor!" }
    }

    @JvmStatic
    fun isArtistCatalogueListMode(): Boolean {
        return App.getInstance().preferences.getBoolean(ARTIST_CATALOGUE_LIST_MODE, true)
    }

    @JvmStatic
    fun setArtistCatalogueListMode(listMode: Boolean) {
        App.getInstance().preferences.edit().putBoolean(ARTIST_CATALOGUE_LIST_MODE, listMode).apply()
    }

    /** Whether a See all page of [kind] (albums, artists, videos) shows rows rather than a grid. */
    @JvmStatic
    fun isSeeAllList(kind: String, default: Boolean): Boolean =
        App.getInstance().preferences.getBoolean("see_all_list_$kind", default)

    @JvmStatic
    fun setSeeAllList(kind: String, list: Boolean) {
        App.getInstance().preferences.edit().putBoolean("see_all_list_$kind", list).apply()
    }

}
