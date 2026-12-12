package com.riangle.nimbra.engine

import com.riangle.nimbra.core.Engine
import com.riangle.nimbra.core.EngineInterface
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

/**
 * The engine calls the app makes: [Engine]'s whole generated interface, as the iOS app's
 * `MailEngine` protocol has `Engine`'s exact signatures. The app never names [Engine]
 * elsewhere, so previews, the demo and tests run on [com.riangle.nimbra.model.SampleEngine].
 *
 * Every call blocks, some for as long as a server takes: call them through [EngineHost],
 * never on the main thread. The engine's own docs (nimbra-core, `docs/swift.md` and the
 * generated bindings) say which ones go to the network.
 */
typealias MailEngine = EngineInterface

/**
 * An engine that answers nothing: every call throws [MailError.NotConfigured]. A sample or
 * fake engine delegates to it (`EngineInterface by unsupportedEngine()`) and overrides only
 * the calls it serves, so a new engine method never needs a stub.
 */
fun unsupportedEngine(): EngineInterface {
    val handler = InvocationHandler { proxy, method, args ->
        when (method.name) {
            "toString" -> "UnsupportedEngine"
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.firstOrNull()
            else -> throw MailError.NotConfigured
        }
    }
    return Proxy.newProxyInstance(
        EngineInterface::class.java.classLoader,
        arrayOf(EngineInterface::class.java),
        handler,
    ) as EngineInterface
}
