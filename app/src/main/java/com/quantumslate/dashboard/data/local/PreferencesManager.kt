package com.quantumslate.dashboard.data.local


import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.quantumslate.dashboard.data.insight.InsightPolicy
import com.quantumslate.dashboard.domain.display.KeepScreenOn
import com.quantumslate.dashboard.domain.display.NightWindow
import com.quantumslate.dashboard.domain.display.PageRotation
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PreferencesManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * Encrypted store for API keys and OAuth tokens.
     *
     * Opening it can fail permanently. The file's keyset is sealed by a key held in the
     * AndroidKeyStore, and that key is bound to this install: it is never backed up and is
     * destroyed on uninstall. Android Auto Backup, however, *does* restore the preferences
     * file onto a reinstall. The restored file is then undecryptable, `create()` throws
     * `AEADBadTagException`, and — because a failed `lazy` retries on every access — every
     * single read of any key crashes, for as long as the file exists.
     *
     * Reproduced on an emulator 2026-09-13 by restoring the file across a reinstall: opening
     * Settings crashed at the first key read. Guarding individual call sites had already
     * been tried and missed one, so recovery lives here, at the only place that opens it.
     *
     * Nothing inside an undecryptable file is recoverable, so it is discarded and a fresh
     * store created. [credentialsWereReset] lets Settings tell the user to re-enter keys
     * rather than leave them wondering why everything reads "Not set".
     */
    private val encryptedPrefs: SharedPreferences by lazy { openEncryptedPrefs() }

    /** True when stored keys were unreadable on this launch and had to be cleared. */
    @Volatile
    var credentialsWereReset: Boolean = false
        private set

    /**
     * True only if the keystore itself is unusable and secrets are being held in ordinary
     * app-private storage. Surfaced in Settings rather than degraded silently.
     */
    @Volatile
    var credentialsStoredUnencrypted: Boolean = false
        private set

    private fun openEncryptedPrefs(): SharedPreferences {
        try {
            return createEncryptedPrefs()
        } catch (e: Exception) {
            // AEADBadTagException, GeneralSecurityException, IOException, or Tink's
            // InvalidProtocolBufferException — all mean the same thing here.
            credentialsWereReset = true
        }

        context.deleteSharedPreferences(ENCRYPTED_PREFS_FILE)
        deleteMasterKey()

        return try {
            createEncryptedPrefs()
        } catch (e: Exception) {
            // The keystore is unusable even with a fresh key. Crashing would lock the user
            // out of the whole app over a weather API key, so fall back to private storage
            // and say so in Settings.
            credentialsStoredUnencrypted = true
            context.getSharedPreferences(FALLBACK_PREFS_FILE, Context.MODE_PRIVATE)
        }
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        return EncryptedSharedPreferences.create(
            context,
            ENCRYPTED_PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /** Removes the master key so the next create() generates one matching a fresh file. */
    private fun deleteMasterKey() {
        try {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                .deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
        } catch (e: Exception) {
            // Nothing to delete, or the keystore is unavailable; create() will report it.
        }
    }

    private val regularPrefs: SharedPreferences by lazy {
        context.getSharedPreferences("quantumslate_regular_prefs", Context.MODE_PRIVATE)
    }

    // API Keys (stored encrypted)
    /**
     * The typed city resolved to coordinates, as "query|lat|lon|label", so refreshes do not repeat
     * the place search. Stale when the query no longer matches the city in Settings.
     */
    fun getCityGeocode(): String? = regularPrefs.getString("city_geocode", null)
    fun saveCityGeocode(value: String) = regularPrefs.edit().putString("city_geocode", value).apply()

    /** Retired with OpenWeatherMap on 2026-09-14; read only so "Remove all keys" can still clear it. */
    fun getOpenWeatherApiKey(): String? = encryptedPrefs.getString("openweather_api_key", null)
    fun saveOpenWeatherApiKey(key: String) = encryptedPrefs.edit().putString("openweather_api_key", key).apply()


    /**
     * Gemini key for the cosmic mode's insight tier.
     *
     * Encrypted like every other key, and absent by default. CosmicDaily supplied this through
     * the secrets Gradle plugin, which bakes it into BuildConfig and ships it inside the APK;
     * this app ships with no keys at all (MERGE_PLAN.md M2).
     */
    fun getGeminiApiKey(): String? = encryptedPrefs.getString("gemini_api_key", null)
    fun saveGeminiApiKey(key: String) = encryptedPrefs.edit().putString("gemini_api_key", key).apply()

    /** Base URL of an OpenAI-compatible local model server, e.g. `http://192.168.1.20:11434`. */
    fun getLocalLlmEndpoint(): String? = regularPrefs.getString("local_llm_endpoint", null)
    fun saveLocalLlmEndpoint(url: String) = regularPrefs.edit().putString("local_llm_endpoint", url).apply()

    fun getLocalLlmModel(): String = regularPrefs.getString("local_llm_model", null) ?: "llama3.2"
    fun saveLocalLlmModel(model: String) = regularPrefs.edit().putString("local_llm_model", model).apply()

    /** Which tiers the insight chain may use. */
    fun getInsightPolicy(): InsightPolicy =
        regularPrefs.getString("insight_policy", null)
            ?.let { runCatching { InsightPolicy.valueOf(it) }.getOrNull() }
            ?: InsightPolicy.AUTO

    fun saveInsightPolicy(policy: InsightPolicy) =
        regularPrefs.edit().putString("insight_policy", policy.name).apply()

    /** ComfyUI on the user's PC for the Galactic Wire's pictures, e.g. `http://192.168.1.20:8188`. */
    fun getComfyUiEndpoint(): String? = regularPrefs.getString("comfyui_endpoint", null)
    fun saveComfyUiEndpoint(url: String) = regularPrefs.edit().putString("comfyui_endpoint", url).apply()

    /** Checkpoint file name; blank means "ask the server and pick one". */
    fun getComfyUiCheckpoint(): String? = regularPrefs.getString("comfyui_checkpoint", null)
    fun saveComfyUiCheckpoint(name: String) = regularPrefs.edit().putString("comfyui_checkpoint", name).apply()

    /** Paid Gemini pictures are off unless the user turns them on. */
    fun isGeminiImagesEnabled(): Boolean = regularPrefs.getBoolean("gemini_images", false)
    fun setGeminiImagesEnabled(enabled: Boolean) = regularPrefs.edit().putBoolean("gemini_images", enabled).apply()

    fun getGeminiImageMonthlyCap(): Int = regularPrefs.getInt("gemini_image_cap", 10)
    fun saveGeminiImageMonthlyCap(cap: Int) = regularPrefs.edit().putInt("gemini_image_cap", cap).apply()

    /** (yyyyMM, images made that month). */
    fun getGeminiImageUsage(): Pair<String, Int> =
        (regularPrefs.getString("gemini_image_month", null) ?: "") to regularPrefs.getInt("gemini_image_count", 0)

    fun saveGeminiImageUsage(month: String, count: Int) =
        regularPrefs.edit().putString("gemini_image_month", month).putInt("gemini_image_count", count).apply()

    fun getSpotifyClientId(): String?= encryptedPrefs.getString("spotify_client_id", null)
    fun saveSpotifyClientId(id: String) = encryptedPrefs.edit().putString("spotify_client_id", id).apply()


    fun getSpotifyRefreshToken(): String? = encryptedPrefs.getString("spotify_refresh_token", null)
    fun saveSpotifyRefreshToken(token: String) = encryptedPrefs.edit().putString("spotify_refresh_token", token).apply()

    // User Settings (stored in regular prefs)
    /**
     * Enum settings are parsed defensively.
     *
     * `valueOf` throws on any unrecognised string, and these values come from persisted user
     * data — a value written by an older or newer build, or a partially-migrated install, is
     * enough to crash the screen that reads it rather than degrade to a default.
     */
    fun getUpdateMode(): UpdateMode =
        enumOrDefault(regularPrefs.getString("update_mode", null), UpdateMode.DAILY)
    fun saveUpdateMode(mode: UpdateMode) = regularPrefs.edit().putString("update_mode", mode.name).apply()

    fun getAutoUpdateTime(): String = regularPrefs.getString("auto_update_time", "08:00") ?: "08:00"
    fun saveAutoUpdateTime(time: String) = regularPrefs.edit().putString("auto_update_time", time).apply()

    fun getLocationEnabled(): Boolean = regularPrefs.getBoolean("location_enabled", true)
    fun saveLocationEnabled(enabled: Boolean) = regularPrefs.edit().putBoolean("location_enabled", enabled).apply()

    fun getDarkMode(): DarkMode =
        enumOrDefault(regularPrefs.getString("dark_mode", null), DarkMode.AUTO)
    fun saveDarkMode(mode: DarkMode) = regularPrefs.edit().putString("dark_mode", mode.name).apply()

    fun getDefaultUiMode(): UiMode =
        enumOrDefault(regularPrefs.getString("default_ui_mode", null), UiMode.default)
            .takeIf { it.isShipping } ?: UiMode.default
    fun saveDefaultUiMode(mode: UiMode) = regularPrefs.edit().putString("default_ui_mode", mode.name).apply()

    fun getMascotCharacter(): String = regularPrefs.getString("mascot_character", QUANTUM_BOY) ?: QUANTUM_BOY
    /** The only shipped mascot; kept as a setting for future characters. */
    fun saveMascotCharacter(character: String) = regularPrefs.edit().putString("mascot_character", character).apply()

    fun saveMascotAnimationsEnabled(enabled: Boolean) = regularPrefs.edit().putBoolean("mascot_animations_enabled", enabled).apply()

    /**
     * Removes every stored key and token, for the "Reset keys" action in Settings.
     * Ordinary preferences (feeds, flights, mode, city) are left alone.
     */
    fun clearAllCredentials() = encryptedPrefs.edit().clear().apply()

    // ==================== Flight API ====================

    /** The key for the flight provider selected in Settings; each provider keeps its own. */
    fun getFlightApiKey(): String? = encryptedPrefs.getString(flightKeyName(getFlightProvider()), null)
    fun saveFlightApiKey(key: String) = encryptedPrefs.edit().putString(flightKeyName(getFlightProvider()), key).apply()
    private fun flightKeyName(provider: String) = if (provider == "aviationstack") "flight_api_key" else "flight_api_key_$provider"

    /** "aviationstack" (default) or "aerodatabox". */
    fun getFlightProvider(): String = regularPrefs.getString("flight_provider", null) ?: "aviationstack"
    fun saveFlightProvider(id: String) = regularPrefs.edit().putString("flight_provider", id).apply()

    fun getAeroDataBoxMarketplace(): com.quantumslate.dashboard.data.remote.flight.AeroDataBoxDataSource.Marketplace =
        enumOrDefault(regularPrefs.getString("aerodatabox_marketplace", null), com.quantumslate.dashboard.data.remote.flight.AeroDataBoxDataSource.Marketplace.API_MARKET)
    fun saveAeroDataBoxMarketplace(value: com.quantumslate.dashboard.data.remote.flight.AeroDataBoxDataSource.Marketplace) =
        regularPrefs.edit().putString("aerodatabox_marketplace", value.name).apply()

    // ==================== Spotify tokens ====================
    //
    // No client secret is stored: the app uses Authorization Code + PKCE precisely because a
    // mobile client cannot keep one.

    fun getSpotifyAccessToken(): String? = encryptedPrefs.getString("spotify_access_token", null)
    fun saveSpotifyAccessToken(token: String) = encryptedPrefs.edit().putString("spotify_access_token", token).apply()

    /** Epoch millis at which the stored access token stops being valid. */
    fun getSpotifyTokenExpiry(): Long = encryptedPrefs.getLong("spotify_token_expiry", 0L)
    fun saveSpotifyTokenExpiry(expiryMillis: Long) = encryptedPrefs.edit().putLong("spotify_token_expiry", expiryMillis).apply()

    /** Clears every Spotify credential; used when the user disconnects or auth is revoked. */
    fun clearSpotifyTokens() = encryptedPrefs.edit()
        .remove("spotify_access_token")
        .remove("spotify_refresh_token")
        .remove("spotify_token_expiry")
        .apply()

    fun isSpotifyEnabled(): Boolean = regularPrefs.getBoolean("spotify_enabled", false)
    fun saveSpotifyEnabled(enabled: Boolean) = regularPrefs.edit().putBoolean("spotify_enabled", enabled).apply()

    // ==================== Tracked flights ====================

    fun getTrackedFlights(): List<String> {
        val flights = regularPrefs.getString("tracked_flights", "") ?: ""
        return if (flights.isEmpty()) emptyList() else flights.split("|")
    }

    fun saveTrackedFlights(flights: List<String>) =
        regularPrefs.edit().putString("tracked_flights", flights.joinToString("|")).apply()

    // Legacy widget-order / enabled-widgets / custom-feed accessors were removed: they
    // were superseded by getWidgetLayout() and, worse, getWidgetOrder() used the same
    // "widget_order" key with a different separator, so the two could have silently
    // corrupted each other's data.

    fun getRssFeeds(): List<String> {
        val feeds = regularPrefs.getString("rss_feeds", "https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml") ?: ""
        return if (feeds.isEmpty()) emptyList() else feeds.split("|")
    }
    
    fun saveRssFeeds(feeds: List<String>) = regularPrefs.edit().putString("rss_feeds", feeds.joinToString("|")).apply()
    
    fun getLocation(): String? = regularPrefs.getString("location_name", null)
    fun saveLocation(name: String) = regularPrefs.edit().putString("location_name", name).apply()
    
    
    fun areMascotAnimationsEnabled(): Boolean = regularPrefs.getBoolean("mascot_animations_enabled", true)

    /** Hide the status and navigation bars. On by default: this is a dashboard, not a phone app. */
    fun isFullScreen(): Boolean = regularPrefs.getBoolean("full_screen", true)
    fun saveFullScreen(enabled: Boolean) = regularPrefs.edit().putBoolean("full_screen", enabled).apply()

    fun getKeepScreenOn(): KeepScreenOn =
        enumOrDefault(regularPrefs.getString("keep_screen_on", null), KeepScreenOn.WHILE_CHARGING)
    fun saveKeepScreenOn(mode: KeepScreenOn) =
        regularPrefs.edit().putString("keep_screen_on", mode.name).apply()

    /** Pages advance on their own when the dashboard is left alone (burn-in protection). */
    fun isPageRotation(): Boolean = regularPrefs.getBoolean("page_rotation", true)
    fun savePageRotation(enabled: Boolean) = regularPrefs.edit().putBoolean("page_rotation", enabled).apply()
    fun getPageRotationMinutes(): Int = regularPrefs.getInt("page_rotation_minutes", PageRotation.DEFAULT_INTERVAL_MINUTES)
        .takeIf { it in PageRotation.INTERVAL_CHOICES_MINUTES } ?: PageRotation.DEFAULT_INTERVAL_MINUTES
    fun savePageRotationMinutes(minutes: Int) = regularPrefs.edit().putInt("page_rotation_minutes", minutes).apply()

    /** Theme follows the time of day: Quantum Daily mornings, QuantumEffect afternoons, Cosmic at night. */
    fun isAutoMode(): Boolean = regularPrefs.getBoolean("auto_mode", true)
    fun saveAutoMode(enabled: Boolean) = regularPrefs.edit().putBoolean("auto_mode", enabled).apply()

    /** The photo folder chosen with the system picker, as a tree URI; null when none. */
    fun getPhotoFolder(): String? = regularPrefs.getString("photo_folder", null)
    fun savePhotoFolder(uri: String?) = regularPrefs.edit().putString("photo_folder", uri).apply()

    fun getPhotoIntervalSeconds(): Int = regularPrefs.getInt("photo_interval_seconds", 30).coerceIn(10, 3600)
    fun savePhotoIntervalSeconds(seconds: Int) = regularPrefs.edit().putInt("photo_interval_seconds", seconds).apply()

    /** What the screen saver shows: the dashboard (default) or the photo frame. */
    fun isScreenSaverPhotos(): Boolean = regularPrefs.getBoolean("screensaver_photos", false)
    fun saveScreenSaverPhotos(enabled: Boolean) = regularPrefs.edit().putBoolean("screensaver_photos", enabled).apply()

    /** At night, show only a dim clock and the next alarm instead of the dashboard. */
    fun isNightFace(): Boolean = regularPrefs.getBoolean("night_face", true)
    fun saveNightFace(enabled: Boolean) = regularPrefs.edit().putBoolean("night_face", enabled).apply()

    /** Small cached values (editions) that are not settings and need no accessor of their own. */
    fun getString(key: String): String? = regularPrefs.getString(key, null)
    fun putString(key: String, value: String) = regularPrefs.edit().putString(key, value).apply()

    fun isNightDimEnabled(): Boolean = regularPrefs.getBoolean("night_dim", true)
    fun saveNightDimEnabled(enabled: Boolean) = regularPrefs.edit().putBoolean("night_dim", enabled).apply()

    /** Also the bedtime window for the night face. Stored as "HH:mm" strings. */
    fun getNightWindow(): NightWindow {
        val d = NightWindow.DEFAULT
        return NightWindow(
            NightWindow.parse(regularPrefs.getString("night_start", null), d.startMinute),
            NightWindow.parse(regularPrefs.getString("night_end", null), d.endMinute)
        )
    }
    fun saveNightWindow(window: NightWindow) = regularPrefs.edit()
        .putString("night_start", NightWindow.format(window.startMinute))
        .putString("night_end", NightWindow.format(window.endMinute))
        .apply()

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T =
        raw?.let { value -> enumValues<T>().firstOrNull { it.name == value } } ?: fallback

    enum class UpdateMode { DAILY, AMBIENT, REAL_TIME }
    enum class DarkMode { LIGHT, DARK, AUTO }
    // ==================== Widget layout (Bible §5) ====================

    /**
     * Persisted as two delimited strings rather than a serialised object, matching how the
     * rest of this class stores lists and keeping it readable in `adb shell dumpsys`.
     */
    fun getWidgetLayout(): WidgetLayout {
        val orderRaw = regularPrefs.getString("widget_order", null)
        val enabledRaw = regularPrefs.getString("widget_enabled", null)

        val order = orderRaw?.split("|")?.mapNotNull { DashboardWidget.fromKey(it) }
            ?.takeIf { it.isNotEmpty() }
            // Append any widget added in a later app version so it is never silently missing.
            ?.let { stored -> stored + DashboardWidget.entries.filterNot { it in stored } }
            ?: DashboardWidget.entries.toList()

        val enabled = enabledRaw?.split("|")?.mapNotNull { DashboardWidget.fromKey(it) }?.toSet()
            ?: DashboardWidget.entries.toSet()

        return WidgetLayout(enabled = enabled, order = order)
    }

    fun saveWidgetLayout(layout: WidgetLayout) = regularPrefs.edit()
        .putString("widget_order", layout.order.joinToString("|") { it.key })
        .putString("widget_enabled", layout.enabled.joinToString("|") { it.key })
        .apply()

    companion object {
        const val QUANTUM_BOY = "quantum_boy"

        /** Excluded from Auto Backup: see res/xml/data_extraction_rules.xml. */
        const val ENCRYPTED_PREFS_FILE = "quantumslate_encrypted_prefs"
        private const val FALLBACK_PREFS_FILE = "quantumslate_credentials_fallback"
    }

    /**
     * The dashboard modes.
     *
     * MINIMALIST and DATA_DENSE were retired on 2026-08-27 and deleted on 2026-12-06 along
     * with their dashboards, typographies and palettes - they were referenced by nothing and
     * their presence made every count of "how many modes" wrong. A preference still holding
     * one of those names resolves to [default], because the stored value is matched by name
     * and falls back when no entry matches (see `enumOrDefault`); nothing calls `valueOf`.
     *
     * [isShipping] is kept: it is what [shipping] filters on, and a future mode may be built
     * behind it before it is navigable.
     */
    enum class UiMode(val displayName: String, val isShipping: Boolean) {
        QUANTUM_DAILY("Quantum Daily", isShipping = true),
        QUANTUM_EFFECT("QuantumEffect", isShipping = true),

        /**
         * The computed sky: zodiac wheel, moon phase and aspects, with every conventional
         * widget re-framed through the cosmic lens. Added 2026-08-31 (MERGE_PLAN.md Phase K).
         */
        COSMIC("Cosmic", isShipping = true);

        companion object {
            /** The modes the app actually navigates between. */
            val shipping: List<UiMode> get() = entries.filter { it.isShipping }

            val default: UiMode get() = QUANTUM_DAILY
        }
    }
}
