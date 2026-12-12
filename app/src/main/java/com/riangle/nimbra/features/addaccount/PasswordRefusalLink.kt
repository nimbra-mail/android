package com.riangle.nimbra.features.addaccount

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NoticeLink
import com.riangle.nimbra.model.PasswordRefusal

/** "How?" under a refusal that wants an app password: the help page on making one. */
@Composable
fun PasswordRefusal.appPasswordLink(): NoticeLink? =
    help?.let { NoticeLink(stringResource(R.string.imap_how), stringResource(R.string.imap_how_label), it) }
