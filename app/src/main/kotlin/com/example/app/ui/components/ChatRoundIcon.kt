package com.example.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Chat Round icon (Solar Icons, CC Attribution — via SVG Repo),
 * used wherever the app shows a chat/message symbol: the Chats
 * tab, Message actions, the New chat tile and empty states.
 * [ChatRoundIcon] is the outline form; [ChatRoundIconFilled] is
 * the same shape filled, for selected tabs and action circles.
 */
private const val CHAT_ROUND_PATH =
    "M12 22C17.5228 22 22 17.5228 22 12C22 6.47715 17.5228 2 12 2C6.47715 2 2 6.47715 2 12" +
        "C2 13.5997 2.37562 15.1116 3.04346 16.4525C3.22094 16.8088 3.28001 17.2161 3.17712 17.6006" +
        "L2.58151 19.8267C2.32295 20.793 3.20701 21.677 4.17335 21.4185L6.39939 20.8229" +
        "C6.78393 20.72 7.19121 20.7791 7.54753 20.9565C8.88837 21.6244 10.4003 22 12 22Z"

val ChatRoundIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ChatRound",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(CHAT_ROUND_PATH).toNodes(),
        pathStroke = SolidColor(Color.Black),
        strokeLineWidth = 1.5f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
}

val ChatRoundIconFilled: ImageVector by lazy {
    ImageVector.Builder(
        name = "ChatRoundFilled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(CHAT_ROUND_PATH).toNodes(),
        pathFill = SolidColor(Color.Black),
    ).build()
}
