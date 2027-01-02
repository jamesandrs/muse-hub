package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalDao
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalRuleEntity
import com.bidunnn.musehub.core.database.ApprovalSource
import com.bidunnn.musehub.core.database.AuditEventEntity
import com.bidunnn.musehub.core.database.AuthState
import com.bidunnn.musehub.core.database.AutoApproveLevel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApprovalCoordinatorTest {

    private class FakeAccountDao(accounts: List<AccountEntity>) : AccountDao {
        private val map = accounts.associateBy { it.id }.toMutableMap()
        private val flow = MutableStateFlow(map.values.toList())

        override fun observeAll(): Flow<List<AccountEntity>> = flow
        override fun observeById(id: String): Flow<AccountEntity?> = MutableStateFlow(map[id])
        override suspend fun getAll(): List<AccountEntity> = map.values.toList()
        override suspend fun getById(id: String): AccountEntity? = map[id]
        override suspend fun upsert(entity: AccountEntity) { map[entity.id] = entity }
        override suspend fun upsertAll(entities: List<AccountEntity>) { entities.forEach { map[it.id] = it } }
        override suspend fun deleteById(id: String) { map.remove(id) }
        override suspend fun deleteByIds(ids: List<String>) { ids.forEach { map.remove(it) } }
        override suspend fun setSleeping(id: String, sleeping: Boolean) { map[id]?.let { map[id] = it.copy(isSleeping = sleeping) } }
        override suspend fun setPinned(id: String, pinned: Boolean) { map[id]?.let { map[id] = it.copy(isPinnedKeepAlive = pinned) } }
        override suspend fun setWatched(id: String, watched: Boolean) { map[id]?.let { map[id] = it.copy(isWatched = watched) } }
        override suspend fun updateChatState(id: String, url: String, snippet: String, activeMs: Long) = Unit
        override suspend fun updateQuota(id: String, pct: Int?, bonus: String?, resetMs: Long?, fetchedMs: Long) = Unit
        override suspend fun updateAuthState(id: String, state: AuthState) = Unit
        override suspend fun updateAvatar(id: String, avatarUri: String?) = Unit
        override suspend fun updateAvatarSuccess(id: String, localPath: String, sourceUrl: String?, source: String, fetchedAtMs: Long) = Unit
        override suspend fun updateAvatarFailure(id: String, failedAtMs: Long, failureCount: Int) = Unit
    }

    private class FakeApprovalDao : ApprovalDao {
        val rules = mutableListOf<ApprovalRuleEntity>()
        val audits = mutableListOf<AuditEventEntity>()
        private val auditFlow = MutableStateFlow<List<AuditEventEntity>>(emptyList())

        override fun observeRules(accountId: String): Flow<List<ApprovalRuleEntity>> =
            MutableStateFlow(rules.filter { it.accountId == accountId })

        var failGetRulesOnce = false

        override suspend fun getRules(accountId: String): List<ApprovalRuleEntity> {
            if (failGetRulesOnce) {
                failGetRulesOnce = false
                error("boom")
            }
            return rules.filter { it.accountId == accountId }
        }

        override suspend fun getAllRules(): List<ApprovalRuleEntity> = rules.toList()
        override suspend fun getRulesForAccounts(accountIds: List<String>): List<ApprovalRuleEntity> =
            rules.filter { it.accountId in accountIds }

        override suspend fun upsertRule(rule: ApprovalRuleEntity) {
            rules.removeAll {
                it.id == rule.id ||
                    (it.accountId == rule.accountId && it.category == rule.category && it.hostPattern == rule.hostPattern)
            }
            rules.add(rule)
        }

        override suspend fun upsertRules(rules: List<ApprovalRuleEntity>) { rules.forEach { upsertRule(it) } }
        override suspend fun deleteRule(id: String) { rules.removeAll { it.id == id } }
        override suspend fun deleteRulesForAccounts(accountIds: List<String>) { rules.removeAll { it.accountId in accountIds } }

        override suspend fun insertAuditIgnore(event: AuditEventEntity): Long {
            if (audits.any { it.approvalId == event.approvalId }) return -1
            audits.add(event)
            auditFlow.value = audits.sortedByDescending { it.timestampMs }
            return 1
        }

        override fun observeRecentAudit(limit: Int): Flow<List<AuditEventEntity>> = auditFlow

        override suspend fun markTrustRevoked(id: String) {
            val idx = audits.indexOfFirst { it.id == id }
            if (idx >= 0) audits[idx] = audits[idx].copy(createdTrustRule = false, outcomeStatus = "trust_revoked")
        }

        override suspend fun updateAuditOutcome(
            approvalId: String,
            decision: ApprovalDecision,
            source: ApprovalSource,
            outcomeStatus: String,
            errorDetail: String?,
            durationMs: Long?,
            timestampMs: Long,
            createdTrustRule: Boolean,
            trustRuleId: String?,
            trustRuleScope: String?,
            buttonMatched: String?,
        ) {
            val idx = audits.indexOfFirst { it.approvalId == approvalId }
            if (idx >= 0) {
                audits[idx] = audits[idx].copy(
                    decision = decision,
                    source = source,
                    outcomeStatus = outcomeStatus,
                    errorDetail = errorDetail,
                    durationMs = durationMs,
                    timestampMs = timestampMs,
                    createdTrustRule = createdTrustRule,
                    trustRuleId = trustRuleId,
                    trustRuleScope = trustRuleScope,
                    buttonMatched = buttonMatched,
                )
            }
        }
    }

    private class Harness(
        val coordinator: ApprovalCoordinator,
        val approvalDao: FakeApprovalDao,
        val pendingStore: PendingApprovalStore,
        val eventBus: ApprovalEventBus,
        val executions: MutableList<Pair<String, ButtonOption>>,
        val appStateTracker: AppStateTracker,
    )

    private fun account(id: String = "acc_1", level: AutoApproveLevel = AutoApproveLevel.L3_AUTO) = AccountEntity(
        id = id,
        displayName = "Research",
        profileKey = "mh_$id",
        autoApproveLevel = level,
        createdAtMs = 1L,
    )

    private fun request(
        id: String,
        accountId: String = "acc_1",
        toolAction: String = "Delete a GitHub file",
        repository: String? = "jamesandrs/9router-rs",
        branchRef: String? = "main",
        targetPath: String? = "docs/DEVICE-AB.md",
        category: ApprovalCategory = ApprovalCategory.ACTION,
        targetHost: String = "github.com",
        summary: String = listOfNotNull(toolAction, repository, branchRef, targetPath).joinToString(" · "),
        detectedAtMs: Long = 0L,
        appState: AppState = AppState.FOREGROUND,
        visibilityState: String = "visible",
        queuePosition: Int? = null,
        queueTotal: Int? = null,
        checkout: Boolean = false,
        permanentDelete: Boolean = false,
        buttons: List<ButtonOption> = listOf(ButtonOption.ALLOW_ONCE, ButtonOption.ALWAYS_ALLOW, ButtonOption.DENY),
        buttonLabels: Map<ButtonOption, String> = mapOf(
            ButtonOption.ALLOW_ONCE to "Allow",
            ButtonOption.ALWAYS_ALLOW to "Always allow",
            ButtonOption.DENY to "Deny",
        ),
    ) = ApprovalRequest(
        approvalId = id,
        accountId = accountId,
        category = category,
        targetHost = targetHost,
        summary = summary,
        availableButtons = buttons,
        isCheckoutOrPurchase = checkout,
        isPermanentDelete = permanentDelete,
        detectedAtMs = detectedAtMs,
        toolAction = toolAction,
        repository = repository,
        branchRef = branchRef,
        targetPath = targetPath,
        buttonLabels = buttonLabels,
        appState = appState,
        visibilityState = visibilityState,
        queuePosition = queuePosition,
        queueTotal = queueTotal,
    )

    private fun TestScope.harness(
        accounts: List<AccountEntity> = listOf(account()),
        resultProvider: () -> Boolean = { true },
    ): Harness {
        val accountDao = FakeAccountDao(accounts)
        val approvalDao = FakeApprovalDao()
        val pendingStore = PendingApprovalStore()
        val eventBus = ApprovalEventBus()
        val tracker = AppStateTracker()
        val executions = mutableListOf<Pair<String, ButtonOption>>()
        val coordinator = ApprovalCoordinator(
            accountDao = accountDao,
            approvalDao = approvalDao,
            pendingStore = pendingStore,
            levelCache = ApprovalLevelCache(),
            eventBus = eventBus,
            appStateTracker = tracker,
        )
        coordinator.testScope = backgroundScope
        coordinator.onExecuteInWebView = { _, approvalId, button, onResult ->
            executions += approvalId to button
            onResult(resultProvider())
        }
        return Harness(coordinator, approvalDao, pendingStore, eventBus, executions, tracker)
    }

    @Test fun fourSerialModalCardsResolveAndWriteAuditRows() = runTest {
        val h = harness()
        val cards = listOf(
            request("ap_1", targetPath = "docs/DEVICE-AB.md", detectedAtMs = 0L),
            request("ap_2", targetPath = "src/app/index.ts", detectedAtMs = 8_000L),
            request("ap_3", targetPath = "README.md", detectedAtMs = 16_000L),
            request(
                "ap_4",
                toolAction = "List commits on GitHub",
                category = ApprovalCategory.CONNECTOR_READ,
                repository = null,
                branchRef = null,
                targetPath = null,
                summary = "List commits on GitHub",
                detectedAtMs = 24_000L,
            ),
        )
        cards.forEach { h.coordinator.handleCardDetected(it) }
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(4, h.executions.size)
        assertEquals(4, h.approvalDao.audits.size)
        val audits = h.approvalDao.audits
        assertEquals(3, audits.count { it.category == ApprovalCategory.ACTION })
        assertEquals(1, audits.count { it.category == ApprovalCategory.CONNECTOR_READ })
        assertTrue(audits.all { it.targetHost == "github.com" })
        assertEquals(setOf("docs/DEVICE-AB.md", "src/app/index.ts", "README.md"), audits.mapNotNull { it.targetPath }.toSet())
        assertTrue(audits.all { it.toolAction.isNotBlank() })
        assertTrue(audits.none { it.summary.contains("secret", ignoreCase = true) })
    }

    @Test fun threeStackedCardsDrainSequentiallyInOrder() = runTest {
        val h = harness()
        val cards = (1..3).map { i ->
            request(
                "stack_$i",
                targetPath = "docs/DEVICE-$i.md",
                detectedAtMs = i * 100L,
                queuePosition = i,
                queueTotal = 3,
            )
        }
        cards.forEach { h.coordinator.handleCardDetected(it) }
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf("stack_1", "stack_2", "stack_3"), h.executions.map { it.first })
        assertEquals(3, h.approvalDao.audits.size)
        assertEquals(
            listOf(1, 2, 3),
            h.approvalDao.audits.sortedBy { it.approvalId }.map { it.queuePosition },
        )
    }

    @Test fun blockedCardsLogBlockedAndDoNotStallSafeCards() = runTest {
        val h = harness()
        h.coordinator.handleCardDetected(
            request(
                "pay_1",
                category = ApprovalCategory.CHECKOUT,
                targetHost = "stripe.com",
                toolAction = "Complete checkout",
                summary = "Complete checkout",
                targetPath = null,
                checkout = true,
            ),
        )
        h.coordinator.handleCardDetected(
            request(
                "perm_1",
                category = ApprovalCategory.PERMANENT_DELETE,
                toolAction = "Permanently delete repository",
                summary = "Permanently delete repository",
                targetPath = null,
                permanentDelete = true,
            ),
        )
        h.coordinator.handleCardDetected(request("safe_1", targetPath = "a.md"))
        h.coordinator.handleCardDetected(request("safe_2", targetPath = "b.md"))
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(2, h.approvalDao.audits.count { it.decision == ApprovalDecision.BLOCKED })
        assertEquals(
            2,
            h.approvalDao.audits.count {
                it.decision == ApprovalDecision.ALLOW || it.decision == ApprovalDecision.ALWAYS_ALLOW
            },
        )
        assertEquals(setOf("safe_1", "safe_2"), h.executions.map { it.first }.toSet())
        assertEquals(2, h.approvalDao.audits.count { it.outcomeStatus == "blocked" })
    }

    @Test fun collisionDedupeKeepsDistinctRowsAndBlocksRepeatExecution() = runTest {
        val h = harness()
        h.coordinator.handleCardDetected(request("ap_a", targetPath = "changelog.md", detectedAtMs = 0L))
        h.coordinator.handleCardDetected(request("ap_b", targetPath = "docs/changelog.md", detectedAtMs = 100L))
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(2, h.executions.size)
        assertEquals(2, h.approvalDao.audits.size)

        h.coordinator.handleCardDetected(request("ap_a", targetPath = "changelog.md", detectedAtMs = 30_000L))
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(2, h.executions.size)
        assertEquals(2, h.approvalDao.audits.size)
    }

    @Test fun backgroundRequestAutoApprovesAndPersistsState() = runTest {
        val h = harness()
        h.appStateTracker.onBackground()
        h.coordinator.handleCardDetected(
            request("bg_1", appState = AppState.BACKGROUND, visibilityState = "hidden", targetPath = "bg.md"),
        )
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(1, h.executions.size)
        val row = h.approvalDao.audits.single()
        assertEquals("background", row.appState)
        assertEquals("hidden", row.visibilityState)
    }

    @Test fun emitsResolvedEventsOncePerResolution() = runTest {
        val h = harness()
        val events = mutableListOf<ApprovalResolvedEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            h.eventBus.events.collect { events += it }
        }

        h.coordinator.handleCardDetected(request("ap_auto", targetPath = "a.md"))
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(
            ResolutionSource.AUTO_APPROVE,
            events.single { it.approvalId == "ap_auto" }.resolutionSource,
        )

        h.coordinator.onCardGone("acc_1", "ap_auto")
        runCurrent()
        assertEquals(1, events.count { it.approvalId == "ap_auto" })

        h.pendingStore.upsert(
            PendingApproval(request("ap_pending", targetPath = "p.md"), "Research", false, "watch", allowQuickActions = true),
        )
        h.coordinator.onCardGone("acc_1", "ap_pending")
        runCurrent()
        assertEquals(
            ResolutionSource.DOM_GONE,
            events.single { it.approvalId == "ap_pending" }.resolutionSource,
        )
        assertNull(h.pendingStore.find("ap_pending"))
    }

    @Test fun manualDenyEmitsManualDenyAndWritesAudit() = runTest {
        val h = harness(accounts = listOf(account(level = AutoApproveLevel.L1_WATCH)))
        val events = mutableListOf<ApprovalResolvedEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            h.eventBus.events.collect { events += it }
        }
        h.coordinator.handleCardDetected(request("watch_1", targetPath = "w.md"))
        advanceTimeBy(5_000)
        runCurrent()
        assertTrue(h.executions.isEmpty())
        assertNotNull(h.pendingStore.find("watch_1"))

        h.coordinator.resolveManually("watch_1", ApprovalDecision.DENY, TriggerSource.MANUAL_UI)
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(listOf("watch_1" to ButtonOption.DENY), h.executions)
        val row = h.approvalDao.audits.single()
        assertEquals(ApprovalDecision.DENY, row.decision)
        assertEquals("manual_ui", row.triggerSource)
        assertEquals(ApprovalSource.MANUAL, row.source)
        assertEquals(
            ResolutionSource.MANUAL_DENY,
            events.single { it.approvalId == "watch_1" }.resolutionSource,
        )
    }

    @Test fun manualAlwaysAllowCreatesTrustRuleAndRevokeRemovesIt() = runTest {
        val h = harness(accounts = listOf(account(level = AutoApproveLevel.L0_OFF)))
        h.coordinator.handleCardDetected(request("tr_1", targetPath = "docs/x.md"))
        advanceTimeBy(1_000)
        runCurrent()
        assertNotNull(h.pendingStore.find("tr_1"))

        h.coordinator.resolveManually("tr_1", ApprovalDecision.ALWAYS_ALLOW, TriggerSource.MANUAL_UI)
        advanceTimeBy(2_000)
        runCurrent()

        val rules = h.approvalDao.getRules("acc_1")
        assertTrue(
            rules.any {
                it.hostPattern == "github.com" &&
                    it.category == ApprovalCategory.ACTION &&
                    it.decision == ApprovalDecision.ALWAYS_ALLOW
            },
        )
        val row = h.approvalDao.audits.single()
        assertTrue(row.createdTrustRule)
        assertNotNull(row.trustRuleId)
        assertTrue(row.trustRuleScope!!.contains("ACTION · github.com"))
        assertEquals("Always allow", row.buttonMatched)

        h.coordinator.revokeTrust(row)
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(h.approvalDao.getRules("acc_1").isEmpty())
        assertFalse(h.approvalDao.audits.single().createdTrustRule)
    }

    @Test fun auditRowsAndDiagnosticJsonNeverContainSecretsOrContent() = runTest {
        val h = harness()
        val secrets = listOf("ses_abc123", "tok_999", "hunter2", "aB3dE6gH-12345678-abcdefgh", "secret body")
        val dirty = "Delete a GitHub file hatch_sess=ses_abc123 Authorization: Bearer tok_999 " +
            "password=hunter2 Content: secret body key aB3dE6gH-12345678-abcdefgh"
        h.coordinator.handleCardDetected(
            request("priv_1", toolAction = dirty, summary = dirty, targetPath = "docs/x.md"),
        )
        advanceTimeBy(5_000)
        runCurrent()

        val row = h.approvalDao.audits.single()
        val json = AuditDiagnosticFormatter.toJson(row)
        secrets.forEach { secret ->
            assertFalse("audit toolAction leaked $secret", row.toolAction.contains(secret))
            assertFalse("audit summary leaked $secret", row.summary.contains(secret))
            assertFalse("diagnostic json leaked $secret", json.contains(secret))
        }
    }

    @Test fun failedExecutionWritesFailedRowKeepsPendingAndManualRetryUpdatesRow() = runTest {
        var succeed = false
        val h = harness(resultProvider = { succeed })
        h.coordinator.handleCardDetected(request("fail_1", targetPath = "docs/f.md"))
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(1, h.executions.size)
        assertEquals(1, h.approvalDao.audits.size)
        val failed = h.approvalDao.audits.single()
        assertEquals(ApprovalDecision.FAILED, failed.decision)
        assertEquals("failed", failed.outcomeStatus)
        assertEquals("button_not_found_or_detached", failed.errorDetail)
        assertNotNull(h.pendingStore.find("fail_1"))

        succeed = true
        h.coordinator.resolveManually("fail_1", ApprovalDecision.ALLOW, TriggerSource.MANUAL_UI)
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(2, h.executions.size)
        assertEquals(1, h.approvalDao.audits.size)
        val updated = h.approvalDao.audits.single()
        assertEquals(ApprovalDecision.ALLOW, updated.decision)
        assertEquals("executed", updated.outcomeStatus)
    }

    @Test fun missingExecutionCallbackTimesOutAndNextCardStillRuns() = runTest {
        val h = harness()
        h.coordinator.onExecuteInWebView = { _, approvalId, button, onResult ->
            if (approvalId == "hang_1") {
                // Simulates a WebView whose evaluateJavascript callback never fires.
            } else {
                h.executions += approvalId to button
                onResult(true)
            }
        }
        h.coordinator.handleCardDetected(request("hang_1", targetPath = "hang.md", detectedAtMs = 0L))
        h.coordinator.handleCardDetected(request("after_1", targetPath = "after.md", detectedAtMs = 100L))
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(listOf("after_1"), h.executions.map { it.first })
        val hangRow = h.approvalDao.audits.single { it.approvalId == "hang_1" }
        assertEquals(ApprovalDecision.FAILED, hangRow.decision)
        assertEquals("failed", hangRow.outcomeStatus)
        val afterRow = h.approvalDao.audits.single { it.approvalId == "after_1" }
        assertEquals("executed", afterRow.outcomeStatus)
    }

    @Test fun processExceptionDoesNotStallAccountQueue() = runTest {
        val h = harness()
        h.approvalDao.failGetRulesOnce = true
        h.coordinator.handleCardDetected(request("boom_1", targetPath = "boom.md", detectedAtMs = 0L))
        h.coordinator.handleCardDetected(request("ok_1", targetPath = "ok.md", detectedAtMs = 100L))
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf("ok_1"), h.executions.map { it.first })
        assertEquals(listOf("ok_1"), h.approvalDao.audits.map { it.approvalId })
    }

    @Test fun snapshotReconcileRemovesStaleAfterGraceAndEmitsDomGone() = runTest {
        val h = harness()
        val events = mutableListOf<ApprovalResolvedEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            h.eventBus.events.collect { events += it }
        }
        h.pendingStore.upsert(PendingApproval(request("stale_1"), "Research", false, "watch", true))
        h.coordinator.onSnapshot("acc_1", liveIds = emptySet(), hasBanner = false, panelOpen = false, nowMs = 1_000L)
        runCurrent()
        assertNotNull(h.pendingStore.find("stale_1"))

        h.coordinator.onSnapshot("acc_1", liveIds = emptySet(), hasBanner = false, panelOpen = false, nowMs = 4_000L)
        runCurrent()
        assertNull(h.pendingStore.find("stale_1"))
        assertEquals(
            ResolutionSource.DOM_GONE,
            events.single { it.approvalId == "stale_1" }.resolutionSource,
        )
    }

    @Test fun snapshotWithCollapsedBannerKeepsPendingEntries() = runTest {
        val h = harness()
        h.pendingStore.upsert(PendingApproval(request("banner_1"), "Research", false, "watch", true))
        h.coordinator.onSnapshot("acc_1", liveIds = emptySet(), hasBanner = true, panelOpen = false, nowMs = 100_000L)
        assertNotNull(h.pendingStore.find("banner_1"))
    }

    @Test fun trustRuleIsCreatedOnlyAfterSuccessfulExecutionAndRetriesReuseExistingRule() = runTest {
        var succeed = false
        val h = harness(accounts = listOf(account(level = AutoApproveLevel.L0_OFF)), resultProvider = { succeed })
        h.pendingStore.upsert(PendingApproval(request("tr_retry"), "Research", false, "watch", true))
        val results = mutableListOf<ApprovalActionResult>()
        h.coordinator.resolveManually("tr_retry", ApprovalDecision.ALWAYS_ALLOW, TriggerSource.MANUAL_UI) { results += it }
        advanceTimeBy(2_000)
        runCurrent()

        assertTrue("failed click must not persist a trust rule", h.approvalDao.getRules("acc_1").isEmpty())
        assertEquals(ApprovalActionResult.Failed("button_not_found_or_detached"), results.single())
        assertNotNull(h.pendingStore.find("tr_retry"))

        succeed = true
        h.coordinator.resolveManually("tr_retry", ApprovalDecision.ALWAYS_ALLOW, TriggerSource.MANUAL_UI) { results += it }
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(1, h.approvalDao.getRules("acc_1").size)
        assertTrue(results.last() is ApprovalActionResult.Executed)

        h.coordinator.resolveManually("tr_retry", ApprovalDecision.ALLOW, TriggerSource.MANUAL_UI) { results += it }
        assertEquals(ApprovalActionResult.AlreadyResolved("tr_retry"), results.last())
    }

    @Test fun alwaysAllowReusesExistingTrustRuleIdWithoutConflict() = runTest {
        val h = harness(accounts = listOf(account(level = AutoApproveLevel.L0_OFF)))
        h.approvalDao.rules += ApprovalRuleEntity(
            id = "existing_rule",
            accountId = "acc_1",
            category = ApprovalCategory.ACTION,
            hostPattern = "github.com",
            decision = ApprovalDecision.ALWAYS_ALLOW,
            createdAtMs = 1L,
        )
        h.pendingStore.upsert(PendingApproval(request("tr_dup"), "Research", false, "watch", true))
        h.coordinator.resolveManually("tr_dup", ApprovalDecision.ALWAYS_ALLOW, TriggerSource.MANUAL_UI)
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(1, h.approvalDao.getRules("acc_1").size)
        val row = h.approvalDao.audits.single { it.approvalId == "tr_dup" }
        assertEquals("existing_rule", row.trustRuleId)
        assertTrue(row.createdTrustRule)
    }

    @Test fun bannerOpenerIgnoresChatTitlesAndApprovalsHistoryAndRespectsEmptyPanelBackoff() = runTest {
        val h = harness()
        val expanded = mutableListOf<String>()
        h.coordinator.onExpandBannerInWebView = { _, label -> expanded += label }

        h.coordinator.handleBannerDetected("acc_1", "Review unit 3.1", nowMs = 1_000L)
        h.coordinator.handleBannerDetected("acc_1", "Approvals history", nowMs = 1_000L)
        h.coordinator.handleBannerDetected("acc_1", "Today", nowMs = 1_000L)
        assertTrue("Chat titles and generic tabs must never open an approvals panel", expanded.isEmpty())

        h.coordinator.handleBannerDetected("acc_1", "Needs review", nowMs = 1_000L)
        assertEquals(listOf("needs_review"), expanded)
        h.coordinator.handleBannerDetected("acc_1", "Needs review", nowMs = 10_999L)
        assertEquals("10s review cooldown must hold", 1, expanded.size)
        h.coordinator.onOpenerResult("acc_1", "needs_review", pendingCount = 0, nowMs = 11_000L)
        h.coordinator.handleBannerDetected("acc_1", "Needs review", nowMs = 11_000L)
        h.coordinator.handleBannerDetected("acc_1", "Needs review", nowMs = 600_000L)
        assertEquals("Empty panel must block the same signal until TTL", 1, expanded.size)

        h.coordinator.handleBannerDetected("acc_1", "Needs approval", nowMs = 12_000L)
        assertEquals("A new pending signal must be allowed", 2, expanded.size)
        h.coordinator.onOpenerResult("acc_1", "needs_approval", pendingCount = 1, nowMs = 13_000L)
        h.coordinator.handleBannerDetected("acc_1", "Needs approval", nowMs = 23_000L)
        assertEquals("Actionable panel must clear the empty-panel block", 3, expanded.size)
    }

    @Test fun manualDenyAlsoHonorsAvailabilityAndNotWarmIsNotAlreadyResolved() = runTest {
        val hSlept = harness(accounts = listOf(account().copy(isSleeping = true)))
        hSlept.pendingStore.upsert(PendingApproval(request("deny_sleep"), "Research", false, "watch", true))
        val sleptResults = mutableListOf<ApprovalActionResult>()
        hSlept.coordinator.resolveManually("deny_sleep", ApprovalDecision.DENY, TriggerSource.MANUAL_UI) { sleptResults += it }
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(ApprovalActionResult.UnavailableSlept("acc_1"), sleptResults.single())
        assertTrue(hSlept.executions.isEmpty())
        assertNotNull(hSlept.pendingStore.find("deny_sleep"))

        val h = harness()
        h.coordinator.onExecuteVerifiedInWebView = { _, _, _, cb -> cb(ApprovalExecResult(false, "not_warm")) }
        h.coordinator.isWarmProvider = { true }
        h.pendingStore.upsert(PendingApproval(request("deny_cold"), "Research", false, "watch", true))
        val coldResults = mutableListOf<ApprovalActionResult>()
        h.coordinator.resolveManually("deny_cold", ApprovalDecision.DENY, TriggerSource.MANUAL_UI) { coldResults += it }
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(ApprovalActionResult.UnavailableSlept("acc_1"), coldResults.single())
        assertNotNull(h.pendingStore.find("deny_cold"))
    }

    @Test fun manualAllowReturnsExplicitUnavailableAndHardBlockedResults() = runTest {
        val hSlept = harness(accounts = listOf(account().copy(isSleeping = true)))
        hSlept.pendingStore.upsert(PendingApproval(request("sleep_1"), "Research", false, "watch", true))
        val sleptResults = mutableListOf<ApprovalActionResult>()
        hSlept.coordinator.resolveManually("sleep_1", ApprovalDecision.ALLOW, TriggerSource.MANUAL_UI) { sleptResults += it }
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(ApprovalActionResult.UnavailableSlept("acc_1"), sleptResults.single())
        assertTrue(hSlept.executions.isEmpty())

        val hSlot = harness(
            accounts = listOf(account().copy(isolationMode = com.bidunnn.musehub.core.database.IsolationMode.DEDICATED_SLOT)),
        )
        hSlot.pendingStore.upsert(PendingApproval(request("slot_1"), "Research", false, "watch", true))
        val slotResults = mutableListOf<ApprovalActionResult>()
        hSlot.coordinator.resolveManually("slot_1", ApprovalDecision.ALLOW, TriggerSource.MANUAL_UI) { slotResults += it }
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(ApprovalActionResult.UnavailableSlotProcess("acc_1"), slotResults.single())
        assertTrue(hSlot.executions.isEmpty())

        val hHard = harness()
        hHard.pendingStore.upsert(
            PendingApproval(
                request(
                    "pay_manual",
                    category = ApprovalCategory.CHECKOUT,
                    targetHost = "stripe.com",
                    toolAction = "Complete checkout",
                    summary = "Complete checkout",
                    targetPath = null,
                    checkout = true,
                ),
                "Research",
                false,
                "watch",
                allowQuickActions = true,
            ),
        )
        val hardResults = mutableListOf<ApprovalActionResult>()
        hHard.coordinator.resolveManually("pay_manual", ApprovalDecision.ALLOW, TriggerSource.MANUAL_UI) { hardResults += it }
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(ApprovalActionResult.HardBlocked, hardResults.single())
        assertTrue("Hard Safety Guard must re-block manual ALLOW", hHard.executions.isEmpty())
    }
}
