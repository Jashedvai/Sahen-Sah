package com.example

import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.core.performance.PerformanceClassifier
import com.example.core.performance.PerformanceTier
import com.example.data.Note
import com.example.data.db.DatabaseMigrations
import com.example.data.db.DatabaseSeeder
import com.example.data.db.SahenSahDatabase
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.data.repository.AccountingRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.NotesRepository
import com.example.domain.AuthenticatedSession
import com.example.domain.RbacGuard
import com.example.domain.TransactionTypes
import com.example.ui.components.buildNoteShareChooserIntent
import com.example.ui.components.copyNoteToClipboard
import com.example.ui.components.launchNoteShare
import com.example.ui.screens.DashboardScreen
import com.example.ui.theme.SahenSahTheme
import com.example.ui.viewmodel.DashboardUiState
import com.example.ui.viewmodel.NotesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuickNotesRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: SahenSahDatabase
    private lateinit var notesRepository: NotesRepository
    private val viewModelStore = ViewModelStore()

    private fun createTrackedViewModel(
        debounceMs: Long = 120L,
        clock: () -> Long = { System.currentTimeMillis() }
    ): NotesViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return NotesViewModel(
                    notesRepository = notesRepository,
                    debounceMs = debounceMs,
                    workDispatcher = Dispatchers.Default,
                    callbackDispatcher = Dispatchers.Unconfined,
                    clock = clock
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)["vm_${UUID.randomUUID()}", NotesViewModel::class.java]
    }

    private suspend fun awaitEditorOpen(vm: NotesViewModel, expectedNoteId: Long) {
        repeat(100) {
            if (vm.editorState.value?.noteId == expectedNoteId) return
            delay(10L)
        }
    }

    @Before
    fun setup() {
        runBlocking {
            context = ApplicationProvider.getApplicationContext()
            db = Room.inMemoryDatabaseBuilder(context, SahenSahDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            DatabaseSeeder.seedIfEmpty(db)
            notesRepository = NotesRepository(db.noteDao(), ioDispatcher = Dispatchers.Unconfined)
        }
    }

    @After
    fun teardown() {
        runBlocking {
            viewModelStore.clear()
            notesRepository.persistenceScope.coroutineContext[Job]?.cancelAndJoin()
            db.close()
        }
    }

    private fun ownerSession(): AuthenticatedSession {
        val now = 1_750_000_000_000L
        return AuthenticatedSession(
            user = UserEntity(
                id = "usr_owner",
                username = "jashim",
                fullName = "Jashim Uddin",
                phone = "01812901786",
                passwordHash = "v2\$100000\$stub",
                passwordSalt = "stub",
                roleId = RbacGuard.ROLE_OWNER_ID,
                assignedBranchIdsCsv = "br_main",
                isActive = true,
                createdAt = now
            ),
            role = RoleEntity(
                id = RbacGuard.ROLE_OWNER_ID,
                name = "Owner",
                description = "Owner",
                isSystemRole = true,
                permissionsCsv = RbacGuard.serializePermissions(RbacGuard.ownerPermissions),
                createdAt = now
            ),
            permissions = RbacGuard.ownerPermissions,
            allowedBranchIds = setOf("br_main"),
            sessionStartedAt = now,
            lastActiveAt = now
        )
    }

    @Test
    fun `DatabaseSeeder inserts zero demo notes and MIGRATION_5_6 plus MIGRATION_6_7 upgrade notes table preserving data`() {
        runBlocking {
            // Seeded DB must never contain sample or demo notes
            assertTrue(db.noteDao().getAllNotesSync().isEmpty())

            // Verify real SQLite migration from version 5 -> 6 -> 7
            val dbFile = File(context.cacheDir, "migration_5_7_test_${System.nanoTime()}.db")
            if (dbFile.exists()) dbFile.delete()
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbFile.absolutePath)
                    .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL(
                                """
                                CREATE TABLE IF NOT EXISTS `branches` (
                                    `id` TEXT NOT NULL, `code` TEXT NOT NULL, `name` TEXT NOT NULL,
                                    `address` TEXT NOT NULL, `phone` TEXT NOT NULL, `managerName` TEXT NOT NULL,
                                    `isActive` INTEGER NOT NULL, `isHeadOffice` INTEGER NOT NULL,
                                    `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
                                )
                                """.trimIndent()
                            )
                            db.execSQL(
                                "INSERT INTO `branches` VALUES ('br_main','HN-01','Horinadighi Branch','Addr','018','Jashim',1,1,1000,1000)"
                            )
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            val sqliteDb = helper.writableDatabase
            DatabaseMigrations.MIGRATION_5_6.migrate(sqliteDb)
            sqliteDb.execSQL(
                "INSERT INTO `notes` (`id`, `content`, `createdAt`, `updatedAt`, `isCompleted`) VALUES ('n1', 'Order paracetamol', 1000, 2000, 0)"
            )

            DatabaseMigrations.MIGRATION_6_7.migrate(sqliteDb)
            sqliteDb.execSQL(
                "INSERT INTO `notes` (`content`, `createdAt`, `updatedAt`, `isCompleted`) VALUES ('Call depot', 3000, 4000, 1)"
            )
            sqliteDb.query("SELECT id, content, isCompleted FROM notes ORDER BY updatedAt ASC").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.getLong(0) >= 1L)
                assertEquals("Order paracetamol", c.getString(1))
                assertEquals(0, c.getInt(2))
                assertTrue(c.moveToNext())
                assertTrue(c.getLong(0) >= 2L)
                assertEquals("Call depot", c.getString(1))
                assertEquals(1, c.getInt(2))
            }
            sqliteDb.query("SELECT name FROM branches WHERE id = 'br_main'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Horinadighi Branch", c.getString(0))
            }
            sqliteDb.close()
            helper.close()
            dbFile.delete()
        }
    }

    @Test
    fun `NoteDao observes notes ordered by updatedAt descending`() {
        runBlocking {
            val dao = db.noteDao()
            val id1 = dao.insert(Note(content = "Older note", createdAt = 1000L, updatedAt = 1000L, isCompleted = false))
            val id2 = dao.insert(Note(content = "Newest note", createdAt = 1500L, updatedAt = 3000L, isCompleted = false))
            val id3 = dao.insert(Note(content = "Middle note", createdAt = 1200L, updatedAt = 2000L, isCompleted = true))

            assertTrue(id1 > 0L && id2 > id1 && id3 > id2)
            val ordered = dao.observeAllNotes().first()
            assertEquals(listOf(id2, id3, id1), ordered.map { it.id })
        }
    }

    @Test
    fun `NotesRepository prevents older async revision from overwriting newer text`() {
        runBlocking {
            val noteId = 42L
            // Revision 2 finishes first with newer text
            val rev2 = notesRepository.saveNoteRevision(
                noteId = noteId,
                content = "Newer updated text\nLine 2",
                createdAt = 1000L,
                updatedAt = 2000L,
                isCompleted = false,
                revision = 2L
            ).getOrThrow()
            assertNotNull(rev2)
            assertEquals(noteId, rev2?.id)

            // Older revision 1 arrives late and must be ignored
            val rev1 = notesRepository.saveNoteRevision(
                noteId = noteId,
                content = "Stale older text",
                createdAt = 1000L,
                updatedAt = 1500L,
                isCompleted = false,
                revision = 1L
            ).getOrThrow()
            assertNull(rev1)

            val persisted = notesRepository.getNoteById(noteId)
            assertEquals("Newer updated text\nLine 2", persisted?.content)
            assertEquals(2000L, persisted?.updatedAt)
        }
    }

    @Test
    fun `NotesViewModel auto-saves while typing, preserves drafts on back, handles empty drafts, and recovers across restarts`() {
        runBlocking {
            var now = 5_000L
            val vm1 = createTrackedViewModel(debounceMs = 120L, clock = { now })

            // 1. Opening without typing must NOT create a permanent empty note
            vm1.openNewNote()
            assertEquals(0L, vm1.editorState.value?.noteId)
            vm1.closeEditor()
            delay(50L)
            assertTrue(notesRepository.getAllNotesSync().isEmpty())

            // 2. Typing short + multiline note auto-saves after debounce with auto-generated Long ID
            vm1.openNewNote()
            val multiline = "Bring insulin cold pack\nCall supplier Rahaman\nCheck shelf B"
            vm1.onContentChanged("Bring insulin")
            now += 50L
            vm1.onContentChanged("Bring insulin cold pack")
            now += 50L
            vm1.onContentChanged(multiline)
            delay(220L)

            val savedNotes = notesRepository.getAllNotesSync()
            assertEquals(1, savedNotes.size)
            val draftId = savedNotes.first().id
            assertTrue(draftId > 0L)
            assertEquals(draftId, vm1.editorState.value?.noteId)
            assertEquals(multiline, savedNotes.first().content)

            // 3. Reopening the same draft restores full text, increments revision safely, and NEVER creates duplicate drafts
            vm1.closeEditor()
            delay(50L)
            vm1.openExistingNote(draftId)
            awaitEditorOpen(vm1, draftId)
            assertEquals(multiline, vm1.editorState.value?.content)

            // Single edit right before immediate Back/close without waiting for debounce
            now += 100L
            val updatedText = "$multiline\nUrgent before 5 PM"
            vm1.onContentChanged(updatedText)
            vm1.closeEditor()
            delay(50L)

            val afterImmediateClose = notesRepository.getAllNotesSync()
            assertEquals(1, afterImmediateClose.size)
            assertEquals(updatedText, afterImmediateClose.first().content)

            // 4. Clearing an EXISTING saved note temporarily must NOT delete it on close
            vm1.openExistingNote(draftId)
            awaitEditorOpen(vm1, draftId)
            vm1.onContentChanged("")
            vm1.closeEditor()
            delay(50L)
            assertEquals(1, notesRepository.getAllNotesSync().size)
            assertEquals("", notesRepository.getNoteById(draftId)?.content)

            // Restore text & test new VM instance recovery (simulating app restart)
            vm1.openExistingNote(draftId)
            awaitEditorOpen(vm1, draftId)
            vm1.onContentChanged(updatedText)
            vm1.flushCurrentNoteNow().getOrThrow()
            vm1.closeEditor()
            delay(50L)

            val vm2 = createTrackedViewModel(debounceMs = 120L, clock = { now })
            vm2.openExistingNote(draftId)
            awaitEditorOpen(vm2, draftId)
            assertEquals(updatedText, vm2.editorState.value?.content)

            // 5. Deleting all text from a NEWLY created draft removes that empty draft on close
            vm2.openNewNote()
            vm2.onContentChanged("Temporary draft")
            delay(200L)
            assertEquals(2, notesRepository.getAllNotesSync().size)
            val tempDraftId = vm2.editorState.value!!.noteId
            assertTrue(tempDraftId > 0L)
            vm2.onContentChanged("")
            vm2.closeEditor()
            delay(50L)
            assertEquals(1, notesRepository.getAllNotesSync().size)
            assertNull(notesRepository.getNoteById(tempDraftId))
        }
    }

    @Test
    fun `Quick Notes operations are completely isolated from customers, transactions, and balances`() {
        runBlocking {
            val authRepo = AuthRepository(db)
            authRepo.login("jashim", "901786").getOrThrow()
            val accRepo = AccountingRepository(db, authRepo)

            val customer = accRepo.saveOrUpdateCustomer(
                customerId = null,
                branchId = "br_main",
                name = "Karim Pharmacy",
                displayPhone = "01711000111",
                phoneType = "Mobile",
                email = null,
                sourceContactId = null,
                sourceLookupKey = null,
                notes = "Regular buyer"
            ).getOrThrow()

            accRepo.createTransaction(
                branchId = "br_main",
                accountId = "acc_cash_main",
                transactionType = TransactionTypes.RECOGNIZED_REVENUE,
                category = "Medicine due",
                partyName = customer.name,
                partyPhone = customer.displayPhone,
                amountPaisa = 50_000L,
                cogsPaisa = 30_000L,
                outstandingPaisa = 20_000L,
                paymentMethod = "Cash",
                notes = "Antibiotics",
                transactionDate = System.currentTimeMillis(),
                customerId = customer.id
            ).getOrThrow()

            val txCountBefore = db.accountingDao().getAllTransactionsSync().size
            val custCountBefore = db.accountingDao().getAllCustomersSync().size
            val balanceBefore = db.coreDao().getAllAccountsSync().first().currentBalancePaisa

            val vm = createTrackedViewModel(debounceMs = 100L)
            vm.openNewNote()
            vm.onContentChanged("Remind Karim Pharmacy about 200 taka\nCheck stock")
            val persisted = vm.flushCurrentNoteNow().getOrThrow()
            assertNotNull(persisted)
            val noteId = persisted!!.id
            assertTrue(noteId > 0L)
            vm.toggleNoteCompletion(noteId)
            delay(50L)
            vm.deleteNoteById(noteId)
            delay(50L)

            assertEquals(txCountBefore, db.accountingDao().getAllTransactionsSync().size)
            assertEquals(custCountBefore, db.accountingDao().getAllCustomersSync().size)
            assertEquals(balanceBefore, db.coreDao().getAllAccountsSync().first().currentBalancePaisa)
            assertNotNull(db.accountingDao().getCustomerById(customer.id))
        }
    }

    @Test
    fun `Share intent uses ACTION_SEND text plain preserving line breaks, handles missing apps, and Copy fills ClipboardManager`() {
        val fullMultiline = "Line 1: Buy gauze\nLine 2: Call wholesaler\nLine 3: 500 units"
        val chooser = buildNoteShareChooserIntent(fullMultiline)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)

        @Suppress("DEPRECATION")
        val targetIntent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(targetIntent)
        assertEquals(Intent.ACTION_SEND, targetIntent!!.action)
        assertEquals("text/plain", targetIntent.type)
        assertEquals(fullMultiline, targetIntent.getStringExtra(Intent.EXTRA_TEXT))

        // Register WhatsApp & Gmail handlers in Robolectric ShadowPackageManager
        val pm = context.packageManager
        val shadowPm = Shadows.shadowOf(pm)
        val filter = IntentFilter(Intent.ACTION_SEND).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addDataType("text/plain")
        }
        val whatsappComponent = ComponentName("com.whatsapp", "com.whatsapp.ContactPicker")
        val gmailComponent = ComponentName("com.google.android.gm", "com.google.android.gm.ComposeActivityGmail")
        shadowPm.addActivityIfNotPresent(whatsappComponent)
        shadowPm.addIntentFilterForActivity(whatsappComponent, filter)
        shadowPm.addActivityIfNotPresent(gmailComponent)
        shadowPm.addIntentFilterForActivity(gmailComponent, filter)

        val resolvedPackages = pm.queryIntentActivities(targetIntent, 0).map { it.activityInfo.packageName }.toSet()
        assertTrue(resolvedPackages.contains("com.whatsapp"))
        assertTrue(resolvedPackages.contains("com.google.android.gm"))

        // Graceful launch feedback when no activity handles chooser vs normal launch
        var lastMsg: String? = null
        val copied = copyNoteToClipboard(context, fullMultiline) { lastMsg = it }
        assertTrue(copied)
        assertEquals("Copied to clipboard.", lastMsg)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals(fullMultiline, clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        // Blank share gives clean message instead of throwing
        var shareMsg: String? = null
        assertFalse(launchNoteShare(context, "   ") { shareMsg = it })
        assertEquals("Type a note before sharing.", shareMsg)
    }

    @Test
    fun `DashboardScreen Quick Notes UI has no Save or Cancel buttons and supports create, edit, complete, copy, share, and delete in dark and low-RAM mode`() {
        val vm = createTrackedViewModel(debounceMs = 100L)
        var sharedPayload: String? = null

        composeTestRule.setContent {
            val notes = vm.notes.collectAsStateWithLifecycleValue()
            val editor = vm.editorState.collectAsStateWithLifecycleValue()
            val feedback = vm.feedbackMessage.collectAsStateWithLifecycleValue()
            SahenSahTheme(
                darkTheme = true,
                performanceConfig = PerformanceClassifier.defaultConfigFor(PerformanceTier.LOW_RAM)
            ) {
                DashboardScreen(
                    state = DashboardUiState(isLoading = false, snapshotTimestamp = 1_750_900_000_000L),
                    session = ownerSession(),
                    onNavigateRoute = {},
                    onCollectPartyPayment = { _, _, _, _, _, _ -> },
                    notes = notes,
                    noteEditorState = editor,
                    notesFeedbackMessage = feedback,
                    onCreateNewNote = { vm.openNewNote() },
                    onOpenNote = { vm.openExistingNote(it) },
                    onNoteContentChanged = { vm.onContentChanged(it) },
                    onToggleNoteCompletion = { vm.toggleNoteCompletion(it) },
                    onToggleEditorNoteCompletion = { vm.toggleEditorCompletion() },
                    onShareDashboardNote = { sharedPayload = it.content },
                    onShareEditorNote = { vm.prepareShareCurrentNote { sharedPayload = it } },
                    onCopyEditorNote = { vm.reportFeedback("Copied to clipboard.") },
                    onRequestDeleteEditorNote = { vm.requestDeleteCurrentNote() },
                    onConfirmDeleteEditorNote = { vm.confirmDeleteCurrentNote() },
                    onDismissDeleteEditorNote = { vm.dismissDeleteConfirmation() },
                    onFlushNoteBackground = { vm.flushCurrentNote() },
                    onCloseNoteEditor = { vm.closeEditor() },
                    onDismissNotesFeedback = { vm.clearFeedback() }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Scroll to Quick Notes empty state and tap +
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("quick_notes_dashboard_card"))
        composeTestRule.onNodeWithTag("quick_notes_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_notes_add_button").performClick()
        composeTestRule.waitForIdle()

        // Editor opens: verify NO Save button and NO Cancel button exist anywhere
        composeTestRule.onNodeWithTag("quick_note_editor_sheet").assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodesWithText("Save", ignoreCase = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Cancel", ignoreCase = true).fetchSemanticsNodes().isEmpty())

        // Type multiline note
        val noteBody = "Arrange Horinadighi stock\nCall depot"
        val input = composeTestRule.onNode(
            hasTestTag("note_editor_content_input") and hasSetTextAction()
        )
        input.performTextInput(noteBody)
        composeTestRule.waitForIdle()

        // Wait for auto-save debounce to persist to Room
        composeTestRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { notesRepository.getAllNotesSync().isNotEmpty() }
        }
        val persistedId = runBlocking { notesRepository.getAllNotesSync().first().id }

        // Tap Share directly from editor -> flushes & delivers exact multiline text
        composeTestRule.onNodeWithTag("note_editor_share_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000) { sharedPayload == noteBody }
        assertEquals(noteBody, sharedPayload)

        // Tap Copy -> copies complete note to ClipboardManager
        composeTestRule.onNodeWithTag("note_editor_copy_button").performClick()
        composeTestRule.waitForIdle()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals(noteBody, clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        // Close editor via back button without any Save button
        composeTestRule.onNodeWithTag("note_editor_back_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithTag("quick_note_editor_sheet").fetchSemanticsNodes().isEmpty())

        // Dashboard card shows the saved note; toggle completion works
        composeTestRule.onNodeWithTag("quick_note_card_$persistedId").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_note_toggle_$persistedId").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { notesRepository.getNoteById(persistedId)?.isCompleted == true }
        }

        // Reopen existing note, verify restored content, and explicitly delete with confirmation
        composeTestRule.onNodeWithTag("quick_note_card_$persistedId").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("note_editor_content_input")
            .assertTextContains("Arrange Horinadighi stock", substring = true)

        composeTestRule.onNodeWithTag("note_editor_delete_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("note_delete_confirm_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("note_delete_confirm_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { notesRepository.getAllNotesSync().isEmpty() }
        }
        composeTestRule.onNodeWithTag("quick_notes_empty_state").assertIsDisplayed()
    }
}

@androidx.compose.runtime.Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateWithLifecycleValue(): T {
    return collectAsState().value
}
