package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.CockpitSettings
import com.example.model.SharedLocation
import com.example.model.SharedLocationStatus
import com.example.ui.auth.signInWithGoogleInteractive
import com.example.ui.auth.signOutGoogle
import com.example.ui.theme.CockpitTheme
import com.example.viewmodel.PhoneSyncActionState
import com.example.viewmodel.SharedLocationsUiState
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun PhoneToCarDialog(
    currentUser: FirebaseUser?,
    settings: CockpitSettings,
    locationsState: SharedLocationsUiState?,
    actionState: PhoneSyncActionState?,
    prefilledLink: String,
    onUpdateSettings: ((CockpitSettings) -> CockpitSettings) -> Unit,
    onSendToCar: (String) -> Unit,
    onRouteLocally: (SharedLocation) -> Unit,
    onDeleteLocation: (String) -> Unit,
    onClearFeedback: () -> Unit,
    onDismiss: () -> Unit,
    activityContext: android.content.Context? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            shadowElevation = 20.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 680.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhonelinkSetup,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Telefondan Araca Konum",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Kapat",
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                PhoneToCarContent(
                    currentUser = currentUser,
                    settings = settings,
                    locationsState = locationsState,
                    actionState = actionState,
                    prefilledLink = prefilledLink,
                    onUpdateSettings = onUpdateSettings,
                    onSendToCar = onSendToCar,
                    onRouteLocally = {
                        onRouteLocally(it)
                        onDismiss()
                    },
                    onDeleteLocation = onDeleteLocation,
                    onClearFeedback = onClearFeedback,
                    activityContext = activityContext,
                )
            }
        }
    }
}

@Composable
fun PhoneToCarSettingsCard(
    currentUser: FirebaseUser?,
    settings: CockpitSettings,
    locationsState: SharedLocationsUiState?,
    actionState: PhoneSyncActionState?,
    onUpdateSettings: ((CockpitSettings) -> CockpitSettings) -> Unit,
    onSendToCar: (String) -> Unit,
    onRouteLocally: (SharedLocation) -> Unit,
    onDeleteLocation: (String) -> Unit,
    onClearFeedback: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhonelinkSetup,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Telefondan Araca Konum (Bulut)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            PhoneToCarContent(
                currentUser = currentUser,
                settings = settings,
                locationsState = locationsState,
                actionState = actionState,
                prefilledLink = "",
                onUpdateSettings = onUpdateSettings,
                onSendToCar = onSendToCar,
                onRouteLocally = onRouteLocally,
                onDeleteLocation = onDeleteLocation,
                onClearFeedback = onClearFeedback,
            )
        }
    }
}

