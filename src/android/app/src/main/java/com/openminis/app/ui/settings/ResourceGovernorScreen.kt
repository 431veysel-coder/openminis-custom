package com.openminis.app.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.power.DeviceResourceSnapshot
import com.openminis.app.power.ResourceGovernor
import com.openminis.app.power.ResourceProfile
import com.openminis.app.power.ResourceProfileStore
import com.openminis.app.power.ResourceReason
import com.openminis.app.power.ResourceSnapshot
import kotlinx.coroutines.delay

/**
 * [urun-v2 · 15] Settings › Minis X › Resource governor.
 *
 * Üç bölüm, hepsi ölçülen şeyi yazıyor: seçilen profil, cihazın o anki
 * durumu, ve bu ikisinden çıkan **karar**. Hiçbiri tahmin değil — pil/ısı/RAM
 * okunamıyorsa satır "okunamadı" der ve karar kısıtlamaz.
 *
 * Değerler 3 saniyede bir tazelenir. Bu ekran açıkken cihaz ısınırsa kullanıcı
 * tavanın düştüğünü **aynı ekranda** görür; ayrı bir yerde "sistem karar
 * verdi" demek, olmayan bir şeyi açıklamak olurdu.
 */
@Composable
fun ResourceGovernorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var profile by remember { mutableStateOf(ResourceProfileStore.profile(context)) }
    var snapshot by remember { mutableStateOf(DeviceResourceSnapshot.read(context)) }
    val limits = ResourceGovernor.decide(snapshot, profile)

    LaunchedEffect(Unit) {
        while (true) {
            delay(3000)
            snapshot = DeviceResourceSnapshot.read(context)
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.rg_title),
        onBack = onBack,
    ) {
        SettingsSection(
            header = stringResource(R.string.rg_section_profile),
            footer = stringResource(R.string.rg_footer),
        ) {
            ResourceProfile.entries.forEachIndexed { index, candidate ->
                SettingsRow(
                    title = profileLabel(candidate),
                    subtitle = profileDescription(candidate),
                    showDivider = index != ResourceProfile.entries.lastIndex,
                    minHeight = 72.dp,
                    onClick = {
                        profile = candidate
                        ResourceProfileStore.setProfile(context, candidate)
                    },
                    trailing = if (profile == candidate) {
                        @Composable {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }

        SettingsSection(header = stringResource(R.string.rg_section_now)) {
            SettingsRow(
                title = stringResource(R.string.rg_now_battery),
                trailing = { Text(batteryText(snapshot)) },
            )
            SettingsRow(
                title = stringResource(R.string.rg_now_thermal),
                trailing = { Text(DeviceResourceSnapshot.thermalLabel(snapshot.thermalStatus)) },
            )
            SettingsRow(
                title = stringResource(R.string.rg_now_ram),
                trailing = {
                    Text(
                        if (snapshot.freeRamMb < 0) {
                            stringResource(R.string.rg_unknown)
                        } else {
                            stringResource(R.string.rg_ram_value, snapshot.freeRamMb)
                        },
                    )
                },
            )
            SettingsRow(
                title = stringResource(R.string.rg_now_power_save),
                trailing = {
                    Text(
                        if (snapshot.powerSaveMode) {
                            stringResource(R.string.rg_on)
                        } else {
                            stringResource(R.string.rg_off)
                        },
                    )
                },
                showDivider = false,
            )
        }

        SettingsSection(header = stringResource(R.string.rg_section_limits)) {
            SettingsRow(
                title = stringResource(R.string.rg_limits_commands),
                trailing = { Text(stringResource(R.string.rg_commands_value, limits.maxAgentCommands)) },
            )
            SettingsRow(
                title = stringResource(R.string.rg_limits_background),
                trailing = { Text(switchText(limits.backgroundWork)) },
            )
            SettingsRow(
                title = stringResource(R.string.rg_limits_downloads),
                trailing = { Text(switchText(limits.largeDownloads)) },
                showDivider = limits.reasons.isNotEmpty(),
            )
            limits.reasons.forEachIndexed { index, reason ->
                SettingsRow(
                    title = reasonLabel(reason),
                    showDivider = index != limits.reasons.lastIndex,
                    minHeight = 56.dp,
                )
            }
        }
    }
}

@Composable
private fun switchText(allowed: Boolean): String =
    if (allowed) stringResource(R.string.rg_allowed) else stringResource(R.string.rg_paused)

private fun batteryText(snapshot: ResourceSnapshot): String {
    if (snapshot.batteryPercent < 0) return "—"
    return "${snapshot.batteryPercent}%" + if (snapshot.charging) " ⚡" else ""
}

@Composable
private fun profileLabel(profile: ResourceProfile): String = when (profile) {
    ResourceProfile.PERFORMANCE -> stringResource(R.string.rg_profile_performance)
    ResourceProfile.BALANCED -> stringResource(R.string.rg_profile_balanced)
    ResourceProfile.SAVER -> stringResource(R.string.rg_profile_saver)
    ResourceProfile.SURVIVAL -> stringResource(R.string.rg_profile_survival)
}

@Composable
private fun profileDescription(profile: ResourceProfile): String = when (profile) {
    ResourceProfile.PERFORMANCE -> stringResource(R.string.rg_profile_performance_desc)
    ResourceProfile.BALANCED -> stringResource(R.string.rg_profile_balanced_desc)
    ResourceProfile.SAVER -> stringResource(R.string.rg_profile_saver_desc)
    ResourceProfile.SURVIVAL -> stringResource(R.string.rg_profile_survival_desc)
}

@Composable
private fun reasonLabel(reason: ResourceReason): String = when (reason) {
    ResourceReason.THERMAL_CRITICAL -> stringResource(R.string.rg_reason_thermal_critical)
    ResourceReason.THERMAL_SEVERE -> stringResource(R.string.rg_reason_thermal_severe)
    ResourceReason.THERMAL_MODERATE -> stringResource(R.string.rg_reason_thermal_moderate)
    ResourceReason.BATTERY_CRITICAL -> stringResource(R.string.rg_reason_battery_critical)
    ResourceReason.BATTERY_LOW -> stringResource(R.string.rg_reason_battery_low)
    ResourceReason.MEMORY_LOW -> stringResource(R.string.rg_reason_memory_low)
    ResourceReason.POWER_SAVE_MODE -> stringResource(R.string.rg_reason_power_save)
    ResourceReason.CHARGING -> stringResource(R.string.rg_reason_charging)
}
