package com.qing.hachimi.desktop.experiment

import com.qing.hachimi.data.api.NeteaseApi
import com.qing.hachimi.data.api.SongApi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CoreLinkFetcherTest {

    @Test
    fun `success goes through the desktop eapi path and upgrades http to https`() {
        val requests = mutableListOf<Request>()
        val client = clientReturning(requests) {
            """{"code":200,"data":[{"id":123,"url":"http://m701.music.126.net/a.flac","level":"lossless","size":1234,"type":"flac","code":200}]}"""
        }
        val fetcher = CoreLinkFetcher(
            SongApi(NeteaseApi(client)),
            mapOf("MUSIC_U" to "selftest"),
            ExperimentArgs.QUALITY,
        )

        val outcome = fetcher.fetch(123)

        assertEquals(200L, outcome.code)
        assertEquals(200L, outcome.dataCode)
        assertEquals("https://m701.music.126.net/a.flac", outcome.url)
        assertEquals(false, outcome.is460)
        assertNull(outcome.error)
        assertEquals("/eapi/song/enhance/player/url/v1", requests[0].url.encodedPath)
        assertTrue(requests[0].header("User-Agent")!!.contains("NeteaseMusicDesktop"))
    }

    @Test
    fun `top level -460 is reported as risk control without a url`() {
        val client = clientReturning(mutableListOf()) {
            """{"code":-460,"message":"网络环境异常"}"""
        }
        val fetcher = CoreLinkFetcher(SongApi(NeteaseApi(client)), emptyMap(), ExperimentArgs.QUALITY)

        val outcome = fetcher.fetch(456)

        assertTrue(outcome.is460)
        assertNull(outcome.url)
        assertEquals(FailureCategories.RISK_CONTROL, FailureCategories.forFetch(outcome))
    }

    @Test
    fun `data level -460 is also risk control`() {
        val client = clientReturning(mutableListOf()) {
            """{"code":200,"data":[{"id":456,"url":null,"level":"lossless","code":-460}]}"""
        }
        val fetcher = CoreLinkFetcher(SongApi(NeteaseApi(client)), emptyMap(), ExperimentArgs.QUALITY)

        val outcome = fetcher.fetch(456)

        assertTrue(outcome.is460)
        assertNull(outcome.url)
    }

    @Test
    fun `no url with 404 is a no_url failure`() {
        val client = clientReturning(mutableListOf()) {
            """{"code":200,"data":[{"id":789,"url":"","level":"lossless","code":404,"message":"无播放权限"}]}"""
        }
        val fetcher = CoreLinkFetcher(SongApi(NeteaseApi(client)), emptyMap(), ExperimentArgs.QUALITY)

        val outcome = fetcher.fetch(789)

        assertEquals(404L, outcome.dataCode)
        assertNull(outcome.url)
        assertEquals(FailureCategories.NO_URL, FailureCategories.forFetch(outcome))
    }

    @Test
    fun `login message is detected`() {
        val client = clientReturning(mutableListOf()) {
            """{"code":301,"message":"账号异常，请重新登录"}"""
        }
        val fetcher = CoreLinkFetcher(SongApi(NeteaseApi(client)), mapOf("MUSIC_U" to "u"), ExperimentArgs.QUALITY)

        val outcome = fetcher.fetch(1)

        assertTrue(outcome.loginRequired)
        assertEquals(FailureCategories.LOGIN_REQUIRED, FailureCategories.forFetch(outcome))
    }

    @Test
    fun `transport errors become api errors`() {
        val client = OkHttpClient.Builder().addInterceptor {
            throw IOException("boom")
        }.build()
        val fetcher = CoreLinkFetcher(SongApi(NeteaseApi(client)), emptyMap(), ExperimentArgs.QUALITY)

        val outcome = fetcher.fetch(1)

        assertNull(outcome.url)
        assertTrue(outcome.error != null)
        assertEquals(FailureCategories.API_ERROR, FailureCategories.forFetch(outcome))
    }

    private fun clientReturning(
        requests: MutableList<Request>,
        body: () -> String,
    ): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests += request
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body().toResponseBody("application/json".toMediaType()))
            .build()
    }.build()
}
