package com.automatetasks.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object AppIcons {
  private val StrokeBrush = SolidColor(Color.Black)

  // Directional icons (autoMirrored = true)

  val ArrowBack: ImageVector by lazy {
    buildIcon(name = "ArrowBack", autoMirrored = true) {
      strokePath {
        moveTo(19f, 12f)
        lineTo(5f, 12f)
        moveTo(12f, 19f)
        lineTo(5f, 12f)
        lineTo(12f, 5f)
      }
    }
  }

  val Undo: ImageVector by lazy {
    buildIcon(name = "Undo", autoMirrored = true) {
      strokePath {
        moveTo(9f, 14f)
        lineTo(4f, 9f)
        lineTo(9f, 4f)
        moveTo(4f, 9f)
        lineTo(14.5f, 9f)
        curveTo(17.54f, 9f, 20f, 11.46f, 20f, 14.5f)
        curveTo(20f, 17.54f, 17.54f, 20f, 14.5f, 20f)
        lineTo(11f, 20f)
      }
    }
  }

  val Redo: ImageVector by lazy {
    buildIcon(name = "Redo", autoMirrored = true) {
      strokePath {
        moveTo(15f, 14f)
        lineTo(20f, 9f)
        lineTo(15f, 4f)
        moveTo(20f, 9f)
        lineTo(9.5f, 9f)
        curveTo(6.46f, 9f, 4f, 11.46f, 4f, 14.5f)
        curveTo(4f, 17.54f, 6.46f, 20f, 9.5f, 20f)
        lineTo(13f, 20f)
      }
    }
  }

  val ChevronForward: ImageVector by lazy {
    buildIcon(name = "ChevronForward", autoMirrored = true) {
      strokePath {
        moveTo(9f, 18f)
        lineTo(15f, 12f)
        lineTo(9f, 6f)
      }
    }
  }

  val Play: ImageVector by lazy {
    buildIcon(name = "Play", autoMirrored = true) {
      strokePath {
        moveTo(7f, 4f)
        lineTo(19f, 12f)
        lineTo(7f, 20f)
        close()
      }
    }
  }

  // Non-directional icons (autoMirrored = false)

  val Flowchart: ImageVector by lazy {
    buildIcon(name = "Flowchart") {
      strokePath {
        moveTo(9f, 3f)
        lineTo(15f, 3f)
        lineTo(15f, 7f)
        lineTo(9f, 7f)
        close()
        moveTo(3f, 17f)
        lineTo(9f, 17f)
        lineTo(9f, 21f)
        lineTo(3f, 21f)
        close()
        moveTo(15f, 17f)
        lineTo(21f, 17f)
        lineTo(21f, 21f)
        lineTo(15f, 21f)
        close()
        moveTo(12f, 7f)
        lineTo(12f, 12f)
        moveTo(6f, 17f)
        lineTo(6f, 12f)
        lineTo(18f, 12f)
        lineTo(18f, 17f)
      }
    }
  }

  val LinearList: ImageVector by lazy {
    buildIcon(name = "LinearList") {
      strokePath {
        moveTo(8f, 6f)
        lineTo(21f, 6f)
        moveTo(8f, 12f)
        lineTo(21f, 12f)
        moveTo(8f, 18f)
        lineTo(21f, 18f)
        moveTo(3f, 6f)
        lineTo(3.01f, 6f)
        moveTo(3f, 12f)
        lineTo(3.01f, 12f)
        moveTo(3f, 18f)
        lineTo(3.01f, 18f)
      }
    }
  }

  val Sparkles: ImageVector by lazy {
    buildIcon(name = "Sparkles") {
      strokePath {
        moveTo(10f, 3f)
        curveTo(10.5f, 8.2f, 11.8f, 9.5f, 17f, 10f)
        curveTo(11.8f, 10.5f, 10.5f, 11.8f, 10f, 17f)
        curveTo(9.5f, 11.8f, 8.2f, 10.5f, 3f, 10f)
        curveTo(8.2f, 9.5f, 9.5f, 8.2f, 10f, 3f)
        close()
        moveTo(18f, 14f)
        lineTo(18f, 20f)
        moveTo(15f, 17f)
        lineTo(21f, 17f)
      }
    }
  }

  val Templates: ImageVector by lazy {
    buildIcon(name = "Templates") {
      strokePath {
        moveTo(3f, 3f)
        lineTo(10f, 3f)
        lineTo(10f, 10f)
        lineTo(3f, 10f)
        close()
        moveTo(14f, 3f)
        lineTo(21f, 3f)
        lineTo(21f, 10f)
        lineTo(14f, 10f)
        close()
        moveTo(3f, 14f)
        lineTo(10f, 14f)
        lineTo(10f, 21f)
        lineTo(3f, 21f)
        close()
        moveTo(14f, 14f)
        lineTo(21f, 14f)
        lineTo(21f, 21f)
        lineTo(14f, 21f)
        close()
      }
    }
  }

  val Bug: ImageVector by lazy {
    buildIcon(name = "Bug") {
      strokePath {
        moveTo(8f, 9f)
        curveTo(8f, 6.79f, 9.79f, 5f, 12f, 5f)
        curveTo(14.21f, 5f, 16f, 6.79f, 16f, 9f)
        lineTo(16f, 15f)
        curveTo(16f, 17.21f, 14.21f, 19f, 12f, 19f)
        curveTo(9.79f, 19f, 8f, 17.21f, 8f, 15f)
        close()
        moveTo(8f, 9f)
        lineTo(16f, 9f)
        moveTo(12f, 9f)
        lineTo(12f, 19f)
        moveTo(9f, 5.5f)
        lineTo(7f, 3f)
        moveTo(15f, 5.5f)
        lineTo(17f, 3f)
        moveTo(4f, 12f)
        lineTo(8f, 12f)
        moveTo(16f, 12f)
        lineTo(20f, 12f)
        moveTo(4.5f, 8f)
        lineTo(8f, 10f)
        moveTo(19.5f, 8f)
        lineTo(16f, 10f)
        moveTo(4.5f, 17f)
        lineTo(8f, 15f)
        moveTo(19.5f, 17f)
        lineTo(16f, 15f)
      }
    }
  }

  val Shield: ImageVector by lazy {
    buildIcon(name = "Shield") {
      strokePath {
        moveTo(12f, 2f)
        lineTo(4f, 5.5f)
        lineTo(4f, 11.5f)
        curveTo(4f, 16.5f, 7.4f, 20.8f, 12f, 22f)
        curveTo(16.6f, 20.8f, 20f, 16.5f, 20f, 11.5f)
        lineTo(20f, 5.5f)
        close()
      }
    }
  }

  val Plus: ImageVector by lazy {
    buildIcon(name = "Plus") {
      strokePath {
        moveTo(12f, 5f)
        lineTo(12f, 19f)
        moveTo(5f, 12f)
        lineTo(19f, 12f)
      }
    }
  }

  val Trash: ImageVector by lazy {
    buildIcon(name = "Trash") {
      strokePath {
        moveTo(3f, 6f)
        lineTo(21f, 6f)
        moveTo(8f, 6f)
        lineTo(8f, 4f)
        curveTo(8f, 3.45f, 8.45f, 3f, 9f, 3f)
        lineTo(15f, 3f)
        curveTo(15.55f, 3f, 16f, 3.45f, 16f, 4f)
        lineTo(16f, 6f)
        moveTo(19f, 6f)
        lineTo(18f, 19.5f)
        curveTo(17.95f, 20.33f, 17.27f, 21f, 16.44f, 21f)
        lineTo(7.56f, 21f)
        curveTo(6.73f, 21f, 6.05f, 20.33f, 6f, 19.5f)
        lineTo(5f, 6f)
        moveTo(10f, 11f)
        lineTo(10f, 16f)
        moveTo(14f, 11f)
        lineTo(14f, 16f)
      }
    }
  }

  val Globe: ImageVector by lazy {
    buildIcon(name = "Globe") {
      strokePath {
        moveTo(21f, 12f)
        curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
        curveTo(7.03f, 21f, 3f, 16.97f, 3f, 12f)
        curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f)
        curveTo(16.97f, 3f, 21f, 7.03f, 21f, 12f)
        close()
        moveTo(3f, 12f)
        lineTo(21f, 12f)
        moveTo(12f, 3f)
        curveTo(15f, 6.2f, 16f, 9f, 16f, 12f)
        curveTo(16f, 15f, 15f, 17.8f, 12f, 21f)
        curveTo(9f, 17.8f, 8f, 15f, 8f, 12f)
        curveTo(8f, 9f, 9f, 6.2f, 12f, 3f)
        close()
      }
    }
  }

  val Restore: ImageVector by lazy {
    buildIcon(name = "Restore") {
      strokePath {
        moveTo(3f, 12f)
        curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f)
        curveTo(16.97f, 3f, 21f, 7.03f, 21f, 12f)
        curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
        curveTo(8.5f, 21f, 5.47f, 19.0f, 4f, 16.1f)
        moveTo(3f, 7f)
        lineTo(3f, 12f)
        lineTo(8f, 12f)
        moveTo(12f, 7f)
        lineTo(12f, 12f)
        lineTo(15.5f, 14f)
      }
    }
  }

  val LinkWire: ImageVector by lazy {
    buildIcon(name = "LinkWire") {
      strokePath {
        moveTo(7.5f, 17f)
        curveTo(7.5f, 18.38f, 6.38f, 19.5f, 5f, 19.5f)
        curveTo(3.62f, 19.5f, 2.5f, 18.38f, 2.5f, 17f)
        curveTo(2.5f, 15.62f, 3.62f, 14.5f, 5f, 14.5f)
        curveTo(6.38f, 14.5f, 7.5f, 15.62f, 7.5f, 17f)
        close()
        moveTo(21.5f, 7f)
        curveTo(21.5f, 8.38f, 20.38f, 9.5f, 19f, 9.5f)
        curveTo(17.62f, 9.5f, 16.5f, 8.38f, 16.5f, 7f)
        curveTo(16.5f, 5.62f, 17.62f, 4.5f, 19f, 4.5f)
        curveTo(20.38f, 4.5f, 21.5f, 5.62f, 21.5f, 7f)
        close()
        moveTo(7.5f, 17f)
        curveTo(13f, 17f, 11f, 7f, 16.5f, 7f)
      }
    }
  }

  val Check: ImageVector by lazy {
    buildIcon(name = "Check") {
      strokePath {
        moveTo(20f, 6f)
        lineTo(9f, 17f)
        lineTo(4f, 12f)
      }
    }
  }

  val Warning: ImageVector by lazy {
    buildIcon(name = "Warning") {
      strokePath {
        moveTo(10.29f, 3.86f)
        lineTo(1.82f, 18f)
        curveTo(1.18f, 19.1f, 1.98f, 20.5f, 3.26f, 20.5f)
        lineTo(20.74f, 20.5f)
        curveTo(22.02f, 20.5f, 22.82f, 19.1f, 22.18f, 18f)
        lineTo(13.71f, 3.86f)
        curveTo(12.94f, 2.57f, 11.06f, 2.57f, 10.29f, 3.86f)
        close()
        moveTo(12f, 9f)
        lineTo(12f, 13.5f)
        moveTo(12f, 17f)
        lineTo(12.01f, 17f)
      }
    }
  }

  val CenterFocus: ImageVector by lazy {
    buildIcon(name = "CenterFocus") {
      strokePath {
        moveTo(7f, 3f)
        lineTo(5f, 3f)
        curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f)
        lineTo(3f, 7f)
        moveTo(17f, 3f)
        lineTo(19f, 3f)
        curveTo(20.1f, 3f, 21f, 3.9f, 21f, 5f)
        lineTo(21f, 7f)
        moveTo(21f, 17f)
        lineTo(21f, 19f)
        curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f)
        lineTo(17f, 21f)
        moveTo(7f, 21f)
        lineTo(5f, 21f)
        curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
        lineTo(3f, 17f)
        moveTo(14f, 12f)
        curveTo(14f, 13.1f, 13.1f, 14f, 12f, 14f)
        curveTo(10.9f, 14f, 10f, 13.1f, 10f, 12f)
        curveTo(10f, 10.9f, 10.9f, 10f, 12f, 10f)
        curveTo(13.1f, 10f, 14f, 10.9f, 14f, 12f)
        close()
      }
    }
  }

  val Search: ImageVector by lazy {
    buildIcon(name = "Search") {
      strokePath {
        moveTo(18f, 11f)
        curveTo(18f, 14.87f, 14.87f, 18f, 11f, 18f)
        curveTo(7.13f, 18f, 4f, 14.87f, 4f, 11f)
        curveTo(4f, 7.13f, 7.13f, 4f, 11f, 4f)
        curveTo(14.87f, 4f, 18f, 7.13f, 18f, 11f)
        close()
        moveTo(20f, 20f)
        lineTo(16f, 16f)
      }
    }
  }

  val Close: ImageVector by lazy {
    buildIcon(name = "Close") {
      strokePath {
        moveTo(18f, 6f)
        lineTo(6f, 18f)
        moveTo(6f, 6f)
        lineTo(18f, 18f)
      }
    }
  }

  val Home: ImageVector by lazy {
    buildIcon(name = "Home") {
      strokePath {
        moveTo(3f, 9f)
        lineTo(12f, 2f)
        lineTo(21f, 9f)
        lineTo(21f, 20f)
        curveTo(21f, 21.1f, 20.1f, 22f, 19f, 22f)
        lineTo(5f, 22f)
        curveTo(3.9f, 22f, 3f, 21.1f, 3f, 20f)
        close()
        moveTo(9f, 22f)
        lineTo(9f, 12f)
        lineTo(15f, 12f)
        lineTo(15f, 22f)
      }
    }
  }

  val Explore: ImageVector by lazy {
    buildIcon(name = "Explore") {
      strokePath {
        moveTo(22f, 12f)
        curveTo(22f, 17.52f, 17.52f, 22f, 12f, 22f)
        curveTo(6.48f, 22f, 2f, 17.52f, 2f, 12f)
        curveTo(2f, 6.48f, 6.48f, 2f, 12f, 2f)
        curveTo(17.52f, 2f, 22f, 6.48f, 22f, 12f)
        close()
        moveTo(16.24f, 7.76f)
        lineTo(14.12f, 14.12f)
        lineTo(7.76f, 16.24f)
        lineTo(9.88f, 9.88f)
        close()
      }
    }
  }

  val Widgets: ImageVector by lazy {
    buildIcon(name = "Widgets") {
      strokePath {
        moveTo(3f, 3f)
        lineTo(10f, 3f)
        lineTo(10f, 10f)
        lineTo(3f, 10f)
        close()
        moveTo(3f, 14f)
        lineTo(10f, 14f)
        lineTo(10f, 21f)
        lineTo(3f, 21f)
        close()
        moveTo(14f, 14f)
        lineTo(21f, 14f)
        lineTo(21f, 21f)
        lineTo(14f, 21f)
        close()
        moveTo(17.5f, 2.5f)
        lineTo(21.5f, 6.5f)
        lineTo(17.5f, 10.5f)
        lineTo(13.5f, 6.5f)
        close()
      }
    }
  }

  val Profile: ImageVector by lazy {
    buildIcon(name = "Profile") {
      strokePath {
        moveTo(16f, 7f)
        curveTo(16f, 9.21f, 14.21f, 11f, 12f, 11f)
        curveTo(9.79f, 11f, 8f, 9.21f, 8f, 7f)
        curveTo(8f, 4.79f, 9.79f, 3f, 12f, 3f)
        curveTo(14.21f, 3f, 16f, 4.79f, 16f, 7f)
        close()
        moveTo(20f, 21f)
        lineTo(20f, 19f)
        curveTo(20f, 16.79f, 18.21f, 15f, 16f, 15f)
        lineTo(8f, 15f)
        curveTo(5.79f, 15f, 4f, 16.79f, 4f, 19f)
        lineTo(4f, 21f)
      }
    }
  }

  val Star: ImageVector by lazy {
    buildIcon(name = "Star") {
      strokePath {
        moveTo(12f, 2f)
        lineTo(15.09f, 8.26f)
        lineTo(22f, 9.27f)
        lineTo(17f, 14.14f)
        lineTo(18.18f, 21.02f)
        lineTo(12f, 17.77f)
        lineTo(5.82f, 21.02f)
        lineTo(7f, 14.14f)
        lineTo(2f, 9.27f)
        lineTo(8.91f, 8.26f)
        close()
      }
    }
  }

  val StarFilled: ImageVector by lazy {
    buildIcon(name = "StarFilled") {
      path(fill = SolidColor(Color.Black)) {
        moveTo(12f, 2f)
        lineTo(15.09f, 8.26f)
        lineTo(22f, 9.27f)
        lineTo(17f, 14.14f)
        lineTo(18.18f, 21.02f)
        lineTo(12f, 17.77f)
        lineTo(5.82f, 21.02f)
        lineTo(7f, 14.14f)
        lineTo(2f, 9.27f)
        lineTo(8.91f, 8.26f)
        close()
      }
    }
  }

  val Upload: ImageVector by lazy {
    buildIcon(name = "Upload") {
      strokePath {
        moveTo(21f, 15f)
        lineTo(21f, 19f)
        curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f)
        lineTo(5f, 21f)
        curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
        lineTo(3f, 15f)
        moveTo(17f, 8f)
        lineTo(12f, 3f)
        lineTo(7f, 8f)
        moveTo(12f, 3f)
        lineTo(12f, 15f)
      }
    }
  }

  val Download: ImageVector by lazy {
    buildIcon(name = "Download") {
      strokePath {
        moveTo(21f, 15f)
        lineTo(21f, 19f)
        curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f)
        lineTo(5f, 21f)
        curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
        lineTo(3f, 15f)
        moveTo(7f, 10f)
        lineTo(12f, 15f)
        lineTo(17f, 10f)
        moveTo(12f, 15f)
        lineTo(12f, 3f)
      }
    }
  }

  val Help: ImageVector by lazy {
    buildIcon(name = "Help") {
      strokePath {
        moveTo(22f, 12f)
        curveTo(22f, 17.52f, 17.52f, 22f, 12f, 22f)
        curveTo(6.48f, 22f, 2f, 17.52f, 2f, 12f)
        curveTo(2f, 6.48f, 6.48f, 2f, 12f, 2f)
        curveTo(17.52f, 2f, 22f, 6.48f, 22f, 12f)
        close()
        moveTo(9.09f, 9f)
        curveTo(9.32f, 8.33f, 9.79f, 7.77f, 10.4f, 7.42f)
        curveTo(11.01f, 7.06f, 11.73f, 6.94f, 12.42f, 7.06f)
        curveTo(13.11f, 7.18f, 13.74f, 7.55f, 14.19f, 8.1f)
        curveTo(14.64f, 8.65f, 14.88f, 9.33f, 14.88f, 10.04f)
        curveTo(14.88f, 12f, 11.88f, 13f, 11.88f, 13f)
        moveTo(12f, 17f)
        lineTo(12.01f, 17f)
      }
    }
  }

  val Settings: ImageVector by lazy {
    buildIcon(name = "Settings") {
      strokePath {
        moveTo(15f, 12f)
        curveTo(15f, 13.66f, 13.66f, 15f, 12f, 15f)
        curveTo(10.34f, 15f, 9f, 13.66f, 9f, 12f)
        curveTo(9f, 10.34f, 10.34f, 9f, 12f, 9f)
        curveTo(13.66f, 9f, 15f, 10.34f, 15f, 12f)
        close()
        moveTo(10.8f, 2.5f)
        lineTo(13.2f, 2.5f)
        lineTo(14.8f, 5.4f)
        lineTo(17.2f, 4.4f)
        lineTo(19.6f, 6.8f)
        lineTo(18.6f, 9.2f)
        lineTo(21.5f, 10.8f)
        lineTo(21.5f, 13.2f)
        lineTo(18.6f, 14.8f)
        lineTo(19.6f, 17.2f)
        lineTo(17.2f, 19.6f)
        lineTo(14.8f, 18.6f)
        lineTo(13.2f, 21.5f)
        lineTo(10.8f, 21.5f)
        lineTo(9.2f, 18.6f)
        lineTo(6.8f, 19.6f)
        lineTo(4.4f, 17.2f)
        lineTo(5.4f, 14.8f)
        lineTo(2.5f, 13.2f)
        lineTo(2.5f, 10.8f)
        lineTo(5.4f, 9.2f)
        lineTo(4.4f, 6.8f)
        lineTo(6.8f, 4.4f)
        lineTo(9.2f, 5.4f)
        close()
      }
    }
  }

  val Lock: ImageVector by lazy {
    buildIcon(name = "Lock") {
      strokePath {
        moveTo(5f, 11f)
        lineTo(19f, 11f)
        curveTo(20.1f, 11f, 21f, 11.9f, 21f, 13f)
        lineTo(21f, 19f)
        curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f)
        lineTo(5f, 21f)
        curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
        lineTo(3f, 13f)
        curveTo(3f, 11.9f, 3.9f, 11f, 5f, 11f)
        close()
        moveTo(7f, 11f)
        lineTo(7f, 7f)
        curveTo(7f, 4.24f, 9.24f, 2f, 12f, 2f)
        curveTo(14.76f, 2f, 17f, 4.24f, 17f, 7f)
        lineTo(17f, 11f)
      }
    }
  }

  val Backup: ImageVector by lazy {
    buildIcon(name = "Backup") {
      strokePath {
        moveTo(17.5f, 19f)
        lineTo(6.5f, 19f)
        curveTo(4.01f, 19f, 2f, 16.99f, 2f, 14.5f)
        curveTo(2f, 12.24f, 3.67f, 10.36f, 5.84f, 10.05f)
        curveTo(6.48f, 6.6f, 9.5f, 4f, 13.12f, 4f)
        curveTo(17.2f, 4f, 20.5f, 7.3f, 20.5f, 11.38f)
        lineTo(20.5f, 11.6f)
        curveTo(21.45f, 12.26f, 22f, 13.38f, 22f, 14.6f)
        curveTo(22f, 17.03f, 19.99f, 19f, 17.5f, 19f)
        close()
        moveTo(12f, 11f)
        lineTo(12f, 16f)
        moveTo(9.5f, 13.5f)
        lineTo(12f, 11f)
        lineTo(14.5f, 13.5f)
      }
    }
  }

  val Info: ImageVector by lazy {
    buildIcon(name = "Info") {
      strokePath {
        moveTo(22f, 12f)
        curveTo(22f, 17.52f, 17.52f, 22f, 12f, 22f)
        curveTo(6.48f, 22f, 2f, 17.52f, 2f, 12f)
        curveTo(2f, 6.48f, 6.48f, 2f, 12f, 2f)
        curveTo(17.52f, 2f, 22f, 6.48f, 22f, 12f)
        close()
        moveTo(12f, 16f)
        lineTo(12f, 12f)
        moveTo(12f, 8f)
        lineTo(12.01f, 8f)
      }
    }
  }

  val Puzzle: ImageVector by lazy {
    buildIcon(name = "Puzzle") {
      strokePath {
        moveTo(9f, 7f)
        lineTo(5f, 7f)
        curveTo(4.45f, 7f, 4f, 7.45f, 4f, 8f)
        lineTo(4f, 20f)
        curveTo(4f, 20.55f, 4.45f, 21f, 5f, 21f)
        lineTo(17f, 21f)
        curveTo(17.55f, 21f, 18f, 20.55f, 18f, 20f)
        lineTo(18f, 16f)
        curveTo(20f, 16.5f, 21.5f, 15.5f, 21.5f, 14f)
        curveTo(21.5f, 12.5f, 20f, 11.5f, 18f, 12f)
        lineTo(18f, 8f)
        curveTo(18f, 7.45f, 17.55f, 7f, 17f, 7f)
        lineTo(13f, 7f)
        curveTo(13.5f, 5f, 12.5f, 3.5f, 11f, 3.5f)
        curveTo(9.5f, 3.5f, 8.5f, 5f, 9f, 7f)
        close()
      }
    }
  }

  val Eye: ImageVector by lazy {
    buildIcon(name = "Eye") {
      strokePath {
        moveTo(2f, 12f)
        curveTo(4.5f, 7f, 8f, 5f, 12f, 5f)
        curveTo(16f, 5f, 19.5f, 7f, 22f, 12f)
        curveTo(19.5f, 17f, 16f, 19f, 12f, 19f)
        curveTo(8f, 19f, 4.5f, 17f, 2f, 12f)
        close()
        moveTo(15f, 12f)
        curveTo(15f, 13.66f, 13.66f, 15f, 12f, 15f)
        curveTo(10.34f, 15f, 9f, 13.66f, 9f, 12f)
        curveTo(9f, 10.34f, 10.34f, 9f, 12f, 9f)
        curveTo(13.66f, 9f, 15f, 10.34f, 15f, 12f)
        close()
      }
    }
  }

  val Palette: ImageVector by lazy {
    buildIcon(name = "Palette") {
      strokePath {
        moveTo(12f, 2f)
        curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
        curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
        curveTo(13.1f, 22f, 14f, 21.1f, 14f, 20f)
        curveTo(14f, 19.47f, 13.8f, 18.98f, 13.46f, 18.62f)
        curveTo(13.13f, 18.27f, 12.95f, 17.8f, 12.95f, 17.3f)
        curveTo(12.95f, 16.2f, 13.85f, 15.3f, 14.95f, 15.3f)
        lineTo(17.5f, 15.3f)
        curveTo(20f, 15.3f, 22f, 13.3f, 22f, 10.8f)
        curveTo(22f, 5.94f, 17.52f, 2f, 12f, 2f)
        close()
        moveTo(7.5f, 11.5f)
        lineTo(7.51f, 11.5f)
        moveTo(10f, 7.5f)
        lineTo(10.01f, 7.5f)
        moveTo(15f, 7.5f)
        lineTo(15.01f, 7.5f)
        moveTo(17.5f, 11.5f)
        lineTo(17.51f, 11.5f)
      }
    }
  }

  val Scene: ImageVector by lazy {
    buildIcon(name = "Scene") {
      strokePath {
        moveTo(12f, 3f)
        lineTo(3f, 8f)
        lineTo(12f, 13f)
        lineTo(21f, 8f)
        close()
        moveTo(3f, 12.5f)
        lineTo(12f, 17.5f)
        lineTo(21f, 12.5f)
        moveTo(3f, 17f)
        lineTo(12f, 22f)
        lineTo(21f, 17f)
      }
    }
  }

  val Edit: ImageVector by lazy {
    buildIcon(name = "Edit") {
      strokePath {
        moveTo(16.5f, 3.5f)
        curveTo(17.33f, 2.67f, 18.67f, 2.67f, 19.5f, 3.5f)
        lineTo(20.5f, 4.5f)
        curveTo(21.33f, 5.33f, 21.33f, 6.67f, 20.5f, 7.5f)
        lineTo(8f, 20f)
        lineTo(3f, 21f)
        lineTo(4f, 16f)
        close()
        moveTo(14f, 6f)
        lineTo(18f, 10f)
      }
    }
  }

  private inline fun buildIcon(
    name: String,
    autoMirrored: Boolean = false,
    block: ImageVector.Builder.() -> Unit,
  ): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirrored,
      )
      .apply(block)
      .build()

  private inline fun ImageVector.Builder.strokePath(
    pathBuilder: PathBuilder.() -> Unit,
  ) {
    path(
      fill = null,
      stroke = StrokeBrush,
      strokeLineWidth = 2f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
      pathBuilder = pathBuilder,
    )
  }
}
