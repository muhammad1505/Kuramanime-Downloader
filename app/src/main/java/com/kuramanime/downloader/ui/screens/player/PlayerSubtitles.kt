package com.kuramanime.downloader.ui.screens.player

import android.graphics.Color
import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView

/**
 * The player draws softsubs itself so size and position settings apply, which
 * hides Media3's own subtitle view. Inside Picture-in-Picture that overlay is
 * not composed, so the renderer is shown again and styled to match: white text
 * with a soft shadow instead of the default black box.
 */
@OptIn(UnstableApi::class)
internal fun PlayerView.styleEmbeddedSubtitles(
    sizeFactor: Float,
    bottomPaddingFraction: Float = 0.08f
) {
    val view = subtitleView ?: return
    view.setApplyEmbeddedStyles(false)
    view.setApplyEmbeddedFontSizes(false)
    view.setStyle(
        CaptionStyleCompat(
            Color.WHITE,
            Color.TRANSPARENT,
            Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
            Color.BLACK,
            null,
        ),
    )
    view.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * sizeFactor)
    view.setBottomPaddingFraction(bottomPaddingFraction.coerceIn(0f, 0.6f))
}
