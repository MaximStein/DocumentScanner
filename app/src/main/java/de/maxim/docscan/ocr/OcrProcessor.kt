package de.maxim.docscan.ocr

import android.content.Context
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TextBlock(
    val text: String,
    val boundingBox: Rect?
)

data class OcrResult(
    val fullText: String,
    val blocks: List<TextBlock>
)

@Singleton
class OcrProcessor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun processPages(pageUris: List<Uri>): OcrResult {
        val allBlocks = mutableListOf<TextBlock>()
        val fullTextBuilder = StringBuilder()

        for (uri in pageUris) {
            try {
                val image = InputImage.fromFilePath(context, uri)
                val result = recognizeTextFromImage(image)
                if (fullTextBuilder.isNotEmpty()) {
                    fullTextBuilder.append("\n\n--- Page ---\n\n")
                }
                fullTextBuilder.append(result.fullText)
                allBlocks.addAll(result.blocks)
            } catch (e: Exception) {
                // Skip pages that can't be processed
            }
        }

        return OcrResult(
            fullText = fullTextBuilder.toString(),
            blocks = allBlocks
        )
    }

    private suspend fun recognizeTextFromImage(image: InputImage): OcrResult {
        return suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val blocks = visionText.textBlocks.flatMap { block ->
                        block.lines.map { line ->
                            TextBlock(
                                text = line.text,
                                boundingBox = line.boundingBox
                            )
                        }
                    }
                    continuation.resume(
                        OcrResult(
                            fullText = visionText.text,
                            blocks = blocks
                        )
                    )
                }
                .addOnFailureListener { exception ->
                    continuation.resumeWithException(exception)
                }
        }
    }

    fun close() {
        recognizer.close()
    }
}
