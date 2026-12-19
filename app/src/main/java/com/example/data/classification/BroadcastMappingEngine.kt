package com.example.data.classification

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale

data class BroadcastMatch(
    val officialName: String,
    val country: String,
    val language: String?,
    val category: String?,
    val source: String // "Official Registry" or "Curated Broadcast DB"
)

data class RegistryScanResult(
    val scannedCount: Int,
    val matchedCount: Int,
    val indianMatchedCount: Int,
    val usedOnlineRegistry: Boolean,
    val registrySize: Int,
    val unmatchedCount: Int
)

/**
 * Dedicated Official Broadcast Mapping Engine (India #1 priority).
 *
 * Uses two complementary, zero-hallucination, deterministic sources:
 * 1. Curated official Indian & global broadcaster database (works 100% offline & fast).
 * 2. Live IPTV-org official channel registry (`https://iptv-org.github.io/api/channels.json`)
 *    when online during a dedicated full scan.
 *
 * Never overwrites user-confirmed edits.
 */
object BroadcastMappingEngine {

    private const val IPTV_ORG_CHANNELS_URL = "https://iptv-org.github.io/api/channels.json"

    private data class SeedEntry(
        val officialName: String,
        val country: String,
        val language: String,
        val category: String,
        val aliases: List<String> = emptyList()
    )

