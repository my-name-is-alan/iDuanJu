package app.ziyuanbao.core.tool

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRecipeEngineTest {
    @Test
    fun executesRequestExtractsJsonAndCreatesOutput() {
        val executor = FakeToolRequestExecutor("""{"data":{"text":"完成"}}""")
        val result = ToolRecipeEngine.execute(recipe, mapOf("text" to "输入"), emptyMap(), executor)
        assertEquals("完成", result.components.single().text)
        assertEquals("https://api.example.com/format", executor.requests.single().url)
        assertTrue(executor.requests.single().bodyString().contains("输入"))
    }

    @Test
    fun parseFailureDoesNotPretendEmptyResult() {
        val broken = JSONObject(recipe.toString()).put("extract", JSONObject().put("type", "jsonpath").put("rule", "$.missing"))
        val error = runCatching { ToolRecipeEngine.execute(broken, emptyMap(), emptyMap(), FakeToolRequestExecutor("{}")) }.exceptionOrNull()
        assertTrue(error is ToolException)
        assertEquals("E_PARSE", (error as ToolException).code)
    }

    @Test
    fun supportsCssXPathRegexChainAndEach() {
        val html = "<ul><li><a href=\"/a\">甲</a></li><li><a href=\"/b\">乙</a></li></ul>"
        val css = JSONObject("""{"request":{"url":"https://example.com"},"extract":{"type":"css","rule":"li a","attr":"abs:href","each":true},"output":{"type":"cards"}}""")
        val result = ToolRecipeEngine.execute(css, emptyMap(), emptyMap(), FakeToolRequestExecutor(html))
        assertEquals(listOf("https://example.com/a", "https://example.com/b"), result.components.map { it.text })

        val xpath = JSONObject(recipe.toString()).put("extract", JSONObject().put("type", "xpath").put("rule", "//li/a/text()"))
        assertEquals("甲", ToolRecipeEngine.execute(xpath, emptyMap(), emptyMap(), FakeToolRequestExecutor(html)).components.single().text)

        val regex = JSONObject(recipe.toString()).put("extract", JSONObject().put("type", "regex").put("rule", "甲").put("group", 0))
        assertEquals("甲", ToolRecipeEngine.execute(regex, emptyMap(), emptyMap(), FakeToolRequestExecutor(html)).components.single().text)
    }

    @Test
    fun resolvesReferencesAndCapsPagination() {
        val paged = JSONObject(recipe.toString())
            .put("request", JSONObject().put("url", "https://api.example.com/items/{id}"))
            .put("pagination", JSONObject().put("nextCursor", "$.next").put("hasMore", true))
        val executor = FakeToolRequestExecutor("""{"data":{"text":"一页"},"next":"cursor-2","hasMore":true}""")
        val result = ToolRecipeEngine.execute(paged, mapOf("id" to "a b"), emptyMap(), executor)
        assertEquals("https://api.example.com/items/a%20b", executor.requests.single().url)
        assertEquals("cursor-2", result.nextCursor)
        assertTrue(result.hasMore)
        val empty = ToolRecipeEngine.execute(paged, emptyMap(), emptyMap(), FakeToolRequestExecutor("""{"data":{},"hasMore":true}"""))
        assertFalse(empty.hasMore)
    }

    private val recipe = JSONObject("""{
      "request":{"method":"POST","url":"https://api.example.com/format","body":{"${'$'}json":{"text":{"${'$'}value":"text"}}},"responseType":"json"},
      "extract":{"type":"jsonpath","rule":"$.data.text"},
      "output":{"type":"code"}
    }""")

    private class FakeToolRequestExecutor(private val text: String) : ToolRequestExecutor {
        val requests = mutableListOf<ToolRequest>()
        override fun execute(request: ToolRequest) = ToolResponse(200, request.url, emptyMap(), text).also { requests += request }
    }

    private fun ToolRequest.bodyString() = body?.toString(Charsets.UTF_8).orEmpty()
}
