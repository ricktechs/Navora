package com.navora.app.drive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.navora.app.R
import com.navora.core.designsystem.LocalNavoraColors
import com.navora.core.designsystem.SegmentedSwitch
import com.navora.core.domain.SpeechLanguage
import com.navora.core.platform.VoiceSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSheet(
    settings: VoiceSettings,
    languages: Set<SpeechLanguage>?,
    onChange: ((VoiceSettings) -> VoiceSettings) -> Unit,
    onPreview: () -> Unit,
    onPhoneSettings: () -> Unit,
    onClose: () -> Unit,
) = ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    VoiceChoices(
        settings, languages, onChange, onPreview, onPhoneSettings,
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
    )
}

/** [languages] are those the phone can speak offline, or null while that is not known yet. */
@Composable
fun VoiceChoices(
    settings: VoiceSettings,
    languages: Set<SpeechLanguage>?,
    onChange: ((VoiceSettings) -> VoiceSettings) -> Unit,
    onPreview: () -> Unit,
    onPhoneSettings: () -> Unit,
    modifier: Modifier = Modifier,
) = Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val colors = LocalNavoraColors.current
    Text(
        stringResource(R.string.voice_title),
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        color = colors.text,
    )
    Text(stringResource(R.string.voice_about), style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
    SwitchRow(stringResource(R.string.voice_on), settings.on) { on -> onChange { it.copy(on = on) } }
    if (settings.on) {
        SwitchRow(stringResource(R.string.voice_cameras), settings.alerts.cameras) { on ->
            onChange { it.copy(alerts = it.alerts.copy(cameras = on)) }
        }
        SwitchRow(stringResource(R.string.voice_limit_changes), settings.alerts.limitChanges) { on ->
            onChange { it.copy(alerts = it.alerts.copy(limitChanges = on)) }
        }
        SwitchRow(stringResource(R.string.voice_over_limit), settings.alerts.overLimit) { on ->
            onChange { it.copy(alerts = it.alerts.copy(overLimit = on)) }
        }
    }
    SegmentedSwitch(
        listOf(SpeechLanguage.ENGLISH to stringResource(R.string.voice_english), SpeechLanguage.SWAHILI to stringResource(R.string.voice_swahili)),
        settings.language,
        { language -> onChange { it.copy(language = language) } },
        Modifier.fillMaxWidth(),
    )
    val missing = when {
        languages == null -> null
        languages.isEmpty() -> R.string.voice_none
        settings.language !in languages ->
            if (settings.language == SpeechLanguage.SWAHILI) R.string.voice_no_swahili else R.string.voice_no_english
        else -> null
    }
    if (missing != null) {
        Text(stringResource(missing), style = MaterialTheme.typography.bodyMedium, color = colors.near)
        TextButton(onPhoneSettings, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
            Text(stringResource(R.string.voice_phone_settings), style = MaterialTheme.typography.titleMedium)
        }
    }
    Button(
        onPreview,
        Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 56.dp),
        enabled = !languages.isNullOrEmpty(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(stringResource(R.string.voice_preview), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = LocalNavoraColors.current.text)
    Switch(on, onCheckedChange = null)
}
