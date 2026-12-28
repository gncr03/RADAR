package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AlertLevel
import com.example.model.CockpitUiState
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D sculpted arc speedometer gauge with metallic bezel, glowing arc sweep,
 * tick marks, and animated overspeed alert response.
 */
@Composable
fun Speedometer3DGauge(
    speed: Int,
    speedLimit: Int,
    unitLabel: String,
    alertLevel: AlertLevel,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 152.dp,
) {
    val palette = CockpitTheme.palette
    val maxScale = 180f
    val animatedProgress by animateFloatAsState(
        targetValue = (speed / maxScale).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 220f),
        label = "speed_arc",
    )
    val limitRatio = (speedLimit / maxScale).coerceIn(0f, 1f)

    val arcColor by animateColorAsState(
        targetValue = when (alertLevel) {
            AlertLevel.OVERSPEED -> palette.alertAccent
            AlertLevel.APPROACHING_RADAR -> palette.cautionAccent
            AlertLevel.NORMAL -> palette.navRibbon
        },
        animationSpec = tween(250),
        label = "speed_color",
    )

    val infinite = rememberInfiniteTransition(label = "overspeed_pulse")
    val pulse by infinite.animateFloat(
        initialValue = 1f,
        targetValue = if (alertLevel == AlertLevel.OVERSPEED) 1.05f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "gauge_scale",
    )

    val surfaceColor = palette.glassSurface
    val trackColor = if (palette.isDark) Color(0xFF17243A) else Color(0xFFCBD8E8)
    val tickColor = if (palette.isDark) Color(0x55E2EEFF) else Color(0x550F172A)
    val arcBrush = when (alertLevel) {
        AlertLevel.OVERSPEED -> Brush.linearGradient(
            colors = listOf(Color(0xFFFF6B7A), palette.alertAccent, Color(0xFFDC2626)),
        )
        AlertLevel.APPROACHING_RADAR -> Brush.linearGradient(
            colors = listOf(Color(0xFFFDE68A), palette.cautionAccent, Color(0xFFEA580C)),
        )
        AlertLevel.NORMAL -> Brush.linearGradient(
            colors = listOf(
                if (palette.isDark) Color(0xFF67F2FF) else Color(0xFF38BDF8),
                palette.navRibbon,
                if (palette.isDark) Color(0xFF6366F1) else Color(0xFF0284C7),
            ),
        )
    }
    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            arcColor.copy(alpha = if (alertLevel == AlertLevel.OVERSPEED) 0.95f else 0.72f),
            arcColor.copy(alpha = if (alertLevel == AlertLevel.OVERSPEED) 0.65f else 0.22f),
            if (palette.isDark) Color(0x66475569) else Color(0x6694A3B8),
        ),
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sizeDp)
            .graphicsLayer {
                scaleX = pulse
                scaleY = pulse
                shadowElevation = if (palette.isDark) 24f else 16f
                shape = CircleShape
                clip = false
            }
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (palette.isDark) Color(0xF00D1728) else surfaceColor,
                        if (palette.isDark) Color(0xF5060A13) else Color(0xF5EBF1F8),
                    ),
                ),
                shape = CircleShape,
            )
            .border(
                width = if (alertLevel == AlertLevel.OVERSPEED) 2.5.dp else 1.6.dp,
                brush = rimBrush,
                shape = CircleShape,
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(9.dp)) {
            val startAngle = 140f
            val totalSweep = 260f
            val strokeW = size.minDimension * 0.088f
            val arcSize = Size(size.width - strokeW, size.height - strokeW)
            val topLeft = Offset(strokeW / 2f, strokeW / 2f)
            val cx = size.width / 2f
            val cy = size.height / 2f

            // Subtle outer ambient glow pool behind gauge face
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        arcColor.copy(alpha = if (alertLevel == AlertLevel.OVERSPEED) 0.22f else 0.12f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = size.minDimension * 0.56f,
                ),
                radius = size.minDimension * 0.56f,
                center = Offset(cx, cy),
            )

            // Wide soft bloom behind active sweep arc
            if (animatedProgress > 0.01f) {
                drawArc(
                    color = arcColor.copy(alpha = 0.26f),
                    startAngle = startAngle,
                    sweepAngle = totalSweep * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW * 2.15f, cap = StrokeCap.Round),
                )
            }
            // Recessed dial track
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            // Primary luminous multi-stop gradient sweep arc
            if (animatedProgress > 0.01f) {
                drawArc(
                    brush = arcBrush,
                    startAngle = startAngle,
                    sweepAngle = totalSweep * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round),
                )
            }

            // Crisp radial dial ticks
            val rOuter = size.minDimension / 2f - strokeW * 1.35f
            for (i in 0..18) {
                val frac = i / 18f
                val angleDeg = startAngle + totalSweep * frac
                val rad = angleDeg * (PI / 180.0)
                val isMajor = i % 3 == 0
                val inner = rOuter - (if (isMajor) 9.5f else 4.5f)
                drawLine(
                    color = if (frac <= animatedProgress) arcColor else tickColor,
                    start = Offset(
                        cx + (inner * cos(rad)).toFloat(),
                        cy + (inner * sin(rad)).toFloat(),
                    ),
                    end = Offset(
                        cx + (rOuter * cos(rad)).toFloat(),
                        cy + (rOuter * sin(rad)).toFloat(),
                    ),
                    strokeWidth = if (isMajor) 2.8f else 1.4f,
                    cap = StrokeCap.Round,
                )
            }

            // Top glass specular sheen crescent
            drawArc(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = if (palette.isDark) 0.18f else 0.35f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.42f,
                ),
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(strokeW * 0.55f, strokeW * 0.45f),
                size = Size(size.width - strokeW * 1.1f, size.height - strokeW * 1.1f),
                style = Stroke(width = 3.2f, cap = StrokeCap.Round),
            )

            // Glowing speed limit marker pin on the arc
            val limAngle = (startAngle + totalSweep * limitRatio) * (PI / 180.0)
            val limR = size.minDimension / 2f - strokeW * 0.5f
            val markerOffset = Offset(
                cx + (limR * cos(limAngle)).toFloat(),
                cy + (limR * sin(limAngle)).toFloat(),
            )
            drawCircle(color = palette.alertAccent.copy(alpha = 0.42f), radius = strokeW * 1.02f, center = markerOffset)
            drawCircle(color = Color.White, radius = strokeW * 0.58f, center = markerOffset)
            drawCircle(color = palette.alertAccent, radius = strokeW * 0.38f, center = markerOffset)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = speed.toString(),
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (sizeDp.value * 0.30f).sp,
                lineHeight = (sizeDp.value * 0.30f).sp,
                color = if (alertLevel == AlertLevel.OVERSPEED) palette.alertAccent
                else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = unitLabel,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Large 3D elevated Turkish circular RED speed limit sign.
 * Flashes unmistakably (red-ring & crimson background strobe + bold pulse) when overspeeding.
 */
