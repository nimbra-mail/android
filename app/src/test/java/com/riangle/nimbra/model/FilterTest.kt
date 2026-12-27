package com.riangle.nimbra.model

import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.FilterProblem
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.message
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import com.riangle.nimbra.model.FilterEngine.Companion.filter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mail filters: their list, their page, what they do to mail already there and to what came while the app was closed (iOS: FiltersTests). */
class FilterTest {
    private fun engine() = FilterEngine(FakeEngine(listOf(gmail, imap)))

    /** Its waits pass at once; a toast stays until a test looks at it. */
    private fun started(engine: FilterEngine, scope: TestScope): AppModel = model(engine, scope).also {
        it.filterSleep = {}
        it.toastSleep = { awaitCancellation() }
        it.start()
        it.showFilters()
        engine.calls.clear()
    }

    private val AppModel.form get() = state.value.filterForm
    private val AppModel.told get() = state.value.toast?.what
    private fun AppModel.ids(account: String = "g1") = state.value.filters[account]?.map { it.id }

    /** A new filter for Gmail, from [from], that stars. */
    private fun AppModel.write(from: String = "ana@example.com"): FilterForm {
        newFilter("g1")
        return form!!.also {
            it.type(it.lines[0], from)
            it.turn(FilterAction.Star, true)
        }
    }

    // The page

    @Test fun aNewFilterStartsWithOneEmptyFromAndTheCursorInIt() = runTest {
        val model = started(engine(), this)
        model.newFilter("g1")
        val form = model.form!!
        assertEquals(listOf(FilterField.From), form.lines.map { it.field })
        assertEquals(form.lines[0].id, form.focus)
        assertEquals("", form.query)
        // An empty From is there already.
        assertFalse(FilterField.From in form.addable)
        form.type(form.lines[0], "ana")
        assertTrue(FilterField.From in form.addable)
    }

    @Test fun valuesOnALineAreOrAndLinesAreAnd() = runTest {
        val form = started(engine(), this).run { newFilter("g1"); form!! }
        form.remove(form.lines[0])
        form.add(FilterField.Subject)
        form.type(form.lines[0], "invoice,")
        assertEquals(listOf("invoice"), form.lines[0].values)
        assertEquals("", form.lines[0].typed)
        // Typed and not yet a tag, it counts.
        form.type(form.lines[0], "receipt")
        form.add(FilterField.Subject)
        form.type(form.lines[1], "december")
        assertEquals("subject:invoice OR subject:receipt subject:december", form.query)
        form.keep(form.lines[0])
        form.add(FilterField.Without)
        form.add(FilterField.Attachment)
        assertFalse(FilterField.Without in form.addable || FilterField.Attachment in form.addable)
        form.type(form.lines[2], "no reply")
        assertEquals("subject:invoice OR subject:receipt subject:december -\"no reply\" has:attachment", form.query)
        // Backspace takes the last value only when nothing is typed.
        assertFalse(form.removeLast(form.lines[1]))
        assertTrue(form.removeLast(form.lines[0]))
        assertEquals(listOf("invoice"), form.lines[0].values)
    }

