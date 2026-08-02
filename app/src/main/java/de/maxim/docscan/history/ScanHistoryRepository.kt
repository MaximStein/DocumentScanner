package de.maxim.docscan.history

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class ScanHistoryEntry(
    val uri: String,
    val fileName: String,
    val createdAt: Long,
    val invoiceNumber: String = "",
    val invoiceDate: String = ""
)

@Singleton
class ScanHistoryRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    companion object {
        private val RECENT_SCANS_KEY = stringPreferencesKey("recent_scans")
    }

    val recentScans: Flow<List<ScanHistoryEntry>> = dataStore.data.map { prefs ->
        decodeScans(prefs[RECENT_SCANS_KEY])
    }

    suspend fun addRecentScan(entry: ScanHistoryEntry) {
        dataStore.edit { prefs ->
            val current = decodeScans(prefs[RECENT_SCANS_KEY])
            val updated = listOf(entry) + current.filterNot { it.uri == entry.uri }
            prefs[RECENT_SCANS_KEY] = encodeScans(updated)
        }
    }

    suspend fun removeScans(uris: Set<String>) {
        dataStore.edit { prefs ->
            val updated = decodeScans(prefs[RECENT_SCANS_KEY])
                .filterNot { it.uri in uris }
            prefs[RECENT_SCANS_KEY] = encodeScans(updated)
        }
    }

    suspend fun updateScan(previousUri: String, updatedEntry: ScanHistoryEntry) {
        dataStore.edit { prefs ->
            val current = decodeScans(prefs[RECENT_SCANS_KEY])
            val updated = current.map { scan ->
                if (scan.uri == previousUri) updatedEntry else scan
            }
            prefs[RECENT_SCANS_KEY] = encodeScans(
                if (updated.any { it.uri == updatedEntry.uri }) updated else listOf(updatedEntry) + updated
            )
        }
    }

    private fun decodeScans(raw: String?): List<ScanHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (index in 0 until array.length()) {
                    when (val value = array.opt(index)) {
                        is JSONObject -> {
                            val uri = value.optString("uri")
                            val fileName = value.optString("fileName")
                            if (uri.isNotBlank() && fileName.isNotBlank()) {
                                add(
                                    ScanHistoryEntry(
                                        uri = uri,
                                        fileName = fileName,
                                        createdAt = value.optLong("createdAt"),
                                        invoiceNumber = value.optString("invoiceNumber"),
                                        invoiceDate = value.optString("invoiceDate")
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeScans(scans: List<ScanHistoryEntry>): String {
        val array = JSONArray()
        scans.forEach { scan ->
            array.put(
                JSONObject().apply {
                    put("uri", scan.uri)
                    put("fileName", scan.fileName)
                    put("createdAt", scan.createdAt)
                    put("invoiceNumber", scan.invoiceNumber)
                    put("invoiceDate", scan.invoiceDate)
                }
            )
        }
        return array.toString()
    }
}
