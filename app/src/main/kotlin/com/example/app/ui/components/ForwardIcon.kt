package com.example.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Forward (paper-plane) icon, used on every forward button in
 * chat: the round button beside a message, the selection bar,
 * the forward sheet and the media viewer's Forward pill.
 *
 * Telegram icon by bytedance (IconPark), Apache License,
 * via SVG Repo (https://www.svgrepo.com/svg/388724/telegram/).
 */
private const val FORWARD_PATH =
    "M41.4193 7.30899C41.4193 7.30899 45.3046 5.79399 44.9808 9.47328" +
        "C44.8729 10.9883 43.9016 16.2908 43.1461 22.0262L40.5559 39.0159" +
        "C40.5559 39.0159 40.3401 41.5048 38.3974 41.9377" +
        "C36.4547 42.3705 33.5408 40.4227 33.0011 39.9898" +
        "C32.5694 39.6652 24.9068 34.7955 22.2086 32.4148" +
        "C21.4531 31.7655 20.5897 30.4669 22.3165 28.9519L33.6487 18.1305" +
        "C34.9438 16.8319 36.2389 13.8019 30.8426 17.4812L15.7331 27.7616" +
        "C15.7331 27.7616 14.0063 28.8437 10.7686 27.8698L3.75342 25.7055" +
        "C3.75342 25.7055 1.16321 24.0823 5.58815 22.459" +
        "C16.3807 17.3729 29.6555 12.1786 41.4193 7.30899Z"

val ForwardIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Forward",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 48f,
        viewportHeight = 48f,
    ).addPath(
        pathData = PathParser().parsePathString(FORWARD_PATH).toNodes(),
        fill = SolidColor(Color.Black),
    ).build()
}
