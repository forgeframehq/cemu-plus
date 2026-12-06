package info.cemu.cemu.settings.customdrivers

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// a GitHub repository that publishes Turnip builds packed for adrenotools, the format Cemu installs
data class DriverSource(val repository: String, val displayName: String, val isRecommended: Boolean = false)

// the first one is recommended: its Turnip builds are tested on Adreno 7xx GPUs like the one in the Odin 2
val DRIVER_SOURCES = listOf(
    DriverSource("K11MCH1/AdrenoToolsDrivers", "K11MCH1 Turnip", isRecommended = true),
    DriverSource("MrPurple666/purple-turnip", "Mr. Purple Turnip"),
    DriverSource("whitebelyash/freedreno_turnip-CI", "Turnip CI (newest Mesa)"),
)

data class DownloadableDriver(
    val source: DriverSource,
    val releaseName: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val publishedAt: String,
    val isRecommended: Boolean = false,
)

@Serializable
private data class GitHubRelease(
    val name: String? = null,
    @SerialName("tag_name") val tagName: String,
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
private data class GitHubAsset(
    val name: String,
    val size: Long = 0,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
)

class DriverDownloader(private val client: HttpClient = HttpClient()) {
    private val json = Json { ignoreUnknownKeys = true }

    // Turnip packages only: Qualcomm's own drivers, which some of these repositories publish too, and builds for
    // other GPU generations (a8xx) are left out
    private fun isTurnipZip(release: GitHubRelease, asset: GitHubAsset): Boolean {
        val name = asset.name.lowercase()
        val releaseName = (release.name ?: release.tagName).lowercase()
        // .adpkg is the name some builds use for the same zip package
        if (!name.endsWith(".zip") && !name.endsWith(".adpkg")) return false
        if ("a8xx" in name || "qualcomm" in releaseName) return false
        return "turnip" in name || "turnip" in releaseName || "mesa" in releaseName
    }

    private suspend fun fetchSource(source: DriverSource): List<DownloadableDriver> {
        val response = client.get("https://api.github.com/repos/${source.repository}/releases") {
            header("Accept", "application/vnd.github+json")
            parameter("per_page", 6)
        }
        if (!response.status.isSuccess()) return emptyList()
        val releases = json.decodeFromString<List<GitHubRelease>>(response.body<String>())
        return releases
            .filter { !it.draft }
            .flatMap { release ->
                release.assets.filter { isTurnipZip(release, it) }.map { asset ->
                    DownloadableDriver(
                        source = source,
                        releaseName = release.name?.takeIf { it.isNotBlank() } ?: release.tagName,
                        fileName = asset.name,
                        downloadUrl = asset.browserDownloadUrl,
                        sizeBytes = asset.size,
                        publishedAt = release.publishedAt?.take(10) ?: "",
                    )
                }
            }
            .take(6)
    }

    // the newest Turnip builds of every source, the recommended one first. Sources that can't be reached are skipped,
    // null means none could be reached
    suspend fun fetchDrivers(): List<DownloadableDriver>? = withContext(Dispatchers.IO) {
        val results = coroutineScope {
            DRIVER_SOURCES.map { source ->
                async { runCatching { fetchSource(source) }.getOrNull() }
            }.awaitAll()
        }
        if (results.all { it == null }) return@withContext null
        val drivers = results.filterNotNull().flatten()
        val recommended = drivers.firstOrNull { it.source.isRecommended }
        drivers.map { if (it === recommended) it.copy(isRecommended = true) else it }
            .sortedByDescending { it.isRecommended }
    }

    suspend fun download(driver: DownloadableDriver): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val response = client.get(driver.downloadUrl)
            if (response.status.isSuccess()) response.bodyAsBytes() else null
        }.getOrNull()
    }
}
