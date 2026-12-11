package com.automatetasks.app.ui.design

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.WireErrorCoral
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

val EmilEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
val EmilEaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
val EmilSheetCurve = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

const val EMIL_PRESS_MS = 120
const val EMIL_CROSSFADE_MS = 160
const val EMIL_ENTER_MS = 210
const val EMIL_EXIT_MS = 150
const val EMIL_HOLD_DELETE_MS = 1400

fun <T> emilCriticallyDampedSpring(): SpringSpec<T> =
  spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

fun <T> emilMomentumSpring(): SpringSpec<T> =
  spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)

@Composable
fun rememberReducedMotion(): Boolean = remember {
  runCatching { !ValueAnimator.areAnimatorsEnabled() }.getOrDefault(false)
}

fun Modifier.emilPressable(
  interactionSource: MutableInteractionSource,
  enabled: Boolean = true,
  activeScale: Float = 0.97f,
): Modifier = composed {
  val isPressed by interactionSource.collectIsPressedAsState()
  val reducedMotion = rememberReducedMotion()
  val scale by
    animateFloatAsState(
      targetValue = if (isPressed && enabled && !reducedMotion) activeScale else 1f,
      animationSpec = tween(durationMillis = EMIL_PRESS_MS, easing = EmilEaseOut),
      label = "emil_press_scale",
    )
  this.graphicsLayer {
    scaleX = scale
    scaleY = scale
  }
}

fun rubberband(overshoot: Float, dimension: Float, constant: Float = 0.55f): Float {
  if (dimension <= 0f) return 0f
  return (overshoot * dimension * constant) / (dimension + constant * abs(overshoot))
}

fun formatSmartTimestamp(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
  if (epochMs <= 0L) return "Never"
  val elapsedMs = (nowMs - epochMs).coerceAtLeast(0L)
  val minuteMs = 60_000L
  val hourMs = 3_600_000L
  val dayMs = 86_400_000L
  return when {
    elapsedMs < minuteMs -> "Just now"
    elapsedMs < hourMs -> "${elapsedMs / minuteMs}m ago"
    elapsedMs < dayMs -> "${elapsedMs / hourMs}h ago"
    elapsedMs < 7L * dayMs -> "${elapsedMs / dayMs}d ago"
    else ->
      Instant.ofEpochMilli(epochMs)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ISO_LOCAL_DATE)
  }
}

@Composable
fun HoldToDeletePill(
  label: String,
  holdingLabel: String,
  onConfirmedDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  val haptic = LocalHapticFeedback.current
  val reducedMotion = rememberReducedMotion()
  val latestOnConfirmedDelete by rememberUpdatedState(onConfirmedDelete)

  val progress = remember { Animatable(0f) }
  var isHolding by remember { mutableStateOf(false) }

  val scale by
    animateFloatAsState(
      targetValue = if (isHolding && !reducedMotion) 0.97f else 1f,
      animationSpec = tween(durationMillis = EMIL_PRESS_MS, easing = EmilEaseOut),
      label = "hold_to_delete_scale",
    )

  val shape = RoundedCornerShape(999.dp)
  val activeText = if (isHolding) holdingLabel else label
  val borderColor = WireErrorCoral.copy(alpha = HairlineAlpha)
  val baseBackground = WireErrorCoral.copy(alpha = 0.12f)

  Box(
    modifier =
      modifier
        .defaultMinSize(minHeight = 48.dp)
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .clip(shape)
        .background(baseBackground, shape)
        .border(width = 1.dp, color = borderColor, shape = shape)
        .semantics {
          role = Role.Button
          contentDescription = label
        }
        .pointerInput(Unit) {
          detectTapGestures(
            onPress = {
              isHolding = true
              var committed = false
              val fillJob =
                scope.launch {
                  try {
                    progress.snapTo(0f)
                    progress.animateTo(
                      targetValue = 1f,
                      animationSpec =
                        tween(durationMillis = EMIL_HOLD_DELETE_MS, easing = LinearEasing),
                    )
                    committed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnConfirmedDelete()
                  } catch (_: CancellationException) {
                    // Released early before reaching 100%; handled after tryAwaitRelease.
                  }
                }
              try {
                tryAwaitRelease()
              } finally {
                isHolding = false
                if (!committed) {
                  fillJob.cancel()
                  scope.launch {
                    progress.animateTo(
                      targetValue = 0f,
                      animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
                    )
                  }
                } else {
                  scope.launch { progress.snapTo(0f) }
                }
              }
            }
          )
        },
    contentAlignment = Alignment.Center,
  ) {
    HoldToDeleteLabelContent(
      text = activeText,
      textColor = WireErrorCoral,
    )

    Box(
      modifier =
        Modifier.matchParentSize()
          .drawWithContent {
            val fillFraction = progress.value.coerceIn(0f, 1f)
            if (fillFraction > 0f) {
              val isRtl = layoutDirection == LayoutDirection.Rtl
              clipRect(
                left = if (isRtl) size.width * (1f - fillFraction) else 0f,
                top = 0f,
                right = if (isRtl) size.width else size.width * fillFraction,
                bottom = size.height,
              ) {
                this@drawWithContent.drawContent()
              }
            }
          }
          .background(WireErrorCoral, shape),
      contentAlignment = Alignment.Center,
    ) {
      HoldToDeleteLabelContent(
        text = activeText,
        textColor = Color.White,
      )
    }
  }
}

@Composable
private fun HoldToDeleteLabelContent(
  text: String,
  textColor: Color,
) {
  Row(
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
      color = textColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
