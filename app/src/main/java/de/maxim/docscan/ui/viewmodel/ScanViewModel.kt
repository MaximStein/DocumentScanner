package de.maxim.docscan.ui.viewmodel

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import dagger.hilt.android.lifecycle.HiltViewModel
import de.maxim.docscan.extraction.ExtractionResult
import de.maxim.docscan.extraction.InvoiceExtractor
import de.maxim.docscan.export.DocumentExporter
import de.maxim.docscan.export.ExportResult
import de.maxim.docscan.export.createUniqueFileName
import de.maxim.docscan.history.ScanHistoryEntry
import de.maxim.docscan.history.ScanHistoryRepository
import de.maxim.docscan.naming.FileNameGenerator
import de.maxim.docscan.ocr.OcrProcessor
import de.maxim.docscan.ocr.OcrResult
import de.maxim.docscan.scan.ScanLauncher
import de.maxim.docscan.scan.ScanResult
import de.maxim.docscan.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class ScanUiState {
    object Idle : ScanUiState()
    object Scanning : ScanUiState()
    object Processing : ScanUiState()
    data class Review(
        val pdfUri: Uri?,
        val pageUris: List<Uri>,
        val suggestedFileName: String,
        val invoiceNumber: String,
        val invoiceDate: String,
        val extraction: ExtractionResult,
        val historyEntry: ScanHistoryEntry? = null,
        val isFileNameCustomized: Boolean = false,
        val message: String? = null
    ) : ScanUiState()
    object Saving : ScanUiState()
    data class Done(val savedFileName: String) : ScanUiState()
    data class Error(val message: String) : ScanUiState()
}

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val ocrProcessor: OcrProcessor,
    private val invoiceExtractor: InvoiceExtractor,
    private val fileNameGenerator: FileNameGenerator,
    private val documentExporter: DocumentExporter,
    private val settingsRepository: SettingsRepository,
    private val scanHistoryRepository: ScanHistoryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()
    val recentScans: StateFlow<List<ScanHistoryEntry>> = scanHistoryRepository.recentScans
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var currentScanResult: ScanResult? = null

    fun getScanIntentSender(
        activity: ComponentActivity,
        onIntentSender: (android.content.IntentSender) -> Unit
    ) {
        _uiState.value = ScanUiState.Scanning
        val launcher = ScanLauncher(activity)
        viewModelScope.launch {
            try {
                val intentSender = launcher.getIntentSender()
                onIntentSender(intentSender)
            } catch (e: Exception) {
                _uiState.value = ScanUiState.Error(
                    "Kamera konnte nicht gestartet werden: ${e.localizedMessage}"
                )
            }
        }
    }

    fun onScanCompleted(
        activity: ComponentActivity,
        gmsResult: GmsDocumentScanningResult?
    ) {
        if (gmsResult == null) {
            _uiState.value = ScanUiState.Idle
            return
        }

        val launcher = ScanLauncher(activity)
        val scanResult = launcher.parseScanningResult(gmsResult)
        currentScanResult = scanResult

        if (scanResult.pageUris.isEmpty() && scanResult.pdfUri == null) {
            _uiState.value = ScanUiState.Error("Scan-Ergebnis ist leer.")
            return
        }

        processScannedDocument(scanResult)
    }

    private fun processScannedDocument(scanResult: ScanResult) {
        _uiState.value = ScanUiState.Processing
        viewModelScope.launch {
            try {
                val ocrResult = if (scanResult.pageUris.isNotEmpty()) {
                    ocrProcessor.processPages(scanResult.pageUris)
                } else {
                    OcrResult(fullText = "", blocks = emptyList())
                }

                val extraction = invoiceExtractor.extract(ocrResult)
                val template = settingsRepository.filenameTemplate.first()

                val suggestedFileName = fileNameGenerator.generateFileName(
                    date = extraction.invoiceDate,
                    invoiceNumber = extraction.invoiceNumber,
                    template = template
                )

                showReview(
                    ScanUiState.Review(
                        pdfUri = scanResult.pdfUri,
                        pageUris = scanResult.pageUris,
                        suggestedFileName = suggestedFileName,
                        invoiceNumber = extraction.invoiceNumber ?: "",
                        invoiceDate = extraction.invoiceDate ?: "",
                        extraction = extraction
                    )
                )
            } catch (e: Exception) {
                // Even if OCR fails, still allow user to review and manually name the file
                val suggestedFileName = fileNameGenerator.generateFileName(
                    date = null,
                    invoiceNumber = null
                )
                showReview(
                    ScanUiState.Review(
                        pdfUri = scanResult.pdfUri,
                        pageUris = scanResult.pageUris,
                        suggestedFileName = suggestedFileName,
                        invoiceNumber = "",
                        invoiceDate = "",
                        extraction = ExtractionResult(null, null, 0f)
                    )
                )
            }
        }
    }

    private fun showReview(review: ScanUiState.Review) {
        _uiState.value = review
    }

    fun openSavedScan(scan: ScanHistoryEntry) {
        showReview(
            ScanUiState.Review(
                pdfUri = Uri.parse(scan.uri),
                pageUris = emptyList(),
                suggestedFileName = scan.fileName,
                invoiceNumber = scan.invoiceNumber,
                invoiceDate = scan.invoiceDate,
                extraction = ExtractionResult(
                    invoiceNumber = scan.invoiceNumber.ifBlank { null },
                    invoiceDate = scan.invoiceDate.ifBlank { null },
                    confidence = 0f
                ),
                historyEntry = scan
            )
        )
    }

    fun updateInvoiceFields(invoiceNumber: String, invoiceDate: String) {
        if (_uiState.value !is ScanUiState.Review) return
        viewModelScope.launch {
            val template = settingsRepository.filenameTemplate.first()
            val newFileName = fileNameGenerator.generateFileName(
                date = invoiceDate.ifBlank { null },
                invoiceNumber = invoiceNumber.ifBlank { null },
                template = template
            )
            val latest = _uiState.value as? ScanUiState.Review ?: return@launch
            _uiState.value = latest.copy(
                invoiceNumber = invoiceNumber,
                invoiceDate = invoiceDate,
                suggestedFileName = if (latest.isFileNameCustomized) {
                    latest.suggestedFileName
                } else {
                    newFileName
                }
            )
        }
    }

    fun updateFileName(fileName: String) {
        updateReviewState {
            it.copy(
                suggestedFileName = fileName,
                isFileNameCustomized = true
            )
        }
    }

    fun saveDocument() {
        val current = _uiState.value as? ScanUiState.Review ?: return
        val pdfUri = current.pdfUri ?: run {
            _uiState.value = current.copy(
                message = "Keine PDF-Datei zum Speichern vorhanden."
            )
            return
        }

        _uiState.value = ScanUiState.Saving

        viewModelScope.launch {
            try {
                val existingScan = current.historyEntry
                val fileName = createUniqueFileName(
                    requestedFileName = current.suggestedFileName,
                    existingFileNames = scanHistoryRepository.recentScans
                        .first()
                        .filterNot { it.uri == existingScan?.uri }
                        .map { it.fileName }
                )
                val result = if (existingScan != null) {
                    documentExporter.renameDocument(existingScan, fileName)
                } else {
                    val folderUriString = settingsRepository.folderUri.first()
                    if (folderUriString != null) {
                        val folderUri = Uri.parse(folderUriString)
                        documentExporter.savePdfToFolder(folderUri, fileName, pdfUri)
                    } else {
                        documentExporter.savePdfToDefaultFolder(fileName, pdfUri)
                    }
                }

                when (result) {
                    is ExportResult.Success -> {
                        val updatedEntry = ScanHistoryEntry(
                                uri = result.savedUri.toString(),
                                fileName = result.savedFileName,
                                createdAt = existingScan?.createdAt ?: System.currentTimeMillis(),
                                invoiceNumber = current.invoiceNumber,
                                invoiceDate = current.invoiceDate
                            )
                        if (existingScan != null) {
                            scanHistoryRepository.updateScan(existingScan.uri, updatedEntry)
                        } else {
                            scanHistoryRepository.addRecentScan(updatedEntry)
                        }
                        _uiState.value = ScanUiState.Done(
                            savedFileName = result.savedFileName
                        )
                    }
                    is ExportResult.Failure -> {
                        _uiState.value = current.copy(message = result.message)
                    }
                }
            } catch (e: Exception) {
                _uiState.value = current.copy(
                    message = "Speichern fehlgeschlagen: ${e.localizedMessage}"
                )
            }
        }
    }

    private fun updateReviewState(
        transform: (ScanUiState.Review) -> ScanUiState.Review
    ) {
        val current = _uiState.value as? ScanUiState.Review ?: return
        _uiState.value = transform(current)
    }

    fun shareScans(scans: List<ScanHistoryEntry>) {
        try {
            documentExporter.shareDocuments(scans)
        } catch (e: Exception) {
            _uiState.value = ScanUiState.Error("Teilen fehlgeschlagen: ${e.localizedMessage}")
        }
    }

    fun deleteScans(scans: List<ScanHistoryEntry>) {
        viewModelScope.launch {
            val deletedUris = scans
                .filter { documentExporter.deleteDocument(it) }
                .mapTo(mutableSetOf()) { it.uri }

            if (deletedUris.isNotEmpty()) {
                scanHistoryRepository.removeScans(deletedUris)
            }

            if (deletedUris.size != scans.size) {
                _uiState.value = ScanUiState.Error(
                    "Mindestens ein Dokument konnte nicht gelöscht werden."
                )
            }
        }
    }

    fun shareCurrentDocument() {
        val current = _uiState.value as? ScanUiState.Review ?: return
        val pdfUri = current.pdfUri ?: return
        try {
            documentExporter.shareDocument(pdfUri, current.suggestedFileName)
        } catch (e: Exception) {
            _uiState.value = current.copy(
                message = "Teilen fehlgeschlagen: ${e.localizedMessage}"
            )
        }
    }

    fun clearReviewMessage() {
        updateReviewState { it.copy(message = null) }
    }

    fun resetToIdle() {
        _uiState.value = ScanUiState.Idle
        currentScanResult = null
    }

    fun dismissError() {
        _uiState.value = ScanUiState.Idle
    }
}
