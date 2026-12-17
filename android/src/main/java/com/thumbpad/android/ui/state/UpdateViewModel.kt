package com.thumbpad.android.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thumbpad.android.update.AndroidUpdater
import com.thumbpad.core.update.Release
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val progress: Float) : UpdateState
    /** Downloaded; installing needs the "Install unknown apps" permission first. */
    data class NeedsPermission(val apk: File) : UpdateState
    data class Ready(val apk: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

class UpdateViewModel(private val app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        if (AndroidUpdater.isEnabled) check(quiet = true)
    }

    fun check(quiet: Boolean = false) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            if (!quiet) _state.value = UpdateState.Checking
            val result = runCatching {
                val release = AndroidUpdater.latest()
                if (AndroidUpdater.isNewer(release) && AndroidUpdater.apk(release) != null) UpdateState.Available(release)
                else UpdateState.UpToDate
            }.getOrElse { UpdateState.Failed(it.message ?: "Update check failed") }
            if (!quiet || result is UpdateState.Available) _state.value = result
        }
    }

    fun download(release: Release) {
        val asset = AndroidUpdater.apk(release) ?: return
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = UpdateState.Downloading(0f)
            _state.value = runCatching {
                val apk = AndroidUpdater.download(app, asset) { _state.value = UpdateState.Downloading(it) }
                if (AndroidUpdater.canInstall(app)) UpdateState.Ready(apk) else UpdateState.NeedsPermission(apk)
            }.getOrElse { UpdateState.Failed(it.message ?: "Download failed") }
        }
    }

    /** After returning from the permission screen. */
    fun recheckPermission() {
        val s = _state.value
        if (s is UpdateState.NeedsPermission && AndroidUpdater.canInstall(app)) _state.value = UpdateState.Ready(s.apk)
    }
}
