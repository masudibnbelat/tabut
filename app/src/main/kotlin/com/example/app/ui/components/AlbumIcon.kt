package com.example.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Album icon (SVG Repo License — via SVG Repo), used for the
 * Story tab and the story empty state.
 */
private const val ALBUM_PATH =
    "M490.667,42.667H448V21.333C448,9.551,438.449,0,426.667,0H85.333C73.551,0,64,9.551,64,21.333" +
        "v21.333H21.333C9.551,42.667,0,52.218,0,64v384c0,11.782,9.551,21.333,21.333,21.333H64v21.333" +
        "C64,502.449,73.551,512,85.333,512h341.333c11.782,0,21.333-9.551,21.333-21.333v-21.333h42.667" +
        "c11.782,0,21.333-9.551,21.333-21.333V64C512,52.218,502.449,42.667,490.667,42.667z" +
        "M42.667,426.667V85.333H64v341.333H42.667z" +
        "M405.333,469.333H106.667V448V64V42.667h298.667V64v384V469.333z" +
        "M469.333,426.667H448V85.333h21.333V426.667z"

val AlbumIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Album",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 512f,
        viewportHeight = 512f,
    ).addPath(
        pathData = PathParser().parsePathString(ALBUM_PATH).toNodes(),
        pathFill = SolidColor(Color.Black),
    ).build()
}
