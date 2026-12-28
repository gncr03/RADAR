package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest

private const val TAG = "Auth"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun isFirebaseConfigured(context: Context): Boolean =
    FirebaseApp.getApps(context.applicationContext).isNotEmpty() &&
        resolveWebClientId(context) != null

private fun resolveWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
}

/**
 * Computes the installed APK's signing certificate SHA-1 fingerprint (no extra permissions).
 * Helpful for diagnosing Firebase / Google Sign-In SHA-1 mismatches on GitHub-built APKs.
 */
@Suppress("DEPRECATION")
fun getSigningCertSha1(context: Context): String? = runCatching {
    val pm = context.packageManager
    val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val info = pkgInfo.signingInfo ?: return null
        val certs = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        certs?.firstOrNull()?.toByteArray()
    } else {
        val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        pkgInfo.signatures?.firstOrNull()?.toByteArray()
    } ?: return null

    MessageDigest.getInstance("SHA-1")
        .digest(sigBytes)
        .joinToString(":") { "%02X".format(it) }
}.getOrNull()

suspend fun attemptAutoSignIn(context: Context): Boolean {
    val activity = context.findActivity() ?: return false
    if (!isFirebaseConfigured(activity)) return false
    val webClientId = resolveWebClientId(activity) ?: return false
    val credentialManager = CredentialManager.create(activity)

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
    } catch (e: GetCredentialCancellationException) {
        Log.w(TAG, "Auto sign-in cancelled or dismissed: ${e.errorMessage}", e)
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
    if (!isFirebaseConfigured(activity)) {
        return Result.failure(
            IllegalStateException(
                "Bu derlemede Google giriş yapılandırması eksik. GitHub deposuna app/google-services.json dosyasını (veya GOOGLE_SERVICES_JSON_BASE64 secret) ekleyin."
            )
        )
    }
    val webClientId = resolveWebClientId(activity)
        ?: return Result.failure(IllegalStateException("Google Web Client ID bulunamadı."))
    val credentialManager = CredentialManager.create(activity)

    // Primary interactive Google Sign-In flow (one option per request for API 36 responsiveness)
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
        .build()

    return try {
        val response = credentialManager.getCredential(activity, primaryRequest)
        completeFirebaseSignIn(response)
    } catch (e: GetCredentialCancellationException) {
        val detail = e.errorMessage?.toString().orEmpty().trim()
        Log.w(TAG, "Google Sign-In cancelled or dismissed: $detail", e)
        val sha1 = getSigningCertSha1(activity)
        val isConfigError = detail.contains("28444") ||
            detail.contains("developer console", ignoreCase = true) ||
            detail.contains("not set up", ignoreCase = true) ||
            detail.contains("reauth", ignoreCase = true) ||
            detail.contains("configuration", ignoreCase = true)

        // If Play Services rejected the Sign-In button with a config/SHA-1 error, surface exact diagnostic
        if (isConfigError) {
            return Result.failure(
                IllegalStateException(
                    buildConfigErrorMessage(detail, sha1)
                )
            )
        }

        // Some Android devices throw GetCredentialCancellationException when the dialog isn't
        // supported cleanly; try the explicit Google account picker only if detail isn't an explicit user cancel
        val message = buildString {
            append("Giriş iptal edildi")
            if (detail.isNotBlank()) {
                append(" (")
                append(detail.take(120))
                append(")")
            }
            append(".")
            if (!sha1.isNullOrBlank()) {
                append(" İmza SHA-1: ")
                append(sha1)
            }
        }
        Result.failure(IllegalStateException(message))
    } catch (e: NoCredentialException) {
        Log.w(TAG, "No credential from GetSignInWithGoogleOption, trying GoogleIdOption picker", e)
        tryGoogleIdPickerFallback(activity, credentialManager, webClientId)
    } catch (e: GetCredentialException) {
        val detail = e.errorMessage?.toString().orEmpty().trim()
        Log.w(TAG, "Credential Manager error (${e.type}): $detail", e)
        // Fallback single-option GoogleIdOption picker for provider quirks on some OEM ROMs
        val fallback = tryGoogleIdPickerFallback(activity, credentialManager, webClientId)
        if (fallback.isSuccess) {
            fallback
        } else {
            val sha1 = getSigningCertSha1(activity)
            val fallbackErr = fallback.exceptionOrNull()?.localizedMessage.orEmpty()
            val msg = buildString {
                append(detail.ifBlank { fallbackErr.ifBlank { "Google girişi başarısız oldu." } })
                if (!sha1.isNullOrBlank()) {
                    append("\nİmza SHA-1: ")
                    append(sha1)
                }
            }
            Result.failure(IllegalStateException(msg))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseAuthException) {
        Log.e(TAG, "Firebase Auth error (${e.errorCode})", e)
        Result.failure(
            IllegalStateException("Firebase oturum hatası (${e.errorCode}): ${e.localizedMessage ?: "Bilinmeyen hata"}")
        )
    } catch (e: Exception) {
        Log.e(TAG, "Unexpected sign-in error", e)
        Result.failure(
            IllegalStateException(e.localizedMessage ?: "Google girişi sırasında beklenmeyen bir hata oluştu.")
        )
    }
}

private suspend fun tryGoogleIdPickerFallback(
    activity: Activity,
    credentialManager: CredentialManager,
    webClientId: String,
): Result<String> {
    val fallbackRequest = GetCredentialRequest.Builder()
        .addCredentialOption(
            GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()
        )
        .build()

    return try {
        val response = credentialManager.getCredential(activity, fallbackRequest)
        completeFirebaseSignIn(response)
    } catch (e: GetCredentialCancellationException) {
        val detail = e.errorMessage?.toString().orEmpty().trim()
        Log.w(TAG, "Fallback Google ID picker cancelled: $detail", e)
        val sha1 = getSigningCertSha1(activity)
        val msg = buildString {
            append("Giriş iptal edildi")
            if (detail.isNotBlank()) append(" (${detail.take(120)})")
            append(".")
            if (!sha1.isNullOrBlank()) append(" İmza SHA-1: $sha1")
        }
        Result.failure(IllegalStateException(msg))
    } catch (e: NoCredentialException) {
        Log.w(TAG, "No Google account available in fallback picker", e)
        Result.failure(IllegalStateException("Cihazda kullanılabilir Google hesabı bulunamadı."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Fallback Google ID picker failed", e)
        val sha1 = getSigningCertSha1(activity)
        Result.failure(
            IllegalStateException(
                buildConfigErrorMessage(e.localizedMessage.orEmpty(), sha1)
            )
        )
    }
}

private suspend fun completeFirebaseSignIn(response: GetCredentialResponse): Result<String> {
    val idToken = extractGoogleIdToken(response)
        ?: return Result.failure(IllegalStateException("Google kimlik belirteci alınamadı."))
    val ok = signInWithFirebase(idToken)
    return if (ok) {
        Result.success(Firebase.auth.currentUser?.uid.orEmpty())
    } else {
        Result.failure(IllegalStateException("Google oturumu açılamadı."))
    }
}

private fun buildConfigErrorMessage(detail: String, sha1: String?): String = buildString {
    append("Google giriş yapılandırma hatası")
    if (detail.isNotBlank()) {
        append(": ")
        append(detail.take(160))
    }
    if (!sha1.isNullOrBlank()) {
        append("\nBu APK'nın SHA-1 imzası: ")
        append(sha1)
    }
}

suspend fun signOutGoogle(context: Context) {
    withContext(NonCancellable) {
        if (FirebaseApp.getApps(context.applicationContext).isNotEmpty()) {
            runCatching { Firebase.auth.signOut() }
        }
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
