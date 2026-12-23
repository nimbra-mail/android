package com.riangle.nimbra.engine

import com.riangle.nimbra.core.PushServer

/**
 * Tells Nimbra's push server this phone's FCM token (iOS: `registerPushDevice` with its APNs
 * token). The relay takes `{ platform: "fcm", fcmToken }` at `POST /v1/devices`, but the
 * engine's client only sends APNs tokens up to core 0.1.117: this waits for core's
 * `registerPushDeviceFcm(server, fcmToken)`. Until the app is on that release, [supported] is
 * false, so push stays off ([com.riangle.nimbra.background.PushConfig.available]) and every
 * account keeps the background check. With it: `supported = true`, and [register] calls
 * `engine.registerPushDeviceFcm(server, fcmToken)`. Network (the push server only).
 */
object PushDeviceRegistration {
    const val supported = false

    @Suppress("UNUSED_PARAMETER")
    fun register(engine: MailEngine, server: PushServer, fcmToken: String): Unit = throw MailError.Unsupported
}
