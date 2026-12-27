package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AccountStorage
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.design.engineColor
import com.riangle.nimbra.design.tint
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AreaEngine] with what Settings › an account and Backup ask, as iOS's FakeEngine answers it:
 * nicknames and colours kept as given (the colour in lower case), label colours, each
 * account's storage, and a backup that says [backupReview] (null: not a backup).
 */
class LookEngine(val area: AreaEngine) : MailEngine by area {
    val base get() = area.base
    val labelColors = mutableMapOf<String, String>()
    val storage = mutableMapOf<String, ULong>()
    var backup = """{"nimbra":"settings"}""".toByteArray()
    var backupReview: BackupReview? = null
    /** The bytes last reviewed or imported. */
    var backupRead: ByteArray? = null
    private val failing = mutableMapOf<String, NimbraException>()

    fun fail(method: String, error: NimbraException) {
        failing[method] = error
    }

    private fun record(call: String, method: String) {
        base.calls += call
        failing.remove(method)?.let { throw it }
    }

    private fun change(id: String, change: (Account) -> Account) {
        base.accountList = base.accountList.map { if (it.id == id) change(it) else it }
    }

    override fun mailboxes(accountId: String): List<MailboxEntry> = area.mailboxes(accountId).map { entry ->
        val label = entry.mailbox as? Mailbox.Label ?: return@map entry
        entry.copy(color = labelColors[label.id])
    }

    override fun setAccountNickname(accountId: String, nickname: String) {
        record("nickname $accountId $nickname", "setAccountNickname")
        change(accountId) { it.copy(nickname = nickname.trim()) }
    }

    override fun setAccountColor(accountId: String, color: String?) {
        record("color $accountId ${color ?: "none"}", "setAccountColor")
        change(accountId) { it.copy(color = color?.lowercase()) }
    }

    override fun setLabelColor(accountId: String, labelId: String, color: String?): Label {
        record("setLabelColor $labelId ${color ?: "none"}", "setLabelColor")
        val label = area.labels(accountId).firstOrNull { it.id == labelId } ?: throw NimbraException.NotFound()
        if (color == null) labelColors.remove(labelId) else labelColors[labelId] = color
        return label.copy(color = color)
    }

    override fun storage(): List<AccountStorage> = base.accountList.map { AccountStorage(it.id, storage[it.id] ?: 0uL) }

    override fun clearAccountMail(accountId: String) {
        record("clearAccountMail $accountId", "clearAccountMail")
        storage[accountId] = 0uL
    }

    override fun exportSettings(): ByteArray {
        record("exportSettings", "exportSettings")
        return backup
    }

    override fun reviewSettingsBackup(bytes: ByteArray): BackupReview {
        record("reviewSettingsBackup", "reviewSettingsBackup")
        backupRead = bytes
        return backupReview ?: throw NimbraException.Invalid("This file is not a Nimbra settings backup.")
    }

    /** Adds the review's `added` accounts, as Gmail accounts, signed out. */
    override fun importSettingsBackup(bytes: ByteArray): BackupReview {
        record("importSettingsBackup", "importSettingsBackup")
        backupRead = bytes
        val review = backupReview ?: throw NimbraException.Invalid("This file is not a Nimbra settings backup.")
        base.accountList = base.accountList + review.added.map { Account("added-$it", it, AccountKind.GMAIL, false, emptyList()) }
        return review
    }

    companion object {
        fun of(vararg accounts: Account) = LookEngine(AreaEngine(FakeEngine(accounts.toList())))

        fun model(engine: LookEngine, scope: TestScope) = AreaEngine.model(engine, scope)
    }
}

/**
 * An account's nickname and colour, label colours, storage per account and the settings backup,
 * on the fake engine (iOS: AccountLookTests).
 */
class AccountLookTest {
    private fun file(bytes: ByteArray): () -> InputStream = { ByteArrayInputStream(bytes) }

    // Nickname and colour

    @Test fun aNicknameNamesTheAccountInPlaceOfItsDomain() = runTest {
        val engine = LookEngine.of(gmail)
        val model = LookEngine.model(engine, this)
        assertEquals("gmail.com", model.state.value.accounts.first().displayName)

        model.setAccountNickname("g1", "  Work \n")
        assertTrue("nickname g1 Work" in engine.base.calls)
        assertEquals("Work", model.state.value.accounts.first().nickname)
        assertEquals("Work", model.state.value.accounts.first().displayName)

        // Empty shows the domain again.
        model.setAccountNickname("g1", "")
        assertEquals("gmail.com", model.state.value.accounts.first().displayName)
    }

