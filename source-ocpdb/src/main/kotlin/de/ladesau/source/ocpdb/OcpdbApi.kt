package de.ladesau.source.ocpdb

import de.ladesau.domain.model.SearchArea
import de.ladesau.domain.port.StationSourceException
import de.ladesau.domain.port.StationSourceException.Reason
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.ceil

/** Welcher Teil von OCPDB gemeint ist. */
internal enum class Feed(val parameter: String) {
    /** Alle Quellen, die einen Status melden können. */
    LIVE("exclude_source_uid"),

    /** Nur das Ladesäulenregister der Bundesnetzagentur, ohne Status. */
    REGISTER("source_uid"),
}

/** Die Abfragen an OCPDB. Kennt HTTP und Fehlercodes, aber keine Strategie. */
internal class OcpdbApi(private val client: OkHttpClient) {
    private val baseUrl = "https://api.mobidata-bw.de/ocpdb/api/public/v1/".toHttpUrl()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun count(feed: Feed, area: SearchArea): Int = fetch(feed, area, limit = 1).totalCount

    /** Mit [changedSince] nur Locations, an denen sich seitdem etwas geändert hat. */
    suspend fun locations(feed: Feed, area: SearchArea, changedSince: Instant? = null): LocationsDto =
        fetch(feed, area, PAGE_LIMIT, changedSince)

    /** Wie viele Locations eine Quelle insgesamt hat, ohne Umkreis. */
    suspend fun countOf(source: String): Int = get<LocationsDto>(
        baseUrl.newBuilder()
            .addPathSegment("locations")
            .addQueryParameter("source_uid", source)
            .addQueryParameter("limit", "1")
            .build(),
    ).totalCount

    suspend fun sources(): List<SourceDto> = get<SourcesDto>(baseUrl.newBuilder().addPathSegment("sources").build()).items

    private suspend fun fetch(feed: Feed, area: SearchArea, limit: Int, changedSince: Instant? = null): LocationsDto {
        val url = baseUrl.newBuilder()
            .addPathSegment("locations")
            .addQueryParameter("lat", area.center.latitude.toString())
            .addQueryParameter("lon", area.center.longitude.toString())
            .addQueryParameter("radius", ceil(area.radius.meters).toInt().toString())
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter(feed.parameter, REGISTER_SOURCE)
            .apply { changedSince?.let { addQueryParameter("modified_since", it.truncatedTo(ChronoUnit.SECONDS).toString()) } }
            .build()
        return get(url)
    }

    private suspend inline fun <reified T> get(url: HttpUrl): T {
        val body = try {
            client.newCall(Request.Builder().url(url).build()).bodyText()
        } catch (e: IOException) {
            throw StationSourceException(Reason.UNREACHABLE, e)
        }
        return try {
            json.decodeFromString<T>(body)
        } catch (e: SerializationException) {
            throw StationSourceException(Reason.UNUSABLE_ANSWER, e)
        }
    }

    /** Endet bei Abbruch der Coroutine sofort, auch wenn die Verbindung gerade hängt. */
    private suspend fun Call.bodyText(): String = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val body = try {
                    response.use(::textOf)
                } catch (e: Exception) {
                    return waiting.resumeWithException(e)
                }
                waiting.resume(body)
            }
        })
    }

    private fun textOf(response: Response): String = when {
        response.code == 429 -> throw StationSourceException(Reason.RATE_LIMITED)
        !response.isSuccessful -> throw StationSourceException(Reason.UNREACHABLE)
        else -> response.body.string()
    }

    companion object {
        /** Ab 500 Einträgen begrenzt OCPDB die Zahl der Abrufe. */
        const val PAGE_LIMIT = 490

        /** So heißt das Ladesäulenregister bei OCPDB. */
        const val REGISTER_SOURCE = "bnetza_api"

        /** Große Umkreise dauerten im Test bis zu 17 Sekunden. */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