@Composable
fun SpeedLimitSign3D(
    limit: Int,
    isOverspeed: Boolean,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 90.dp,
) {
    val palette = CockpitTheme.palette
    val infinite = rememberInfiniteTransition(label = "limit_sign_flash")
    val flashPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = if (isOverspeed) 1f else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(290, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sign_flash_phase",
    )
    val isFlashHot = isOverspeed && flashPhase >= 0.5f
    val signScale = if (isOverspeed) 1f + flashPhase * 0.14f else 1f

    val innerBg = if (isFlashHot) {
        Brush.verticalGradient(colors = listOf(Color(0xFFDC2626), Color(0xFFB91C1C)))
    } else {
        Brush.verticalGradient(colors = listOf(Color.White, Color(0xFFEAEFF7)))
    }
    val outerRing = if (isFlashHot) {
        Brush.verticalGradient(colors = listOf(Color(0xFFFFF1F2), Color(0xFFFF4D5A), Color(0xFFDC2626)))
    } else {
        Brush.verticalGradient(colors = listOf(Color(0xFFFF3B49), Color(0xFFDC2626), Color(0xFF991B1B)))
    }
    val numberColor = if (isFlashHot) Color.White else Color(0xFF0A0F18)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.testTag("speed_limit_circle_sign"),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(sizeDp)
                .scale(signScale)
                .shadow(
                    elevation = if (isOverspeed) 26.dp else 14.dp,
                    shape = CircleShape,
                    ambientColor = palette.alertAccent,
                    spotColor = palette.alertAccent,
                )
                .border(
                    width = if (isOverspeed) 3.dp else 1.8.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isFlashHot) 1f else 0.78f),
                            if (isOverspeed) Color(0xFFFF1E2D) else Color(0xFF94A3B8),
                        ),
                    ),
                    shape = CircleShape,
                )
                .padding(1.5.dp)
                .clip(CircleShape)
                .background(brush = outerRing)
                .padding((sizeDp.value * 0.12f).dp)
                .clip(CircleShape)
                .background(brush = innerBg),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.72f)
                    .height(sizeDp * 0.22f)
                    .padding(top = 3.dp)
                    .clip(CircleShape)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isFlashHot) 0.40f else 0.75f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Text(
                text = limit.toString(),
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Black,
                fontSize = (sizeDp.value * 0.37f).sp,
                color = numberColor,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = if (isOverspeed) "HIZ AŞIMI!" else "HIZ SINIRI",
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = if (isOverspeed) 11.sp else 10.sp,
            color = when {
                isFlashHot -> Color.White
                isOverspeed -> palette.alertAccent
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Sygic-style advance preview badge showing the UPCOMING road's speed limit
 * and remaining distance before the limit changes.
 */
@Composable
fun NextSpeedLimitBadge(
    nextLimit: Int,
    distanceMeters: Int,
    isLowerThanCurrent: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val accent = if (isLowerThanCurrent) palette.cautionAccent else palette.safeAccent
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.glassSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = if (isLowerThanCurrent) 1.8.dp else 1.3.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    accent.copy(alpha = 0.95f),
                    accent.copy(alpha = 0.35f),
                ),
            ),
        ),
        shadowElevation = 12.dp,
        modifier = modifier.testTag("next_speed_limit_badge"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "SONRAKİ",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${distanceMeters} m",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (isLowerThanCurrent) palette.alertAccent else palette.safeAccent)
                    .padding(5.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            ) {
                Text(
                    text = nextLimit.toString(),
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = Color(0xFF0A0F18),
                )
            }
        }
    }
}

