package com.navora.app.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.navora.app.R
import com.navora.core.designsystem.LocalNavoraColors

enum class LocationAccess {
    GRANTED,
    NOT_ASKED,

    /** Android will no longer show its question, so only the phone's settings can change the answer. */
    BLOCKED,
}

/** Shown before a drive. It explains the use of location before Android asks for it. */
@Composable
fun StartScreen(
    access: LocationAccess,
    onStart: () -> Unit,
    onSimulate: () -> Unit,
    onVoice: () -> Unit,
    onExamples: () -> Unit,
    footer: @Composable () -> Unit = {},
) {
    val colors = LocalNavoraColors.current
    Box(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(if (access == LocationAccess.GRANTED) R.string.start_title else R.string.start_permission_title),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                color = colors.text,
            )
            Text(
                stringResource(
                    when (access) {
                        LocationAccess.GRANTED -> R.string.start_ready
                        LocationAccess.NOT_ASKED -> R.string.start_permission
                        LocationAccess.BLOCKED -> R.string.start_blocked
                    },
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Text(
                stringResource(R.string.start_no_limits),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textMuted,
            )
            Button(onStart, Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 64.dp), shape = MaterialTheme.shapes.medium) {
                Text(
                    stringResource(
                        when (access) {
                            LocationAccess.GRANTED -> R.string.start_drive
                            LocationAccess.NOT_ASKED -> R.string.allow_location
                            LocationAccess.BLOCKED -> R.string.open_settings
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            TextButton(onSimulate, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.trip_title), style = MaterialTheme.typography.titleMedium)
            }
            footer()
            TextButton(onVoice, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.voice_title), style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onExamples, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.try_simulation), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
