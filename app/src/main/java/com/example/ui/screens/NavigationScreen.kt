package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Signpost
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CockpitFixtures
import com.example.model.CockpitUiState
import com.example.model.GeocodedPlace
import com.example.model.NavigationDestination
import com.example.service.TurkeyGeoService
import com.example.ui.components.TurkeyMapView
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import java.util.Locale

@Composable
fun NavigationScreen(
    state: CockpitUiState,
    onSearchQueryChanged: (String) -> Unit,
    onSearchAndRouteNearest: (String) -> Unit,
    onQuickPoiSearch: (String, String) -> Unit,
    onSelectGeocodedPlace: (GeocodedPlace) -> Unit,
    onClearSearchResults: () -> Unit,
    onSelectDestination: (NavigationDestination) -> Unit,
    onStopNavigation: () -> Unit,
    onFocusTurkey: () -> Unit,
    onRecenterVehicle: () -> Unit,
    onGoToCockpit3D: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val palette = CockpitTheme.palette

    fun submitSearch() {
        val q = state.searchQuery.trim()
        if (q.isNotBlank()) {
            focusManager.clearFocus()
            onSearchAndRouteNearest(q)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Live Interactive Turkey OpenStreetMap View
        TurkeyMapView(
            state = state,
            isSygic3DMode = false,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Top Google-Style Autocomplete Search Bar + Quick POI Chips + Live Suggestions Dropdown
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = palette.glassSurface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.2.dp, palette.navRibbon.copy(alpha = 0.55f)),
                shadowElevation = 12.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                ) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChanged,
                        placeholder = {
                            Text(
                                text = "Adres, cadde, ilçe veya mekan ara…",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        singleLine = true,
                        leadingIcon = {
                            if (state.isSearchingAddress) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Adres ara",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotBlank() || state.searchResults.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        focusManager.clearFocus()
                                        onClearSearchResults()
                                    },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Aramayı temizle",
                                    )
                                }
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("nav_search_input"),
                    )

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("nav_search_go_button")
                            .clickable { submitSearch() },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Directions,
                                contentDescription = "En yakın konuma yönlendir",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Git",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }

            // Google-Style Live Autocomplete Dropdown (appears as you type!)
            AnimatedVisibility(
                visible = state.searchResults.isNotEmpty() ||
                    (state.searchQuery.trim().length >= 2 && state.searchStatusMessage != null),
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = palette.glassSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    shadowElevation = 16.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nav_autocomplete_dropdown"),
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        state.searchStatusMessage?.let { status ->
                            Text(
                                text = status,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                            )
                        }
                        if (state.searchResults.isNotEmpty()) {
                            LazyColumn(
                                modifier = Modifier.heightIn(max = 280.dp),
                            ) {
                                itemsIndexed(state.searchResults, key = { _, p -> p.id }) { idx, place ->
                                    val isNearest = idx == 0
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f),
                                            modifier = Modifier.padding(start = 56.dp, end = 14.dp),
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                focusManager.clearFocus()
                                                onSelectGeocodedPlace(place)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("search_result_$idx"),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isNearest) palette.safeContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.size(40.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = placeCategoryIcon(place.category),
                                                    contentDescription = null,
                                                    tint = if (isNearest) palette.safeAccent
                                                    else MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = highlightMatch(
                                                        text = place.name,
                                                        query = state.searchQuery.trim(),
                                                        highlightColor = MaterialTheme.colorScheme.primary,
                                                    ),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (isNearest) {
                                                    Text(
                                                        text = "EN YAKIN",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.safeAccent,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                }
                                            }
                                            Text(
                                                text = place.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = TurkeyGeoService.formatDistance(place.distanceKm),
                                                fontFamily = JetBrainsMonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isNearest) palette.safeAccent
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.NorthWest,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick Nearby Category Chips (Fuel, Parking, Hospital, Pharmacy, EV, Restaurant)
            AnimatedVisibility(visible = state.searchResults.isEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    CockpitFixtures.quickPoiCategories.forEach { poi ->
                        Surface(
                            shape = CircleShape,
                            color = palette.glassSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("map_poi_${poi.id}")
                                .clickable {
                                    focusManager.clearFocus()
                                    onQuickPoiSearch(poi.query, poi.label)
                                },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 13.dp),
                            ) {
                                Icon(
                                    imageVector = poiIcon(poi.category),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = poi.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    CockpitFixtures.destinations.forEach { dest ->
                        val selected = state.isNavigating && state.activeDestination?.id == dest.id
                        Surface(
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else palette.glassSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                            ),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("quick_dest_${dest.id}")
                                .clickable { onSelectDestination(dest) },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            ) {
                                Text(
                                    text = dest.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Right-side Map Controls (Tüm Türkiye + Konumuma Odaklan)
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = palette.glassSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .size(52.dp)
                    .testTag("map_turkey_overview_button")
                    .clickable(onClick = onFocusTurkey),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = "Tüm Türkiye haritası",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Surface(
                shape = CircleShape,
                color = palette.glassSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .size(52.dp)
                    .testTag("map_recenter_button")
                    .clickable(onClick = onRecenterVehicle),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = "Konumuma odaklan",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }

        // 4. Bottom Card: Active Route Summary OR Standby Current Location Summary
        if (state.isNavigating && state.activeDestination != null) {
            val dest = state.activeDestination
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = palette.glassSurface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.5.dp, palette.navRibbon.copy(alpha = 0.65f)),
                shadowElevation = 16.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (state.isCalculatingRoute) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(24.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (dest.isRightTurn) Icons.Rounded.TurnRight
                                        else Icons.Rounded.TurnLeft,
                                        contentDescription = dest.nextManeuver,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dest.name,
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (state.isCalculatingRoute) "Gerçek rota hesaplanıyor…"
                                else "${TurkeyGeoService.formatDistance(state.maneuverDistanceM / 1000.0)} · ${state.currentManeuverText}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${state.etaMinutes} dk",
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f km", state.remainingDistanceKm),
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = onGoToCockpit3D,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("nav_start_3d_button"),
                        ) {
                            Text("3D Sürüşe Geç", fontWeight = FontWeight.Bold)
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, palette.alertAccent.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("nav_stop_route_button")
                                .clickable(onClick = onStopNavigation),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            ) {
                                Text(
                                    text = "Durdur",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.alertAccent,
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("nav_open_external_button")
                                .clickable {
                                    val uri = Uri.parse(
                                        "geo:${dest.lat},${dest.lon}?q=${dest.lat},${dest.lon}(${Uri.encode(dest.name)})"
                                    )
                                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    runCatching { context.startActivity(intent) }
                                },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Dış haritada aç",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Standby Location Footer on Map Tab
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = palette.glassSurface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = palette.safeAccent,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.currentAddress.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${state.currentAddress.subtitle} · ${state.gpsCoordinates}",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun placeCategoryIcon(category: String): ImageVector = when (category) {
    "fuel", "hospital", "pharmacy", "parking", "charging", "food" -> poiIcon(category)
    "airport" -> Icons.Rounded.Flight
    "street" -> Icons.Rounded.Signpost
    "city" -> Icons.Rounded.LocationCity
    else -> Icons.Rounded.LocationOn
}

private fun highlightMatch(
    text: String,
    query: String,
    highlightColor: Color,
) = buildAnnotatedString {
    if (query.isBlank()) {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text) }
        return@buildAnnotatedString
    }
    val lowerText = text.lowercase(Locale.forLanguageTag("tr"))
    val lowerQuery = query.lowercase(Locale.forLanguageTag("tr"))
    val start = lowerText.indexOf(lowerQuery)
    if (start < 0) {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text) }
    } else {
        append(text.substring(0, start))
        withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
            append(text.substring(start, (start + query.length).coerceAtMost(text.length)))
        }
        append(text.substring((start + query.length).coerceAtMost(text.length)))
    }
}
