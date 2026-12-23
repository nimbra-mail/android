package com.riangle.nimbra.background

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.riangle.nimbra.BuildConfig
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Where the phone's FCM token comes from (iOS: `RemoteRegistrar`). The tests use a fake. */
fun interface PushTokens {
    /** The token, made when there is none yet; null when Firebase could not give one. Network. */
    suspend fun token(): String?

    companion object {
        /** The Firebase app this build was made with (BuildConfig, from local.properties or google-services.json). */
        val options: FirebaseOptions? = BuildConfig.FIREBASE_PROJECT_ID.takeIf { it.isNotEmpty() }?.let {
            FirebaseOptions.Builder()
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                .build()
        }

        val isSetUp: Boolean get() = options != null
    }
}

/**
 * Firebase Messaging, started by the app only when push is on: Firebase's own start at
 * launch is removed (the manifest), token auto-init is off, and no analytics is in the build.
 */
class FirebasePushTokens(private val context: Context) : PushTokens {
    override suspend fun token(): String? {
        if (!start(context)) return null
        return suspendCancellableCoroutine { waiting ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                waiting.resume(if (task.isSuccessful) task.result?.takeIf { it.isNotEmpty() } else null)
            }
        }
    }

    companion object {
        /** Sets Firebase up once in the process. Whether it is. */
        fun start(context: Context): Boolean {
            val options = PushTokens.options ?: return false
            synchronized(this) {
                if (FirebaseApp.getApps(context).isEmpty()) FirebaseApp.initializeApp(context.applicationContext, options)
            }
            return true
        }
    }
}