    @Test fun aFilterMadeFromAMailIsForItsSender() = runTest {
        val engine = engine()
        val model = started(engine, this)
        val key = ThreadKey("g1", "t1")
        val mine = message("m2", from = Person("Ana", "ana@gmail.com"))
        engine.base.threads["t1"] = MailThread("t1", listOf(message("m1", from = Person("Parcelo", "track@parcelo.example.com")), mine))
        val row = row("t1", "g1").copy(subject = "Re: Your parcel arrives tomorrow")
        model._state.value = model._state.value.copy(
            opened = mapOf(key to OpenedThread(row, engine.base.threads["t1"]!!.messages), ThreadKey("g1", "t2") to OpenedThread(row, listOf(mine))),
        )
        // Nobody else wrote in the other.
        assertNull(model.state.value.filterSource(ThreadKey("g1", "t2")))
        assertNull(model.state.value.filterSource(ThreadKey("g1", "t3")))

        model.newFilterLike(key)
        val form = model.form!!
        assertEquals("from:track@parcelo.example.com", form.query)
        assertEquals(listOf("Your", "parcel", "arrives", "tomorrow"), form.source!!.words.words)
        assertFalse(form.showsMore)

        val (from, subject) = form.lines
        form.toggleDomain(from)
        assertEquals(listOf("@parcelo.example.com"), from.values)
        assertEquals("from:@parcelo.example.com", form.query)
        assertTrue(form.takesDomain(from))
        form.toggleDomain(from)
        assertEquals(listOf("track@parcelo.example.com"), from.values)
        assertFalse(form.takesDomain(from))

        form.type(subject, "delivered")
        form.keep(subject)
        form.tap(2, subject)
        form.tap(1, subject)
        // The words tapped are one value, beside those written.
        assertEquals(listOf("delivered", "parcel arrives"), subject.values)
        assertEquals(1..2, form.picked(subject))
        form.tap(1, subject)
        form.tap(2, subject)
        assertEquals(listOf("delivered"), subject.values)
    }

    @Test fun anyoneAtTheDomainTakesOnlyTheSendersPlace() {
        val form = FilterForm("g1", hasLabels = true, source = FilterSource("ana@mail.com", "Hello"))
        val from = form.lines[0]
        form.type(from, "bo@example.com, ")
        form.type(from, "cy@example.com")
        form.toggleDomain(from)
        // What was being typed is kept too.
        assertEquals(listOf("@mail.com", "bo@example.com", "cy@example.com"), from.values)
        assertEquals("", from.typed)
        form.toggleDomain(from)
        assertEquals(listOf("ana@mail.com", "bo@example.com", "cy@example.com"), from.values)
        // The sender was taken away: the domain is added.
        form.remove("ana@mail.com", from)
        form.toggleDomain(from)
        assertEquals(listOf("bo@example.com", "cy@example.com", "@mail.com"), from.values)
        // Typed by hand, in any case, it is the same; the domain alone is not.
        form.remove("@mail.com", from)
        form.type(from, "mail.com")
        assertFalse(form.takesDomain(from))
        form.type(from, "@Mail.com")
        assertTrue(form.takesDomain(from))
    }

    @Test fun aFilterOpenedAndSavedKeepsItsSearchAsItWas() = runTest {
        val engine = engine()
        // Not how it would be written here.
        engine.lists["g1"] = listOf(filter("subject:(a) from:\"ana\" since:15 March 2026 OR -x", id = "f1"))
        val model = started(engine, this)
        model.editFilter("g1", "f1")
        val form = model.form!!
        form.turn(FilterAction.Read, true)
        model.saveFilter(form)
        assertEquals("save g1 f1 subject:(a) from:\"ana\" since:15 March 2026 OR -x", engine.calls.last())
        assertTrue(engine.lists["g1"]!!.single().markRead)
        assertEquals(5L, engine.lists["g1"]!!.single().madeMs)
        assertEquals(Toast.What.FilterSaved(isNew = false), model.told)
        assertNull(model.form)
    }

    // What it does

    @Test fun aFolderTakesMailOutOfTheInboxAndLabelsAreSeveral() = runTest {
        val folders = FilterForm("i1", hasLabels = false)
        folders.turn(FilterAction.Archive, true)
        folders.pick("L1")
        folders.pick("L2")
        assertEquals("L2", folders.made(emptyList()).moveTo)
        assertFalse(folders.made(emptyList()).archive)
        assertTrue(folders.made(emptyList()).labelIds.isEmpty())
        folders.pick(null)
        assertTrue(folders.made(emptyList()).archive)

        val labels = FilterForm("g1", hasLabels = true)
        labels.pick("L1")
        labels.pick("L2")
        assertEquals(listOf("L1", "L2"), labels.made(emptyList()).labelIds)
        assertNull(labels.made(emptyList()).moveTo)
        labels.turn(FilterAction.Archive, true)
        labels.turn(FilterAction.Trash, true)
        val trash = labels.made(emptyList())
        assertTrue(trash.trash && !trash.archive && trash.labelIds.isEmpty())
        // Back as they were.
        labels.turn(FilterAction.Trash, false)
        assertEquals(listOf("L1", "L2"), labels.made(emptyList()).labelIds)
    }

