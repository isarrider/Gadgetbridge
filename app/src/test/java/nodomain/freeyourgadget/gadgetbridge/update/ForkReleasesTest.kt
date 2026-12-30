/*  Copyright (C) 2026 isarrider

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.update

import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** With Android's JSON classes, which only TestBase has. */
class ForkReleasesTest : TestBase() {
    private fun release(tag: String, apk: String, body: String = "", draft: Boolean = false, host: String = ForkReleases.PAGE_URL) =
        """{"tag_name":"$tag","draft":$draft,"published_at":"2026-12-30T13:42:07Z","body":"$body","assets":[
            {"name":"notes.txt","browser_download_url":"$host/download/$tag/notes.txt"},
            {"name":"$apk","browser_download_url":"$host/download/$tag/$apk"}]}"""

    @Test
    fun newestBuild() {
        val build = ForkReleases.findNewest(
            "[" + listOf(
                release("build-99", "gadgetbridge-build-99.apk"),
                release("build-101", "gadgetbridge-build-101.apk", "Changes since build 99:\\n\\n- One\\n- Two\\n-\\nThree"),
                release("build-102", "gadgetbridge-build-102.apk", draft = true),
                release("build-103", "something-else.apk"),
                release("v104", "gadgetbridge-build-104.apk"),
                release("build-105", "gadgetbridge-build-105.apk", host = "https://example.com"),
            ).joinToString(",") + "]"
        )!!
        assertEquals(101, build.number)
        assertEquals("https://github.com/isarrider/Gadgetbridge/releases/download/build-101/gadgetbridge-build-101.apk", build.apkUrl)
        assertEquals(listOf("One", "Two"), build.notes)
        assertFalse(build.hasMoreNotes)
    }

    @Test
    fun manyNotes() {
        val body = (1..ForkReleases.MAX_NOTES + 1).joinToString("\\n") { "- $it" }
        val build = ForkReleases.findNewest("[" + release("build-1", "gadgetbridge-build-1.apk", body) + "]")!!
        assertEquals(ForkReleases.MAX_NOTES, build.notes.size)
        assertTrue(build.hasMoreNotes)
    }

    @Test
    fun noBuilds() {
        assertNull(ForkReleases.findNewest("[]"))
        assertThrows(JSONException::class.java) { ForkReleases.findNewest("""{"message":"API rate limit exceeded"}""") }
    }

    @Test
    fun checkIsDue() {
        val now = 1_800_000_000_000L
        assertTrue(ForkReleases.isCheckDue(now, 0))
        assertFalse(ForkReleases.isCheckDue(now, now - ForkReleases.CHECK_INTERVAL_MILLIS + 1))
        assertTrue(ForkReleases.isCheckDue(now, now - ForkReleases.CHECK_INTERVAL_MILLIS))
        assertTrue(ForkReleases.isCheckDue(now, now + 1000))
    }
}
