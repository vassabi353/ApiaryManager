package com.example.apiarymanager.ui

import com.example.apiarymanager.R
import androidx.annotation.StringRes
import android.app.Application
import android.net.Uri
import com.example.apiarymanager.data.MediaFiles
import com.example.apiarymanager.data.MediaDraft
import kotlinx.coroutines.withContext
import com.example.apiarymanager.data.FileSync
import com.example.apiarymanager.data.ImportPreview
import com.example.apiarymanager.data.JournalFile
import com.example.apiarymanager.data.SyncIssue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.apiarymanager.data.Journal
import com.example.apiarymanager.data.JournalDatabase
import com.example.apiarymanager.data.JournalRepository
import com.example.apiarymanager.data.Record
import com.example.apiarymanager.data.Weather
import com.example.apiarymanager.data.WeatherRepository
import com.example.apiarymanager.reminders.ReminderSettings
import com.example.apiarymanager.reminders.Reminders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

enum class ThemeMode(@get:StringRes val titleRes: Int) {
    System(R.string.theme_system), Light(R.string.theme_light), Dark(R.string.theme_dark)
}

enum class WriteState { Idle, Saving, Saved, Deleted, Failed }

internal data class TransferState(
    val busy: Boolean = false,
    val preview: ImportPreview? = null,
    val message: String = "",
)

/** Поддерживает состояние экрана при повороте и сериализует действия записи. */
class JournalViewModel(application: Application) : AndroidViewModel(application) {
    private val database = JournalDatabase.open(application)
    private val media = MediaFiles(application.filesDir)
    private val legacyFormat = application.getString(R.string.legacy_quantity)
    private val repository = JournalRepository(database, legacyFormat, media)

    fun discardMedia(folder: String) {
        viewModelScope.launch(Dispatchers.IO) { media.discard(folder) }
    }

    private val preferences = application.getSharedPreferences("settings", 0)
    private val selectedTheme = MutableStateFlow(
        ThemeMode.entries.find { it.name == preferences.getString("theme", null) } ?: ThemeMode.System
    )
    val theme = selectedTheme.asStateFlow()
    private val current = MutableStateFlow<Journal?>(null)
    val journal = current.asStateFlow()
    private val status = MutableStateFlow(WriteState.Idle)
    val writeState = status.asStateFlow()
    private val loadError = MutableStateFlow(false)
    val failed = loadError.asStateFlow()
    private var observation: Job? = null
    internal val reminders = Reminders(application)
    private val options = MutableStateFlow(reminders.settings())
    internal val reminderSettings = options.asStateFlow()
    private val scheduleError = MutableStateFlow(false)
    val reminderError = scheduleError.asStateFlow()
    private val weatherRepository = WeatherRepository()
    private val forecast = MutableStateFlow<Pair<String, Weather>?>(null)
    internal val weather = forecast.asStateFlow()
    private var request: Job? = null

    internal fun requestWeather(location: String) {
        request?.cancel()
        forecast.value = location to Weather.Loading
        request = viewModelScope.launch {
            val result = weatherRepository.forecast(location)
            forecast.value = location to result
        }
    }

    internal fun configure(value: ReminderSettings) {
        reminders.configure(value)
        options.value = value
        refreshReminders()
    }

    fun refreshReminders() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                reminders.refresh()
                scheduleError.value = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                scheduleError.value = true
            }
        }
    }

    private val files = FileSync(database, legacyFormat)
    private val transfer = MutableStateFlow(TransferState())
    internal val transferState = transfer.asStateFlow()

    private fun runTransfer(operation: suspend () -> TransferState) {
        if (transfer.value.busy) return
        transfer.value = TransferState(busy = true)
        viewModelScope.launch(Dispatchers.IO) {
            transfer.value = try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SyncIssue) {
                TransferState(message = getApplication<Application>().getString(error.reason, *error.details))
            } catch (_: java.io.IOException) {
                TransferState(message = getApplication<Application>().getString(R.string.file_io_error))
            } catch (_: SecurityException) {
                TransferState(message = getApplication<Application>().getString(R.string.file_permission))
            } catch (_: Exception) {
                TransferState(message = getApplication<Application>().getString(R.string.transfer_error))
            }
        }
    }

    internal fun export(uri: Uri) = runTransfer {
        val content = files.export()
        val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
            ?: throw java.io.IOException()
        out.use { it.write(content.toByteArray()) }
        TransferState(message = getApplication<Application>().getString(R.string.export_success))
    }

    internal fun inspectFile(uri: Uri) = runTransfer {
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw java.io.IOException()
        val incoming = input.use { JournalFile.read(it, legacyFormat) }
        TransferState(preview = files.preview(incoming))
    }

    internal fun cancelImport() {
        if (!transfer.value.busy) transfer.value = TransferState(message = getApplication<Application>().getString(R.string.import_cancelled))
    }

    internal fun confirmImport(preferFile: Boolean) {
        val preview = transfer.value.preview ?: return
        runTransfer {
            val result = files.apply(preview, preferFile)
            media.prune(database)
            refreshReminders()
            TransferState(message = getApplication<Application>().getString(R.string.import_success, result.added, result.updated, result.deleted))
        }
    }

    init {
        // Удаляем устаревшие сетевые адреса из локальных настроек.
        val obsolete = preferences.all.filterValues { it is String && it.startsWith("https://") }
        if (obsolete.isNotEmpty()) preferences.edit { obsolete.keys.forEach { remove(it) } }
        load()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                media.removeAbandoned()
                media.prune(database)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("Journal", "Не удалось очистить старые вложения", error)
            }
        }
    }

    fun load() {
        observation?.cancel()
        loadError.value = false
        observation = viewModelScope.launch {
            try {
                repository.journal.flowOn(Dispatchers.IO).collect { current.value = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadError.value = true
            }
        }
    }

    fun chooseTheme(mode: ThemeMode) {
        preferences.edit { putString("theme", mode.name) }
        selectedTheme.value = mode
    }

    fun write(record: Record, delete: Boolean = false, draft: MediaDraft? = null) {
        if (status.value != WriteState.Idle) return
        status.value = WriteState.Saving
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repository.write(record, delete, draft) }
                refreshReminders()
                status.value = if (delete) WriteState.Deleted else WriteState.Saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status.value = WriteState.Failed
            }
        }
    }

    fun acknowledge() { status.value = WriteState.Idle }
}
