package com.navora.app.drive

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.navora.app.R
import com.navora.core.data.DataPack
import com.navora.core.data.PackManifest
import com.navora.core.data.PackProblem
import com.navora.core.data.PackWork
import com.navora.core.designsystem.LocalNavoraColors
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The Kenya map and road data: what is installed, how old it is, and getting it. */
@Composable
fun PackCard(
    installed: DataPack?,
    work: PackWork,
    /** False when this build has nowhere to download from. */
    canDownload: Boolean,
    onCheck: () -> Unit,
    onDownload: (PackManifest) -> Unit,
    onCancel: () -> Unit,
    /** True for test builds that fetch the pack from a computer, where a failure is rarely the phone's connection. */
    fromComputer: Boolean = false,
) {
    val colors = LocalNavoraColors.current
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)

    Column(
        Modifier.fillMaxWidth().background(colors.surface, MaterialTheme.shapes.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.pack_title), style = MaterialTheme.typography.titleMedium, color = colors.text)
        Text(
            when {
                installed == null -> stringResource(if (canDownload) R.string.pack_none else R.string.pack_unavailable)
                installed.isMock -> stringResource(R.string.pack_mock)
                else -> stringResource(
                    R.string.pack_installed,
                    dataDate(installed.sourceTimestampMillis),
                )
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textMuted,
        )
        val message = when (work) {
            PackWork.Idle -> null
            PackWork.Checking -> stringResource(R.string.pack_checking)
            PackWork.UpToDate -> stringResource(R.string.pack_up_to_date)
            is PackWork.Offer -> stringResource(R.string.pack_offer, size(work.manifest.downloadBytes))
            is PackWork.Downloading -> stringResource(R.string.pack_downloading, size(work.doneBytes), size(work.totalBytes))
            PackWork.Installing -> stringResource(R.string.pack_installing)
            is PackWork.Failed -> stringResource(
                when (work.problem) {
                    PackProblem.NO_CONNECTION -> if (fromComputer) R.string.pack_no_computer else R.string.pack_no_connection
                    PackProblem.NOT_ENOUGH_SPACE -> R.string.pack_no_space
                    PackProblem.DAMAGED -> R.string.pack_damaged
                    PackProblem.UNSUPPORTED -> R.string.pack_unsupported
                },
            )
        }
        if (message != null) {
            // Progress changes many times a second, which a screen reader must not read out.
            val spoken = if (work is PackWork.Downloading) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            Text(
                message,
                spoken,
                style = MaterialTheme.typography.bodyMedium,
                color = if (work is PackWork.Failed) colors.near else colors.text,
            )
        }
        if (work is PackWork.Downloading) {
            LinearProgressIndicator(
                { work.doneBytes.toFloat() / work.totalBytes },
                Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.surfaceHigh,
            )
        }
        when (work) {
            PackWork.Checking, PackWork.Installing -> Unit
            is PackWork.Downloading -> CardButton(R.string.pack_cancel, onCancel)
            is PackWork.Offer -> CardButton(R.string.pack_download) { onDownload(work.manifest) }
            is PackWork.Failed -> if (canDownload) CardButton(R.string.pack_retry, onCheck)
            PackWork.Idle, PackWork.UpToDate ->
                if (canDownload) CardButton(if (installed == null) R.string.pack_get else R.string.pack_check, onCheck)
        }
    }
}

/** In UTC like the pack's version, so both name the same day everywhere. */
private fun dataDate(millis: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC))

@Composable
private fun CardButton(label: Int, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, color = LocalNavoraColors.current.accent)
    }
}
