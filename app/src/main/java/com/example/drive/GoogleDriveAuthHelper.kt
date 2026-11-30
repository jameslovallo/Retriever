package com.example.drive

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsResolution(val intentSender: IntentSender) : DriveAuthOutcome
}

data class GoogleUserInfo(
    val email: String,
    val displayName: String
)

object GoogleDriveAuthHelper {

    val DRIVE_SCOPES: List<Scope> = listOf(
        Scope("https://www.googleapis.com/auth/drive"),
        Scope("https://www.googleapis.com/auth/userinfo.email"),
        Scope("https://www.googleapis.com/auth/userinfo.profile")
    )

    private val authHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun requestAuthorization(
        activity: Activity,
        accountEmail: String? = null
    ): Result<DriveAuthOutcome> = runCatching {
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(DRIVE_SCOPES)
        if (!accountEmail.isNullOrBlank()) {
            builder.setAccount(Account(accountEmail.trim(), "com.google"))
        }
        val result = Identity.getAuthorizationClient(activity)
            .authorize(builder.build())
            .awaitTask()

        if (result.hasResolution()) {
            val pendingIntent = result.pendingIntent
                ?: error("Google authorization returned a resolution without a PendingIntent")
            DriveAuthOutcome.NeedsResolution(pendingIntent.intentSender)
        } else {
            val token = result.accessToken
                ?.takeIf { it.isNotBlank() }
                ?: error("Google authorization succeeded without returning an access token")
            DriveAuthOutcome.Authorized(token)
        }
    }.recoverCatching { throwable ->
        throw IllegalStateException(formatAuthError(activity, throwable), throwable)
    }

    fun parseConsentResult(context: Context, data: Intent?): Result<String> = runCatching {
        if (data == null) error("Google Drive sign-in cancelled")
        val authResult = Identity.getAuthorizationClient(context)
            .getAuthorizationResultFromIntent(data)
        authResult.accessToken
            ?.takeIf { it.isNotBlank() }
            ?: error("No access token returned after Google consent")
    }.recoverCatching { throwable ->
        throw IllegalStateException(formatAuthError(context, throwable), throwable)
    }

    /**
     * Silently fetches or refreshes a short-lived Google OAuth access token via Play Services.
     * Works with zero user interaction once the user has completed the one-time consent.
     */
    fun getFreshTokenBlocking(
        context: Context,
        accountEmail: String?,
        staleToken: String? = null
    ): String? {
        return runCatching {
            val client = Identity.getAuthorizationClient(context)
            if (!staleToken.isNullOrBlank()) {
                runCatching {
                    GoogleAuthUtil.clearToken(context, staleToken)
                }
            }
            val builder = AuthorizationRequest.builder()
                .setRequestedScopes(DRIVE_SCOPES)
            if (!accountEmail.isNullOrBlank()) {
                builder.setAccount(Account(accountEmail.trim(), "com.google"))
            }
            val result = Tasks.await(client.authorize(builder.build()), 15, TimeUnit.SECONDS)
            if (result.hasResolution()) {
                null
            } else {
                result.accessToken?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    suspend fun fetchUserInfo(accessToken: String): GoogleUserInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://www.googleapis.com/oauth2/v3/userinfo")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            authHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val obj = JSONObject(body)
                val email = obj.optString("email").trim()
                val name = obj.optString("name").trim()
                if (email.isBlank() && name.isBlank()) null
                else GoogleUserInfo(email = email, displayName = name.ifBlank { email })
            }
        }.getOrNull()
    }

    fun formatAuthError(context: Context, throwable: Throwable): String {
        val apiEx = throwable as? ApiException
            ?: throwable.cause as? ApiException
        if (apiEx != null) {
            return when (apiEx.statusCode) {
                CommonStatusCodes.CANCELED -> "Google sign-in was cancelled."
                CommonStatusCodes.DEVELOPER_ERROR -> {
                    val sha1 = getSigningSha1(context) ?: "unavailable"
                    "Google Cloud Android OAuth client not configured for ${context.packageName} (SHA-1: $sha1). Register this package and SHA-1 in Google Cloud Console with the Drive API enabled, or expand custom credentials below."
                }
                CommonStatusCodes.NETWORK_ERROR -> "Network error contacting Google Play Services. Check your connection and try again."
                else -> "Google authorization failed (code ${apiEx.statusCode}): ${apiEx.message ?: "Unknown error"}"
            }
        }
        return throwable.message ?: "Google Drive authorization failed"
    }

    fun getSigningSha1(context: Context): String? {
        return runCatching {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo ?: return null
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return null
            val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
            digest.joinToString(":") { "%02X".format(it) }
        }.getOrNull()
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { res ->
            if (cont.isActive) cont.resume(res)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
    }
}
