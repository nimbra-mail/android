package com.riangle.nimbra.engine

import com.riangle.nimbra.core.PushServer

/**
 * Tells Nimbra's push server this phone's FCM token (iOS: `registerPushDevice` with its APNs
 * token), through the engine's own client. Push is on once the build has Firebase's settings
 * ([com.riangle.nimbra.background.PushConfig.available]). Network (the push server only).
 */
object PushDeviceRegistration {
    fun register(engine: MailEngine, server: PushServer, fcmToken: String) = engine.registerPushDeviceFcm(server, fcmToken)
}
