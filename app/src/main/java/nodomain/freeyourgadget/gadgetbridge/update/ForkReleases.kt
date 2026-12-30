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

import org.json.JSONArray

/**
 * FOR THIS FORK ONLY: the builds that the workflow "Build APK" publishes as GitHub pre-releases, and when the app offers one.
 *
 * Each release has the tag `build-<version code>`, the APK `gadgetbridge-build-<version code>.apk`, and one line that starts
 * with "- " for each change. The version code is the number of commits, so it always gets higher.
 *
 * Nothing in here needs Android or the internet, see [ForkUpdateChecker] for that.
 */
object ForkReleases {
    const val PAGE_URL = "https://github.com/isarrider/Gadgetbridge/releases"

    /** Not `releases/latest`, which leaves out pre-releases. It needs no account, and allows 60 requests an hour. */
    const val API_URL = "https://api.github.com/repos/isarrider/Gadgetbridge/releases?per_page=10"

    private const val TAG_PREFIX = "build-"
    const val CHECK_INTERVAL_MILLIS = 6 * 60 * 60 * 1000L
    const val MAX_NOTES = 8

    /** @param publishedAt in ISO 8601 and UTC, such as 2026-12-30T13:42:07Z */
    data class Build(val number: Long, val publishedAt: String, val apkUrl: String, val notes: List<String>, val hasMoreNotes: Boolean)

    /** Returns the newest build with an APK, or null if there is none. Fails if this isn't a list of releases. */
    fun findNewest(releasesJson: String): Build? {
        val releases = JSONArray(releasesJson)
        return (0 until releases.length())
            .map { releases.getJSONObject(it) }
            .filterNot { it.optBoolean("draft") }
            .mapNotNull { release ->
                val number = getNumber(release.optString("tag_name")) ?: return@mapNotNull null
                val assets = release.optJSONArray("assets") ?: JSONArray()
                val apkUrl = (0 until assets.length())
                    .map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name") == "gadgetbridge-build-$number.apk" }
                    ?.optString("browser_download_url")
                // The browser opens it, so it has to be from this repository
                if (apkUrl == null || !apkUrl.startsWith("$PAGE_URL/download/")) {
                    return@mapNotNull null
                }
                val notes = getNotes(release.optString("body"))
                Build(number, release.optString("published_at"), apkUrl, notes.take(MAX_NOTES), notes.size > MAX_NOTES)
            }
            .maxByOrNull { it.number }
    }

    fun getNumber(tag: String): Long? = if (tag.startsWith(TAG_PREFIX)) tag.removePrefix(TAG_PREFIX).toLongOrNull() else null

    fun getNotes(body: String): List<String> = body.lines()
        .map { it.trim() }
        .filter { it.startsWith("- ") }
        .map { it.removePrefix("- ").trim() }
        .filter { it.isNotEmpty() }

    /** Also due if the clock was set back since the last check. */
    fun isCheckDue(nowMillis: Long, lastCheckMillis: Long): Boolean =
        nowMillis < lastCheckMillis || nowMillis - lastCheckMillis >= CHECK_INTERVAL_MILLIS
}
