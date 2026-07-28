package de.maxim.docscan.scan

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ScanResult(
    val pdfUri: Uri?,
    val pageUris: List<Uri>
)

class ScanLauncher(
    private val activity: ComponentActivity
) {
    private val options: GmsDocumentScannerOptions = run {
        val builder = GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .setPageLimit(10)

        try {
            val setCaptureMode = builder.javaClass.getMethod("setCaptureMode", Int::class.javaPrimitiveType!!)
            setCaptureMode.invoke(builder, GmsDocumentScannerOptions.CAPTURE_MODE_MANUAL)
        } catch (_: Exception) {
            // Older scanner SDK versions expose capture mode constants but no public setter.
        }

        builder.build()
    }

    private val scanner = GmsDocumentScanning.getClient(options)

    suspend fun getIntentSender(): android.content.IntentSender {
        return suspendCancellableCoroutine { continuation ->
            scanner.getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    continuation.resume(intentSender)
                }
                .addOnFailureListener { exception ->
                    continuation.resumeWithException(exception)
                }
        }
    }

    fun parseScanningResult(result: GmsDocumentScanningResult?): ScanResult {
        if (result == null) return ScanResult(pdfUri = null, pageUris = emptyList())

        val pdfUri = result.pdf?.uri
        val pageUris = result.pages?.mapNotNull { it.imageUri } ?: emptyList()

        return ScanResult(pdfUri = pdfUri, pageUris = pageUris)
    }
}

@Composable
fun rememberScanResultLauncher(
    onResult: (GmsDocumentScanningResult?) -> Unit
): ActivityResultLauncher<IntentSenderRequest> {
    return rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val scanningResult = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
        onResult(scanningResult)
    }
}
