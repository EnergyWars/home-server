package com.wafflehq.lightdeck.ui.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import androidx.compose.foundation.layout.fillMaxWidth

enum class BridgeOwner(val labelRes: Int) {
    PHONE(R.string.bridge_owner_phone),
    SERVER(R.string.bridge_owner_server),
}

fun bridgeOwnerTag(owner: BridgeOwner): String = "bridge_owner_${owner.name}"

@Composable
fun HueBridgeSettingsRoute(onBack: () -> Unit, onOpenSetup: () -> Unit) {
    HueBridgeSettingsScreen(onBack, phone = { PhoneBridgeRoute(onOpenSetup) }, server = { ServerBridgeRoute() })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HueBridgeSettingsScreen(onBack: () -> Unit, phone: @Composable () -> Unit, server: @Composable () -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(BridgeOwner.PHONE.ordinal) }
    SubPage(stringResource(R.string.settings_bridge_title), onBack) {
        PageBlock {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                BridgeOwner.entries.forEach { owner ->
                    SegmentedButton(
                        selected = selected == owner.ordinal,
                        onClick = { selected = owner.ordinal },
                        shape = SegmentedButtonDefaults.itemShape(owner.ordinal, BridgeOwner.entries.size),
                        modifier = Modifier.testTag(bridgeOwnerTag(owner)),
                    ) { Text(stringResource(owner.labelRes)) }
                }
            }
        }
        if (selected == BridgeOwner.PHONE.ordinal) phone() else server()
    }
}
