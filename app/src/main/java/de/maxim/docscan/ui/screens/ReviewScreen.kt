package de.maxim.docscan.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import de.maxim.docscan.R
import de.maxim.docscan.ui.viewmodel.ScanUiState
import de.maxim.docscan.ui.viewmodel.ScanViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    onNavigateBack: () -> Unit,
    viewModel: ScanViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val activity = LocalContext.current.findReviewActivity() as? ComponentActivity

    val reviewState = uiState as? ScanUiState.Review

    val scanResultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val scanningResult = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
        activity?.let { viewModel.onScanCompleted(it, scanningResult) }
    }

    var invoiceNumber by rememberSaveable(reviewState?.invoiceNumber) {
        mutableStateOf(reviewState?.invoiceNumber ?: "")
    }
    var invoiceDate by rememberSaveable(reviewState?.invoiceDate) {
        mutableStateOf(reviewState?.invoiceDate ?: "")
    }

    val leaveReview = {
        viewModel.resetToIdle()
    }

    BackHandler(enabled = reviewState != null) {
        leaveReview()
    }

    LaunchedEffect(reviewState?.message) {
        reviewState?.message?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearReviewMessage()
        }
    }

    LaunchedEffect(uiState is ScanUiState.Done) {
        if (uiState is ScanUiState.Done) {
            viewModel.resetToIdle()
        }
    }

    LaunchedEffect(uiState is ScanUiState.Idle) {
        if (uiState is ScanUiState.Idle) {
            onNavigateBack()
        }
    }

    LaunchedEffect(uiState is ScanUiState.Error) {
        if (uiState is ScanUiState.Error) {
            onNavigateBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (reviewState?.historyEntry != null) {
                                R.string.edit_document_title
                            } else {
                                R.string.review_title
                            }
                        )
                    )
                },
                navigationIcon = {
                    IconButton(onClick = leaveReview) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        when (val state = uiState) {
            is ScanUiState.Saving -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(56.dp))
                        Text(
                            text = stringResource(R.string.saving),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            is ScanUiState.Review -> {
                ReviewContent(
                    state = state,
                    invoiceNumber = invoiceNumber,
                    invoiceDate = invoiceDate,
                    onInvoiceNumberChange = { newVal ->
                        invoiceNumber = newVal
                        viewModel.updateInvoiceFields(newVal, invoiceDate)
                    },
                    onInvoiceDateChange = { newVal ->
                        invoiceDate = newVal
                        viewModel.updateInvoiceFields(invoiceNumber, newVal)
                    },
                    onClearFields = {
                        invoiceNumber = ""
                        invoiceDate = ""
                        viewModel.updateInvoiceFields("", "")
                    },
                    onSave = {
                        viewModel.saveDocument()
                    },
                    onShare = {
                        viewModel.shareCurrentDocument()
                    },
                    onScanAgain = {
                        activity?.let {
                            viewModel.getScanIntentSender(it) { intentSender ->
                                val request = IntentSenderRequest.Builder(intentSender).build()
                                scanResultLauncher.launch(request)
                            }
                        }
                    },
                    modifier = Modifier.padding(paddingValues)
                )
            }

            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewContent(
    state: ScanUiState.Review,
    invoiceNumber: String,
    invoiceDate: String,
    onInvoiceNumberChange: (String) -> Unit,
    onInvoiceDateChange: (String) -> Unit,
    onClearFields: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onScanAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val initialDateMillis = remember(invoiceDate) { invoiceDate.toEpochMillisOrNull() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // PDF Preview
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            if (state.pageUris.isNotEmpty()) {
                AsyncImage(
                    model = state.pageUris.first(),
                    contentDescription = stringResource(R.string.document_preview),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.707f) // A4 ratio
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                        Text(
                            text = stringResource(R.string.pdf_only),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (state.pageUris.isNotEmpty()) {
            Text(
                text = stringResource(R.string.pages_scanned, state.pageUris.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Extraction fields
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.document_details),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                OutlinedTextField(
                    value = invoiceDate,
                    onValueChange = {},
                    label = { Text(stringResource(R.string.invoice_date)) },
                    placeholder = { Text("2026-03-25") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { showDatePicker = true },
                    singleLine = true,
                    readOnly = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        Row {
                            if (invoiceDate.isNotBlank()) {
                                IconButton(onClick = { onInvoiceDateChange("") }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.clear_date)
                                    )
                                }
                            }
                            IconButton(onClick = { showDatePicker = true }) {
                                Icon(
                                    imageVector = Icons.Default.CalendarMonth,
                                    contentDescription = stringResource(R.string.open_date_picker)
                                )
                            }
                        }
                    },
                    supportingText = {
                        Text(
                            text = stringResource(R.string.date_format_hint),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )

                OutlinedTextField(
                    value = invoiceNumber,
                    onValueChange = onInvoiceNumberChange,
                    label = { Text(stringResource(R.string.invoice_number)) },
                    placeholder = { Text("DOK-2026-123") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    trailingIcon = {
                        if (invoiceNumber.isNotBlank()) {
                            IconButton(onClick = { onInvoiceNumberChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.clear_document_number)
                                )
                            }
                        }
                    }
                )

                TextButton(onClick = onClearFields) {
                    Text(stringResource(R.string.clear_both_fields))
                }

                // Confidence indicator
                if (state.extraction.confidence > 0f) {
                    Text(
                        text = stringResource(
                            R.string.extraction_confidence,
                            (state.extraction.confidence * 100).toInt()
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            state.extraction.confidence >= 0.8f -> MaterialTheme.colorScheme.primary
                            state.extraction.confidence >= 0.4f -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        // Filename preview
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = stringResource(R.string.filename_preview),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = state.suggestedFileName,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Action buttons
        Button(
            onClick = onSave,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.pdfUri != null
        ) {
            Icon(
                imageVector = Icons.Default.Save,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                stringResource(
                    if (state.historyEntry != null) {
                        R.string.save_changes
                    } else {
                        R.string.save
                    }
                )
            )
        }

        OutlinedButton(
            onClick = onShare,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.pdfUri != null
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(stringResource(R.string.share))
        }

        OutlinedButton(
            onClick = onScanAgain,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(stringResource(R.string.scan_again))
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDateMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedDate = datePickerState.selectedDateMillis?.toIsoDateString()
                        onInvoiceDateChange(selectedDate ?: "")
                        showDatePicker = false
                    }
                ) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

private tailrec fun Context.findReviewActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findReviewActivity()
    else -> null
}

private fun String.toEpochMillisOrNull(): Long? {
    return try {
        val date = LocalDate.parse(this, DateTimeFormatter.ISO_LOCAL_DATE)
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    } catch (_: Exception) {
        null
    }
}

private fun Long.toIsoDateString(): String {
    return Instant.ofEpochMilli(this)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ISO_LOCAL_DATE)
}
