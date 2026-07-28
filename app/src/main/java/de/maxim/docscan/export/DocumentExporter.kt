package de.maxim.docscan.export

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import de.maxim.docscan.history.ScanHistoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed class ExportResult {
    data class Success(val savedUri: Uri) : ExportResult()
    data class Failure(val message: String, val cause: Throwable? = null) : ExportResult()
}

@Singleton
class DocumentExporter @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val MIME_TYPE_PDF = "application/pdf"
        private const val DEFAULT_FOLDER_NAME = "DocScan"
    }

    suspend fun savePdfToFolder(
        folderUri: Uri,
        fileName: String,
        pdfUri: Uri
    ): ExportResult = withContext(Dispatchers.IO) {
        try {
            val contentResolver = context.contentResolver
            val newDocumentUri = DocumentsContract.createDocument(
                contentResolver,
                DocumentsContract.buildDocumentUriUsingTree(
                    folderUri,
                    DocumentsContract.getTreeDocumentId(folderUri)
                ),
                MIME_TYPE_PDF,
                sanitizePdfName(fileName)
            ) ?: return@withContext ExportResult.Failure(
                "Dokument konnte im Zielordner nicht angelegt werden."
            )

            copyPdf(pdfUri, newDocumentUri)
            ExportResult.Success(newDocumentUri)
        } catch (exception: SecurityException) {
            ExportResult.Failure(
                "Kein Zugriff auf den gewählten Ordner. Bitte den Ordner erneut auswählen.",
                exception
            )
        } catch (exception: Exception) {
            ExportResult.Failure(
                "Speichern fehlgeschlagen: ${exception.localizedMessage}",
                exception
            )
        }
    }

    suspend fun savePdfToDefaultFolder(
        fileName: String,
        pdfUri: Uri
    ): ExportResult = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveWithMediaStore(fileName, pdfUri)
            } else {
                saveToAppDocuments(fileName, pdfUri)
            }
        } catch (exception: Exception) {
            ExportResult.Failure(
                "Speichern fehlgeschlagen: ${exception.localizedMessage}",
                exception
            )
        }
    }

    fun shareDocument(pdfUri: Uri, preferredFileName: String) {
        val shareUri = createShareableCopy(pdfUri, preferredFileName)
        launchShareIntent(listOf(shareUri))
    }

    fun shareDocuments(scans: List<ScanHistoryEntry>) {
        val uris = scans.mapNotNull { scan ->
            runCatching { toShareableUri(Uri.parse(scan.uri)) }.getOrNull()
        }
        if (uris.isEmpty()) {
            throw IllegalStateException("Keine gespeicherten Dokumente zum Teilen gefunden.")
        }
        launchShareIntent(uris)
    }

    suspend fun deleteDocument(scan: ScanHistoryEntry): Boolean = withContext(Dispatchers.IO) {
        val uri = Uri.parse(scan.uri)
        try {
            when (uri.scheme) {
                "file" -> uri.path?.let(::File)?.delete() == true
                else -> context.contentResolver.delete(uri, null, null) > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveWithMediaStore(fileName: String, pdfUri: Uri): ExportResult {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, sanitizePdfName(fileName))
            put(MediaStore.MediaColumns.MIME_TYPE, MIME_TYPE_PDF)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOCUMENTS}/$DEFAULT_FOLDER_NAME"
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val destinationUri = context.contentResolver.insert(collection, values)
            ?: return ExportResult.Failure("Dokument konnte im Gerätespeicher nicht angelegt werden.")

        return try {
            copyPdf(pdfUri, destinationUri)
            context.contentResolver.update(
                destinationUri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null
            )
            ExportResult.Success(destinationUri)
        } catch (exception: Exception) {
            context.contentResolver.delete(destinationUri, null, null)
            ExportResult.Failure(
                "Speichern fehlgeschlagen: ${exception.localizedMessage}",
                exception
            )
        }
    }

    private fun saveToAppDocuments(fileName: String, pdfUri: Uri): ExportResult {
        val documentsRoot = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            ?: context.filesDir
        val targetDirectory = File(documentsRoot, DEFAULT_FOLDER_NAME).apply { mkdirs() }
        val targetFile = createUniqueFile(targetDirectory, sanitizePdfName(fileName))

        context.contentResolver.openInputStream(pdfUri)?.use { input ->
            targetFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return ExportResult.Failure("Quelldatei konnte nicht geöffnet werden.")

        return ExportResult.Success(Uri.fromFile(targetFile))
    }

    private fun copyPdf(sourceUri: Uri, destinationUri: Uri) {
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            context.contentResolver.openOutputStream(destinationUri, "w")?.use { output ->
                input.copyTo(output)
            } ?: throw IllegalStateException("Zieldatei konnte nicht geöffnet werden.")
        } ?: throw IllegalStateException("Quelldatei konnte nicht geöffnet werden.")
    }

    private fun launchShareIntent(uris: List<Uri>) {
        val shareIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }.apply {
            type = MIME_TYPE_PDF
            clipData = ClipData.newRawUri("Dokumente", uris.first())
            uris.drop(1).forEach { clipData?.addItem(ClipData.Item(it)) }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val chooser = Intent.createChooser(shareIntent, "Dokumente teilen").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun createShareableCopy(sourceUri: Uri, preferredFileName: String): Uri {
        val sharedDir = File(context.cacheDir, "shared_docs").apply { mkdirs() }
        val targetFile = File(sharedDir, sanitizePdfName(preferredFileName))

        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            targetFile.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Quelldatei konnte nicht geöffnet werden.")

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            targetFile
        )
    }

    private fun toShareableUri(uri: Uri): Uri {
        if (uri.scheme != "file") return uri
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(requireNotNull(uri.path))
        )
    }

    private fun sanitizePdfName(fileName: String): String {
        val sanitizedBase = fileName
            .replace(Regex("""[/\\:*?"<>|]"""), "_")
            .trim()
            .ifBlank { "scan" }

        return if (sanitizedBase.endsWith(".pdf", ignoreCase = true)) {
            sanitizedBase
        } else {
            "$sanitizedBase.pdf"
        }
    }

    private fun createUniqueFile(directory: File, fileName: String): File {
        val requestedFile = File(directory, fileName)
        if (!requestedFile.exists()) return requestedFile

        val baseName = fileName.removeSuffix(".pdf")
        var suffix = 2
        while (true) {
            val candidate = File(directory, "$baseName ($suffix).pdf")
            if (!candidate.exists()) return candidate
            suffix++
        }
    }

    fun getDisplayNameForUri(uri: Uri): String? {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
