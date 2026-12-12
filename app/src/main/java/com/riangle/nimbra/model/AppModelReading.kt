package com.riangle.nimbra.model

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Opening a thread (iOS: AppModel+Reading.swift).

/** A thread's messages: as kept at once, then from the server. */
fun AppModel.open(key: ThreadKey) {
    work.launch {
        engine(key.accountId) { it.cachedThread(key.accountId, key.threadId) }?.let { kept ->
            _state.update { it.copy(threads = it.threads + (key to kept)) }
        }
        val read = engine(key.accountId) { it.readThread(key.accountId, key.threadId) } ?: return@launch
        reached(key.accountId)
        _state.update { it.copy(threads = it.threads + (key to read)) }
    }
}
