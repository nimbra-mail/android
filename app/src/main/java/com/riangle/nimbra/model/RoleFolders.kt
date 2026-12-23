package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.FolderRole
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ProtonPlace
import com.riangle.nimbra.core.RoleFolder
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update

// Mailbox behaviors (an account's page in Settings), as on the Mac: the folder the account uses
// for Archive, Trash, Spam, Sent and Drafts, the server's own until one is chosen. Gmail has only
// Archive: a label Done adds as it takes mail out of the inbox.

/** One of the account's jobs, and what can do it. */
data class RoleChoice(
    val role: FolderRole,
    /** The folder chosen, by id; null for the server's own. */
    val chosen: String?,
    /** The server's own folder's name, once known. */
    val serverName: String?,
    /** The folders offered, by name. */
    val options: List<MailLabel>,
    /** The folder chosen is no longer on the server: its own does the job. */
    val isMissing: Boolean,
)

/** Emptying the mailbox deletes everything in it for good, so another folder for it is asked about first. */
val FolderRole.isEmptied: Boolean get() = this == FolderRole.TRASH || this == FolderRole.SPAM

/**
 * The choices for each job: the account's own folders, without the server's own for another job,
 * those chosen for another job, a shared mailbox's, the server's fixed ones, tags and Proton's
 * labels (none of which can hold a job).
 */
internal fun roleChoices(roles: List<RoleFolder>, labels: List<Label>, isGmail: Boolean): List<RoleChoice> {
    // The engine names the folder doing each job: the one chosen, or the server's own.
    val doing = roles.mapNotNull { role -> role.serverLabelId?.let { role to it } }
    val servers = doing.filter { (role, id) -> role.chosen != id }.map { it.second }.toSet()
    val own = labels.filter { it.shared == null && !it.fixed && !it.tag && it.proton != ProtonPlace.LABELS }
        .map { it.id to it.name }.toMap(LinkedHashMap())
    // One doing a job may no longer be listed among the labels.
    for ((role, id) in doing) if (role.chosen == id) own.putIfAbsent(id, role.serverLabelName ?: id)
    return roles.map { role ->
        val others = roles.filter { it.role != role.role }.mapNotNull { it.chosen }.toSet()
        val options = own.filterKeys { it !in servers && it !in others }.entries
            .sortedBy { it.value.lowercase() }
            .mapIndexed { index, (id, name) -> MailLabel(id, name, index) }
        val missing = role.chosen != null && if (isGmail) {
            options.isNotEmpty() && options.none { it.id == role.chosen }
        } else {
            doing.isNotEmpty() && role.serverLabelId != role.chosen
        }
        RoleChoice(role.role, role.chosen, role.serverLabelName.takeIf { role.serverLabelId != role.chosen }, options, missing)
    }
}

/** The account's jobs as chosen, with its folders from the server; null when they cannot be read. Network. */
suspend fun AppModel.roleChoices(accountId: String): List<RoleChoice>? {
    val gmail = _state.value.account(accountId)?.kind == AccountKind.GMAIL
    return engine(accountId) { engine ->
        val labels = try {
            engine.labels(accountId)
        } catch (error: Exception) {
            // Offline: those kept on the phone.
            if (MailError.from(error) != MailError.Offline) throw error
            engine.mailboxes(accountId).mapNotNull { entry -> (entry.mailbox as? Mailbox.Label)?.let { Label(it.id, entry.name ?: it.id) } }
        }
        roleChoices(engine.roleFolders(accountId), labels, gmail)
    }
}

/**
 * Uses the folder [labelId] for [role], or the server's own with null: the account connects again
 * with it, and its mailboxes and lists follow. Whether it was kept. Disk, then network.
 */
suspend fun AppModel.setRoleFolder(role: FolderRole, labelId: String?, accountId: String): Boolean {
    engine(accountId, report = true) { it.setRoleFolder(accountId, role, labelId) } ?: return false
    // What its lists held came from the folders before.
    val held = setOf(Mailbox.Drafts, Mailbox.Sent, Mailbox.Done, Mailbox.AllMail, Mailbox.Spam, Mailbox.Trash)
    _state.update { state ->
        state.copy(listings = state.listings.filterKeys { (it.accountId != accountId && !it.isEveryAccount) || it.mailbox !in held })
    }
    refreshLabels(accountId)
    refreshCounts(accountId)
    return true
}
