package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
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

    val currentUser = Firebase.auth.currentUser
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
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

fun mapFriendlyFirestoreMessage(error: Throwable, fallback: String): String {
    val root = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    val code = root?.code
    val msg = (root?.message ?: error.message).orEmpty().lowercase()
    return when {
        code == FirebaseFirestoreException.Code.PERMISSION_DENIED || "permission" in msg ->
            "Akses data cloud ditolak. Pastikan Anda sudah masuk dengan akun Google yang benar."
        code == FirebaseFirestoreException.Code.UNAVAILABLE || "offline" in msg || "network" in msg ->
            "Koneksi ke cloud terganggu. Perubahan akan disinkronkan saat internet kembali aktif."
        code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED || "quota" in msg ->
            "Batas penggunaan database cloud harian tercapai. Coba lagi nanti."
        else -> fallback
    }
}