    // No. 1 Priority: Comprehensive official Indian broadcasters across major languages & genres
    private val CURATED_BROADCASTERS: List<SeedEntry> = listOf(
        // Hindi Entertainment
        SeedEntry("Star Plus", "India", "Hindi", "Entertainment", listOf("starplus", "star plus in", "star plus india")),
        SeedEntry("Star Bharat", "India", "Hindi", "Entertainment", listOf("starbharat")),
        SeedEntry("Colors TV", "India", "Hindi", "Entertainment", listOf("colors", "colors hindi", "colorstv")),
        SeedEntry("Colors Rishtey", "India", "Hindi", "Entertainment", listOf("rishtey")),
        SeedEntry("Zee TV", "India", "Hindi", "Entertainment", listOf("zeetv", "zee tv india")),
        SeedEntry("Zee Anmol", "India", "Hindi", "Entertainment"),
        SeedEntry("&TV", "India", "Hindi", "Entertainment", listOf("andtv", "and tv", "amp tv")),
        SeedEntry("Sony Entertainment Television", "India", "Hindi", "Entertainment", listOf("sony tv", "set", "set india", "sony entertainment", "sony set")),
        SeedEntry("Sony SAB", "India", "Hindi", "Entertainment", listOf("sab tv", "sony sab tv")),
        SeedEntry("Sony Pal", "India", "Hindi", "Entertainment"),
        SeedEntry("DD National", "India", "Hindi", "General entertainment", listOf("dd1", "doordarshan national", "dd national india")),
        SeedEntry("DD Bharati", "India", "Hindi", "General entertainment"),
        SeedEntry("Dangal TV", "India", "Hindi", "Entertainment", listOf("dangal")),
        SeedEntry("Dangal 2", "India", "Hindi", "Entertainment"),
        SeedEntry("Shemaroo TV", "India", "Hindi", "Entertainment"),
        SeedEntry("Shemaroo Umang", "India", "Hindi", "Entertainment"),
        SeedEntry("Ishara TV", "India", "Hindi", "Entertainment"),
        SeedEntry("Big Magic", "India", "Hindi", "Entertainment"),

        // Hindi Movies
        SeedEntry("Star Gold", "India", "Hindi", "Movies", listOf("stargold")),
        SeedEntry("Star Gold 2", "India", "Hindi", "Movies"),
        SeedEntry("Star Gold Select", "India", "Hindi", "Movies"),
        SeedEntry("Star Gold Romance", "India", "Hindi", "Movies"),
        SeedEntry("Star Gold Thrills", "India", "Hindi", "Movies"),
        SeedEntry("Zee Cinema", "India", "Hindi", "Movies", listOf("zeecinema")),
        SeedEntry("Zee Classic", "India", "Hindi", "Movies"),
        SeedEntry("Zee Action", "India", "Hindi", "Movies"),
        SeedEntry("Zee Bollywood", "India", "Hindi", "Movies"),
        SeedEntry("Zee Anmol Cinema", "India", "Hindi", "Movies"),
        SeedEntry("Sony Max", "India", "Hindi", "Movies", listOf("set max", "sonymax")),
        SeedEntry("Sony Max 2", "India", "Hindi", "Movies"),
        SeedEntry("Sony Wah", "India", "Hindi", "Movies"),
        SeedEntry("Colors Cineplex", "India", "Hindi", "Movies", listOf("rishtey cineplex")),
        SeedEntry("Colors Cineplex Bollywood", "India", "Hindi", "Movies"),
        SeedEntry("Colors Cineplex Superhits", "India", "Hindi", "Movies"),
        SeedEntry("&pictures", "India", "Hindi", "Movies", listOf("and pictures", "andpictures")),
        SeedEntry("&xplor HD", "India", "Hindi", "Movies", listOf("andxplor")),
        SeedEntry("B4U Movies", "India", "Hindi", "Movies"),
        SeedEntry("B4U Kadak", "India", "Hindi", "Movies"),
        SeedEntry("Goldmines", "India", "Hindi", "Movies", listOf("goldmines bollywood", "goldmines movies")),
        SeedEntry("Goldmines Telefilms", "India", "Hindi", "Movies"),
        SeedEntry("UTV Movies", "India", "Hindi", "Movies"),
        SeedEntry("UTV Action", "India", "Hindi", "Movies"),
        SeedEntry("Dhinchaak", "India", "Hindi", "Movies"),
        SeedEntry("Manoranjan TV", "India", "Hindi", "Movies"),

        // Indian Sports
        SeedEntry("Star Sports 1", "India", "English", "Sports", listOf("starsports 1", "star sports1")),
        SeedEntry("Star Sports 1 Hindi", "India", "Hindi", "Sports", listOf("star sports hindi")),
        SeedEntry("Star Sports 1 Tamil", "India", "Tamil", "Sports"),
        SeedEntry("Star Sports 1 Telugu", "India", "Telugu", "Sports"),
        SeedEntry("Star Sports 1 Kannada", "India", "Kannada", "Sports"),
        SeedEntry("Star Sports 2", "India", "English", "Sports"),
        SeedEntry("Star Sports 3", "India", "Hindi", "Sports"),
        SeedEntry("Star Sports Select 1", "India", "English", "Sports"),
        SeedEntry("Star Sports Select 2", "India", "English", "Sports"),
        SeedEntry("Star Sports First", "India", "Hindi", "Sports"),
        SeedEntry("Sony Sports Ten 1", "India", "English", "Sports", listOf("sony ten 1", "ten 1", "ten sports 1")),
        SeedEntry("Sony Sports Ten 2", "India", "English", "Sports", listOf("sony ten 2", "ten 2")),
        SeedEntry("Sony Sports Ten 3", "India", "Hindi", "Sports", listOf("sony ten 3", "sony ten 3 hindi", "ten 3")),
        SeedEntry("Sony Sports Ten 4", "India", "Tamil", "Sports", listOf("sony ten 4", "ten 4")),
        SeedEntry("Sony Sports Ten 5", "India", "English", "Sports", listOf("sony ten 5", "sony six", "ten 5")),
        SeedEntry("Sports18 1", "India", "English", "Sports", listOf("sports 18", "sports18")),
        SeedEntry("Sports18 1 Hindi", "India", "Hindi", "Sports"),
        SeedEntry("Sports18 2", "India", "Hindi", "Sports"),
        SeedEntry("Sports18 3", "India", "English", "Sports"),
        SeedEntry("Sports18 Khel", "India", "Hindi", "Sports"),
        SeedEntry("DD Sports", "India", "English", "Sports"),
        SeedEntry("Eurosport India", "India", "English", "Sports"),
        SeedEntry("Fancode", "India", "English", "Sports"),

        // Indian News (Hindi & English)
        SeedEntry("Aaj Tak", "India", "Hindi", "News", listOf("aajtak")),
        SeedEntry("ABP News", "India", "Hindi", "News", listOf("abpnews")),
        SeedEntry("India TV", "India", "Hindi", "News", listOf("indiatv")),
        SeedEntry("NDTV India", "India", "Hindi", "News"),
        SeedEntry("NDTV 24x7", "India", "English", "News", listOf("ndtv24x7")),
        SeedEntry("NDTV Profit", "India", "English", "Business"),
        SeedEntry("Republic Bharat", "India", "Hindi", "News", listOf("r bharat", "rbharat")),
        SeedEntry("Republic TV", "India", "English", "News", listOf("republic", "republic world")),
        SeedEntry("News18 India", "India", "Hindi", "News", listOf("news 18 india")),
        SeedEntry("CNN-News18", "India", "English", "News", listOf("cnn news 18", "cnn news18")),
        SeedEntry("Times Now", "India", "English", "News"),
        SeedEntry("Times Now Navbharat", "India", "Hindi", "News"),
        SeedEntry("India Today", "India", "English", "News", listOf("indiatoday")),
        SeedEntry("WION", "India", "English", "News", listOf("wion news")),
        SeedEntry("Zee News", "India", "Hindi", "News", listOf("zeenews")),
        SeedEntry("Zee Business", "India", "Hindi", "Business"),
        SeedEntry("CNBC-TV18", "India", "English", "Business", listOf("cnbc tv18", "cnbctv18")),
        SeedEntry("CNBC Awaaz", "India", "Hindi", "Business"),
        SeedEntry("ET Now", "India", "English", "Business"),
        SeedEntry("ET Now Swadesh", "India", "Hindi", "Business"),
        SeedEntry("Mirror Now", "India", "English", "News"),
        SeedEntry("DD News", "India", "Hindi", "News"),
        SeedEntry("DD India", "India", "English", "News"),
        SeedEntry("Sansad TV", "India", "Hindi", "News", listOf("sansad tv 1", "sansad tv 2", "lok sabha tv")),
        SeedEntry("News24", "India", "Hindi", "News", listOf("news 24")),
        SeedEntry("TV9 Bharatvarsh", "India", "Hindi", "News"),
        SeedEntry("Good News Today", "India", "Hindi", "News", listOf("gnt")),
        SeedEntry("News Nation", "India", "Hindi", "News"),
        SeedEntry("India News", "India", "Hindi", "News"),
        SeedEntry("Bharat24", "India", "Hindi", "News"),
        SeedEntry("Tez", "India", "Hindi", "News"),

        // Telugu
        SeedEntry("Star Maa", "India", "Telugu", "Entertainment", listOf("maa tv", "star maa tv")),
        SeedEntry("Star Maa Movies", "India", "Telugu", "Movies", listOf("maa movies")),
        SeedEntry("Star Maa Gold", "India", "Telugu", "Movies", listOf("maa gold")),
        SeedEntry("Star Maa Music", "India", "Telugu", "Music", listOf("maa music")),
        SeedEntry("Zee Telugu", "India", "Telugu", "Entertainment"),
        SeedEntry("Zee Cinemalu", "India", "Telugu", "Movies"),
        SeedEntry("ETV Telugu", "India", "Telugu", "Entertainment", listOf("etv")),
        SeedEntry("ETV Cinema", "India", "Telugu", "Movies"),
        SeedEntry("ETV Plus", "India", "Telugu", "Entertainment"),
        SeedEntry("ETV Life", "India", "Telugu", "Lifestyle"),
        SeedEntry("ETV Abhiruchi", "India", "Telugu", "Lifestyle"),
        SeedEntry("ETV Andhra Pradesh", "India", "Telugu", "News", listOf("etv ap")),
        SeedEntry("ETV Telangana", "India", "Telugu", "News", listOf("etv ts")),
        SeedEntry("Gemini TV", "India", "Telugu", "Entertainment"),
        SeedEntry("Gemini Movies", "India", "Telugu", "Movies"),
        SeedEntry("Gemini Music", "India", "Telugu", "Music"),
        SeedEntry("Gemini Comedy", "India", "Telugu", "Entertainment"),
        SeedEntry("Gemini Life", "India", "Telugu", "Entertainment"),
        SeedEntry("Kushi TV", "India", "Telugu", "Kids"),
        SeedEntry("TV9 Telugu", "India", "Telugu", "News"),
        SeedEntry("NTV Telugu", "India", "Telugu", "News", listOf("ntv")),
        SeedEntry("TV5 News", "India", "Telugu", "News", listOf("tv5 telugu")),
        SeedEntry("Sakshi TV", "India", "Telugu", "News"),
        SeedEntry("ABN Andhra Jyothi", "India", "Telugu", "News", listOf("abn", "andhra jyothi")),
        SeedEntry("V6 News", "India", "Telugu", "News"),
        SeedEntry("10TV", "India", "Telugu", "News"),
        SeedEntry("HMTV", "India", "Telugu", "News"),
        SeedEntry("T News", "India", "Telugu", "News"),
        SeedEntry("Mahaa News", "India", "Telugu", "News"),
        SeedEntry("Bhakti TV", "India", "Telugu", "Religious"),
        SeedEntry("SVBC", "India", "Telugu", "Religious", listOf("svbc ttd")),
        SeedEntry("DD Saptagiri", "India", "Telugu", "General entertainment"),
        SeedEntry("DD Yadagiri", "India", "Telugu", "General entertainment"),

        // Tamil
        SeedEntry("Sun TV", "India", "Tamil", "Entertainment", listOf("suntv")),
        SeedEntry("KTV", "India", "Tamil", "Movies", listOf("k tv")),
        SeedEntry("Sun Music", "India", "Tamil", "Music"),
        SeedEntry("Sun News", "India", "Tamil", "News"),
        SeedEntry("Sun Life", "India", "Tamil", "Entertainment"),
        SeedEntry("Adithya TV", "India", "Tamil", "Entertainment"),
        SeedEntry("Chutti TV", "India", "Tamil", "Kids"),
        SeedEntry("Star Vijay", "India", "Tamil", "Entertainment", listOf("vijay tv", "vijay")),
        SeedEntry("Star Vijay Super", "India", "Tamil", "Movies", listOf("vijay super")),
        SeedEntry("Star Vijay Takkar", "India", "Tamil", "Entertainment"),
        SeedEntry("Zee Tamil", "India", "Tamil", "Entertainment"),
        SeedEntry("Zee Thirai", "India", "Tamil", "Movies"),
        SeedEntry("Colors Tamil", "India", "Tamil", "Entertainment"),
        SeedEntry("Kalaignar TV", "India", "Tamil", "Entertainment"),
        SeedEntry("Jaya TV", "India", "Tamil", "Entertainment"),
        SeedEntry("Polimer News", "India", "Tamil", "News"),
        SeedEntry("Puthiya Thalaimurai", "India", "Tamil", "News"),
        SeedEntry("Thanthi TV", "India", "Tamil", "News"),
        SeedEntry("News7 Tamil", "India", "Tamil", "News"),
        SeedEntry("News18 Tamil Nadu", "India", "Tamil", "News"),
        SeedEntry("DD Podhigai", "India", "Tamil", "General entertainment", listOf("dd tamil")),

        // Malayalam
        SeedEntry("Asianet", "India", "Malayalam", "Entertainment", listOf("asianet tv")),
        SeedEntry("Asianet Plus", "India", "Malayalam", "Entertainment"),
        SeedEntry("Asianet Movies", "India", "Malayalam", "Movies"),
        SeedEntry("Asianet News", "India", "Malayalam", "News"),
        SeedEntry("Surya TV", "India", "Malayalam", "Entertainment"),
        SeedEntry("Surya Movies", "India", "Malayalam", "Movies"),
        SeedEntry("Surya Music", "India", "Malayalam", "Music"),
        SeedEntry("Surya Comedy", "India", "Malayalam", "Entertainment"),
        SeedEntry("Kochu TV", "India", "Malayalam", "Kids"),
        SeedEntry("Mazhavil Manorama", "India", "Malayalam", "Entertainment"),
        SeedEntry("Manorama News", "India", "Malayalam", "News"),
        SeedEntry("Mathrubhumi News", "India", "Malayalam", "News"),
        SeedEntry("Flowers TV", "India", "Malayalam", "Entertainment", listOf("flowers")),
        SeedEntry("Zee Keralam", "India", "Malayalam", "Entertainment"),
        SeedEntry("Kairali TV", "India", "Malayalam", "Entertainment"),
        SeedEntry("24 News", "India", "Malayalam", "News", listOf("twenty four news")),
        SeedEntry("MediaOne", "India", "Malayalam", "News"),
        SeedEntry("Reporter TV", "India", "Malayalam", "News"),
        SeedEntry("DD Malayalam", "India", "Malayalam", "General entertainment"),

        // Kannada
        SeedEntry("Colors Kannada", "India", "Kannada", "Entertainment"),
        SeedEntry("Colors Super", "India", "Kannada", "Entertainment"),
        SeedEntry("Colors Kannada Cinema", "India", "Kannada", "Movies"),
        SeedEntry("Star Suvarna", "India", "Kannada", "Entertainment", listOf("suvarna")),
        SeedEntry("Star Suvarna Plus", "India", "Kannada", "Movies"),
        SeedEntry("Zee Kannada", "India", "Kannada", "Entertainment"),
        SeedEntry("Zee Picchar", "India", "Kannada", "Movies"),
        SeedEntry("Udaya TV", "India", "Kannada", "Entertainment"),
        SeedEntry("Udaya Movies", "India", "Kannada", "Movies"),
        SeedEntry("Udaya Music", "India", "Kannada", "Music"),
        SeedEntry("Udaya Comedy", "India", "Kannada", "Entertainment"),
        SeedEntry("Chintu TV", "India", "Kannada", "Kids"),
        SeedEntry("TV9 Kannada", "India", "Kannada", "News"),
        SeedEntry("Public TV", "India", "Kannada", "News"),
        SeedEntry("Suvarna News", "India", "Kannada", "News"),
        SeedEntry("DD Chandana", "India", "Kannada", "General entertainment"),

        // Bengali, Marathi, Gujarati, Punjabi, Odia, Urdu
        SeedEntry("Star Jalsha", "India", "Bengali", "Entertainment"),
        SeedEntry("Jalsha Movies", "India", "Bengali", "Movies"),
        SeedEntry("Zee Bangla", "India", "Bengali", "Entertainment"),
        SeedEntry("Zee Bangla Cinema", "India", "Bengali", "Movies"),
        SeedEntry("Colors Bangla", "India", "Bengali", "Entertainment"),
        SeedEntry("ABP Ananda", "India", "Bengali", "News"),
        SeedEntry("Zee 24 Ghanta", "India", "Bengali", "News"),
        SeedEntry("DD Bangla", "India", "Bengali", "General entertainment"),
        SeedEntry("Star Pravah", "India", "Marathi", "Entertainment"),
        SeedEntry("Zee Marathi", "India", "Marathi", "Entertainment"),
        SeedEntry("Colors Marathi", "India", "Marathi", "Entertainment"),
        SeedEntry("ABP Majha", "India", "Marathi", "News"),
        SeedEntry("Zee 24 Taas", "India", "Marathi", "News"),
        SeedEntry("DD Sahyadri", "India", "Marathi", "General entertainment"),
        SeedEntry("Colors Gujarati", "India", "Gujarati", "Entertainment"),
        SeedEntry("ABP Asmita", "India", "Gujarati", "News"),
        SeedEntry("TV9 Gujarati", "India", "Gujarati", "News"),
        SeedEntry("DD Girnar", "India", "Gujarati", "General entertainment"),
        SeedEntry("PTC Punjabi", "India", "Punjabi", "Entertainment"),
        SeedEntry("Zee Punjabi", "India", "Punjabi", "Entertainment"),
        SeedEntry("DD Punjabi", "India", "Punjabi", "General entertainment"),
        SeedEntry("Star Kiran", "India", "Odia", "Entertainment"),
        SeedEntry("Zee Sarthak", "India", "Odia", "Entertainment"),
        SeedEntry("OTV", "India", "Odia", "News", listOf("odisha tv")),
        SeedEntry("DD Odia", "India", "Odia", "General entertainment"),
        SeedEntry("DD Urdu", "India", "Urdu", "General entertainment"),
        SeedEntry("ETV Urdu", "India", "Urdu", "News", listOf("news18 urdu")),
        SeedEntry("Bhojpuri Cinema", "India", "Bhojpuri", "Movies"),

        // Indian Music, Kids, Infotainment, Religious
        SeedEntry("9XM", "India", "Hindi", "Music"),
        SeedEntry("9X Jalwa", "India", "Hindi", "Music"),
        SeedEntry("9X Tashan", "India", "Punjabi", "Music"),
        SeedEntry("MTV India", "India", "Hindi", "Music", listOf("mtv")),
        SeedEntry("MTV Beats", "India", "Hindi", "Music"),
        SeedEntry("B4U Music", "India", "Hindi", "Music"),
        SeedEntry("Mastiii", "India", "Hindi", "Music", listOf("masti")),
        SeedEntry("Zoom TV", "India", "Hindi", "Music", listOf("zoom")),
        SeedEntry("Zing", "India", "Hindi", "Music"),
        SeedEntry("Cartoon Network India", "India", "Hindi", "Kids", listOf("cartoon network")),
        SeedEntry("Pogo", "India", "Hindi", "Kids"),
        SeedEntry("Hungama TV", "India", "Hindi", "Kids", listOf("hungama")),
        SeedEntry("Disney Channel India", "India", "Hindi", "Kids", listOf("disney channel")),
        SeedEntry("Disney Junior India", "India", "English", "Kids"),
        SeedEntry("Super Hungama", "India", "Hindi", "Kids"),
        SeedEntry("Nickelodeon India", "India", "Hindi", "Kids", listOf("nick india", "nick")),
        SeedEntry("Sonic Nickelodeon", "India", "Hindi", "Kids", listOf("sonic")),
        SeedEntry("Sony Yay", "India", "Hindi", "Kids"),
        SeedEntry("Discovery Channel India", "India", "English", "Documentary", listOf("discovery")),
        SeedEntry("Discovery Science", "India", "English", "Documentary"),
        SeedEntry("Discovery Turbo", "India", "English", "Documentary"),
        SeedEntry("Discovery Kids", "India", "Hindi", "Kids"),
        SeedEntry("Animal Planet", "India", "English", "Documentary"),
        SeedEntry("National Geographic India", "India", "English", "Documentary", listOf("nat geo", "national geographic")),
        SeedEntry("Nat Geo Wild", "India", "English", "Documentary"),
        SeedEntry("History TV18", "India", "English", "Documentary", listOf("history tv")),
        SeedEntry("Sony BBC Earth", "India", "English", "Documentary"),
        SeedEntry("TLC India", "India", "English", "Lifestyle", listOf("tlc")),
        SeedEntry("Aastha TV", "India", "Hindi", "Religious", listOf("aastha")),
        SeedEntry("Sanskar TV", "India", "Hindi", "Religious", listOf("sanskar")),
        SeedEntry("Satsang TV", "India", "Hindi", "Religious"),
        SeedEntry("Peace of Mind", "India", "Hindi", "Religious"),
        SeedEntry("Star Movies", "India", "English", "Movies"),
        SeedEntry("Sony Pix", "India", "English", "Movies"),
        SeedEntry("Movies Now", "India", "English", "Movies"),
        SeedEntry("MNX", "India", "English", "Movies"),
        SeedEntry("Romedy Now", "India", "English", "Movies"),
        SeedEntry("&flix", "India", "English", "Movies", listOf("andflix")),
        SeedEntry("Zee Cafe", "India", "English", "Entertainment"),
        SeedEntry("Colors Infinity", "India", "English", "Entertainment"),
        SeedEntry("Comedy Central India", "India", "English", "Entertainment", listOf("comedy central")),

        // Major Global Broadcasters
        SeedEntry("BBC News", "United Kingdom", "English", "News", listOf("bbc world news")),
        SeedEntry("BBC One", "United Kingdom", "English", "General entertainment", listOf("bbc 1")),
        SeedEntry("BBC Two", "United Kingdom", "English", "General entertainment", listOf("bbc 2")),
        SeedEntry("ITV1", "United Kingdom", "English", "General entertainment", listOf("itv 1")),
        SeedEntry("Channel 4", "United Kingdom", "English", "General entertainment"),
        SeedEntry("Sky News", "United Kingdom", "English", "News"),
        SeedEntry("Sky Sports Main Event", "United Kingdom", "English", "Sports"),
        SeedEntry("Sky Sports Cricket", "United Kingdom", "English", "Sports"),
        SeedEntry("Sky Sports Premier League", "United Kingdom", "English", "Sports"),
        SeedEntry("CNN", "United States", "English", "News", listOf("cnn international", "cnn us")),
        SeedEntry("FOX News", "United States", "English", "News", listOf("fox news channel")),
        SeedEntry("MSNBC", "United States", "English", "News"),
        SeedEntry("CNBC", "United States", "English", "Business"),
        SeedEntry("Bloomberg Television", "United States", "English", "Business", listOf("bloomberg")),
        SeedEntry("ESPN", "United States", "English", "Sports"),
        SeedEntry("ESPN2", "United States", "English", "Sports"),
        SeedEntry("HBO", "United States", "English", "Movies"),
        SeedEntry("Al Jazeera English", "Qatar", "English", "News", listOf("al jazeera")),
        SeedEntry("Al Jazeera Arabic", "Qatar", "Arabic", "News"),
        SeedEntry("Geo News", "Pakistan", "Urdu", "News"),
        SeedEntry("Geo Entertainment", "Pakistan", "Urdu", "Entertainment"),
        SeedEntry("ARY News", "Pakistan", "Urdu", "News"),
        SeedEntry("ARY Digital", "Pakistan", "Urdu", "Entertainment"),
        SeedEntry("Hum TV", "Pakistan", "Urdu", "Entertainment"),
        SeedEntry("Dawn News", "Pakistan", "Urdu", "News"),
        SeedEntry("PTV Sports", "Pakistan", "Urdu", "Sports"),
        SeedEntry("DW English", "Germany", "English", "News", listOf("deutsche welle", "dw")),
        SeedEntry("France 24 English", "France", "English", "News", listOf("france 24")),
        SeedEntry("RT News", "International", "English", "News"),
        SeedEntry("TRT World", "Turkey", "English", "News"),
        SeedEntry("CGTN", "International", "English", "News")
    )

