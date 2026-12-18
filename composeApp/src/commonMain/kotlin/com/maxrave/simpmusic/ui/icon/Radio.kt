package com.maxrave.simpmusic.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

val SimpIcons.Radio: ImageVector
  get() {
    _Radio?.let { return it }
    return ImageVector.Builder(
        name = "Radio",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .addPath(
        pathData =
          addPathNodes(
            "M20,6H8.3l8.26,-3.34L15.88,1L3.24,6.15C2.51,6.43 2,7.17 2,8v12c0,1.1 0.89,2 2,2h16c1.11,0 2,-0.9 2,-2V8" +
              "c0,-1.11 -0.89,-2 -2,-2zM7,20c-1.66,0 -3,-1.34 -3,-3s1.34,-3 3,-3 3,1.34 3,3 -1.34,3 -3,3zM20,12h-2v-2h-2v2H4V8h16v4z",
          ),
        fill = SolidColor(Color.Black),
      )
      .buildSimpIcon()
      .also { _Radio = it }
  }

private var _Radio: ImageVector? = null
