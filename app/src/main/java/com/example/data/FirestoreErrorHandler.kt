package com.example.data

import android.util.Log
import com.example.auth.safeFirebaseAuth
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

enum class FirestoreErrorCategory {
    PERMISSION_DENIED,
    UNAUTHENTICATED,
    FAILED_PRECONDITION,
    UNAVAILABLE,
    NETWORK,
    VALIDATION,
    UNKNOWN
}

data class ClassifiedFirestoreError(
    val category: FirestoreErrorCategory,
    val codeLabel: String,
    val userMessage: String,
    val isRetryableOffline: Boolean
)

fun classifyFirestoreError(
    exception: Throwable,
    path: String? = null
): ClassifiedFirestoreError {
    val causes = generateSequence(exception) { it.cause }.toList()
    val firestoreException = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (firestoreException != null) {
        return when (firestoreException.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> {
                val scopeHint = path?.split('/')
                    ?.takeLast(2)
                    ?.joinToString("/")
                    ?.takeIf { it.isNotBlank() && !it.startsWith("users/") }
                    ?.let { " ($it)" }
                    .orEmpty()
                ClassifiedFirestoreError(
                    category = FirestoreErrorCategory.PERMISSION_DENIED,
                    codeLabel = "PERMISSION_DENIED",
                    userMessage = "PERMISSION_DENIED$scopeHint: Cloud permission denied or mismatched account UID. Please sign in with your Google account.",
                    isRetryableOffline = false
                )
            }
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> ClassifiedFirestoreError(
                category = FirestoreErrorCategory.UNAUTHENTICATED,
                codeLabel = "UNAUTHENTICATED",
                userMessage = "UNAUTHENTICATED: Google Sign-In session expired. Please sign in again to sync.",
                isRetryableOffline = false
            )
            FirebaseFirestoreException.Code.FAILED_PRECONDITION -> ClassifiedFirestoreError(
                category = FirestoreErrorCategory.FAILED_PRECONDITION,
                codeLabel = "FAILED_PRECONDITION",
                userMessage = "FAILED_PRECONDITION: Cloud database index or rule precondition error (${firestoreException.localizedMessage ?: "retry later"}).",
                isRetryableOffline = false
            )
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED -> ClassifiedFirestoreError(
                category = FirestoreErrorCategory.UNAVAILABLE,
                codeLabel = firestoreException.code.name,
                userMessage = "UNAVAILABLE: Cloud server unreachable right now. Saved locally and queued to auto-sync.",
                isRetryableOffline = true
            )
            else -> ClassifiedFirestoreError(
                category = FirestoreErrorCategory.UNKNOWN,
                codeLabel = firestoreException.code.name,
                userMessage = "${firestoreException.code.name}: ${firestoreException.localizedMessage ?: "Cloud sync error"}",
                isRetryableOffline = false
            )
        }
    }

    val isNetworkException = causes.any {
        it is UnknownHostException ||
            it is SocketTimeoutException ||
            it is ConnectException ||
            it is FirebaseNetworkException ||
            it is IOException
    }
    if (isNetworkException) {
        return ClassifiedFirestoreError(
            category = FirestoreErrorCategory.NETWORK,
            codeLabel = "NETWORK_ERROR",
            userMessage = "Network error: No internet connection. Saved locally and queued to sync automatically.",
            isRetryableOffline = true
        )
    }

    val root = causes.firstOrNull { it !is CancellationException } ?: exception
    val msg = root.localizedMessage ?: root.toString()
    if (root is IllegalArgumentException) {
        return ClassifiedFirestoreError(
            category = FirestoreErrorCategory.VALIDATION,
            codeLabel = "VALIDATION",
            userMessage = msg,
            isRetryableOffline = false
        )
    }
    if (root is IllegalStateException && msg.contains("Google Sign-In", ignoreCase = true)) {
        return ClassifiedFirestoreError(
            category = FirestoreErrorCategory.UNAUTHENTICATED,
            codeLabel = "UNAUTHENTICATED",
            userMessage = msg,
            isRetryableOffline = false
        )
    }
    return ClassifiedFirestoreError(
        category = FirestoreErrorCategory.UNKNOWN,
        codeLabel = "UNKNOWN",
        userMessage = msg.ifBlank { "Cloud sync failed." },
        isRetryableOffline = false
    )
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception
    val classified = classifyFirestoreError(exception)

    val auth = safeFirebaseAuth()
    val currentUser = runCatching { auth?.currentUser }.getOrNull()

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("code", classified.codeLabel)
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}