/**
 * Sygic-style 3-lane guidance strip anchored beneath the turn banner.
 */
@Composable
fun LaneGuidanceStrip(
    laneHint: Int, // -1 left, 0 straight, 1 right
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    Surface(
        shape = RoundedCornerShape(15.dp),
        color = palette.glassSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    palette.navRibbon.copy(alpha = 0.55f),
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                ),
            ),
        ),
        shadowElevation = 10.dp,
        modifier = modifier,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            listOf(-1, 0, 1).forEach { lane ->
                val isActive = lane == laneHint
                val icon = when (lane) {
                    -1 -> Icons.Rounded.TurnLeft
                    1 -> Icons.Rounded.TurnRight
                    else -> Icons.Rounded.ArrowUpward
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (isActive) palette.navRibbon.copy(alpha = 0.24f)
                            else Color.Transparent,
                        )
                        .then(
                            if (isActive) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = palette.navRibbon.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(9.dp),
                                )
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isActive) palette.navRibbon
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Floating top alert banner for approaching radar cameras and overspeed warnings.
 */
@Composable
fun RadarAlertBanner(
    state: CockpitUiState,
    onReportRadar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val visible = state.alertLevel != AlertLevel.NORMAL &&
        state.alertBannerMessage != null &&
        !state.isBigRadarOverlayVisible

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        val isUrgent = state.alertLevel == AlertLevel.OVERSPEED
        val accent = if (isUrgent) palette.alertAccent else palette.cautionAccent
        val container = if (isUrgent) palette.alertContainer else palette.cautionContainer
        val distProgress = state.nearestRadar?.let {
            (1f - (it.distanceMeters.toFloat() / state.settings.radarAlertDistanceM.toFloat())).coerceIn(0.05f, 1f)
        } ?: 1f

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = container.copy(alpha = 0.96f),
            border = BorderStroke(2.dp, accent),
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("radar_alert_banner"),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(accent),
                    ) {
                        Icon(
                            imageVector = if (isUrgent) Icons.Rounded.Warning else Icons.Rounded.CameraAlt,
                            contentDescription = "Radar uyarısı",
                            tint = if (isUrgent) Color.White else Color(0xFF1F1200),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isUrgent) "HIZ SINIRI AŞILDI!" else "RADAR YAKLAŞIYOR",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                        )
                        Text(
                            text = state.alertBannerMessage.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!isUrgent && !state.activeRadarPenaltyHint.isNullOrBlank()) {
                            Text(
                                text = state.activeRadarPenaltyHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                maxLines = 1,
                            )
                        }
                    }
                    if (!isUrgent && state.nearestRadar != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${state.nearestRadar.distanceMeters}",
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp,
                                color = accent,
                            )
                            Text(
                                text = "metre",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = palette.alertAccent,
                            modifier = Modifier
                                .size(48.dp)
                                .clickable(onClick = onReportRadar),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = "Hız uyarısı",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
                if (!isUrgent) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { distProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = accent,
                        trackColor = accent.copy(alpha = 0.2f),
                    )
                }
            }
        }
    }
}

