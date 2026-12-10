package com.example.nickbar

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    class Notice(val message: Int) : UpdateState
    data class Available(val update: GitHubUpdate) : UpdateState
    data class Downloading(val progress: Int) : UpdateState
    data class Ready(val apk: File) : UpdateState
}

internal class NickBarUpdateModel(app: Application) : AndroidViewModel(app) {
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()
    private var opened = false

    fun checkOnOpen(reopened: Boolean) {
        if (opened && !reopened) return
        if (state.value is UpdateState.Available || state.value is UpdateState.Ready) return
        opened = true
        check()
    }

    fun check() {
        if (!BuildConfig.GITHUB_UPDATES || state.value is UpdateState.Checking ||
            state.value is UpdateState.Downloading) return
        viewModelScope.launch {
            mutableState.value = UpdateState.Checking
            val result = try {
                val release = withContext(Dispatchers.IO) { GitHubUpdates.check() }
                if (release != null) UpdateState.Available(release) else UpdateState.Notice(R.string.nb_update_current)
            } catch (error: CancellationException) {
                throw error
            } catch (_: InvalidUpdate) {
                UpdateState.Notice(R.string.nb_update_invalid)
            } catch (_: Exception) {
                UpdateState.Notice(R.string.nb_update_check_failed)
            }
            delay(850)
            if (result is UpdateState.Notice) notice(result.message) else mutableState.value = result
        }
    }

    fun download(update: GitHubUpdate) {
        if (state.value != UpdateState.Available(update)) return
        mutableState.value = UpdateState.Downloading(0)
        viewModelScope.launch {
            try {
                val apk = withContext(Dispatchers.IO) {
                    GitHubUpdates.download(getApplication(), update) {
                        mutableState.value = UpdateState.Downloading(it)
                    }
                }
                mutableState.value = UpdateState.Ready(apk)
            } catch (error: CancellationException) {
                throw error
            } catch (_: InvalidUpdate) {
                notice(R.string.nb_update_invalid)
            } catch (_: Exception) {
                notice(R.string.nb_update_download_failed)
            }
        }
    }

    fun dismiss() {
        if (state.value is UpdateState.Available || state.value is UpdateState.Ready) {
            mutableState.value = UpdateState.Idle
        }
    }

    fun installationFailed() { viewModelScope.launch { notice(R.string.nb_update_install_failed) } }

    private suspend fun notice(message: Int) {
        val notice = UpdateState.Notice(message)
        mutableState.value = notice
        delay(3600)
        mutableState.compareAndSet(notice, UpdateState.Idle)
    }
}