    @Test fun aRefusedNicknameIsPutBack() = runTest {
        val engine = LookEngine.of(gmail)
        val model = LookEngine.model(engine, this)
        engine.fail("setAccountNickname", NimbraException.Invalid("Too long."))
        model.setAccountNickname("g1", "Work")
        assertEquals("", model.state.value.accounts.first().nickname)
        assertEquals(MailError.Invalid("Too long."), model.state.value.alert)
    }

    @Test fun theColourIsKeptAndTintsTheAccount() = runTest {
        val engine = LookEngine.of(gmail)
        val model = LookEngine.model(engine, this)
        assertNull(model.state.value.accounts.first().tint)

        model.setAccountColor("g1", "#16A766")
        assertTrue("color g1 #16A766" in engine.base.calls)
        // As the engine keeps it: lower case.
        assertEquals("#16a766", model.state.value.accounts.first().color)
        assertNotNull(model.state.value.accounts.first().tint)

        model.setAccountColor("g1", null)
        assertNull(model.state.value.accounts.first().color)
        assertNull(model.state.value.accounts.first().tint)
    }

    @Test fun aRefusedColourIsPutBack() = runTest {
        val engine = LookEngine.of(gmail)
        val model = LookEngine.model(engine, this)
        engine.fail("setAccountColor", NimbraException.Invalid("No."))
        model.setAccountColor("g1", "#4a86e8")
        assertNull(model.state.value.accounts.first().color)
    }

    @Test fun thePaletteIsTheEnginesInTheMacsOrder() = runTest {
        val model = LookEngine.model(LookEngine.of(gmail), this)
        val palette = model.palette()
        assertEquals("Red", palette.first().name)
        assertEquals(10, palette.size)
        assertTrue(palette.all { engineColor(it.hex) != null })
    }

    @Test fun onlyAnEngineHexIsAColour() {
        assertNotNull(engineColor("#4a86e8"))
        assertNotNull(engineColor("#4A86E8"))
        assertNull(engineColor(null))
        assertNull(engineColor(""))
        assertNull(engineColor("4a86e8"))
        assertNull(engineColor("#4a86e"))
        assertNull(engineColor("#+a86e8"))
        assertNull(engineColor("#zzzzzz"))
        assertNull(engineColor("#4a86e8ff"))
    }

    // Label colours

    @Test fun aLabelsColourShowsAtOnceAndStays() = runTest {
        val engine = LookEngine.of(gmail)
        val model = LookEngine.model(engine, this)
        val travel = model.state.value.labels("g1").first()
        assertNull(travel.color)

        assertTrue(model.setLabelColor(travel, "#fb4c2f", "g1"))
        assertTrue("setLabelColor L1 #fb4c2f" in engine.base.calls)
        assertEquals("#fb4c2f", model.state.value.labels("g1").first().color)
        assertEquals("#fb4c2f", model.state.value.labelColor("Travel", "g1"))
        assertEquals("#fb4c2f", LabelTree.nodes(model.state.value.labels("g1")).first().label.color)

        model.setLabelColor(model.state.value.labels("g1").first(), null, "g1")
        assertNull(model.state.value.labels("g1").first().color)
    }

    @Test fun aLabelInsideAnotherSharesItsColourUnlessItHasOne() {
        val labels = listOf(
            MailLabel("1", "Finance", 0, "#16a766"),
            MailLabel("2", "Finance/Taxes", 1),
            MailLabel("3", "Finance/Bills", 2, "#fb4c2f"),
        )
        val nodes = LabelTree.nodes(labels)
        assertEquals(listOf("#16a766", "#16a766", "#16a766"), nodes.map { it.topColor })
        assertEquals("#fb4c2f", nodes.first { it.label.name == "Finance/Bills" }.label.color)
    }

    @Test fun aRefusedLabelColourIsPutBack() = runTest {
        val engine = LookEngine.of(gmail)
        val model = LookEngine.model(engine, this)
        val travel = model.state.value.labels("g1").first()
        engine.fail("setLabelColor", NimbraException.Offline())
        assertFalse(model.setLabelColor(travel, "#fb4c2f", "g1"))
        assertNull(model.state.value.labels("g1").first().color)
    }

