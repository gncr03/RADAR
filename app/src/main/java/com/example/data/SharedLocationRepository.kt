package com.example.data

import android.content.Context
import com.example.R
import com.example.model.SharedLocation
import com.example.model.SharedLocationStatus
import com.example.service.OperationType
import com.example.service.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SharedLocationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun userLocationsCollection(userId: String) =
        db.collection("users").document(userId).collection("sharedLocations")

    fun observeSharedLocations(userId: String): Flow<List<SharedLocation>> =
        userLocationsCollection(userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(25)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    SharedLocation::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }

    suspend fun sendLocation(
        userId: String,
        title: String,
        rawText: String,
        lat: Double,
        lon: Double,
        senderLabel: String,
    ): Result<String> {
        val docRef = userLocationsCollection(userId).document()
        return try {
            val uid = auth.currentUser?.uid
                ?: error("Bulut gönderimi için önce Google ile giriş yapın.")
            check(uid == userId) { "Aktif Google hesabı değişti; gönderim iptal edildi." }

            val cleanTitle = title.trim().ifBlank { "Paylaşılan Konum" }.take(140)
            val cleanRaw = rawText.trim().take(1000)
            val cleanSender = senderLabel.trim().ifBlank { "Telefon" }.take(80)
            require(lat in -90.0..90.0 && lon in -180.0..180.0) {
                "Geçersiz koordinat bilgisi."
            }

            // Do NOT include @DocumentId "id" key in Firestore write map.
            val payload = hashMapOf<String, Any>(
                "userId" to uid,
                "title" to cleanTitle,
                "rawText" to cleanRaw,
                "lat" to lat,
                "lon" to lon,
                "status" to SharedLocationStatus.PENDING,
                "senderLabel" to cleanSender,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateStatus(
        userId: String,
        locationId: String,
        status: String,
    ): Result<Unit> {
        val path = "users/$userId/sharedLocations/$locationId"
        return try {
            val uid = auth.currentUser?.uid
                ?: error("Oturum bulunamadı.")
            check(uid == userId) { "Aktif Google hesabı değişti." }
            require(locationId.isNotBlank()) { "Konum kimliği boş olamaz." }
            require(
                status == SharedLocationStatus.PENDING ||
                    status == SharedLocationStatus.OPENED ||
                    status == SharedLocationStatus.DISMISSED
            ) { "Geçersiz durum: $status" }

            userLocationsCollection(userId)
                .document(locationId)
                .update(
                    mapOf(
                        "status" to status,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteLocation(
        userId: String,
        locationId: String,
    ): Result<Unit> {
        val path = "users/$userId/sharedLocations/$locationId"
        return try {
            val uid = auth.currentUser?.uid
                ?: error("Oturum bulunamadı.")
            check(uid == userId) { "Aktif Google hesabı değişti." }
            require(locationId.isNotBlank()) { "Konum kimliği boş olamaz." }

            userLocationsCollection(userId).document(locationId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
