package io.github.tetrarobot.hovis.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tetrarobot.hovis.R
import io.github.tetrarobot.hovis.data.Prefs
import io.github.tetrarobot.hovis.protocol.Drc
import io.github.tetrarobot.hovis.ui.components.SectionCard

/** The newest GitHub release; GitHub redirects /latest to the current tag's page with the APK. */
private const val RELEASES_URL = "https://github.com/TETRA-ROBOT/hovis-app/releases/latest"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(prefs: Prefs) {
    val context = LocalContext.current
    val channel by prefs.channel.collectAsState()
    val vibrate by prefs.vibrate.collectAsState()
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    val resetDone = stringResource(R.string.settings_reset_done)
    val noBrowser = stringResource(R.string.settings_no_browser, RELEASES_URL)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(stringResource(R.string.settings_channel)) {
            Text(
                stringResource(R.string.settings_channel_help),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (ch in 0 until Drc.CHANNEL_COUNT) {
                    FilterChip(
                        selected = ch == channel,
                        onClick = { prefs.setChannel(ch) },
                        label = { Text("$ch · 0x%02X".format(Drc.channelByte(ch))) },
                    )
                }
            }
        }

        SectionCard(null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_vibrate), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = vibrate, onCheckedChange = prefs::setVibrate)
            }
        }

        SectionCard(stringResource(R.string.settings_buttons)) {
            OutlinedButton(onClick = {
                prefs.resetButtons()
                Toast.makeText(context, resetDone, Toast.LENGTH_SHORT).show()
            }) { Text(stringResource(R.string.custom_reset)) }
        }

        SectionCard(stringResource(R.string.settings_about)) {
            Text(stringResource(R.string.settings_version, version), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.settings_about_body), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.settings_company), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL)))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, noBrowser, Toast.LENGTH_LONG).show()
                }
            }) { Text(stringResource(R.string.settings_latest_release)) }
            Text(
                stringResource(R.string.settings_latest_release_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.settings_license),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
