package com.freeturn.app.ui.screens.clientsetup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.freeturn.app.R
import com.freeturn.app.data.config.Provider
import com.freeturn.app.ui.components.ChoiceOption
import com.freeturn.app.ui.components.ConnectedChoiceRow
import com.freeturn.app.ui.components.SectionLabel
import com.freeturn.app.ui.components.SettingsCard
import com.freeturn.app.ui.components.SettingsControlLabel
import com.freeturn.app.ui.components.SettingsFieldSlot
import com.freeturn.app.ui.components.SettingsRowDivider
import com.freeturn.app.ui.components.SettingsSwitchRow
import com.freeturn.app.ui.util.redact

/**
 * "Дополнительно": канал Relay (TURN или SFU), транспорт TURN (tcp/udp, ортогонален
 * режиму туннеля), ручная капча, альтернативный TURN-узел.
 */
@Composable
internal fun AdvancedSection(
    provider: String,
    onProvider: (String) -> Unit,
    useUdp: Boolean,
    onUseUdp: (Boolean) -> Unit,
    manualCaptcha: Boolean,
    onManualCaptcha: (Boolean) -> Unit,
    magicSwitch: Boolean,
    onMagicSwitch: (Boolean) -> Unit,
    magicTurn: String,
    onMagicTurn: (String) -> Unit,
    privacyMode: Boolean
) {
    SectionLabel(stringResource(R.string.client_section_advanced))
    // SFU - тоже реле VK, поэтому это канал внутри Relay, а не отдельный способ.
    SettingsCard {
        SettingsFieldSlot {
            SettingsControlLabel(
                title = stringResource(R.string.relay_channel),
                desc = stringResource(R.string.relay_channel_desc)
            )
            ConnectedChoiceRow(
                options = listOf(
                    ChoiceOption(Provider.RELAY, stringResource(R.string.channel_turn)),
                    ChoiceOption(Provider.SFU, stringResource(R.string.provider_sfu))
                ),
                selected = provider,
                onSelect = onProvider
            )
        }
    }

    // Остальное - про TURN; SFU идёт видеотреком звонка и их не читает.
    if (provider == Provider.RELAY) {
        // TURN-транспорт (-transport tcp|udp) ортогонален режиму туннеля.
        SettingsCard {
            SettingsFieldSlot {
                SettingsControlLabel(
                    title = stringResource(R.string.transport_protocol),
                    desc = stringResource(R.string.transport_protocol_desc)
                )
                ConnectedChoiceRow(
                    options = listOf(
                        ChoiceOption(false, stringResource(R.string.tcp)),
                        ChoiceOption(true, stringResource(R.string.udp))
                    ),
                    selected = useUdp,
                    onSelect = onUseUdp
                )
            }
        }

        SettingsCard {
            SettingsSwitchRow(
                title = stringResource(R.string.manual_captcha),
                subtitle = stringResource(R.string.manual_captcha_desc),
                checked = manualCaptcha,
                onCheckedChange = onManualCaptcha
            )
        }

        // Альтернативный TURN-узел - свитч + адрес (раскрывается при включении).
        SettingsCard {
            SettingsSwitchRow(
                title = stringResource(R.string.magic_switch),
                subtitle = stringResource(R.string.magic_switch_desc),
                checked = magicSwitch,
                onCheckedChange = onMagicSwitch
            )
            if (magicSwitch) {
                SettingsRowDivider()
                SettingsFieldSlot {
                    OutlinedTextField(
                        value = magicTurn.redact(privacyMode),
                        onValueChange = { if (!privacyMode) onMagicTurn(it) },
                        label = { Text(stringResource(R.string.magic_switch_address_label)) },
                        placeholder = { Text(stringResource(R.string.magic_switch_address_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        readOnly = privacyMode,
                        supportingText = { Text(stringResource(R.string.magic_switch_address_support)) }
                    )
                }
            }
        }
    }
}
