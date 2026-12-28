package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.RoundaboutRight
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material.icons.rounded.SouthWest
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.TurnSharpLeft
import androidx.compose.material.icons.rounded.TurnSharpRight
import androidx.compose.material.icons.rounded.TurnSlightLeft
import androidx.compose.material.icons.rounded.TurnSlightRight
import androidx.compose.material.icons.rounded.UTurnLeft
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CockpitUiState
import com.example.model.RouteStep
import com.example.service.TurkeyGeoService
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val GantryGreenTop = Color(0xFF158A42)
private val GantryGreenBottom = Color(0xFF0B5C2B)
private val GantryExitGreenTop = Color(0xFF0F6B33)
private val GantryExitGreenBottom = Color(0xFF084520)
private val AmberBoxTop = Color(0xFFFFCA28)
private val AmberBoxBottom = Color(0xFFF57C00)
private val AmberInnerBorder = Color(0xFFD84315)
private val HighwayShieldBlue = Color(0xFF1D4ED8)
private val SignDarkInk = Color(0xFF0F172A)

private val ROAD_CODE_REGEX = Regex("""\b([ODE]\s*-?\s*\d{1,3})\b""", RegexOption.IGNORE_CASE)

/**
 * Classic 7-inch GPS-style Turkish overhead highway gantry signboard:
 * - Left: Amber/orange maneuver box with crisp bold distance readout below
 * - Center: Emerald-green highway gantry with street/destination name & downward white lane arrows
 * - Right: Dark-green ÇIKIŞ / SONRAKİ sub-panel showing the upcoming turn/exit & arrow
 */