    @Test fun aLabelsColourIsKeptBeforeItIsRenamed() = runTest {
        val engine = LookEngine.of(gmail)
        val model = LookEngine.model(engine, this)
        val travel = model.state.value.labels("g1").first()
        model.saveLabel(LabelEdit.Rename(travel, "g1"), "Trips", "#ffad47")
        val calls = engine.base.calls
        assertTrue(calls.indexOf("setLabelColor L1 #ffad47") in 0 until calls.indexOf("renameLabel L1 Trips"))
        assertEquals("#ffad47", model.state.value.labelColor("Trips", "g1"))
    }

    @Test fun aNewLabelTakesItsColour() = runTest {
        val engine = LookEngine.of(gmail)
        val model = LookEngine.model(engine, this)
        model.saveLabel(LabelEdit.New("g1"), "Receipts", "#4a86e8")
        assertTrue("setLabelColor new-Receipts #4a86e8" in engine.base.calls)
        assertEquals("#4a86e8", model.state.value.labelColor("Receipts", "g1"))
    }

    // Storage

    @Test fun storageIsReadAndAnAccountsMailCleared() = runTest {
        val engine = LookEngine.of(gmail, imap)
        engine.storage += mapOf("g1" to 48_300_000uL, "i1" to 1_200_000uL)
        val model = LookEngine.model(engine, this)
        model.loadStorage()
        assertEquals(mapOf("g1" to 48_300_000uL, "i1" to 1_200_000uL), model.state.value.settings.accountStorage)

        val snoozes = mapOf("g1" to listOf(SnoozedThread("s1", "g1", 1, true, "Lunch", "Ana", "")))
        model._state.value = model.state.value.copy(snoozes = snoozes, waitingMessages = mapOf("g1" to 2))
        assertTrue(model.clearAccountMail("g1"))
        assertEquals("no server has these", snoozes, model.state.value.snoozes)
        assertEquals(mapOf("g1" to 2), model.state.value.waitingMessages)
        assertTrue("clearAccountMail g1" in engine.base.calls)
        assertEquals(0uL, model.state.value.settings.accountStorage["g1"])
        // The other account keeps its own.
        assertEquals(1_200_000uL, model.state.value.settings.accountStorage["i1"])
        assertTrue(model.state.value.settings.clearingAccounts.isEmpty())
    }

    @Test fun aSignedOutAccountIsNotCleared() = runTest {
        val engine = LookEngine.of(gmail)
        engine.storage["g1"] = 10uL
        val model = LookEngine.model(engine, this)
        model.loadStorage()
        engine.fail("clearAccountMail", NimbraException.SignedOut("g1"))
        assertFalse(model.clearAccountMail("g1"))
        assertEquals(10uL, model.state.value.settings.accountStorage["g1"])
        assertTrue("g1" in model.state.value.signedOut)
    }

    // Backup

    @Test fun exportsTheEnginesBackupUnderItsName() = runTest {
        val model = LookEngine.model(LookEngine.of(gmail), this)
        val backup = model.makeSettingsBackup()
        // The engine's, with this phone's own settings added under `app.android` (PhoneSettingsBackupTest).
        val written = kotlinx.serialization.json.Json.parseToJsonElement(backup!!.bytes.decodeToString()).jsonObject
        assertEquals("settings", written["nimbra"]?.jsonPrimitive?.content)
        assertNotNull(written["app"]?.jsonObject?.get("android"))
        assertEquals("Nimbra Settings.json", backup.name)
        assertFalse(model.state.value.settings.isBackingUp)
    }

    @Test fun aBackupIsReviewedThenImported() = runTest {
        val engine = LookEngine.of(gmail)
        val review = BackupReview(listOf("ana@gmail.com"), listOf("ben@gmail.com"), listOf("old@example.org"))
        engine.backupReview = review
        val model = LookEngine.model(engine, this)
        val bytes = """{"nimbra":"settings","format":1}""".toByteArray()

        val pending = model.reviewSettingsBackup("Nimbra Settings.json", file(bytes))
        assertNotNull(pending)
        assertEquals(review, pending!!.review)
        assertEquals("Nimbra Settings.json", pending.name)
        // Reviewing changes nothing.
        assertFalse("importSettingsBackup" in engine.base.calls)
        assertEquals(1, model.state.value.accounts.size)

        assertEquals(review, model.importSettingsBackup(pending))
        assertArrayEquals(pending.bytes, engine.backupRead)
        // The account it added is there, signed out, for its usual sign-in.
        val added = model.state.value.accounts.first { it.email == "ben@gmail.com" }
        assertTrue(added.id in model.state.value.signedOut)
        assertFalse("g1" in model.state.value.signedOut)
        assertFalse(model.state.value.settings.isBackingUp)
    }

