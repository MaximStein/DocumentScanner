package de.maxim.docscan.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    companion object {
        val FOLDER_URI_KEY = stringPreferencesKey("folder_uri")
        val FILENAME_TEMPLATE_KEY = stringPreferencesKey("filename_template")

        const val DEFAULT_TEMPLATE = "{invoiceNumber}_{date}.pdf"
    }

    val folderUri: Flow<String?> = dataStore.data.map { prefs ->
        prefs[FOLDER_URI_KEY]
    }

    val filenameTemplate: Flow<String> = dataStore.data.map { prefs ->
        prefs[FILENAME_TEMPLATE_KEY] ?: DEFAULT_TEMPLATE
    }

    suspend fun saveFolderUri(uri: String) {
        dataStore.edit { prefs ->
            prefs[FOLDER_URI_KEY] = uri
        }
    }

    suspend fun saveFilenameTemplate(template: String) {
        dataStore.edit { prefs ->
            prefs[FILENAME_TEMPLATE_KEY] = template
        }
    }

    suspend fun clearFolderUri() {
        dataStore.edit { prefs ->
            prefs.remove(FOLDER_URI_KEY)
        }
    }
}