@Composable
fun HighwayGantryBanner(
    state: CockpitUiState,
    isWide: Boolean,
    onOpenMap: () -> Unit,
    onStopNavigation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dest = state.activeDestination ?: return
    val nextUpcomingStep = remember(state.routeSteps, state.roadProgressMeters) {
        findUpcomingStepAfterNextTurn(state.routeSteps, state.roadProgressMeters)
    }
    val distanceText = TurkeyGeoService.formatDistance(state.maneuverDistanceM / 1000.0)
    val rawPrimaryTitle = state.currentRoadName
        .ifBlank { dest.nextStreet }
        .ifBlank { dest.name }
    val primarySignTitle = remember(rawPrimaryTitle) { cleanTurkishRoadLabel(rawPrimaryTitle) }
    val maneuverLabelTr = remember(
        state.currentManeuverType,
        state.currentManeuverModifier,
        state.currentManeuverText,
    ) {
        turkishManeuverBadgeLabel(
            type = state.currentManeuverType,
            modifier = state.currentManeuverModifier,
            fallbackText = state.currentManeuverText,
        )
    }

    val mainIcon = gantryManeuverIcon(
        type = state.currentManeuverType,
        modifier = state.currentManeuverModifier,
        fallbackRight = state.isRightTurnNext,
        text = state.currentManeuverText,
    )

    val activeLane = resolveActiveLane(
        type = state.currentManeuverType,
        modifier = state.currentManeuverModifier,
        fallbackLaneHint = state.nextLaneHint,
    )

    val isExitRamp = nextUpcomingStep?.let { step ->
        step.maneuverType.contains("ramp", ignoreCase = true) ||
            step.maneuverType.contains("fork", ignoreCase = true) ||
            step.maneuverText.contains("çıkış", ignoreCase = true) ||
            step.maneuverText.contains("ayrıl", ignoreCase = true)
    } ?: false
    val isArriveNext = nextUpcomingStep?.maneuverType == "arrive"
    val showExitPanel = nextUpcomingStep != null || dest.name.isNotBlank()

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_nav_card"),
    ) {
        // 1. Left amber maneuver tile + crisp distance pill underneath
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFF8FAFC),
            border = BorderStroke(2.dp, Color.White),
            shadowElevation = 10.dp,
            modifier = Modifier
                .width(if (isWide) 82.dp else 72.dp)
                .clickable(onClick = onOpenMap),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(3.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isWide) 56.dp else 50.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(AmberBoxTop, AmberBoxBottom),
                            ),
                        )
                        .border(2.dp, AmberInnerBorder, RoundedCornerShape(10.dp)),
                ) {
                    Icon(
                        imageVector = mainIcon,
                        contentDescription = state.currentManeuverText,
                        tint = Color.White,
                        modifier = Modifier.size(if (isWide) 36.dp else 32.dp),
                    )
                }
                Text(
                    text = distanceText,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (isWide) 15.sp else 13.sp,
                    color = AmberInnerBorder,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(vertical = 3.dp, horizontal = 2.dp),
                )
            }
        }

        // 2. Center + Right green Turkish highway gantry signboard
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = GantryGreenBottom,
            border = BorderStroke(2.dp, Color.White),
            shadowElevation = 12.dp,
            modifier = Modifier
                .weight(1f)
                .height(IntrinsicSize.Min)
                .clickable(onClick = onOpenMap),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(2.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                // Center primary direction & lane arrows
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .weight(if (showExitPanel) (if (isWide) 1.35f else 1.28f) else 1f)
                        .fillMaxHeight()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(GantryGreenTop, GantryGreenBottom),
                            ),
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White.copy(alpha = 0.20f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = maneuverLabelTr,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (isWide) 10.sp else 9.sp,
                                lineHeight = if (isWide) 12.sp else 11.sp,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Text(
                            text = primarySignTitle,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isWide) 16.sp else 13.sp,
                            lineHeight = if (isWide) 19.sp else 15.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Real forward-pointing Turkish KGM lane guidance arrows with crisp vertical lane dividers
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 5.dp),
                    ) {
                        listOf(-1, 0, 1).forEachIndexed { idx, lane ->
                            if (idx > 0) {
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(if (isWide) 24.dp else 20.dp)
                                        .background(Color.White.copy(alpha = 0.45f)),
                                )
                            }
                            val isActive = lane == activeLane
                            val arrowIcon = laneArrowIconFor(
                                lane = lane,
                                isActive = isActive,
                                maneuverType = state.currentManeuverType,
                                maneuverModifier = state.currentManeuverModifier,
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 3.dp)
                                    .height(if (isWide) 32.dp else 28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(
                                        if (isActive) Color.White.copy(alpha = 0.28f) else Color.Transparent,
                                    )
                                    .then(
                                        if (isActive) {
                                            Modifier.border(
                                                1.dp,
                                                Color.White.copy(alpha = 0.85f),
                                                RoundedCornerShape(7.dp),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ),
                            ) {
                                Icon(
                                    imageVector = arrowIcon,
                                    contentDescription = when (lane) {
                                        -1 -> "Sol şerit"
                                        1 -> "Sağ şerit"
                                        else -> "Orta şerit"
                                    },
                                    tint = if (isActive) Color.White else Color.White.copy(alpha = 0.34f),
                                    modifier = Modifier.size(if (isWide) 24.dp else 20.dp),
                                )
                            }
                        }
                    }
                }

                // Right dark-green ÇIKIŞ / SONRAKİ / VARIŞ sub-panel
                if (showExitPanel) {
                    val rightLabel = when {
                        nextUpcomingStep == null || isArriveNext -> "VARIŞ"
                        isExitRamp -> "ÇIKIŞ"
                        else -> "SONRAKİ"
                    }
                    val rightTitle = remember(nextUpcomingStep, dest.name) {
                        cleanTurkishRoadLabel(
                            nextUpcomingStep?.roadName
                                ?.ifBlank { nextUpcomingStep.maneuverText }
                                ?: dest.name
                        )
                    }
                    val rightIcon = if (nextUpcomingStep != null) {
                        exitArrowIcon(nextUpcomingStep)
                    } else {
                        Icons.Rounded.Flag
                    }
                    val rightDesc = nextUpcomingStep?.maneuverText ?: "Varış noktası"

                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.85f)),
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .weight(0.72f)
                            .fillMaxHeight()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(GantryExitGreenTop, GantryExitGreenBottom),
                                ),
                            )
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .border(1.dp, Color.White.copy(alpha = 0.88f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = rightLabel,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isWide) 10.sp else 9.sp,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        Text(
                            text = rightTitle,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isWide) 13.sp else 11.sp,
                            lineHeight = if (isWide) 15.sp else 13.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Icon(
                            imageVector = rightIcon,
                            contentDescription = rightDesc,
                            tint = Color.White.copy(alpha = 0.95f),
                            modifier = Modifier.size(if (isWide) 24.dp else 21.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Classic crisp rectangular Turkish "HIZ SINIRI" sign matching the reference 7-inch GPS look.
 */
@Composable
fun TurkishSpeedLimitBox(
    limit: Int,
    isOverspeed: Boolean,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (isOverspeed) Color(0xFFFEE2E2) else Color.White
    val borderColor = if (isOverspeed) Color(0xFFDC2626) else Color(0xFF1E293B)
    val inkColor = if (isOverspeed) Color(0xFFB91C1C) else SignDarkInk

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(2.dp, borderColor),
        shadowElevation = 10.dp,
        modifier = modifier.testTag("turkish_speed_limit_box"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(3.dp)
                .border(1.dp, borderColor.copy(alpha = 0.72f), RoundedCornerShape(7.dp))
                .padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            Text(
                text = "HIZ",
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 9.sp,
                lineHeight = 9.sp,
                color = inkColor,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = "SINIRI",
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 9.sp,
                lineHeight = 10.sp,
                color = inkColor,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = limit.toString(),
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Black,
                fontSize = 26.sp,
                lineHeight = 27.sp,
                color = inkColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Bottom-center road name plaque with optional Turkish highway shield (D400, E80, O-4, etc.).
 */
@Composable
fun CurrentRoadBadge(
    roadName: String,
    modifier: Modifier = Modifier,
) {
    if (roadName.isBlank()) return
    val isDark = CockpitTheme.palette.isDark
    val roadCodeMatch = remember(roadName) { ROAD_CODE_REGEX.find(roadName)?.groupValues?.getOrNull(1) }
    val shieldCode = roadCodeMatch?.uppercase(Locale.US)?.replace(" ", "")
    val displayTitle = remember(roadName, roadCodeMatch) {
        if (roadCodeMatch != null && roadName.length > roadCodeMatch.length + 3) {
            roadName.replace(roadCodeMatch, "").replace(" - ", " ").trim(' ', '-', ',', '/')
        } else {
            roadName
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) Color(0xF0F1F5F9) else Color.White,
        border = BorderStroke(1.5.dp, Color(0xFF475569)),
        shadowElevation = 8.dp,
        modifier = modifier.testTag("current_road_badge"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .widthIn(max = 260.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = displayTitle.ifBlank { roadName },
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = SignDarkInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!shieldCode.isNullOrBlank()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(HighwayShieldBlue)
                        .border(1.dp, Color.White, RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = shieldCode,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * Stacked Turkish trip telemetry box with checkered finish strip accent:
 * - Mesafe (e.g. 7.0 km)
 * - Kalan Süre (e.g. 0:09)
 * - Varış Saati (e.g. 10:59)
 */
@Composable
fun TripTelemetryPanel(
    remainingDistanceKm: Float,
    etaMinutes: Int,
    modifier: Modifier = Modifier,
) {
    val arrivalTimeText = remember(etaMinutes) {
        val targetMillis = System.currentTimeMillis() + (etaMinutes.coerceAtLeast(0) * 60_000L)
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(targetMillis))
    }
    val remainingTimeText = remember(etaMinutes) {
        val hrs = (etaMinutes.coerceAtLeast(0)) / 60
        val mins = (etaMinutes.coerceAtLeast(0)) % 60
        String.format(Locale.US, "%d:%02d", hrs, mins)
    }
    val distanceText = remember(remainingDistanceKm) {
        String.format(Locale.US, "%.1f km", remainingDistanceKm.coerceAtLeast(0f))
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xF5F8FAFC),
        border = BorderStroke(1.6.dp, Color(0xFF334155)),
        shadowElevation = 10.dp,
        modifier = modifier
            .width(IntrinsicSize.Max)
            .widthIn(min = 106.dp)
            .testTag("trip_telemetry_panel"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TelemetryRow(
                label = "Mesafe",
                value = distanceText,
                showCheckered = false,
            )
            HorizontalDivider(thickness = 1.dp, color = Color(0xFF94A3B8))
            TelemetryRow(
                label = "Kalan Süre",
                value = remainingTimeText,
                showCheckered = true,
            )
            HorizontalDivider(thickness = 1.dp, color = Color(0xFF94A3B8))
            TelemetryRow(
                label = "Varış Saati",
                value = arrivalTimeText,
                showCheckered = true,
            )
        }
    }
}

@Composable
private fun TelemetryRow(
    label: String,
    value: String,
    showCheckered: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                lineHeight = 11.sp,
                color = Color(0xFF334155),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = value,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                lineHeight = 17.sp,
                color = SignDarkInk,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (showCheckered) {
            CheckeredStrip(
                modifier = Modifier
                    .width(9.dp)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun CheckeredStrip(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cols = 2
        val cellW = size.width / cols
        val rows = (size.height / cellW).toInt().coerceAtLeast(3)
        val cellH = size.height / rows
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val isBlack = (r + c) % 2 == 0
                drawRect(
                    color = if (isBlack) Color(0xFF0F172A) else Color.White,
                    topLeft = Offset(c * cellW, r * cellH),
                    size = Size(cellW, cellH),
                )
            }
        }
    }
}

/**
 * Returns the maneuver step AFTER the currently displayed turn (curIdx + 2),
 * so the right-hand ÇIKIŞ/SONRAKİ panel never duplicates the left amber turn tile.
 */
private fun findUpcomingStepAfterNextTurn(
    steps: List<RouteStep>,
    progressMeters: Float,
): RouteStep? {
    if (steps.size < 3) return null
    val curIdx = steps.indexOfFirst { progressMeters >= it.startOffsetMeters && progressMeters <= it.endOffsetMeters }
        .takeIf { it >= 0 } ?: if (progressMeters > steps.last().endOffsetMeters) steps.lastIndex else 0
    return steps.getOrNull(curIdx + 2)
}

private fun resolveActiveLane(
    type: String,
    modifier: String,
    fallbackLaneHint: Int,
): Int = when {
    type == "arrive" -> 0
    modifier.contains("uturn") -> -1
    modifier.contains("left") -> -1
    modifier.contains("right") -> 1
    type == "roundabout" || type == "rotary" -> 1
    modifier.contains("straight") -> 0
    else -> fallbackLaneHint.coerceIn(-1, 1)
}

private fun laneArrowIconFor(
    lane: Int,
    isActive: Boolean,
    maneuverType: String,
    maneuverModifier: String,
): ImageVector {
    if (isActive) {
        return when {
            maneuverType == "arrive" -> Icons.Rounded.Flag
            maneuverType == "roundabout" || maneuverType == "rotary" -> Icons.Rounded.RoundaboutRight
            maneuverModifier.contains("uturn") -> Icons.Rounded.UTurnLeft
            maneuverModifier.contains("sharp right") -> Icons.Rounded.TurnSharpRight
            maneuverModifier.contains("sharp left") -> Icons.Rounded.TurnSharpLeft
            maneuverModifier.contains("slight right") -> Icons.Rounded.TurnSlightRight
            maneuverModifier.contains("slight left") -> Icons.Rounded.TurnSlightLeft
            maneuverModifier.contains("right") -> Icons.Rounded.TurnRight
            maneuverModifier.contains("left") -> Icons.Rounded.TurnLeft
            else -> Icons.Rounded.ArrowUpward
        }
    }
    return when (lane) {
        -1 -> Icons.Rounded.TurnLeft
        1 -> Icons.Rounded.TurnRight
        else -> Icons.Rounded.ArrowUpward
    }
}

private fun turkishManeuverBadgeLabel(
    type: String,
    modifier: String,
    fallbackText: String,
): String = when {
    type == "arrive" -> "HEDEFE ULAŞTINIZ"
    type == "roundabout" || type == "rotary" -> "DÖNEL KAVŞAK"
    modifier.contains("uturn") -> "U DÖNÜŞÜ YAPIN"
    modifier.contains("sharp right") -> "KESKİN SAĞA DÖN"
    modifier.contains("sharp left") -> "KESKİN SOLA DÖN"
    modifier.contains("slight right") -> "HAFİF SAĞA YÖNEL"
    modifier.contains("slight left") -> "HAFİF SOLA YÖNEL"
    modifier.contains("right") -> "SAĞA DÖN"
    modifier.contains("left") -> "SOLA DÖN"
    type == "ramp" || type == "fork" -> "ÇIKIŞTAN AYRIL"
    fallbackText.isNotBlank() -> fallbackText.uppercase(Locale.forLanguageTag("tr"))
    else -> "DÜZ DEVAM ET"
}

private fun cleanTurkishRoadLabel(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return "Ana Yol"
    return trimmed
        .replace(Regex("\\bHighway\\b", RegexOption.IGNORE_CASE), "Otoyolu")
        .replace(Regex("\\bExpressway\\b", RegexOption.IGNORE_CASE), "Otoyolu")
        .replace(Regex("\\bAvenue\\b", RegexOption.IGNORE_CASE), "Bulvarı")
        .replace(Regex("\\bStreet\\b", RegexOption.IGNORE_CASE), "Caddesi")
        .replace(Regex("\\bRoad\\b", RegexOption.IGNORE_CASE), "Yolu")
        .replace(Regex("\\bBridge\\b", RegexOption.IGNORE_CASE), "Köprüsü")
        .replace(Regex("\\bExit\\b", RegexOption.IGNORE_CASE), "Çıkışı")
        .replace(Regex("\\bMain Road\\b", RegexOption.IGNORE_CASE), "Ana Yol")
}

private fun gantryManeuverIcon(
    type: String,
    modifier: String,
    fallbackRight: Boolean,
    text: String,
): ImageVector = when {
    type == "arrive" -> Icons.Rounded.Flag
    type == "roundabout" || type == "rotary" -> Icons.Rounded.RoundaboutRight
    modifier.contains("uturn") -> Icons.Rounded.UTurnLeft
    modifier.contains("sharp right") -> Icons.Rounded.TurnSharpRight
    modifier.contains("sharp left") -> Icons.Rounded.TurnSharpLeft
    modifier.contains("slight right") -> Icons.Rounded.TurnSlightRight
    modifier.contains("slight left") -> Icons.Rounded.TurnSlightLeft
    modifier.contains("right") -> Icons.Rounded.TurnRight
    modifier.contains("left") -> Icons.Rounded.TurnLeft
    modifier.contains("straight") -> Icons.Rounded.ArrowUpward
    text.contains("Düz", ignoreCase = true) || text.contains("ilerle", ignoreCase = true) -> Icons.Rounded.ArrowUpward
    fallbackRight -> Icons.Rounded.TurnRight
    else -> Icons.Rounded.TurnLeft
}

private fun exitArrowIcon(step: RouteStep): ImageVector = when {
    step.maneuverType == "arrive" -> Icons.Rounded.Flag
    step.maneuverType == "roundabout" || step.maneuverType == "rotary" -> Icons.Rounded.RoundaboutRight
    step.maneuverModifier.contains("uturn") -> Icons.Rounded.UTurnLeft
    step.maneuverModifier.contains("sharp right") -> Icons.Rounded.TurnSharpRight
    step.maneuverModifier.contains("sharp left") -> Icons.Rounded.TurnSharpLeft
    step.maneuverModifier.contains("slight right") -> Icons.Rounded.TurnSlightRight
    step.maneuverModifier.contains("slight left") -> Icons.Rounded.TurnSlightLeft
    step.maneuverModifier.contains("right") -> Icons.Rounded.TurnRight
    step.maneuverModifier.contains("left") -> Icons.Rounded.TurnLeft
    else -> Icons.Rounded.ArrowUpward
}
