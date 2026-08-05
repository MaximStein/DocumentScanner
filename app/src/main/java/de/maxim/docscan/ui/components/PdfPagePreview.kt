package de.maxim.docscan.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.maxim.docscan.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PdfPagePreview(
    pdfUri: Uri,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewState by produceState<PdfPreviewState>(
        initialValue = PdfPreviewState.Loading,
        key1 = pdfUri
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching { renderFirstPage(context, pdfUri) }
                .fold(
                    onSuccess = PdfPreviewState::Ready,
                    onFailure = { PdfPreviewState.Error }
                )
        }
    }

    when (val state = previewState) {
        PdfPreviewState.Loading -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(240.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
        is PdfPreviewState.Ready -> {
            Image(
                bitmap = state.bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = modifier.fillMaxWidth(),
                contentScale = ContentScale.FillWidth
            )
        }
        PdfPreviewState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(240.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.BrokenImage,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    Text(
                        text = stringResource(R.string.pdf_preview_failed),
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun renderFirstPage(context: Context, uri: Uri): Bitmap {
    val descriptor = if (uri.scheme == "file") {
        ParcelFileDescriptor.open(
            File(requireNotNull(uri.path)),
            ParcelFileDescriptor.MODE_READ_ONLY
        )
    } else {
        context.contentResolver.openFileDescriptor(uri, "r")
            ?: error("PDF konnte nicht geöffnet werden")
    }

    descriptor.use { fileDescriptor ->
        PdfRenderer(fileDescriptor).use { renderer ->
            require(renderer.pageCount > 0) { "PDF enthält keine Seiten" }
            renderer.openPage(0).use { page ->
                val targetWidth = 1_200
                val targetHeight = (page.height * (targetWidth.toFloat() / page.width))
                    .toInt()
                    .coerceAtLeast(1)
                return Bitmap.createBitmap(
                    targetWidth,
                    targetHeight,
                    Bitmap.Config.ARGB_8888
                ).apply {
                    eraseColor(Color.WHITE)
                    page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }
}

private sealed interface PdfPreviewState {
    data object Loading : PdfPreviewState
    data class Ready(val bitmap: Bitmap) : PdfPreviewState
    data object Error : PdfPreviewState
}
