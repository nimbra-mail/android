package com.riangle.nimbra.model

import com.riangle.nimbra.core.AnswerKind

/**
 * How a thread is answered: the Thread screen's Reply, Reply all and Forward, and in its More
 * menu Forward as attachment (the latest message as it arrived, an `.eml`). (iOS: Answer.swift.)
 */
enum class Answer(val kind: AnswerKind) {
    Reply(AnswerKind.REPLY),
    ReplyAll(AnswerKind.REPLY_ALL),
    Forward(AnswerKind.FORWARD),
    ForwardAsAttachment(AnswerKind.FORWARD_AS_ATTACHMENT),
}
