package com.example.apiarymanager.ui

import android.app.Application
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.apiarymanager.data.Journal
import com.example.apiarymanager.data.JournalDatabase
import com.example.apiarymanager.data.JournalRepository
import com.example.apiarymanager.data.Record
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

enum class ThemeMode(val title: String) {
    System("Как в системе"), Light("Светлая"), Dark("Тёмная")
}

enum class WriteState { Idle, Saving, Saved, Deleted, Failed }

/** Поддерживает состояние экрана при повороте и сериализует действия записи. */
class JournalViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = JournalRepository(JournalDatabase.open(application))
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

    init { load() }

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

    fun write(record: Record, delete: Boolean = false) {
        if (status.value != WriteState.Idle) return
        status.value = WriteState.Saving
        viewModelScope.launch {
            try {
                repository.write(record, delete)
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
