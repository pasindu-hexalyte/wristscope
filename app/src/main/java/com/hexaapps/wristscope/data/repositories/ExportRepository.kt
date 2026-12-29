package com.hexaapps.wristscope.data.repositories

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.hexaapps.wristscope.domain.usecases.ExportFormat
import com.hexaapps.wristscope.domain.usecases.SessionExporter
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class ExportRepository(private val context: Context, private val sessions: SessionRepository) {
    /** Writes the export on the watch and returns the location to show the user. */
    suspend fun export(sessionId: Long, format: ExportFormat): String = withContext(Dispatchers.IO) {
        val session = sessions.session(sessionId).first() ?: throw IOException("Session no longer exists")
        val content = SessionExporter.export(format, session, sessions.points(sessionId))
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(session.startedAtMs))
        val name = "wristscope-${session.type.name.lowercase()}-$stamp.${format.extension}"
        runCatching { writeToDownloads(name, format, content) }.getOrElse { writeToAppStorage(name, content) }
    }

    private fun writeToDownloads(name: String, format: ExportFormat, content: String): String {
        val resolver = context.contentResolver
        val folder = "${Environment.DIRECTORY_DOWNLOADS}/WristScope"
        val uri = resolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, format.mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, folder)
            },
        ) ?: throw IOException("Downloads is unavailable")
        try {
            resolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) }
                ?: throw IOException("Downloads could not be written")
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            throw e
        }
        return "$folder/$name"
    }

    private fun writeToAppStorage(name: String, content: String): String {
        val directory = context.getExternalFilesDir("exports") ?: File(context.filesDir, "exports")
        directory.mkdirs()
        return File(directory, name).apply { writeText(content) }.path
    }
}
