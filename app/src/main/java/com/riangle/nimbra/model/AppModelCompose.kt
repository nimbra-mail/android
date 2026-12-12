package com.riangle.nimbra.model

// Writing mail (iOS: AppModel+Compose.swift).

/**
 * Opens a new message, from the Compose button beside the tab bar. Compose arrives with its
 * own screen; until then the button stays where the design has it and opens nothing.
 */
@Suppress("UnusedReceiverParameter")
fun AppModel.startCompose() = Unit

/**
 * Answers a thread (Reply, Reply all, Forward, Forward as attachment), from 03 · Thread.
 * Compose arrives with its own screen; until then the buttons stay where the design has them
 * and open nothing.
 */
@Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
fun AppModel.startAnswer(answer: Answer, to: ThreadKey) = Unit

/**
 * A mail link tapped in a message (`mailto:`): a new message to it from the thread's account,
 * once Compose arrives. Nothing until then.
 */
@Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
fun AppModel.openMailto(link: String) = Unit

/**
 * A list's unsubscribe message, sent exactly as the list asks from the thread's account
 * without a signature, once Compose arrives. Nothing until then.
 */
@Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
fun AppModel.startUnsubscribe(to: String, subject: String, body: String, accountId: String) = Unit
