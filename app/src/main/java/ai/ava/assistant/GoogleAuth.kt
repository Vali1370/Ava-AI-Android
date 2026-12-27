package ai.ava.assistant

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

/**
 * Google sign-in using Android Credential Manager and Firebase Authentication.
 * Firebase Console configuration is required before this can authenticate a real user.
 */
object GoogleAuth {
    suspend fun signIn(activity: Activity): String {
        return try {
            if (FirebaseApp.getApps(activity).isEmpty()) {
                FirebaseApp.initializeApp(activity)
                    ?: return "پیکربندی Firebase کامل نیست؛ فایل google-services.json را اضافه کن."
            }

            val webClientIdResource = activity.resources.getIdentifier(
                "default_web_client_id", "string", activity.packageName
            )
            if (webClientIdResource == 0) {
                return "شناسه OAuth وب پیدا نشد؛ Google Sign-In را در Firebase فعال و فایل تنظیمات را دوباره دانلود کن."
            }

            val googleOption = GetGoogleIdOption.Builder()
                .setServerClientId(activity.getString(webClientIdResource))
                .setFilterByAuthorizedAccounts(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleOption)
                .build()

            val response = CredentialManager.create(activity).getCredential(
                context = activity,
                request = request
            )
            val credential = response.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                return "نوع اعتبارنامه Google پشتیبانی نمی‌شود."
            }

            val googleToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val firebaseCredential = GoogleAuthProvider.getCredential(googleToken, null)
            val user = FirebaseAuth.getInstance()
                .signInWithCredential(firebaseCredential)
                .await()
                .user
                ?: return "ورود انجام نشد؛ دوباره تلاش کن."

            val firebaseIdToken = user.getIdToken(false).await().token
                ?: return "ورود انجام شد، اما دریافت توکن امن سرور ناموفق بود."
            val backendStatus = AvaApi.verifySession(firebaseIdToken)
            "ورود موفق: ${user.displayName ?: user.email ?: "کاربر Google"}\n$backendStatus"
        } catch (error: Exception) {
            "ورود ناموفق بود: ${error.localizedMessage ?: "خطای نامشخص"}"
        }
    }
}
