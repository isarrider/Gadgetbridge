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
package nodomain.freeyourgadget.gadgetbridge.util

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nodomain.freeyourgadget.gadgetbridge.Logging
import nodomain.freeyourgadget.gadgetbridge.R
import org.slf4j.Logger
import org.slf4j.LoggerFactory

/** Shares or saves the log file of the app. Create it together with the fragment, since it registers for the result of the file picker. */
class LogFileSharer(private val fragment: Fragment) {
    // With text/plain, some devices would append .txt to the name of the file
    private val saveLogFile = fragment.registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let { saveLog(it) }
    }

    fun showWarning() {
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setCancelable(true)
            .setTitle(R.string.warning)
            .setMessage(R.string.share_log_warning)
            .setPositiveButton(R.string.share) { _, _ -> shareLog() }
            .setNeutralButton(R.string.save) { _, _ ->
                val date = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
                saveLogFile.launch("gadgetbridge-$date.log")
            }
            .setNegativeButton(R.string.cancel) { _, _ -> }
            .show()
    }

    /** The current log file with all lines written to it, or null if there is none. */
    private fun getFlushedLogFile(): File? {
        val fileName = Logging.getInstance().logPath
        if (fileName == null || fileName.isEmpty()) {
            return null
        }

        // Flush the logs, so that we ensure latest lines are also there
        Logging.getInstance().flush()

        val logFile = File(fileName)
        if (!logFile.exists()) {
            GB.toast("File does not exist", Toast.LENGTH_LONG, GB.INFO)
            return null
        }
        return logFile
    }

    /** Not every device has an app that accepts a shared file and stores it. */
    private fun saveLog(uri: Uri) {
        val logFile = getFlushedLogFile() ?: return
        val context = fragment.requireContext().applicationContext

        fragment.lifecycleScope.launch {
            // The log can have many MB, and the target can be a cloud storage
            val saved = withContext(Dispatchers.IO) {
                try {
                    // Truncate, since an existing file can be selected too
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: throw IOException("Unable to open output stream for $uri")
                    output.use { FileUtils.copyFileToStream(logFile, it) }
                    true
                } catch (e: Exception) {
                    LOG.error("Failed to save the log file", e)
                    false
                }
            }

            if (saved) {
                GB.toast(context, context.getString(R.string.log_saved), Toast.LENGTH_LONG, GB.INFO)
            } else {
                GB.toast(context, context.getString(R.string.log_save_failed), Toast.LENGTH_LONG, GB.ERROR)
            }
        }
    }

    private fun shareLog() {
        val logFile = getFlushedLogFile() ?: return

        val providerUri = FileProvider.getUriForFile(
            fragment.requireContext(),
            fragment.requireContext().applicationContext.packageName + ".screenshot_provider",
            logFile
        )

        val emailIntent = Intent(Intent.ACTION_SEND)
        emailIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        emailIntent.setType("text/plain")
        emailIntent.putExtra(Intent.EXTRA_SUBJECT, "Gadgetbridge log file")
        emailIntent.putExtra(Intent.EXTRA_STREAM, providerUri)
        fragment.startActivity(Intent.createChooser(emailIntent, "Share File"))
    }

    companion object {
        private val LOG: Logger = LoggerFactory.getLogger(LogFileSharer::class.java)
    }
}
