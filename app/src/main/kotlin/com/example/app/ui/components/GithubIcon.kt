package com.example.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * GitHub mark, used on the About section's Open source row.
 * Material icons carry no brand marks, so this follows the
 * same custom-icon pattern as ForwardIcon.
 *
 * Octicons "mark-github" (16px), MIT License,
 * https://github.com/primer/octicons
 */
// NOTE (v3.15.4): every number is space-separated, arc flags
// included ("0 0 0 16 8"). Android's PathParser misreads the
// packed SVG form ("0 0016 8") and the mark rendered as a
// broken half-blob on the phone.
private const val GITHUB_PATH =
    "M8 0 C3.58 0 0 3.58 0 8 c0 3.54 2.29 6.53 5.47 7.59 " +
        "0.4 0.07 0.55 -0.17 0.55 -0.38 0 -0.19 -0.01 -0.82 -0.01 -1.49 " +
        "-2.01 0.37 -2.53 -0.49 -2.69 -0.94 -0.09 -0.23 -0.48 -0.94 -0.82 -1.13 " +
        "-0.28 -0.15 -0.68 -0.52 -0.01 -0.53 0.63 -0.01 1.08 0.58 1.23 0.82 " +
        "0.72 1.21 1.87 0.87 2.33 0.66 0.07 -0.52 0.28 -0.87 0.51 -1.07 " +
        "-1.78 -0.2 -3.64 -0.89 -3.64 -3.95 0 -0.87 0.31 -1.59 0.82 -2.15 " +
        "-0.08 -0.2 -0.36 -1.02 0.08 -2.12 0 0 0.67 -0.21 2.2 0.82 " +
        "0.64 -0.18 1.32 -0.27 2 -0.27 0.68 0 1.36 0.09 2 0.27 " +
        "1.53 -1.04 2.2 -0.82 2.2 -0.82 0.44 1.1 0.16 1.92 0.08 2.12 " +
        "0.51 0.56 0.82 1.27 0.82 2.15 0 3.07 -1.87 3.75 -3.65 3.95 " +
        "0.29 0.25 0.54 0.73 0.54 1.48 0 1.07 -0.01 1.93 -0.01 2.2 " +
        "0 0.21 0.15 0.46 0.55 0.38 A8.013 8.013 0 0 0 16 8 " +
        "c0 -4.42 -3.58 -8 -8 -8 z"

val GithubIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Github",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 16f,
        viewportHeight = 16f,
    ).addPath(
        pathData = PathParser().parsePathString(GITHUB_PATH).toNodes(),
        fill = SolidColor(Color.Black),
    ).build()
}
