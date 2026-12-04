package app.iduanju.core.plugin

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HgPluginTlsTest {
    @Test fun `only the exact HTTPS origin qualifies`() {
        assertTrue(HgPluginTls.appliesTo("https://hg.vps.xyz34.fan/api".toHttpUrl()))
        assertTrue(HgPluginTls.appliesTo("https://HG.vps.xyz34.fan:443/api".toHttpUrl()))
        listOf(
            "http://hg.vps.xyz34.fan:443/",
            "https://hg.vps.xyz34.fan:80/",
            "https://hg.vps.xyz34.fan./",
            "https://sub.hg.vps.xyz34.fan/",
            "https://hg.vps.xyz34.fan.example.org/",
            "https://vps.xyz34.fan/",
        ).forEach { assertFalse(it, HgPluginTls.appliesTo(it.toHttpUrl())) }
    }

    @Test fun `compatibility client rejects other origins before networking`() {
        val base = OkHttpClient()
        val client = HgPluginTls.clientFrom(base)
        assertSame(base.hostnameVerifier, client.hostnameVerifier)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        val error = assertThrows(IllegalStateException::class.java) {
            client.newCall(Request.Builder().url("https://example.invalid/").build()).execute().close()
        }
        assertEquals("HG TLS client used outside its HTTPS origin", error.message)
    }
}