@Composable
private fun PhoneToCarContent(
    currentUser: FirebaseUser?,
    settings: CockpitSettings,
    locationsState: SharedLocationsUiState?,
    actionState: PhoneSyncActionState?,
    prefilledLink: String,
    onUpdateSettings: ((CockpitSettings) -> CockpitSettings) -> Unit,
    onSendToCar: (String) -> Unit,
    onRouteLocally: (SharedLocation) -> Unit,
    onDeleteLocation: (String) -> Unit,
    onClearFeedback: () -> Unit,
    activityContext: android.content.Context? = null,
) {
    val context = LocalContext.current
    val hostContext = activityContext ?: context
    val scope = rememberCoroutineScope()
    val palette = CockpitTheme.palette

    var authBusy by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var linkInput by remember(prefilledLink) { mutableStateOf(prefilledLink) }

    if (currentUser == null) {
        Text(
            text = "Telefonunuzdan WhatsApp veya Google Haritalar konumunu doğrudan araç ekranına göndermek için her iki cihazda aynı Google hesabıyla giriş yapın.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = {
                authBusy = true
                authError = null
                scope.launch {
                    val result = signInWithGoogleInteractive(hostContext)
                    authBusy = false
                    result.onFailure { authError = it.localizedMessage ?: "Giriş yapılamadı." }
                }
            },
            enabled = !authBusy,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("google_sign_in_button"),
        ) {
            if (authBusy) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Bağlanıyor…")
            } else {
                Icon(imageVector = Icons.Rounded.AccountCircle, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Google ile Giriş Yap", fontWeight = FontWeight.Bold)
            }
        }
        if (authError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = authError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = palette.alertAccent,
            )
        }
        return
    }

    // Authenticated Google session banner
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.safeContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, palette.safeAccent.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Bağlı Google Hesabı",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.safeAccent,
                )
                Text(
                    text = currentUser.email ?: currentUser.displayName ?: currentUser.uid.take(12),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = {
                    scope.launch { signOutGoogle(context) }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("google_sign_out_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = "Çıkış Yap",
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Çıkış")
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // How-to guide
    Text(
        text = "Kullanım: Telefonda WhatsApp konumuna dokun → Paylaş → VeloDrive. Konum, aynı Google hesabına bağlı araç ekranında anında açılır.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(8.dp))

    // Car receiver toggles
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
    ) {
        Text(
            text = "Araçta gelen konumları dinle",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = settings.receiveSharedLocations,
            onCheckedChange = { checked ->
                onUpdateSettings { it.copy(receiveSharedLocations = checked) }
            },
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
    ) {
        Text(
            text = "Konum gelince rotayı otomatik başlat",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = settings.autoRouteSharedLocations,
            onCheckedChange = { checked ->
                onUpdateSettings { it.copy(autoRouteSharedLocations = checked) }
            },
        )
    }

    Spacer(modifier = Modifier.height(8.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    Spacer(modifier = Modifier.height(10.dp))

    // Manual send form
    OutlinedTextField(
        value = linkInput,
        onValueChange = {
            linkInput = it
            onClearFeedback()
        },
        label = { Text("WhatsApp / Harita linki veya adres") },
        placeholder = { Text("https://maps.app.goo.gl/… veya 40.99, 29.02") },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_to_car_link_input"),
    )
    Spacer(modifier = Modifier.height(8.dp))
    Button(
        onClick = { onSendToCar(linkInput) },
        enabled = actionState?.isSending != true && linkInput.isNotBlank(),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("send_to_car_button"),
    ) {
        if (actionState?.isSending == true) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Gönderiliyor…")
        } else {
            Icon(imageVector = Icons.AutoMirrored.Rounded.Send, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Arabaya Gönder", fontWeight = FontWeight.Bold)
        }
    }

    actionState?.statusMessage?.let { msg ->
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = msg, style = MaterialTheme.typography.bodySmall, color = palette.safeAccent)
    }
    actionState?.errorMessage?.let { err ->
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = err, style = MaterialTheme.typography.bodySmall, color = palette.alertAccent)
    }

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "Son Gönderilen / Gelen Konumlar",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(6.dp))

    when (locationsState) {
        is SharedLocationsUiState.Loading, null -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Text(
                    text = "Bulut kuyruğu yükleniyor…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        is SharedLocationsUiState.Error -> {
            Text(
                text = locationsState.message,
                style = MaterialTheme.typography.bodySmall,
                color = palette.alertAccent,
            )
        }
        is SharedLocationsUiState.Success -> {
            if (locationsState.items.isEmpty()) {
                Text(
                    text = "Henüz paylaşılan konum yok. WhatsApp'tan VeloDrive'a paylaştığınız konumlar burada görünür.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    locationsState.items.take(8).forEach { loc ->
                        SharedLocationItemRow(
                            item = loc,
                            onRouteClick = { onRouteLocally(loc) },
                            onDeleteClick = { onDeleteLocation(loc.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedLocationItemRow(
    item: SharedLocation,
    onRouteClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val palette = CockpitTheme.palette
    val isPending = item.status == SharedLocationStatus.PENDING
    val timeText = remember(item.createdAt) {
        item.createdAt?.toDate()?.let {
            SimpleDateFormat("HH:mm", Locale.forLanguageTag("tr")).format(it)
        }.orEmpty()
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (isPending) palette.safeAccent.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = if (isPending) palette.safeAccent else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(
                        item.senderLabel,
                        if (isPending) "Bekliyor" else "Açıldı",
                        timeText,
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(
                onClick = onRouteClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("route_shared_location_${item.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Navigation,
                    contentDescription = "Rotayı başlat",
                    tint = palette.safeAccent,
                )
            }
            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_shared_location_${item.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Konumu sil",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun IncomingCloudLocationBanner(
    location: SharedLocation?,
    onStartRoute: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    AnimatedVisibility(
        visible = location != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        if (location != null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = palette.glassSurface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.5.dp, palette.safeAccent),
                shadowElevation = 16.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("incoming_cloud_location_banner"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = null,
                        tint = palette.safeAccent,
                        modifier = Modifier.size(26.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Telefondan Konum Geldi",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.safeAccent,
                        )
                        Text(
                            text = location.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onStartRoute,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Git", fontWeight = FontWeight.Bold)
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Kapat",
                        )
                    }
                }
            }
        }
    }
}
