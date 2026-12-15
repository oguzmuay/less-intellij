package dev.less.iforge

import com.google.gson.JsonParser
import dev.iforge.core.PipelineKind
import dev.iforge.core.lint.LintIssue
import dev.iforge.core.lint.Severity
import dev.less.iforge.editor.PageMessage
import dev.less.iforge.editor.PreviewProtocol
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Host <-> forge-hammer message protocol (contracts §1). */
class PreviewProtocolTest {

    @Test
    fun `parses every page message`() {
        assertEquals(PageMessage.Ready, PreviewProtocol.parse("""{"type":"ready"}"""))
        assertEquals(PageMessage.Navigate(12), PreviewProtocol.parse("""{"type":"navigate","line":12}"""))
        assertEquals(PageMessage.Navigate(1), PreviewProtocol.parse("""{"type":"navigate","line":0}"""))
        assertEquals(PageMessage.Apply, PreviewProtocol.parse("""{"type":"apply"}"""))
        assertEquals(PageMessage.Reject, PreviewProtocol.parse("""{"type":"reject"}"""))
        assertEquals(PageMessage.CodeDiff, PreviewProtocol.parse("""{"type":"codeDiff"}"""))
    }

    @Test
    fun `ignores unknown and malformed messages`() {
        assertNull(PreviewProtocol.parse("""{"type":"explode"}"""))
        assertNull(PreviewProtocol.parse("""{"type":"navigate"}"""))
        assertNull(PreviewProtocol.parse("not json"))
        assertNull(PreviewProtocol.parse("[]"))
    }

    @Test
    fun `render payload uses forge-hammer names and keeps nulls`() {
        val issue = LintIssue(3, 5, "bad \"x\"\n</script>", "expression", Severity.WARNING)
        val json = PreviewProtocol.renderJson("on: push\n", PipelineKind.BITBUCKET_PIPELINES, listOf(issue), null, null)
        val o = JsonParser.parseString(json).asJsonObject
        assertEquals("on: push\n", o["yaml"].asString)
        assertEquals("bitbucket", o["kind"].asString)
        assertTrue(o["proposal"].isJsonNull)
        val i = o["issues"].asJsonArray[0].asJsonObject
        assertEquals(3, i["line"].asInt)
        assertEquals("warning", i["severity"].asString)
        assertEquals("bad \"x\"\n</script>", i["message"].asString)
        // Gson escapes '<' so the payload is safe to inline into executeJavaScript.
        assertTrue("</script>" !in json)
    }

    @Test
    fun `host script calls the injected bridge with m`() {
        assertEquals("window.iforgeHost={postMessage:function(m){send(m)}};", PreviewProtocol.hostScript("send(m)"))
    }
}