    private val curatedIndex: Map<String, BroadcastMatch> by lazy {
        buildMap {
            for (entry in CURATED_BROADCASTERS) {
                val match = BroadcastMatch(
                    officialName = entry.officialName,
                    country = entry.country,
                    language = entry.language,
                    category = entry.category,
                    source = "Curated Broadcast DB"
                )
                put(normalizeBaseChannelName(entry.officialName), match)
                for (alias in entry.aliases) {
                    putIfAbsent(normalizeBaseChannelName(alias), match)
                }
            }
        }
    }

    private val BRACKET_TAG_REGEX = Regex("""\[[^\]]*\]|\([^)]*\)|\{[^\}]*\}""")
    private val LEADING_PREFIX_REGEX = Regex("""^\s*(in|ind|india|uk|gb|us|usa|pk|pak|bd|ae|uae|ca|au|int|eng|hin|tel|tam|mal|kan)\s*[:|\-]\s*""")
    private val QUALITY_TAG_REGEX = Regex("""\b(2160p?|4k|uhd|fhd|full\s*hd|1080[pi]?|720p?|576[pi]?|540p?|480p?|360p?|240p?|hd|sd|hq|hevc|h265|h264|50fps|60fps|raw|vip|backup|alt|server\s*\d+)\b""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    /**
     * Normalizes a raw Stremio/IPTV channel name for BOTH:
     * 1. Automatic duplicate channel consolidation across multiple sources/bouquets.
     * 2. Exact matching against official broadcaster registries.
     *
     * Strips quality tags (4K, UHD, FHD, 1080p, 720p, HD, SD, 50fps, HEVC, RAW),
     * bracketed tags ([IN], (Backup), etc.), and leading country prefixes ("IN: ", "IND | ").
     */
    fun normalizeBaseChannelName(rawName: String): String {
        if (rawName.isBlank()) return ""
        var s = rawName.lowercase(Locale.ROOT)
        // Strip bracketed annotations like [1080p], (HD), {Multi}, [IN]
        s = BRACKET_TAG_REGEX.replace(s, " ")
        // Strip leading country/region prefixes separated by : or | or -
        s = LEADING_PREFIX_REGEX.replace(s, " ")
        // Replace & so "&tv" matches "and tv"
        s = s.replace("&", " and ")
        // Strip quality / codec / frame-rate tags
        s = QUALITY_TAG_REGEX.replace(s, " ")
        // Collapse non-alphanumeric chars
        s = NON_ALNUM_REGEX.replace(s, " ").trim()
        // Collapse multiple spaces
        s = MULTI_SPACE_REGEX.replace(s, " ")
        return s
    }

    /**
     * Fast offline exact match against the curated official broadcast database (India #1).
     */
    fun matchCurated(rawName: String): BroadcastMatch? {
        val norm = normalizeBaseChannelName(rawName)
        if (norm.isEmpty()) return null
        return curatedIndex[norm]
    }

    /**
     * Fetches the live public IPTV-org official channel index over HTTPS (no API key needed)
     * and returns a normalized lookup map keyed by canonical broadcast name & aliases.
     */
    suspend fun fetchOnlineOfficialRegistry(okHttpClient: OkHttpClient): Map<String, BroadcastMatch> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(IPTV_ORG_CHANNELS_URL)
                    .header("Accept", "application/json")
                    .header("User-Agent", "LiveTV-Android/1.0")
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext emptyMap()
                    val body = response.body?.string() ?: return@withContext emptyMap()

                    val moshi = Moshi.Builder().build()
                    val listType = Types.newParameterizedType(List::class.java, Map::class.java)
                    val adapter: JsonAdapter<List<Map<String, Any?>>> = moshi.adapter(listType)
                    val entries = adapter.fromJson(body) ?: return@withContext emptyMap()

                    val index = HashMap<String, BroadcastMatch>(entries.size * 2)
                    for (entry in entries) {
                        val isClosed = entry["closed"] != null
                        if (isClosed) continue
                        val name = (entry["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                        val countryCode = (entry["country"] as? String)?.trim()
                        val country = ClassificationEngine.resolveCountryCode(countryCode) ?: continue

                        val cats = (entry["categories"] as? List<*>)
                            ?.mapNotNull { ClassificationEngine.normalizeGenre(it as? String) }
                            ?.firstOrNull()

                        val match = BroadcastMatch(
                            officialName = name,
                            country = country,
                            language = null,
                            category = cats,
                            source = "Official Registry"
                        )

                        val normName = normalizeBaseChannelName(name)
                        if (normName.isNotEmpty()) {
                            // Prefer India entries on tie-break (India #1 priority)
                            val existing = index[normName]
                            if (existing == null || (country == "India" && existing.country != "India")) {
                                index[normName] = match
                            }
                        }

                        val altNames = entry["alt_names"] as? List<*>
                        altNames?.forEach { altRaw ->
                            val alt = (altRaw as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                            val normAlt = normalizeBaseChannelName(alt)
                            if (normAlt.isNotEmpty()) {
                                val existing = index[normAlt]
                                if (existing == null || (country == "India" && existing.country != "India")) {
                                    index[normAlt] = match
                                }
                            }
                        }
                    }
                    index
                }
            }.getOrDefault(emptyMap())
        }

    /**
     * Resolves a single channel against BOTH curated Indian/global DB (for ultra-accurate languages)
     * and the live official registry.
     */
    fun matchChannel(
        rawName: String,
        onlineRegistry: Map<String, BroadcastMatch>
    ): BroadcastMatch? {
        val norm = normalizeBaseChannelName(rawName)
        if (norm.isEmpty()) return null
        val curated = curatedIndex[norm]
        val online = onlineRegistry[norm]
        return when {
            curated != null && online != null -> curated.copy(
                officialName = online.officialName,
                category = curated.category ?: online.category,
                source = "Official Registry + Curated DB"
            )
            curated != null -> curated
            online != null -> online
            else -> null
        }
    }
}
