package com.kuramanime.downloader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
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
 * Layar pembuka bergaya poster: latar lukisan Kuramanime, logo brand, nama
 * aplikasi, tagline, dan bilah kemajuan. Ditampilkan singkat saat aplikasi
 * dibuka; bukan pengganti SplashScreen API Android.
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
            .background(Midnight)
    ) {
        Image(
            painter = painterResource(R.drawable.splash_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xB308040F),
                        0.35f to Color(0x5508040F),
                        0.68f to Color(0x6608040F),
                        1f to Color(0xF508040F)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    PurpleBright.copy(alpha = 0.34f),
                                    Color.Transparent
                                )
                            ),
                            CircleShape
                        )
                )
                Image(
                    painter = painterResource(R.drawable.brand_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(126.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .border(
                            width = 1.5.dp,
                            color = PurpleBright.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(30.dp)
                        )
                )
            }

            Spacer(Modifier.height(22.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.app_brand_name),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    color = Color.White
                )
                Text(
                    text = stringResource(R.string.app_brand_subtitle),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = 1.6.sp,
                    color = PurpleBright
                )
            }

            Spacer(Modifier.height(12.dp))
            Ornament()
            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.splash_tagline),
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
                color = PurpleLight,
                lineHeight = 22.sp
            )

            Spacer(Modifier.height(24.dp))

            ProgressBar(progress = progress.value)

            Spacer(Modifier.height(22.dp))
            Ornament()
        }

        Text(
            text = stringResource(R.string.splash_version),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp),
            style = MaterialTheme.typography.labelSmall,
            color = PurpleLight.copy(alpha = 0.55f)
        )
    }
}

@Composable
private fun ProgressBar(progress: Float) {
    val fraction = progress.coerceIn(0f, 1f)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.10f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            listOf(PurpleDeep, PurpleBright, PurpleLight)
                        )
                    )
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = stringResource(
                R.string.splash_progress,
                (fraction * 100).toInt()
            ),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = PurpleLight.copy(alpha = 0.72f)
        )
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
                .size(9.dp)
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
            .width(68.dp)
            .height(2.dp)
            .background(Brush.horizontalGradient(colors))
    )
}
