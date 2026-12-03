package com.nava.music.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

val NavaQuizIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "NavaQuizIcon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Stylized eighth-note
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.NonZero
        ) {
            moveTo(8.2f, 14.3f)
            curveTo(6.1f, 14.3f, 4.4f, 15.8f, 4.4f, 17.65f)
            curveTo(4.4f, 19.5f, 6.1f, 21.0f, 8.2f, 21.0f)
            curveTo(10.3f, 21.0f, 12.0f, 19.5f, 12.0f, 17.65f)
            lineTo(12.0f, 8.5f)
            lineTo(16.6f, 7.1f)
            curveTo(17.2f, 6.92f, 17.6f, 6.36f, 17.6f, 5.73f)
            lineTo(17.6f, 4.35f)
            curveTo(17.6f, 3.65f, 16.92f, 3.16f, 16.25f, 3.36f)
            lineTo(10.9f, 4.95f)
            curveTo(10.35f, 5.12f, 10.0f, 5.62f, 10.0f, 6.19f)
            lineTo(10.0f, 14.68f)
            curveTo(9.45f, 14.43f, 8.85f, 14.3f, 8.2f, 14.3f)
            close()
        }

        // Playful 4-point game sparkle star
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.NonZero
        ) {
            moveTo(18.5f, 8.2f)
            lineTo(19.45f, 10.85f)
            lineTo(22.1f, 11.8f)
            lineTo(19.45f, 12.75f)
            lineTo(18.5f, 15.4f)
            lineTo(17.55f, 12.75f)
            lineTo(14.9f, 11.8f)
            lineTo(17.55f, 10.85f)
            close()
        }

        // Accent mini-sparkle
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.NonZero
        ) {
            moveTo(15.8f, 16.0f)
            lineTo(16.32f, 17.28f)
            lineTo(17.6f, 17.8f)
            lineTo(16.32f, 18.32f)
            lineTo(15.8f, 19.6f)
            lineTo(15.28f, 18.32f)
            lineTo(14.0f, 17.8f)
            lineTo(15.28f, 17.28f)
            close()
        }

        // Subtle soundwave arc
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(4.0f, 9.2f)
            curveTo(4.3f, 6.8f, 5.8f, 4.9f, 7.8f, 4.1f)
        }
    }.build()
}
