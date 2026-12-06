package com.wafflehq.lightdeck.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.domain.common.ErrorMessages
import com.wafflehq.lightdeck.domain.common.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

abstract class ServerViewModel : ViewModel() {
    private val errorState = MutableStateFlow<UiText?>(null)
    val error: StateFlow<UiText?> = errorState.asStateFlow()

    private val busyState = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = busyState.asStateFlow()

    fun dismissError() {
        errorState.value = null
    }

    protected fun showError(text: UiText) {
        errorState.value = text
    }

    protected fun launchCall(showBusy: Boolean = true, block: suspend () -> Unit): Job = viewModelScope.launch {
        if (showBusy) busyState.value = true
        errorState.value = null
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            errorState.value = ErrorMessages.of(error)
        } finally {
            if (showBusy) busyState.value = false
        }
    }
}