    @Test fun aFileThatIsNotABackupIsRefusedInTheEnginesWords() = runTest {
        val model = LookEngine.model(LookEngine.of(gmail), this)
        assertNull(model.reviewSettingsBackup("notes.json", file("not json".toByteArray())))
        assertEquals(MailError.Invalid("This file is not a Nimbra settings backup."), model.state.value.alert)
    }

    @Test fun aFileTooLargeIsNeverReadWhole() = runTest {
        val engine = LookEngine.of(gmail)
        engine.backupReview = BackupReview(emptyList(), emptyList(), emptyList())
        val model = LookEngine.model(engine, this)
        var read = 0L
        // Endless zeros: only the engine's limit and one byte more are ever read.
        val endless = object : InputStream() {
            override fun read(): Int = 0.also { read++ }
            override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { read += it }
        }
        assertNull(model.reviewSettingsBackup("big.json") { endless })
        assertEquals(BACKUP_MAX_BYTES + 1L, read)
        // The engine was never handed it.
        assertFalse("reviewSettingsBackup" in engine.base.calls)
        assertEquals(MailError.Worded(R.string.backup_too_large), model.state.value.alert)
    }

    @Test fun aFileThatIsGoneSaysItCouldNotBeOpened() = runTest {
        val model = LookEngine.model(LookEngine.of(gmail), this)
        assertNull(model.reviewSettingsBackup("gone.json") { throw FileNotFoundException("gone.json: No such file") })
        assertEquals(MailError.Worded(R.string.backup_could_not_open, listOf("gone.json: No such file")), model.state.value.alert)
    }

    @Test fun theSentenceAfterImportingSaysWhatIsLeft() {
        val name = "Nimbra Settings.json"
        val listed: (List<String>) -> String = { it.joinToString(" and ") }
        assertEquals(
            listOf(Words.Resource(R.string.backup_imported, listOf(name))),
            importedSentence(name, BackupReview(listOf("a@x.com"), emptyList(), emptyList()), listed),
        )
        assertEquals(
            listOf(
                Words.Resource(R.string.backup_imported_add_one, listOf(name, "d@x.com")),
                Words.Resource(R.string.backup_sign_in_to, listOf("b@x.com and c@x.com")),
            ),
            importedSentence(name, BackupReview(emptyList(), listOf("b@x.com", "c@x.com"), listOf("d@x.com")), listed),
        )
        assertEquals(
            listOf(Words.Resource(R.string.backup_imported_add_many, listOf(name, "d@x.com and e@x.com"))),
            importedSentence(name, BackupReview(emptyList(), emptyList(), listOf("d@x.com", "e@x.com")), listed),
        )
        assertEquals(
            listOf(Words.Resource(R.string.backup_imported, listOf(name)), Words.Number(R.plurals.backup_filters_skipped, 2)),
            importedSentence(name, BackupReview(listOf("a@x.com"), emptyList(), emptyList(), filtersLeftOut = 2u), listed),
        )
    }

    @Test fun theReviewSaysTheFiltersAnImportAdds() {
        val review = BackupReview(listOf("a@x.com"), emptyList(), emptyList())
        assertEquals(emptyList<Words>(), addedFiltersSentence(review))
        assertEquals(listOf(Words.Number(R.plurals.backup_replace_filters, 3)), addedFiltersSentence(review.copy(filters = 3u)))
        assertEquals(
            listOf(Words.Number(R.plurals.backup_replace_filters, 3), Words.Number(R.plurals.backup_replace_filters_trash, 1)),
            addedFiltersSentence(review.copy(filters = 3u, trashFilters = 1u)),
        )
    }

    // Errors

    @Test fun aCertificateForAnotherNameKeepsTheNameToOffer() {
        val error = MailError.from(NimbraException.CertificateName(true, "mail.example.org", listOf("*.host.net"), "imap.host.net"))
        assertEquals(MailError.CertificateName(true, "mail.example.org", listOf("*.host.net"), "imap.host.net"), error)
        assertEquals(Words.Resource(R.string.certificate_offer_incoming, listOf("imap.host.net")), error.words)
    }
}
