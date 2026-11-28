package io.github.rdilipkumar.livewallpapermaker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** Puts the bubble under the (?) (or above it if there's no room), kept inside the screen. */
private object BelowAnchor : PopupPositionProvider {
  override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
    val margin = 24
    val x = (anchorBounds.center.x - popupContentSize.width / 2)
      .coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
    val below = anchorBounds.bottom + 8
    val y = if (below + popupContentSize.height <= windowSize.height - margin) below
    else (anchorBounds.top - popupContentSize.height - 8).coerceAtLeast(margin)
    return IntOffset(x, y)
  }
}

/**
 * A small (?) that shows what an option does when tapped. Tap anywhere to close it.
 * Descriptions stay hidden until asked for, so the panels stay short.
 * [about] names the option for screen readers ("Help: Blur").
 */
@Composable
fun HelpIcon(text: String, modifier: Modifier = Modifier, about: String? = null) {
  var open by remember { mutableStateOf(false) }
  Box(
    modifier
      .size(40.dp)
      .clip(CircleShape)
      .clickable(role = Role.Button) { open = !open }
      .semantics { contentDescription = if (about != null) "Help: $about" else "Help" },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier
        .size(20.dp)
        .border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      Text("?", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) {
      Popup(popupPositionProvider = BelowAnchor, onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
          shadowElevation = 6.dp,
          tonalElevation = 2.dp,
          modifier = Modifier.widthIn(max = 300.dp).clickable { open = false },
        ) {
          Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 14.dp, vertical = 10.dp),
          )
        }
      }
    }
  }
}
