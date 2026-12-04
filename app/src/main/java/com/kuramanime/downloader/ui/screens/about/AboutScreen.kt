package com.kuramanime.downloader.ui.screens.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kuramanime.downloader.BuildConfig
import com.kuramanime.downloader.R
import com.kuramanime.downloader.ui.components.InfoCard
import com.kuramanime.downloader.ui.components.InfoRow
import com.kuramanime.downloader.ui.components.StageNote

@Composable
fun AboutScreen(logFilePath: String) {
    val buildTypeRes = if (BuildConfig.BUILD_TYPE == "debug") {
        R.string.about_build_debug
    } else {
        R.string.about_build_release
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                modifier = Modifier.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.brand_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = stringResource(R.string.about_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            R.string.about_version_value,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column {
                InfoRow(
                    label = stringResource(R.string.about_status_title),
                    value = stringResource(R.string.about_status_value)
                )
                HorizontalDivider()
                InfoRow(
                    label = stringResource(R.string.about_version),
                    value = stringResource(
                        R.string.about_version_value,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE
                    )
                )
                HorizontalDivider()
                InfoRow(
                    label = stringResource(R.string.about_package),
                    value = BuildConfig.APPLICATION_ID
                )
                HorizontalDivider()
                InfoRow(
                    label = stringResource(R.string.about_build_type),
                    value = stringResource(buildTypeRes)
                )
                HorizontalDivider()
                InfoRow(
                    label = stringResource(R.string.about_stack),
                    value = stringResource(R.string.about_stack_value)
                )
                HorizontalDivider()
                InfoRow(
                    label = stringResource(R.string.about_log_path),
                    value = logFilePath
                )
            }
        }

        InfoCard(
            title = stringResource(R.string.about_storage),
            body = stringResource(R.string.about_storage_value)
        )
        StageNote(text = stringResource(R.string.about_note))
    }
}
