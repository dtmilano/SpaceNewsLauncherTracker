package com.example.spacenewslaunchertracker

import android.content.res.AssetManager
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.net.UnknownHostException
import java.time.Instant

/** The recorded API responses in `src/debug/assets/fixtures`. */
object Fixtures {
    /**
     * When the fixtures were recorded. The frozen clock defaults to this, so countdowns read
     * as they did at recording time and the history's "today" matches the data.
     */
    val RECORDED_AT: Instant = Instant.parse("2026-12-07T04:50:00Z")

    const val LAUNCHES = "fixtures/ll2-upcoming.json"
    const val NEWS = "fixtures/snapi-articles.json"
    const val HISTORY = "fixtures/gcat-launchlog.tsv"

    /** The asset that answers [url], or null for a request the fixtures do not cover. */
    fun assetFor(url: okhttp3.HttpUrl): String? = when {
        url.host == "ll.thespacedevs.com" && url.encodedPath.endsWith("/launches/upcoming/") -> LAUNCHES
        url.host == "api.spaceflightnewsapi.net" && url.encodedPath.startsWith("/v4/articles") -> NEWS
        url.host == "planet4589.org" && url.encodedPath.endsWith("/launchlog.tsv") -> HISTORY
        else -> null
    }
}

/** How the fixture APIs behave: normally, or failing in one of the ways the UI explains. */
enum class FixtureScenario(val id: String) {
    Normal("normal"),
    /** HTTP 429 with `Retry-After: 120` from every API. */
    RateLimited("rate-limited"),
    /** No network: every request fails as an unknown host. */
    Offline("offline"),
    /** HTTP 503 from every API. */
    ServerError("server-error"),
    /** HTTP 200 with a body no parser accepts. */
    BadData("bad-data"),
}

/**
 * Answers API requests from bundled recordings without touching the network.
 *
 * Added as an OkHttp *application* interceptor, ahead of the HTTP cache, and never calls
 * `proceed`, so no request leaves the device and nothing cached by an earlier real run can
 * leak into a test. A request the fixtures do not cover fails loudly with a 404 rather than
 * quietly going online.
 */
class FixtureInterceptor(
    private val assets: AssetManager,
    private val scenario: FixtureScenario = FixtureScenario.Normal,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val asset = Fixtures.assetFor(request.url)
        fun respond(code: Int, message: String, body: String, type: String, headers: Map<String, String> = emptyMap()) =
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(message)
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .body(body.toResponseBody(type.toMediaType()))
                .build()

        return when (scenario) {
            FixtureScenario.Offline -> throw UnknownHostException("${request.url.host} (fixture: offline)")
            FixtureScenario.RateLimited ->
                respond(429, "Too Many Requests", "{\"detail\":\"Request was throttled.\"}", JSON, mapOf("Retry-After" to "120"))
            FixtureScenario.ServerError -> respond(503, "Service Unavailable", "", JSON)
            FixtureScenario.BadData -> respond(200, "OK", "<html>maintenance</html>", "text/html")
            FixtureScenario.Normal -> {
                if (asset == null) {
                    return respond(404, "Not Found", "No fixture for ${request.url}", "text/plain")
                }
                val body = try {
                    assets.open(asset).bufferedReader().use { it.readText() }
                } catch (missing: IOException) {
                    throw IOException("Fixture $asset is missing from the debug assets", missing)
                }
                respond(200, "OK", body, if (asset.endsWith(".tsv")) TSV else JSON)
            }
        }
    }

    private companion object {
        const val JSON = "application/json"
        const val TSV = "text/tab-separated-values; charset=utf-8"
    }
}