/**
 * Glowing ambient crimson edge vignette pulsing around the viewport when speeding.
 */
@Composable
fun OverspeedEdgeGlow(
    isOverspeed: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val infinite = rememberInfiniteTransition(label = "edge_glow")
    val glowAlpha by infinite.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.52f,
        animationSpec = infiniteRepeatable(
            animation = tween(480, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_alpha",
    )
    if (!isOverspeed) return
    val crimson = palette.alertAccent
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(crimson.copy(alpha = glowAlpha), Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, crimson.copy(alpha = glowAlpha)),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .width(42.dp)
                .fillMaxSize()
                .align(Alignment.CenterStart)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(crimson.copy(alpha = glowAlpha * 0.9f), Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .width(42.dp)
                .fillMaxSize()
                .align(Alignment.CenterEnd)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, crimson.copy(alpha = glowAlpha * 0.9f)),
                    ),
                ),
        )
    }
}

/**
 * Large, high-visibility automotive warning card shown prominently across
 * the screen when approaching a Radar/EDS camera or exceeding the speed limit.
 */
@Composable
fun BigRadarEdsOverlay(
    state: CockpitUiState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val visible = state.isBigRadarOverlayVisible && state.alertLevel != AlertLevel.NORMAL

    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(initialScale = 0.88f) + fadeIn(),
        exit = scaleOut(targetScale = 0.92f) + fadeOut(),
        modifier = modifier,
    ) {
        val isOverspeed = state.alertLevel == AlertLevel.OVERSPEED
        val isUrgent = isOverspeed || state.isUrgentRadarAlert
        val accent = if (isUrgent) palette.alertAccent else palette.cautionAccent
        val bgStart = if (isUrgent) Color(0xF5420B12) else Color(0xF53B2404)
        val bgEnd = if (isUrgent) Color(0xF51A070B) else Color(0xF5191003)

        val infinite = rememberInfiniteTransition(label = "big_radar_pulse")
        val borderAlpha by infinite.animateFloat(
            initialValue = 0.6f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (isUrgent) 320 else 560, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "big_radar_border",
        )
        val badgeScale by infinite.animateFloat(
            initialValue = 1f,
            targetValue = if (isUrgent) 1.09f else 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (isUrgent) 320 else 560, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "big_radar_badge_scale",
        )

        val nearest = state.nearestRadar
        val distProgress = nearest?.let {
            (1f - (it.distanceMeters.toFloat() / state.settings.radarAlertDistanceM.toFloat().coerceAtLeast(100f)))
                .coerceIn(0.06f, 1f)
        } ?: 1f
        val limitToShow = if (isOverspeed) {
            state.displaySpeedLimit
        } else {
            ((state.activeRadarLimitKmh ?: state.speedLimitKmh) * state.settings.speedUnit.factorFromKmh)
                .toInt()
                .coerceAtLeast(10)
        }
        val titleText = if (isOverspeed) {
            "HIZ SINIRINI AŞTINIZ!"
        } else {
            state.activeRadarAlertTitle ?: "EDS / RADAR"
        }
        val subtitleText = if (isOverspeed) {
            "Ceza riski · Limit $limitToShow ${state.settings.speedUnit.label} · Lütfen yavaşlayın"
        } else {
            val base = nearest?.radar?.title?.ifBlank { "Hız kontrol noktası yaklaşıyor" }
                ?: "Hız kontrol noktası yaklaşıyor"
            val hint = state.activeRadarPenaltyHint?.takeIf { it.isNotBlank() }
            if (hint != null) "$base · $hint" else base
        }

        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            val isWide = maxWidth >= 560.dp

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color.Transparent,
                contentColor = Color.White,
                border = BorderStroke(3.dp, accent.copy(alpha = borderAlpha)),
                shadowElevation = 24.dp,
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxWidth()
                    .background(
                        brush = Brush.linearGradient(colors = listOf(bgStart, bgEnd)),
                        shape = RoundedCornerShape(28.dp),
                    )
                    .testTag("big_radar_eds_overlay"),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (isWide) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 22.dp, end = 60.dp, top = 20.dp, bottom = 20.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(80.dp)
                                    .scale(badgeScale)
                                    .clip(CircleShape)
                                    .background(accent),
                            ) {
                                Icon(
                                    imageVector = if (isOverspeed) Icons.Rounded.Warning else Icons.Rounded.CameraAlt,
                                    contentDescription = titleText,
                                    tint = if (isUrgent) Color.White else Color(0xFF1F1200),
                                    modifier = Modifier.size(44.dp),
                                )
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = titleText,
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 30.sp,
                                    lineHeight = 34.sp,
                                    color = if (isUrgent) Color(0xFFFFD8DC) else Color(0xFFFFEAB5),
                                    maxLines = 1,
                                )
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White.copy(alpha = 0.9f),
                                    maxLines = 1,
                                )
                                if (!isOverspeed) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    LinearProgressIndicator(
                                        progress = { distProgress },
                                        color = accent,
                                        trackColor = Color.White.copy(alpha = 0.2f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                            .clip(CircleShape),
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (isOverspeed) "${state.displaySpeed}" else "${nearest?.distanceMeters ?: 0}",
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 44.sp,
                                    lineHeight = 44.sp,
                                    color = Color.White,
                                )
                                Text(
                                    text = if (isOverspeed) state.settings.speedUnit.label else "metre",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = accent,
                                )
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(CircleShape)
                                    .background(palette.alertAccent)
                                    .padding(8.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                            ) {
                                Text(
                                    text = limitToShow.toString(),
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 28.sp,
                                    color = Color(0xFF0A0F18),
                                )
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 22.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(72.dp)
                                    .scale(badgeScale)
                                    .clip(CircleShape)
                                    .background(accent),
                            ) {
                                Icon(
                                    imageVector = if (isOverspeed) Icons.Rounded.Warning else Icons.Rounded.CameraAlt,
                                    contentDescription = titleText,
                                    tint = if (isUrgent) Color.White else Color(0xFF1F1200),
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                            Text(
                                text = titleText,
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 26.sp,
                                color = if (isUrgent) Color(0xFFFFD8DC) else Color(0xFFFFEAB5),
                            )
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White.copy(alpha = 0.9f),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(22.dp),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = if (isOverspeed) "${state.displaySpeed}" else "${nearest?.distanceMeters ?: 0} m",
                                        fontFamily = SpaceGroteskFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 40.sp,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = if (isOverspeed) "ANLIK HIZ" else "MESAFE",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(74.dp)
                                        .clip(CircleShape)
                                        .background(palette.alertAccent)
                                        .padding(8.dp)
                                        .clip(CircleShape)
                                        .background(Color.White),
                                ) {
                                    Text(
                                        text = limitToShow.toString(),
                                        fontFamily = SpaceGroteskFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 28.sp,
                                        color = Color(0xFF0A0F18),
                                    )
                                }
                            }
                            if (!isOverspeed) {
                                LinearProgressIndicator(
                                    progress = { distProgress },
                                    color = accent,
                                    trackColor = Color.White.copy(alpha = 0.2f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(CircleShape),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(48.dp)
                            .testTag("dismiss_big_radar_overlay"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Büyük uyarıyı küçült",
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }
        }
    }
}

