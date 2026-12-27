package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object SharedLocationStatus {
    const val PENDING = "pending"
    const val OPENED = "opened"
    const val DISMISSED = "dismissed"
}

@Keep
@IgnoreExtraProperties
data class SharedLocation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val rawText: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val status: String = SharedLocationStatus.PENDING,
    val senderLabel: String = "Telefon",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
