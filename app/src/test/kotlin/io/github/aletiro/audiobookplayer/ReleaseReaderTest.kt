package io.github.aletiro.audiobookplayer

import io.github.aletiro.audiobookplayer.update.ReleaseReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseReaderTest {
    private val sha = "ab".repeat(32)
    private fun json(body: String, name: String = "audiobook-player.apk", state: String = "uploaded", url: String = "https://github.com/x.apk") =
        """{"body":"$body","tag_name":"apk","assets":[{"name":"$name","state":"$state","browser_download_url":"$url","digest":"sha256:$sha"}]}"""

    @Test fun `reads what the workflow writes`() {
        val r = ReleaseReader.parse(json("Audiobook Player 1.0.12. Built from abc1234 (push), version 12, signed with the release key."))!!
        assertEquals(12, r.versionCode)
        assertEquals("1.0.12", r.versionName)
        assertEquals(sha, r.sha256)
    }

    @Test fun `ignores unfinished releases`() {
        assertNull(ReleaseReader.parse(json("no number")))
        assertNull(ReleaseReader.parse(json("version 3", state = "new")))
        assertNull(ReleaseReader.parse(json("version 3", name = "other.apk")))
        assertNull(ReleaseReader.parse(json("version 3", url = "http://github.com/x.apk")))
        assertNull(ReleaseReader.parse("""{"body":null,"assets":[]}"""))
    }
}