    @Test fun aLabelThatIsGoneGoesOnlyOnceSaved() = runTest {
        val engine = engine()
        engine.lists["g1"] = listOf(filter("from:ana", id = "f1", labelIds = listOf("gone", "L1")), filter("from:bo", id = "f2", labelIds = listOf("L1")))
        val model = started(engine, this)
        val (first, second) = model.state.value.filters["g1"]!!
        assertTrue(model.state.value.isPlaceGone(first, "g1"))
        assertFalse(model.state.value.isPlaceGone(second, "g1"))
        model.editFilter("g1", "f1")
        assertEquals(listOf("gone", "L1"), model.form!!.places)
        model.saveFilter(model.form!!)
        assertEquals(listOf("L1"), engine.lists["g1"]!![0].labelIds)
        // Never said while the account's labels are not known.
        val unknown = model.state.value.copy(mailboxes = emptyMap())
        assertFalse(unknown.isPlaceGone(first, "g1"))
    }

    // The count

    @Test fun theSearchIsCountedOnceItRests() = runTest {
        val engine = engine()
        engine.matching["from:ana"] = 17u
        val model = started(engine, this)
        val rest = CompletableDeferred<Unit>()
        model.filterSleep = { rest.await() }
        model.newFilter("g1")
        val form = model.form!!
        assertEquals(FilterCount.Unknown, form.count)
        for (typed in listOf("a", "an", "ana")) form.type(form.lines[0], typed)
        assertEquals(FilterCount.Counting, form.count)
        rest.complete(Unit)
        assertEquals(listOf("count g1 from:ana"), engine.calls)
        assertEquals(FilterCount.Known(17), form.count)
        // The same search again, as a tag: nothing to ask.
        form.keep(form.lines[0])
        form.turn(FilterAction.Star, true)
        assertEquals(1, engine.calls.size)
    }

    @Test fun aCountForAnotherSearchIsDropped() = runTest {
        val engine = engine()
        engine.matching["from:ana"] = 17u
        engine.matching["from:bo"] = 3u
        val model = started(engine, this)
        model.newFilter("g1")
        val form = model.form!!
        engine.onNetwork = {
            // Changed while the first is on its way: only the second may show.
            form.type(form.lines[0], "bo")
            assertEquals(FilterCount.Known(3), form.count)
        }
        form.type(form.lines[0], "ana")
        assertEquals(FilterCount.Known(3), form.count)
        assertEquals("from:bo", form.query)
    }

    @Test fun nothingIsSaidOfASearchThatIsRefusedOrNotCounted() = runTest {
        val engine = engine()
        engine.problems["is:unread"] = FilterProblem.MATCHES_EVERYTHING
        val model = started(engine, this)
        model.newFilter("g1")
        val form = model.form!!
        form.remove(form.lines[0])
        form.add(FilterField.Words)
        form.type(form.lines[0], "is:unread")
        assertEquals(FilterCount.Unknown, form.count)
        assertTrue(engine.calls.isEmpty())
        engine.fail("count")
        form.type(form.lines[0], "invoice")
        assertEquals(FilterCount.Unknown, form.count)
        engine.matching["receipt"] = 900u
        form.type(form.lines[0], "receipt")
        assertEquals(FilterCount.Known(FilterCount.MOST), form.count)
    }

    @Test fun theMailItCatchesIsListedWithoutTheUsersOwn() = runTest {
        val engine = engine()
        engine.matching["from:ana@example.com"] = 60u
        engine.found = ThreadPage(listOf(row("m:1"), row("m:2", labels = listOf("SENT")), row("m:3")), null)
        val model = started(engine, this)
        val form = model.write()
        model.showCaught(form)
        assertEquals(listOf("m:1", "m:3"), form.caught!!.rows!!.map { it.id })
        assertTrue(form.caught!!.hasMore)
        // Closed before it came: it does not open again.
        engine.onNetwork = { closeCaught(form) }
        model.showCaught(form)
        assertNull(form.caught)
        engine.fail("search")
        model.showCaught(form)
        assertTrue(form.caught!!.failed)
    }

