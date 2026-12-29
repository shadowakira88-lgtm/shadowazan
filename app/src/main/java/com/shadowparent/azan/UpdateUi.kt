package com.shadowparent.azan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private fun mb(b: Long) = b / 1_048_576.0

/** Shows only when a newer version is downloading or ready. The APK is normally downloaded in the background already. */
@Composable
fun UpdateBanner() {
    val ctx = LocalContext.current
    val st by UpdateManager.state.collectAsState()
    when (val s = st) {
        is UpState.Ready -> Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.update_banner_ready, s.info.versionName), fontWeight = FontWeight.Medium)
                Button(onClick = { Updater.install(ctx, s.file) }) { Text(stringResource(R.string.update_install_now)) }
            }
        }
        is UpState.Downloading -> Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("⬇️ " + stringResource(R.string.update_banner_downloading, s.info.versionName))
                if (s.total > 0) LinearProgressIndicator(progress = { (s.bytes.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        else -> {}
    }
}

@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by UpdateManager.state.collectAsState()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.update_title), fontWeight = FontWeight.Medium)
            Text(stringResource(R.string.update_current, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall)
            when (val s = st) {
                is UpState.Idle, is UpState.Failed, is UpState.UpToDate -> {
                    if (s is UpState.UpToDate) Text(stringResource(R.string.update_latest), color = Color(0xFF2E9E5B))
                    if (s is UpState.Failed) Text(stringResource(R.string.update_failed), color = Color(0xFFD9473F))
                    Button(onClick = {
                        scope.launch { UpdateManager.run(ctx, BuildConfig.GITHUB_REPO, BuildConfig.UPDATE_ASSET, BuildConfig.VERSION_CODE) }
                    }) { Text(stringResource(R.string.update_check)) }
                }
                is UpState.Checking -> Text(stringResource(R.string.update_checking))
                is UpState.Downloading -> {
                    Text(stringResource(R.string.update_available, s.info.versionName), fontWeight = FontWeight.Medium)
                    if (s.total > 0) {
                        Text(stringResource(R.string.update_downloading_mb, mb(s.bytes), mb(s.total)))
                        LinearProgressIndicator(progress = { (s.bytes.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text(stringResource(R.string.update_downloading_unknown, mb(s.bytes)))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                is UpState.Ready -> {
                    Text(stringResource(R.string.update_banner_ready, s.info.versionName), fontWeight = FontWeight.Medium)
                    Button(onClick = { Updater.install(ctx, s.file) }) { Text(stringResource(R.string.update_install_now)) }
                }
            }
        }
    }
}
