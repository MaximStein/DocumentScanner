package de.maxim.docscan.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.maxim.docscan.settings.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val folderUri: StateFlow<String?> = settingsRepository.folderUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val filenameTemplate: StateFlow<String> = settingsRepository.filenameTemplate
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            SettingsRepository.DEFAULT_TEMPLATE
        )

    fun saveFolderUri(uri: Uri) {
        viewModelScope.launch {
            // Take persistable permission so we can access the folder after restarts
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                // Permission might already be granted or not available
            }
            settingsRepository.saveFolderUri(uri.toString())
        }
    }

    fun clearFolderUri() {
        viewModelScope.launch {
            settingsRepository.clearFolderUri()
        }
    }

    fun saveFilenameTemplate(template: String) {
        viewModelScope.launch {
            settingsRepository.saveFilenameTemplate(template)
        }
    }

    fun getFolderDisplayName(uriString: String): String {
        return try {
            val uri = Uri.parse(uriString)
            // Extract a human-readable path from the URI
            val lastSegment = uri.lastPathSegment ?: return uriString
            // SAF URIs often contain "primary:path/to/folder"
            if (lastSegment.contains(":")) {
                lastSegment.substringAfter(":").ifBlank { lastSegment }
            } else {
                lastSegment
            }
        } catch (e: Exception) {
            uriString
        }
    }
}