    // Refusals

    @Test fun eachRefusalIsSaidAndGoesAtTheNextChange() = runTest {
        val engine = engine()
        engine.problems["from:unread"] = FilterProblem.MATCHES_EVERYTHING
        engine.problems["from:gmail"] = FilterProblem.ONLY_GMAIL_KNOWS
        val model = started(engine, this)
        model.newFilter("g1")
        val form = model.form!!
        fun refused(): FilterRefusal? {
            model.saveFilter(form)
            return form.refusal
        }
        assertEquals(FilterRefusal.NeedsMatch, refused())
        assertEquals(1, form.refusals)
        assertEquals(FilterRefusal.NeedsMatch, refused())
        assertEquals(2, form.refusals)
        form.type(form.lines[0], "unread")
        assertNull(form.refusal)
        assertEquals(FilterRefusal.NeedsMatch, refused())
        form.type(form.lines[0], "gmail")
        assertEquals(FilterRefusal.CannotUse, refused())
        form.type(form.lines[0], "é".repeat(260))
        assertEquals(FilterRefusal.CannotUse, refused())
        form.type(form.lines[0], "ana")
        assertEquals(FilterRefusal.NeedsAction, refused())
        form.turn(FilterAction.Star, true)
        assertNull(form.refusal)
        engine.most = 0
        assertEquals(FilterRefusal.TooMany, refused())
        engine.most = 200
        engine.fail("save", NimbraException.Failed("No room."))
        assertEquals(FilterRefusal.NotSaved, refused())
        assertSame(form, model.form)
        assertTrue(engine.lists.isEmpty())
        assertNull(refused())
        assertEquals(1, engine.lists["g1"]!!.size)
    }

    // Saving, and the mail already there

    @Test fun aDoubleTapSavesOnce() = runTest {
        val engine = engine()
        val model = started(engine, this)
        val form = model.write()
        model.saveFilter(form)
        model.saveFilter(form)
        assertEquals(1, engine.calls.count { it.startsWith("save") })
        assertEquals(listOf("n1"), model.ids())
        assertEquals(Toast.What.FilterSaved(isNew = true), model.told)
        assertNull(model.form)
    }

    @Test fun appliedToMailAlreadyThereOnceSaved() = runTest {
        val engine = engine()
        engine.matching["from:ana@example.com"] = 3u
        engine.applied = 3u
        val model = started(engine, this)
        val form = model.write()
        form.alsoExisting = true
        engine.base.calls.clear()
        engine.onNetwork = {
            // The page is closed and the toast says it goes on.
            assertNull(model.form)
            assertEquals(Toast.What.FilterSaved(isNew = true, applying = true), model.told)
        }
        model.saveFilter(form)
        assertEquals(listOf("save g1 new from:ana@example.com", "apply g1 n1"), engine.calls.takeLast(2))
        assertEquals(Toast.What.FilterDone(3), model.told)
        assertTrue(engine.base.calls.toString(), engine.base.calls.any { it.startsWith("refreshMailbox g1") })
        assertTrue(engine.base.calls.any { it == "cachedCounts g1" })
    }

    @Test fun aFilterThatCouldNotBeAppliedStays() = runTest {
        val engine = engine()
        engine.matching["from:ana@example.com"] = 3u
        val model = started(engine, this)
        for (error in listOf(NimbraException.Offline(), NimbraException.Failed("The filter could not be applied."))) {
            val form = model.write()
            form.alsoExisting = true
            engine.fail("apply", error)
            model.saveFilter(form)
            assertEquals(Toast.What.FilterNotApplied, model.told)
        }
        assertEquals(2, engine.lists["g1"]!!.size)
        // Nothing matched any more once it was applied: no failure, only saved.
        val none = model.write()
        none.alsoExisting = true
        engine.calls.clear()
        model.saveFilter(none)
        assertTrue(engine.calls.any { it.startsWith("apply") })
        assertEquals(Toast.What.FilterSaved(isNew = true), model.told)
        // Nothing there matches: only saved.
        val form = model.write("bo")
        form.alsoExisting = true
        engine.calls.clear()
        model.saveFilter(form)
        assertFalse(engine.calls.any { it.startsWith("apply") })
        assertEquals(Toast.What.FilterSaved(isNew = true), model.told)
    }

