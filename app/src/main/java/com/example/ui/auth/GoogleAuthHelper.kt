package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "GoogleAuthHelper"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

suspend fun attemptAutoSignIn(context: Context): Boolean {
    val activity = context.findActivity() ?: return false
    val credentialManager = CredentialManager.create(activity)
    val webClientId = activity.getString(R.string.default_web_client_id)

    val option = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(webClientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(option)
        .build()

    return try {
        val response = credentialManager.getCredential(activity, request)
        val idToken = extractGoogleIdToken(response) ?: return false
        signInWithFirebase(idToken)
    } catch (_: NoCredentialException) {
        false
    } catch (_: GetCredentialCancellationException) {
        false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Auto sign-in skipped", e)
        false
    }
}

suspend fun signInWithGoogleInteractive(context: Context): Result<String> {
    val activity = context.findActivity()
        ?: return Result.failure(IllegalStateException("Ekran bağlamı bulunamadı."))
    val credentialManager = CredentialManager.create(activity)
    val webClientId = activity.getString(R.string.default_web_client_id)

    val signInOption = GetSignInWithGoogleOption.Builder(webClientId)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    return try {
        val response = credentialManager.getCredential(activity, request)
        val idToken = extractGoogleIdToken(response)
            ?: return Result.failure(IllegalStateException("Google kimlik belirteci alınamadı."))
        val ok = signInWithFirebase(idToken)
        if (ok) {
            val uid = Firebase.auth.currentUser?.uid.orEmpty()
            Result.success(uid)
        } else {
            Result.failure(IllegalStateException("Google oturumu açılamadı."))
        }
    } catch (_: GetCredentialCancellationException) {
        Result.failure(IllegalStateException("Giriş iptal edildi."))
    } catch (e: NoCredentialException) {
        Log.w(TAG, "No Google credential available", e)
        Result.failure(IllegalStateException("Cihazda kullanılabilir Google hesabı bulunamadı."))
    } catch (e: GetCredentialException) {
        Log.w(TAG, "Credential Manager error", e)
        Result.failure(IllegalStateException(e.localizedMessage ?: "Google girişi başarısız oldu."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Unexpected sign-in error", e)
        Result.failure(e)
    }
}

suspend fun signOutGoogle(context: Context) {
    withContext(NonCancellable) {
        Firebase.auth.signOut()
        runCatching {
            CredentialManager.create(context.applicationContext)
                .clearCredentialState(ClearCredentialStateRequest())
        }
    }
}

private fun extractGoogleIdToken(response: GetCredentialResponse): String? {
    val credential = response.credential
    if (credential is CustomCredential &&
        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }
    return null
}

private suspend fun signInWithFirebase(idToken: String): Boolean {
    val credential = GoogleAuthProvider.getCredential(idToken, null)
    val result = Firebase.auth.signInWithCredential(credential).await()
    return result.user != null
}
