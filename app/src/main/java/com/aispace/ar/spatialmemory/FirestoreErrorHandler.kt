package com.aispace.ar.spatialmemory

import android.util.Log
import com.google.firebase.auth.FirebaseAuth

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

data class FirestoreErrorInfo(
    val error: String,
    val operationType: OperationType,
    val path: String?,
    val userId: String?,
    val email: String?,
    val providerIds: List<String>
)

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): Exception {
    val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val info = FirestoreErrorInfo(
        error = exception.message ?: exception.toString(),
        operationType = operationType,
        path = path,
        userId = user?.uid,
        email = user?.email,
        providerIds = user?.providerData?.map { it.providerId }.orEmpty()
    )
    val providersJson = info.providerIds.joinToString(prefix = "[", postfix = "]") {
        "\"${it.replace("\"", "\\\"")}\""
    }
    val json = buildString {
        append("{")
        append("\"error\":\"${info.error.replace("\"", "\\\"")}\",")
        append("\"operationType\":\"${info.operationType.name.lowercase()}\",")
        append("\"path\":${info.path?.let { "\"$it\"" } ?: "null"},")
        append("\"authInfo\":{")
        append("\"userId\":${info.userId?.let { "\"$it\"" } ?: "null"},")
        append("\"email\":${info.email?.let { "\"$it\"" } ?: "null"},")
        append("\"providers\":$providersJson")
        append("}}")
    }
    Log.e("FirestoreError", json, exception)
    return Exception("Firestore Error: $json", exception)
}