    @Test fun anAccountGoneMeanwhileTakesItsFiltersAndTheirPage() = runTest {
        val engine = engine()
        engine.lists["g1"] = listOf(filter("from:ana", id = "f1"))
        val model = started(engine, this)
        val form = model.write()
        engine.base.accountList = listOf(imap)
        model.reloadAccounts()
        assertNull(model.form)
        assertNull(model.state.value.filters["g1"])
        engine.calls.clear()
        model.saveFilter(form)
        assertTrue(engine.calls.isEmpty())

        // Gone while its filter is being applied: nothing more is said.
        engine.base.accountList = listOf(gmail, imap)
        model.reloadAccounts()
        engine.matching["from:bo"] = 1u
        engine.applied = 1u
        val other = model.write("bo")
        other.alsoExisting = true
        engine.onNetwork = { model._state.value = model.state.value.copy(allAccounts = listOf(imap)) }
        model.saveFilter(other)
        assertNull(model.told)
    }

    // Deleting

    @Test fun undoPutsADeletedFilterBackInItsPlace() = runTest {
        val engine = engine()
        engine.lists["g1"] = listOf(filter("a", id = "f1"), filter("b", id = "f2"), filter("c", id = "f3"))
        val model = started(engine, this)
        model.editFilter("g1", "f2")
        model.deleteFilter("g1", "f2")
        assertNull(model.form)
        assertEquals(listOf("f1", "f3"), model.ids())
        assertEquals(Toast.What.FilterDeleted, model.told)
        // For its account, whatever is shown since.
        model.selectAccount("i1")
        model.undoToast()
        assertEquals(listOf("delete g1 f2", "save g1 new b", "move g1 n1 1"), engine.calls.filterNot { it.startsWith("count") || it.startsWith("sweep") })
        assertEquals(listOf("f1", "n1", "f3"), model.ids())
        assertEquals("b", model.state.value.filters["g1"]!![1].query)
    }

    @Test fun aFilterThatCouldNotBeDeletedIsBackAndSaysSo() = runTest {
        val engine = engine()
        engine.lists["g1"] = listOf(filter("a", id = "f1"), filter("b", id = "f2"))
        val model = started(engine, this)
        engine.fail("delete", NimbraException.Failed("No."))
        model.deleteFilter("g1", "f1")
        assertEquals(listOf("f1", "f2"), model.ids())
        assertNotNull(model.state.value.alert)
        assertNull(model.told)
        // The Undo that fails says so too.
        model.deleteFilter("g1", "f1")
        engine.fail("save", NimbraException.Failed("No."))
        model.undoToast()
        assertEquals(Toast.What.FilterNotSaved, model.told)
        assertEquals(listOf("f2"), model.ids())
    }

    // New mail, and a backup

    @Test fun whatCameWhileClosedIsFilteredOnceForEachAccount() = runTest {
        val engine = engine()
        engine.swept["g1"] = 2u
        val model = started(engine, this)
        engine.base.calls.clear()
        engine.fail("sweep")
        model.sweepFilters()
        model.sweepFilters()
        // The first try failed, offline: that account alone is asked again.
        assertEquals(listOf("sweep g1", "sweep i1", "sweep g1"), engine.calls)
        assertEquals(1, engine.base.calls.count { it == "refreshMailbox g1 ${Mailbox.Inbox.routeId}" })
        assertEquals(0, engine.base.calls.count { it.startsWith("refreshMailbox i1") })
        model.sweepFilters()
        assertEquals(3, engine.calls.size)
    }

