package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.ChassisPalette
import kotlin.math.atan2
import kotlin.math.hypot

@Composable
fun TactileClickWheel(
    diameter: Dp,
    palette: ChassisPalette,
    isPlaying: Boolean,
    onWheelStep: (Int) -> Unit,
    onMenuClick: () -> Unit,
    onCenterClick: () -> Unit,
    onNextClick: () -> Unit,
    onPrevClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val centerDiameter = diameter * 0.37f
    val buttonZoneSize = (diameter * 0.28f).coerceAtLeast(48.dp)
    val labelSize = if (diameter < 185.dp) 10.sp else 12.sp
    val iconSize = if (diameter < 185.dp) 18.dp else 21.dp

    val centerInteraction = remember { MutableInteractionSource() }
    val centerPressed by centerInteraction.collectIsPressedAsState()
    val centerScale by animateFloatAsState(
        targetValue = if (centerPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "center_press_scale"
    )

    var lastAngleDeg by remember { mutableFloatStateOf(Float.NaN) }
    var accumulatedDeg by remember { mutableFloatStateOf(0f) }
    var activeAngleIndicator by remember { mutableFloatStateOf(Float.NaN) }

    Box(
        modifier = modifier
            .size(diameter)
            .shadow(elevation = 10.dp, shape = CircleShape, clip = false)
            .clip(CircleShape)
            .background(palette.wheelSurface)
            .border(width = 1.5.dp, color = palette.wheelRim, shape = CircleShape)
            .testTag("click_wheel_ring")
            .pointerInput(onWheelStep) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val innerRadius = size.width * 0.19f
                val detentDegrees = 18f

                detectDragGestures(
                    onDragStart = { startOffset ->
                        val dist = hypot(startOffset.x - center.x, startOffset.y - center.y)
                        if (dist >= innerRadius) {
                            lastAngleDeg = angleDegrees(center, startOffset)
                            activeAngleIndicator = lastAngleDeg
                            accumulatedDeg = 0f
                        } else {
                            lastAngleDeg = Float.NaN
                        }
                    },
                    onDragEnd = {
                        lastAngleDeg = Float.NaN
                        activeAngleIndicator = Float.NaN
                        accumulatedDeg = 0f
                    },
                    onDragCancel = {
                        lastAngleDeg = Float.NaN
                        activeAngleIndicator = Float.NaN
                        accumulatedDeg = 0f
                    },
                    onDrag = { change, _ ->
                        val pos = change.position
                        val dist = hypot(pos.x - center.x, pos.y - center.y)
                        if (dist < innerRadius * 0.8f) return@detectDragGestures

                        val currentAngle = angleDegrees(center, pos)
                        activeAngleIndicator = currentAngle
                        if (!lastAngleDeg.isNaN()) {
                            val delta = normalizeAngleDelta(currentAngle - lastAngleDeg)
                            accumulatedDeg += delta
                            while (accumulatedDeg >= detentDegrees) {
                                accumulatedDeg -= detentDegrees
                                onWheelStep(1)
                            }
                            while (accumulatedDeg <= -detentDegrees) {
                                accumulatedDeg += detentDegrees
                                onWheelStep(-1)
                            }
                        }
                        lastAngleDeg = currentAngle
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Subtle tactile ring shading & subtle rotary indicator highlight
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.wheelSurface,
                        palette.wheelSurface.copy(alpha = 0.94f),
                        palette.wheelRim.copy(alpha = 0.25f)
                    ),
                    center = center,
                    radius = radius
                )
            )
            // Micro engraved inner groove around center button
            drawCircle(
                color = palette.wheelRim.copy(alpha = 0.55f),
                radius = radius * 0.40f,
                style = Stroke(width = 1.5.dp.toPx())
            )
            if (!activeAngleIndicator.isNaN()) {
                drawArc(
                    color = palette.accent.copy(alpha = 0.45f),
                    startAngle = activeAngleIndicator - 18f,
                    sweepAngle = 36f,
                    useCenter = false,
                    style = Stroke(width = 3.dp.toPx())
                )
            }
        }

        // Top: MENU
        val menuCd = stringResource(R.string.cd_menu_button)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 4.dp)
                .size(width = buttonZoneSize * 1.45f, height = buttonZoneSize)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    role = Role.Button,
                    onClick = onMenuClick
                )
                .semantics { contentDescription = menuCd }
                .testTag("wheel_menu_button"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.wheel_menu),
                color = palette.wheelGlyph,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = labelSize,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
            )
        }

        // Left: Previous
        val prevCd = stringResource(R.string.cd_previous_track)
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 4.dp)
                .size(buttonZoneSize)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    role = Role.Button,
                    onClick = onPrevClick
                )
                .semantics { contentDescription = prevCd }
                .testTag("wheel_prev_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.FastRewind,
                contentDescription = null,
                tint = palette.wheelGlyph,
                modifier = Modifier.size(iconSize)
            )
        }

        // Right: Next
        val nextCd = stringResource(R.string.cd_next_track)
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp)
                .size(buttonZoneSize)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    role = Role.Button,
                    onClick = onNextClick
                )
                .semantics { contentDescription = nextCd }
                .testTag("wheel_next_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.FastForward,
                contentDescription = null,
                tint = palette.wheelGlyph,
                modifier = Modifier.size(iconSize)
            )
        }

        // Bottom: Play / Pause
        val playPauseCd = stringResource(R.string.cd_play_pause)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
                .size(width = buttonZoneSize * 1.45f, height = buttonZoneSize)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    role = Role.Button,
                    onClick = onPlayPauseClick
                )
                .semantics { contentDescription = playPauseCd }
                .testTag("wheel_play_pause_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = palette.wheelGlyph,
                modifier = Modifier.size(iconSize)
            )
        }

        // Center Recessed Select Button
        val centerCd = stringResource(R.string.cd_center_button)
        Box(
            modifier = Modifier
                .size(centerDiameter.coerceAtLeast(52.dp))
                .scale(centerScale)
                .shadow(elevation = 4.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.centerTop, palette.centerBottom)
                    )
                )
                .border(1.dp, palette.wheelRim, CircleShape)
                .clickable(
                    interactionSource = centerInteraction,
                    indication = ripple(bounded = true),
                    role = Role.Button,
                    onClick = onCenterClick
                )
                .semantics { contentDescription = centerCd }
                .testTag("wheel_center_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color.Transparent)
            )
        }
    }
}

private fun angleDegrees(center: Offset, point: Offset): Float {
    return Math.toDegrees(atan2((point.y - center.y).toDouble(), (point.x - center.x).toDouble())).toFloat()
}

private fun normalizeAngleDelta(rawDelta: Float): Float {
    var delta = rawDelta
    while (delta > 180f) delta -= 360f
    while (delta < -180f) delta += 360f
    return delta
}
