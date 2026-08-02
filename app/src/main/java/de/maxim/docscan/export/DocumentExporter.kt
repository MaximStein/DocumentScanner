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
    data class Success(
        val savedUri: Uri,
        val savedFileName: String
    ) : ExportResult()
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
            val requestedFileName = sanitizePdfName(fileName)
            val uniqueFileName = createUniqueFileName(
                requestedFileName = requestedFileName,
                existingFileNames = getDocumentTreeFileNames(folderUri)
            )
            val newDocumentUri = DocumentsContract.createDocument(
                contentResolver,
                DocumentsContract.buildDocumentUriUsingTree(
                    folderUri,
                    DocumentsContract.getTreeDocumentId(folderUri)
                ),
                MIME_TYPE_PDF,
                uniqueFileName
            ) ?: return@withContext ExportResult.Failure(
                "Dokument konnte im Zielordner nicht angelegt werden."
            )

            copyPdf(pdfUri, newDocumentUri)
            ExportResult.Success(
                savedUri = newDocumentUri,
                savedFileName = getDisplayNameForUri(newDocumentUri) ?: uniqueFileName
            )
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

    suspend fun renameDocument(
        scan: ScanHistoryEntry,
        requestedFileName: String
    ): ExportResult = withContext(Dispatchers.IO) {
        val sourceUri = Uri.parse(scan.uri)
        val sanitizedName = sanitizePdfName(requestedFileName)

        try {
            if (sourceUri.scheme == "file") {
                val sourceFile = sourceUri.path?.let(::File)
                    ?: return@withContext ExportResult.Failure("Dateipfad ist ungültig.")
                val parent = sourceFile.parentFile
                    ?: return@withContext ExportResult.Failure("Dateiordner wurde nicht gefunden.")
                val uniqueName = createUniqueFileName(
                    requestedFileName = sanitizedName,
                    existingFileNames = parent.list()
                        ?.filterNot { it.equals(sourceFile.name, ignoreCase = true) }
                        .orEmpty()
                )
                if (sourceFile.name == uniqueName) {
                    return@withContext ExportResult.Success(sourceUri, sourceFile.name)
                }
                val targetFile = File(parent, uniqueName)
                if (!sourceFile.renameTo(targetFile)) {
                    return@withContext ExportResult.Failure("Datei konnte nicht umbenannt werden.")
                }
                return@withContext ExportResult.Success(Uri.fromFile(targetFile), targetFile.name)
            }

            if (scan.fileName == sanitizedName) {
                return@withContext ExportResult.Success(sourceUri, scan.fileName)
            }

            val renamedUri = if (DocumentsContract.isDocumentUri(context, sourceUri)) {
                DocumentsContract.renameDocument(
                    context.contentResolver,
                    sourceUri,
                    sanitizedName
                )
            } else {
                null
            }

            if (renamedUri != null) {
                return@withContext ExportResult.Success(
                    renamedUri,
                    getDisplayNameForUri(renamedUri) ?: sanitizedName
                )
            }

            val updatedRows = context.contentResolver.update(
                sourceUri,
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, sanitizedName)
                },
                null,
                null
            )
            if (updatedRows <= 0) {
                return@withContext ExportResult.Failure("Dokument konnte nicht umbenannt werden.")
            }

            ExportResult.Success(
                sourceUri,
                getDisplayNameForUri(sourceUri) ?: sanitizedName
            )
        } catch (exception: Exception) {
            ExportResult.Failure(
                "Bearbeiten fehlgeschlagen: ${exception.localizedMessage}",
                exception
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveWithMediaStore(fileName: String, pdfUri: Uri): ExportResult {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val relativePath = "${Environment.DIRECTORY_DOCUMENTS}/$DEFAULT_FOLDER_NAME/"
        val uniqueFileName = createUniqueFileName(
            requestedFileName = sanitizePdfName(fileName),
            existingFileNames = getMediaStoreFileNames(collection, relativePath)
        )
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueFileName)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME_TYPE_PDF)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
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
            ExportResult.Success(
                savedUri = destinationUri,
                savedFileName = getDisplayNameForUri(destinationUri) ?: uniqueFileName
            )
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
        val uniqueFileName = createUniqueFileName(
            requestedFileName = sanitizePdfName(fileName),
            existingFileNames = targetDirectory.list()?.toList().orEmpty()
        )
        val targetFile = File(targetDirectory, uniqueFileName)

        context.contentResolver.openInputStream(pdfUri)?.use { input ->
            targetFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return ExportResult.Failure("Quelldatei konnte nicht geöffnet werden.")

        return ExportResult.Success(
            savedUri = Uri.fromFile(targetFile),
            savedFileName = targetFile.name
        )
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

    private fun getDocumentTreeFileNames(folderUri: Uri): List<String> {
        return try {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                folderUri,
                DocumentsContract.getTreeDocumentId(folderUri)
            )
            queryDisplayNames(childrenUri)
        } catch (_: Exception) {
            emptyList()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun getMediaStoreFileNames(collection: Uri, relativePath: String): List<String> {
        return try {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(relativePath),
                null
            )?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun queryDisplayNames(uri: Uri): List<String> {
        return context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }.orEmpty()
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