    @Test fun anAccountTurnedOnAgainIsFilteredAgain() = runTest {
        val engine = engine()
        val model = started(engine, this)
        model.sweepFilters()
        assertTrue(model.turnOffAccountNow("g1"))
        model.turnOnAccountNow("g1")
        engine.calls.clear()
        model.sweepFilters()
        assertEquals(listOf("sweep g1"), engine.calls)
    }

    @Test fun mailFilteredAsItCameIsListedAgain() = runTest {
        val engine = engine()
        engine.sync = engine.sync.copy(changedThreads = listOf("t1"))
        val model = started(engine, this)
        val refreshed = "refreshMailbox g1 ${Mailbox.Inbox.routeId}"
        engine.base.calls.clear()
        model.checkForNewMail(canAsk = false)
        // Without filters, nothing was changed after the list.
        assertEquals(0, engine.base.calls.count { it == refreshed })
        engine.lists["g1"] = listOf(filter("a", id = "f1"))
        model.checkForNewMail(canAsk = false)
        assertEquals(1, engine.base.calls.count { it == refreshed })
        // Away, no list shows: it is listed on coming back.
        model.inBackground = true
        model.checkForNewMail(canAsk = false)
        assertEquals(1, engine.base.calls.count { it == refreshed })
    }

    @Test fun newMailNotifiesBeforeWhatWasFilteredIsListedAgain() = runTest {
        val engine = FilterEngine(FakeEngine(listOf(gmail)))
        engine.lists["g1"] = listOf(filter("a", id = "f1"))
        engine.sync = NotifyEngine.news(listOf("t1"))
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val model = notifyingModel(engine, this, notifier)
        model.start()
        model.loadNotificationSettings()
        engine.base.calls.clear()
        val refreshed = "refreshMailbox g1 ${Mailbox.Inbox.routeId}"
        notifier.onPost = { assertFalse(refreshed in engine.base.calls) }
        model.checkForNewMail(canAsk = false)
        assertEquals(listOf("acct:g1:t1"), notifier.shown.map { it.id })
        assertTrue(refreshed in engine.base.calls)
    }

    @Test fun anImportedBackupsFiltersShow() = runTest {
        val engine = engine()
        val model = started(engine, this)
        assertEquals(emptyList<String>(), model.ids("i1"))
        model.importSettingsBackup(PendingBackupImport("Nimbra Settings.json", "{}".encodeToByteArray(), BackupReview(emptyList(), emptyList(), emptyList())))
        assertEquals(listOf("b1"), model.ids("i1"))
        assertEquals(1, model.state.value.filterCount)
    }

    // The sample mail

    @Test fun theSampleCountsAndAppliesItsFilters() = runTest {
        val engine = SampleEngine()
        val work = SampleData.work.id
        assertEquals(2, engine.filters(work).size)
        assertEquals(1, engine.filters(SampleData.personal.id).size)
        assertEquals(1u, engine.countFilterMatches(work, "from:linear.app"))
        assertEquals(1u, engine.countFilterMatches(work, "from:@linear.app"))
        assertEquals(1u, engine.countFilterMatches(work, "subject:payout OR subject:nothing"))
        // The user's own message there is not one of them.
        assertEquals(6u, engine.countFilterMatches(work, "subject:\"website copy\""))
        val saved = engine.saveFilter(work, filter("from:linear.app", star = true, archive = true))
        assertEquals(1u, engine.applyFilter(work, saved))
        assertFalse(engine.cachedThreads(work, Mailbox.Inbox).any { it.id == "issues" })
        assertTrue(engine.cachedThreads(work, Mailbox.Starred).any { it.id == "issues" })
        assertEquals(FilterProblem.MATCHES_EVERYTHING, engine.filterProblem(work, filter("is:unread")))
        assertEquals(FilterProblem.ONLY_GMAIL_KNOWS, engine.filterProblem(work, filter("category:promotions")))
        assertEquals(FilterProblem.NO_ACTION, engine.filterProblem(work, filter("a", star = false)))
    }
}
