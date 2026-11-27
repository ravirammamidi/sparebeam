package com.sparebeam

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sparebeam.storage.ImportedMediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Owns an import across activity recreation, including its destination and completion message. */
class MediaImportViewModel(application: Application) : AndroidViewModel(application) {
    var activeFolder by mutableStateOf<String?>(null)
        private set
    var completion by mutableStateOf<String?>(null)
        private set

    fun importMedia(folder: String, sources: List<Uri>) {
        if (activeFolder != null || sources.isEmpty()) return
        activeFolder = folder
        completion = null
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ImportedMediaStore.copyInto(getApplication(), folder, sources)
                }
                completion = "${result.copied} item(s) added to $folder" +
                    if (result.failed > 0) ". ${result.failed} could not be copied." else "."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                completion = "Could not import media into $folder."
            } finally {
                activeFolder = null
            }
        }
    }

    fun dismissCompletion() { completion = null }
}
