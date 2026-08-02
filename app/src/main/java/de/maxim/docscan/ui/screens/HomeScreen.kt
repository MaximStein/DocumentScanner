package de.maxim.docscan.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import de.maxim.docscan.R
import de.maxim.docscan.history.ScanHistoryEntry
import de.maxim.docscan.ui.viewmodel.ScanUiState
import de.maxim.docscan.ui.viewmodel.ScanViewModel
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToSettings: () -> Unit,
    onNavigateToReview: () -> Unit,
    viewModel: ScanViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val recentScans by viewModel.recentScans.collectAsState()
    val context = LocalContext.current
    val activity = context.findActivity() as? ComponentActivity
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedUris by remember { mutableStateOf(emptySet<String>()) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    val selectedScans = remember(recentScans, selectedUris) {
        recentScans.filter { it.uri in selectedUris }
    }

    val scanResultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val scanningResult = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
        activity?.let { viewModel.onScanCompleted(it, scanningResult) }
    }

    LaunchedEffect(uiState is ScanUiState.Review) {
        if (uiState is ScanUiState.Review) {
            onNavigateToReview()
        }
    }

    LaunchedEffect(uiState is ScanUiState.Done) {
        if (uiState is ScanUiState.Done) {
            viewModel.resetToIdle()
        }
    }

    LaunchedEffect(recentScans) {
        selectedUris = selectedUris.intersect(recentScans.mapTo(mutableSetOf()) { it.uri })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (selectedUris.isEmpty()) {
                            stringResource(R.string.app_name)
                        } else {
                            stringResource(R.string.selected_count, selectedUris.size)
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    if (selectedUris.isNotEmpty()) {
                        IconButton(onClick = { selectedUris = emptySet() }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.clear_selection)
                            )
                        }
                    }
                },
                actions = {
                    if (selectedUris.isEmpty()) {
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.settings)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                viewModel.shareScans(selectedScans)
                                selectedUris = emptySet()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = stringResource(R.string.share_selected)
                            )
                        }
                        IconButton(onClick = { showDeleteConfirmation = true }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.delete_selected)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        floatingActionButton = {
            val isLoading = uiState is ScanUiState.Scanning ||
                uiState is ScanUiState.Processing ||
                uiState is ScanUiState.Review
            if (!isLoading && selectedUris.isEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (activity != null) {
                            viewModel.getScanIntentSender(activity) { intentSender ->
                                val request = IntentSenderRequest.Builder(intentSender).build()
                                scanResultLauncher.launch(request)
                            }
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null
                        )
                    },
                    text = { Text(stringResource(R.string.start_scan)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (val state = uiState) {
                is ScanUiState.Scanning,
                is ScanUiState.Processing,
                is ScanUiState.Review -> {
                    LoadingOverlay(
                        message = if (uiState is ScanUiState.Scanning) {
                            stringResource(R.string.starting_scanner)
                        } else {
                            stringResource(R.string.processing_document)
                        }
                    )
                }
                is ScanUiState.Error -> {
                    ErrorDialog(
                        message = state.message,
                        onDismiss = { viewModel.dismissError() }
                    )
                    MainContent(
                        recentScans = recentScans,
                        selectedUris = selectedUris,
                        onOpenScan = viewModel::openSavedScan,
                        onToggleSelection = { uri ->
                            selectedUris = if (uri in selectedUris) {
                                selectedUris - uri
                            } else {
                                selectedUris + uri
                            }
                        }
                    )
                }
                else -> {
                    MainContent(
                        recentScans = recentScans,
                        selectedUris = selectedUris,
                        onOpenScan = viewModel::openSavedScan,
                        onToggleSelection = { uri ->
                            selectedUris = if (uri in selectedUris) {
                                selectedUris - uri
                            } else {
                                selectedUris + uri
                            }
                        }
                    )
                }
            }
        }
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text(stringResource(R.string.delete_scans_title)) },
            text = {
                Text(stringResource(R.string.delete_scans_message, selectedScans.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteScans(selectedScans)
                        selectedUris = emptySet()
                        showDeleteConfirmation = false
                    }
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun MainContent(
    recentScans: List<ScanHistoryEntry>,
    selectedUris: Set<String>,
    onOpenScan: (ScanHistoryEntry) -> Unit,
    onToggleSelection: (String) -> Unit
) {
    if (recentScans.isEmpty()) {
        EmptyState()
    } else {
        RecentScansList(
            recentScans = recentScans,
            selectedUris = selectedUris,
            onOpenScan = onOpenScan,
            onToggleSelection = onToggleSelection
        )
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Description,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.no_scans_yet),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.tap_to_scan),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

@Composable
private fun RecentScansList(
    recentScans: List<ScanHistoryEntry>,
    selectedUris: Set<String>,
    onOpenScan: (ScanHistoryEntry) -> Unit,
    onToggleSelection: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.recent_scans),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            color = MaterialTheme.colorScheme.onSurface
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
            items(recentScans, key = { it.uri }) { scan ->
                val isSelected = scan.uri in selectedUris
                val createdAt = remember(scan.createdAt) {
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        .format(Date(scan.createdAt))
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clickable { onOpenScan(scan) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = scan.fileName,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        supportingContent = {
                            Text(
                                text = stringResource(R.string.created_at, createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingContent = {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { onToggleSelection(scan.uri) }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingOverlay(message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(56.dp),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ErrorDialog(
    message: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.error_title)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ok))
            }
        }
    )
}
