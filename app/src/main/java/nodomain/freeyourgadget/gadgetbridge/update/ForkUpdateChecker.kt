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

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nodomain.freeyourgadget.gadgetbridge.BuildConfig
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils
import org.json.JSONException
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * FOR THIS FORK ONLY: checks if there is a newer build in [ForkReleases].
 *
 * The official Gadgetbridge has no access to the internet. The build of this fork has it only for this check: its network
 * security config allows no other server, and [GBApplication.hasDirectInternetAccess] keeps the other features as they are.
 * Nothing about the user or the devices is sent. The browser downloads the APK, so the app needs no permission to install it.
 */
object ForkUpdateChecker {
    private val LOG: Logger = LoggerFactory.getLogger(ForkUpdateChecker::class.java)

    private const val TIMEOUT_MILLIS = 10_000

    private const val PREF_LAST_CHECK = "fork_update_last_check"
    private const val PREF_AVAILABLE = "fork_update_available"
    private const val PREF_SKIPPED = "fork_update_skipped"

    /** Only this kind of build is published. */
    @JvmStatic
    fun isSupported(): Boolean = BuildConfig.BUILD_TYPE == "nopebble"

    /** The one that Android compares, since BuildConfig may have the one of the official releases. */
    fun getInstalled(context: Context): Long =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    /** The number of a newer build that was found before, or 0. It is 0 again once it is installed or skipped. */
    @JvmStatic
    fun getAvailable(context: Context): Long {
        val prefs = GBApplication.getPrefs().preferences
        val available = prefs.getLong(PREF_AVAILABLE, 0)
        return if (available > getInstalled(context) && available > prefs.getLong(PREF_SKIPPED, 0)) available else 0
    }

    /** Silent, and at most every few hours. */
    @JvmStatic
    fun checkOnStart(activity: AppCompatActivity, onChanged: Runnable) {
        val lastCheck = GBApplication.getPrefs().preferences.getLong(PREF_LAST_CHECK, 0)
        if (isSupported() && ForkReleases.isCheckDue(System.currentTimeMillis(), lastCheck)) {
            check(activity, onChanged, false)
        }
    }

    /** Asks right away and shows the result. */
    @JvmStatic
    fun checkFromMenu(activity: AppCompatActivity, onChanged: Runnable) {
        Toast.makeText(activity, R.string.fork_update_checking, Toast.LENGTH_SHORT).show()
        check(activity, onChanged, true)
    }

    private fun check(activity: AppCompatActivity, onChanged: Runnable, isFromMenu: Boolean) {
        // Also if it fails, so that it isn't tried again at each start
        val prefs = GBApplication.getPrefs().preferences
        prefs.edit { putLong(PREF_LAST_CHECK, System.currentTimeMillis()) }
        activity.lifecycleScope.launch {
            val newest = try {
                ForkReleases.findNewest(withContext(Dispatchers.IO) { download() })
            } catch (e: IOException) {
                LOG.warn("The check for updates failed: {}", e.message)
                onFailed(activity, isFromMenu)
                return@launch
            } catch (e: JSONException) {
                LOG.warn("The list of builds can't be read: {}", e.message)
                onFailed(activity, isFromMenu)
                return@launch
            }

            val installed = getInstalled(activity)
            LOG.info("Build {} is installed, the newest one is {}", installed, newest?.number)
            prefs.edit { putLong(PREF_AVAILABLE, newest?.number ?: 0) }
            onChanged.run()
            if (isFromMenu && !activity.isFinishing) {
                if (newest != null && newest.number > installed) {
                    showNewBuild(activity, newest, onChanged)
                } else {
                    Toast.makeText(activity, activity.getString(R.string.fork_update_newest, installed), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun onFailed(activity: AppCompatActivity, isFromMenu: Boolean) {
        if (isFromMenu) {
            Toast.makeText(activity, R.string.fork_update_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun download(): String {
        val connection = URL(ForkReleases.API_URL).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            // GitHub refuses requests without it. The default one has the model of the phone.
            connection.setRequestProperty("User-Agent", "Gadgetbridge-fork")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun showNewBuild(activity: AppCompatActivity, build: ForkReleases.Build, onChanged: Runnable) {
        val message = buildString {
            append(activity.getString(R.string.fork_update_message, build.number, formatTime(build.publishedAt), getInstalled(activity)))
            if (build.notes.isNotEmpty()) {
                append("\n\n").append(activity.getString(R.string.fork_update_whats_new))
                build.notes.forEach { append("\n• ").append(it) }
                if (build.hasMoreNotes) {
                    append("\n• …")
                }
            }
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.fork_update_title)
            .setMessage(message)
            .setPositiveButton(R.string.fork_update_download) { _, _ -> openInBrowser(activity, build.apkUrl) }
            .setNegativeButton(R.string.fork_update_later, null)
            .setNeutralButton(R.string.fork_update_skip) { _, _ ->
                GBApplication.getPrefs().preferences.edit { putLong(PREF_SKIPPED, build.number) }
                onChanged.run()
            }
            .show()
    }

    private fun openInBrowser(activity: AppCompatActivity, url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (e: ActivityNotFoundException) {
            LOG.warn("No browser", e)
            Toast.makeText(activity, R.string.fork_update_no_browser, Toast.LENGTH_LONG).show()
        }
    }

    private fun formatTime(iso: String): String = try {
        DateTimeUtils.formatIsoDateTime(Instant.parse(iso).toEpochMilli())
    } catch (e: DateTimeParseException) {
        iso
    }
}
