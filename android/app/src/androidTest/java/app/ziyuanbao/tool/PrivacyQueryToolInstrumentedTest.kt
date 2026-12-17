package app.ziyuanbao.tool

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ziyuanbao.core.plugin.PluginBundle
import app.ziyuanbao.core.plugin.PluginHost
import app.ziyuanbao.core.plugin.PluginInstance
import app.ziyuanbao.core.tool.ToolResult
import app.ziyuanbao.plugin.QuickJSEngine
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PrivacyQueryToolInstrumentedTest {
    @Test
    fun privacyRecipeEncodesInputAndDisplaysJsonResult() = runBlocking {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val bundle = PluginBundle.parse(JSONObject()
            .put("manifest", JSONObject(assets.open("tool-privacy-query/manifest.json").bufferedReader().readText()))
            .put("files", JSONObject().put("main.js", assets.open("tool-privacy-query/main.js").bufferedReader().readText()))
            .toString())
        var requestedUrl = ""
        val host = PluginHost(bundle.manifest, File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "tool-privacy-query"))
        host.fixture = { _, url ->
            requestedUrl = url
            Triple(200, emptyMap(), """{"success":true,"data":{"query":"8.8.8.8 test","country":"Example"}}""".toByteArray())
        }
        val instance = PluginInstance(bundle, host, ::QuickJSEngine)
        try {
            val runtime = ToolRuntime { instance }
            val catalog = runtime.catalog(instance.bundle.manifest.id)
            assertEquals("隐私信息查询", catalog.tools.single().name)
            val session = runtime.session(instance.bundle.manifest.id, catalog, PluginToolRequestExecutor(host))
            session.open("lookup")
            session.updateValue("value", "8.8.8.8 test")
            session.dispatch("execute").join()
            assertTrue(session.error.orEmpty(), session.error == null)
            val result = session.result as ToolResult
            assertEquals("json", result.components.single().type)
            assertTrue(result.components.single().text.contains("Example"))
            assertEquals("https://privacy.aiuys.com/api/query?value=8.8.8.8%20test", requestedUrl)
        } finally {
            instance.close()
        }
    }
}
