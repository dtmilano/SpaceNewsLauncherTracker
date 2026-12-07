package com.example.spacenewslaunchertracker.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.Clock
import java.util.concurrent.TimeUnit

/**
 * Every orbital launch since 1957, from GCAT.
 *
 * Why GCAT rather than Launch Library 2: LL2 pages its history 100 launches at a time, so the
 * ~7,500 launches since Sputnik would take about 75 requests — five hours of its anonymous
 * allowance. GCAT publishes the whole orbital launch log as one file, updated daily, and
 * answers conditional requests, so this app downloads it once and afterwards only asks "has
 * it changed?".
 *
 * The file is 5 MB, so it is fetched only when the History tab is first opened, kept on disk
 * for a day, and then revalidated with its ETag: an unchanged file costs a 304 and no body.
 *
 * @param interceptors extra application interceptors, ahead of the cache; see
 *   `SpaceRepository`.
 * @param clock time for error timestamps.
 */
class HistoryRepository(
    cacheDir: File,
    interceptors: List<Interceptor> = emptyList(),
    private val clock: Clock = Clock.systemUTC(),
) {

    private val http = OkHttpClient.Builder()
        .cache(Cache(File(cacheDir, "history-http"), HTTP_CACHE_BYTES))
        // A 5 MB body on a slow connection needs longer than the 20 s the feeds get.
        .callTimeout(90, TimeUnit.SECONDS)
        .apply { interceptors.forEach(::addInterceptor) }
        .addNetworkInterceptor { chain ->
            // GCAT sends validators but no freshness lifetime; impose one so a day's worth of
            // app starts never touch the network, while the ETag keeps revalidation cheap.
            chain.proceed(chain.request())
                .newBuilder()
                .header("Cache-Control", "public, max-age=$FRESHNESS_SECONDS")
                .removeHeader("Pragma")
                .build()
        }
        .build()

    private val mutex = Mutex()

    @Volatile private var cached: LaunchHistory? = null

    /**
     * The launch history, from memory, then from the disk cache, then from GCAT.
     *
     * @param revalidate ask GCAT whether the file changed even if the cached copy is fresh.
     *   This sends the ETag, so it re-downloads only when there is something new.
     */
    suspend fun history(revalidate: Boolean = false): LaunchHistory = mutex.withLock {
        if (!revalidate) cached?.let { return it }
        val attemptedAt = clock.instant()
        try {
            withContext(Dispatchers.IO) { fetch(revalidate) }.also { cached = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cause: Throwable) {
            throw LoadFailure(AppError.from(cause, SOURCE_NAME, URL, attemptedAt), cause)
        }
    }

    private fun fetch(revalidate: Boolean): LaunchHistory {
        val request = Request.Builder()
            .url(URL)
            .header("User-Agent", USER_AGENT)
            .apply { if (revalidate) cacheControl(CacheControl.Builder().noCache().build()) }
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw HttpFailure(
                    code = response.code,
                    source = SOURCE_NAME,
                    retryAfterSeconds = response.header("Retry-After")?.trim()?.toIntOrNull(),
                )
            }
            val body = response.body ?: throw MalformedDataException("GCAT sent an empty response")
            return body.charStream().buffered().useLines { GcatParser.parse(it) }
        }
    }

    companion object {
        const val SOURCE_NAME = "GCAT"
        const val URL = "https://planet4589.org/space/gcat/tsv/derived/launchlog.tsv"
        private const val USER_AGENT = "SpaceNewsLauncherTracker/1.0 (Android sample app)"
        private const val HTTP_CACHE_BYTES = 16L * 1024 * 1024
        private const val FRESHNESS_SECONDS = 24 * 60 * 60
    }
}
