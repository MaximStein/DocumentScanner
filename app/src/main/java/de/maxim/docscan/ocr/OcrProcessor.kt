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
    val boundingBox: OcrBounds?,
    val pageIndex: Int = 0
)

data class OcrBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2

    fun union(other: OcrBounds): OcrBounds = OcrBounds(
        left = minOf(left, other.left),
        top = minOf(top, other.top),
        right = maxOf(right, other.right),
        bottom = maxOf(bottom, other.bottom)
    )
}

private fun Rect?.toOcrBounds(): OcrBounds? = this?.let {
    OcrBounds(left = it.left, top = it.top, right = it.right, bottom = it.bottom)
}

data class OcrResult(
    val fullText: String,
    val blocks: List<TextBlock>,
    val elements: List<TextBlock> = emptyList()
)

@Singleton
class OcrProcessor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun processPages(pageUris: List<Uri>): OcrResult {
        val allBlocks = mutableListOf<TextBlock>()
        val allElements = mutableListOf<TextBlock>()
        val fullTextBuilder = StringBuilder()

        for ((pageIndex, uri) in pageUris.withIndex()) {
            try {
                val image = InputImage.fromFilePath(context, uri)
                val result = recognizeTextFromImage(image)
                if (fullTextBuilder.isNotEmpty()) {
                    fullTextBuilder.append("\n\n--- Page ---\n\n")
                }
                fullTextBuilder.append(result.fullText)
                allBlocks.addAll(result.blocks.map { it.copy(pageIndex = pageIndex) })
                allElements.addAll(result.elements.map { it.copy(pageIndex = pageIndex) })
            } catch (e: Exception) {
                // Skip pages that can't be processed
            }
        }

        return OcrResult(
            fullText = fullTextBuilder.toString(),
            blocks = allBlocks,
            elements = allElements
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
                                boundingBox = line.boundingBox.toOcrBounds()
                            )
                        }
                    }
                    val elements = visionText.textBlocks.flatMap { block ->
                        block.lines.flatMap { line ->
                            line.elements.map { element ->
                                TextBlock(
                                    text = element.text,
                                    boundingBox = element.boundingBox.toOcrBounds()
                                )
                            }
                        }
                    }
                    continuation.resume(
                        OcrResult(
                            fullText = visionText.text,
                            blocks = blocks,
                            elements = elements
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
