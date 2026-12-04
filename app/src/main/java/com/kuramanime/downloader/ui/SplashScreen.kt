package com.kuramanime.downloader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuramanime.downloader.R
import com.kuramanime.downloader.ui.theme.HeroGradientEnd
import com.kuramanime.downloader.ui.theme.Midnight
import com.kuramanime.downloader.ui.theme.PurpleBright
import com.kuramanime.downloader.ui.theme.PurpleDeep
import com.kuramanime.downloader.ui.theme.PurpleLight

/**
 * Layar pembuka bergaya poster: logo brand, nama aplikasi, tagline, dan bilah
 * kemajuan. Ditampilkan singkat saat aplikasi dibuka.
 */
@Composable
fun SplashScreen() {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(1f, animationSpec = tween(durationMillis = 900, easing = LinearEasing))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Midnight, PurpleDeep.copy(alpha = 0.55f), Midnight)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.brand_logo),
                contentDescription = null,
                modifier = Modifier
                    .size(132.dp)
                    .graphicsLayer {
                        shadowElevation = 28.dp.toPx()
                        shape = RoundedCornerShape(28.dp)
                        clip = false
                    }
                    .clip(RoundedCornerShape(28.dp))
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.app_brand_name),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    color = Color.White
                )
                Text(
                    text = stringResource(R.string.app_brand_subtitle),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = 2.sp,
                    color = PurpleBright
                )
            }

            Ornament()

            Text(
                text = stringResource(R.string.splash_tagline),
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
                color = PurpleLight
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { progress.value },
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    color = PurpleBright,
                    trackColor = Color.White.copy(alpha = 0.12f)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(
                        R.string.splash_progress,
                        (progress.value * 100).toInt()
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.splash_version),
                style = MaterialTheme.typography.labelSmall,
                color = PurpleLight.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun Ornament() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GradientLine(reverse = false)
        Box(
            modifier = Modifier
                .size(10.dp)
                .graphicsLayer { rotationZ = 45f }
                .background(
                    Brush.linearGradient(listOf(PurpleLight, HeroGradientEnd)),
                    RoundedCornerShape(2.dp)
                )
        )
        GradientLine(reverse = true)
    }
}

@Composable
private fun GradientLine(reverse: Boolean) {
    val colors = if (reverse) {
        listOf(Color.Transparent, PurpleBright)
    } else {
        listOf(PurpleBright, Color.Transparent)
    }
    Box(
        modifier = Modifier
            .width(72.dp)
            .height(2.dp)
            .background(Brush.horizontalGradient(colors))
    )
}
