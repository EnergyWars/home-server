package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class OptionsForm(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val valvePollMinutes: Int = ServerSettingsDto.DEFAULT_VALVE_POLL_MINUTES,
    val eventRetentionDays: Int = ServerSettingsDto.DEFAULT_EVENT_RETENTION_DAYS,
    val loaded: Boolean = false,
    val saved: Boolean = false,
)

@HiltViewModel
class ServerOptionsViewModel @Inject constructor(private val api: HomeServerApi) : ServerViewModel() {

    private val state = MutableStateFlow(OptionsForm())
    val form: StateFlow<OptionsForm> = state.asStateFlow()

    init {
        launchCall { state.value = api.settings().toForm() }
    }

    fun update(transform: (OptionsForm) -> OptionsForm) {
        state.value = transform(state.value).copy(saved = false)
    }

    fun save() {
        val form = state.value
        val validLocation = (form.latitude == null && form.longitude == null) ||
            (form.latitude != null && form.longitude != null && form.latitude in LATITUDE && form.longitude in LONGITUDE)
        if (!validLocation) {
            showError(UiText.Res(R.string.options_location_invalid))
            return
        }
        launchCall {
            val saved = api.saveSettings(
                ServerSettingsDto(
                    latitude = form.latitude,
                    longitude = form.longitude,
                    valvePollMinutes = form.valvePollMinutes.coerceIn(
                        ServerSettingsDto.MIN_VALVE_POLL_MINUTES, ServerSettingsDto.MAX_VALVE_POLL_MINUTES,
                    ),
                    eventRetentionDays = form.eventRetentionDays.coerceIn(
                        ServerSettingsDto.MIN_RETENTION_DAYS, ServerSettingsDto.MAX_RETENTION_DAYS,
                    ),
                ),
            )
            state.value = saved.toForm().copy(saved = true)
        }
    }

    private fun ServerSettingsDto.toForm() = OptionsForm(latitude, longitude, valvePollMinutes, eventRetentionDays, loaded = true)

    private companion object {
        val LATITUDE = -90.0..90.0
        val LONGITUDE = -180.0..180.0
    }
}
