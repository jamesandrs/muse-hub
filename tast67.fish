# ─── :feature:hub (real reactive Room-backed L x K Home shell) ────────────────
set -l hub_mod feature/hub
set -l hub_src "$hub_mod/src/main/kotlin/com/bidunnn/musehub/feature/hub"
set -l hub_test "$hub_mod/src/test/kotlin/com/bidunnn/musehub/feature/hub"
mkdir -p $hub_src $hub_test

printf '%s\n' \
    'plugins {' \
    '    alias(libs.plugins.android.library)' \
    '    alias(libs.plugins.kotlin.compose)' \
    '    alias(libs.plugins.ksp)' \
    '    alias(libs.plugins.hilt)' \
    '}' \
    '' \
    'kotlin { jvmToolchain(21) }' \
    '' \
    'android {' \
    '    namespace = "com.bidunnn.musehub.feature.hub"' \
    '    compileSdk = 36' \
    '    defaultConfig { minSdk = 29 }' \
    '    buildFeatures { compose = true }' \
    '}' \
    '' \
    'dependencies {' \
    '    implementation(project(":core:common"))' \
    '    implementation(project(":core:database"))' \
    '    implementation(project(":core:ui"))' \
    '    implementation(platform(libs.androidx.compose.bom))' \
    '    implementation(libs.androidx.compose.ui)' \
    '    implementation(libs.androidx.compose.foundation)' \
    '    implementation(libs.androidx.compose.material3)' \
    '    implementation(libs.androidx.lifecycle.runtime.compose)' \
    '    implementation(libs.androidx.lifecycle.viewmodel.compose)' \
    '    implementation(libs.hilt.android)' \
    '    ksp(libs.hilt.compiler)' \
    '    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)' \
    '    testImplementation(libs.junit)' \
    '}' \
    > "$hub_mod/build.gradle.kts"

printf '%s\n' \
    'package com.bidunnn.musehub.feature.hub' \
    '' \
    'import com.bidunnn.musehub.core.database.AccountEntity' \
    '' \
    'sealed interface HubFilter {' \
    '    data object All : HubFilter' \
    '    data object Pinned : HubFilter' \
    '    data object Sleeping : HubFilter' \
    '    data class Folder(val folderId: String) : HubFilter' \
    '}' \
    '' \
    'object HubFilters {' \
    '    const val MAX_PINNED_KEEP_ALIVE = 4' \
    '' \
    '    fun apply(' \
    '        accounts: List<AccountEntity>,' \
    '        filter: HubFilter,' \
    '        query: String,' \
    '    ): List<AccountEntity> {' \
    '        val q = query.trim().lowercase()' \
    '        return accounts.filter { acc ->' \
    '            val matchesFilter = when (filter) {' \
    '                HubFilter.All -> true' \
    '                HubFilter.Pinned -> acc.isPinnedKeepAlive' \
    '                HubFilter.Sleeping -> acc.isSleeping' \
    '                is HubFilter.Folder -> acc.folderId == filter.folderId' \
    '            }' \
    '            val matchesQuery = q.isEmpty() ||' \
    '                acc.displayName.lowercase().contains(q) ||' \
    '                acc.lastSnippet.lowercase().contains(q) ||' \
    '                acc.regionPresetId.lowercase().contains(q)' \
    '            matchesFilter && matchesQuery' \
    '        }' \
    '    }' \
    '' \
    '    fun canPinAnother(accounts: List<AccountEntity>): Boolean =' \
    '        accounts.count { it.isPinnedKeepAlive } < MAX_PINNED_KEEP_ALIVE' \
    '}' \
    > "$hub_src/HubFilters.kt"

printf '%s\n' \
    'package com.bidunnn.musehub.feature.hub' \
    '' \
    'import androidx.lifecycle.ViewModel' \
    'import androidx.lifecycle.viewModelScope' \
    'import com.bidunnn.musehub.core.common.SupportedRegion' \
    'import com.bidunnn.musehub.core.common.SupportedRegionRegistry' \
    'import com.bidunnn.musehub.core.database.AccountDao' \
    'import com.bidunnn.musehub.core.database.AccountEntity' \
    'import com.bidunnn.musehub.core.database.FolderDao' \
    'import com.bidunnn.musehub.core.database.FolderEntity' \
    'import com.bidunnn.musehub.core.database.IsolationMode' \
    'import com.bidunnn.musehub.core.database.PendingDeletionStore' \
    'import dagger.hilt.android.lifecycle.HiltViewModel' \
    'import java.util.UUID' \
    'import javax.inject.Inject' \
    'import kotlinx.coroutines.flow.MutableStateFlow' \
    'import kotlinx.coroutines.flow.SharingStarted' \
    'import kotlinx.coroutines.flow.StateFlow' \
    'import kotlinx.coroutines.flow.combine' \
    'import kotlinx.coroutines.flow.stateIn' \
    'import kotlinx.coroutines.launch' \
    '' \
    'data class HubUiState(' \
    '    val query: String = "",' \
    '    val filter: HubFilter = HubFilter.All,' \
    '    val allAccounts: List<AccountEntity> = emptyList(),' \
    '    val visibleAccounts: List<AccountEntity> = emptyList(),' \
    '    val folders: List<FolderEntity> = emptyList(),' \
    '    val regionPresets: List<SupportedRegion> = emptyList(),' \
    '    val showAddDialog: Boolean = false,' \
    '    val notice: String? = null,' \
    ')' \
    '' \
    '@HiltViewModel' \
    'class HubViewModel @Inject constructor(' \
    '    private val accountDao: AccountDao,' \
    '    folderDao: FolderDao,' \
    '    private val pendingDeletionStore: PendingDeletionStore,' \
    ') : ViewModel() {' \
    '    private val registry = SupportedRegionRegistry.loadBundled()' \
    '    private val query = MutableStateFlow("")' \
    '    private val filter = MutableStateFlow<HubFilter>(HubFilter.All)' \
    '    private val showAdd = MutableStateFlow(false)' \
    '    private val notice = MutableStateFlow<String?>(null)' \
    '' \
    '    val uiState: StateFlow<HubUiState> = combine(' \
    '        accountDao.observeAll(),' \
    '        folderDao.observeAll(),' \
    '        query,' \
    '        filter,' \
    '        showAdd,' \
    '    ) { accounts, folders, q, f, addOpen ->' \
    '        HubUiState(' \
    '            query = q,' \
    '            filter = f,' \
    '            allAccounts = accounts,' \
    '            visibleAccounts = HubFilters.apply(accounts, f, q),' \
    '            folders = folders,' \
    '            regionPresets = registry.allRegions(),' \
    '            showAddDialog = addOpen,' \
    '            notice = notice.value,' \
    '        )' \
    '    }.stateIn(' \
    '        scope = viewModelScope,' \
    '        started = SharingStarted.WhileSubscribed(5_000),' \
    '        initialValue = HubUiState(regionPresets = registry.allRegions()),' \
    '    )' \
    '' \
    '    fun onQueryChange(value: String) { query.value = value }' \
    '    fun onFilterChange(value: HubFilter) { filter.value = value }' \
    '    fun openAddDialog() { showAdd.value = true }' \
    '    fun dismissAddDialog() { showAdd.value = false }' \
    '    fun clearNotice() { notice.value = null }' \
    '' \
    '    fun createAccount(name: String, regionPresetId: String, mode: IsolationMode) {' \
    '        val trimmed = name.trim()' \
    '        if (trimmed.isEmpty()) return' \
    '        viewModelScope.launch {' \
    '            val id = UUID.randomUUID().toString()' \
    '            val now = System.currentTimeMillis()' \
    '            val nextOrder = uiState.value.allAccounts.size' \
    '            val slotIndex = if (mode == IsolationMode.DEDICATED_SLOT) (nextOrder % 8) + 1 else null' \
    '            accountDao.upsert(' \
    '                AccountEntity(' \
    '                    id = id,' \
    '                    displayName = trimmed,' \
    '                    sortOrder = nextOrder,' \
    '                    profileKey = "mh_${id.take(12)}",' \
    '                    isolationMode = mode,' \
    '                    assignedSlotIndex = slotIndex,' \
    '                    regionPresetId = regionPresetId,' \
    '                    createdAtMs = now,' \
    '                ),' \
    '            )' \
    '            showAdd.value = false' \
    '        }' \
    '    }' \
    '' \
    '    fun toggleSleep(account: AccountEntity) {' \
    '        viewModelScope.launch { accountDao.setSleeping(account.id, !account.isSleeping) }' \
    '    }' \
    '' \
    '    fun togglePin(account: AccountEntity) {' \
    '        if (!account.isPinnedKeepAlive && !HubFilters.canPinAnother(uiState.value.allAccounts)) {' \
    '            notice.value = "Max 4 Keep-Alive pins reached"' \
    '            return' \
    '        }' \
    '        viewModelScope.launch { accountDao.setPinned(account.id, !account.isPinnedKeepAlive) }' \
    '    }' \
    '' \
    '    fun requestDelete(account: AccountEntity) {' \
    '        viewModelScope.launch {' \
    '            pendingDeletionStore.enqueue(account.profileKey)' \
    '            accountDao.deleteById(account.id)' \
    '            notice.value = "Profile queued for cleanup on next restart"' \
    '        }' \
    '    }' \
    '}' \
    > "$hub_src/HubViewModel.kt"

printf '%s\n' \
    'package com.bidunnn.musehub.feature.hub' \
    '' \
    'import androidx.compose.foundation.background' \
    'import androidx.compose.foundation.border' \
    'import androidx.compose.foundation.clickable' \
    'import androidx.compose.foundation.horizontalScroll' \
    'import androidx.compose.foundation.layout.Arrangement' \
    'import androidx.compose.foundation.layout.Box' \
    'import androidx.compose.foundation.layout.Column' \
    'import androidx.compose.foundation.layout.PaddingValues' \
    'import androidx.compose.foundation.layout.Row' \
    'import androidx.compose.foundation.layout.Spacer' \
    'import androidx.compose.foundation.layout.fillMaxSize' \
    'import androidx.compose.foundation.layout.fillMaxWidth' \
    'import androidx.compose.foundation.layout.height' \
    'import androidx.compose.foundation.layout.heightIn' \
    'import androidx.compose.foundation.layout.padding' \
    'import androidx.compose.foundation.layout.size' \
    'import androidx.compose.foundation.layout.width' \
    'import androidx.compose.foundation.lazy.LazyColumn' \
    'import androidx.compose.foundation.rememberScrollState' \
    'import androidx.compose.foundation.shape.CircleShape' \
    'import androidx.compose.foundation.shape.RoundedCornerShape' \
    'import androidx.compose.material3.AlertDialog' \
    'import androidx.compose.material3.HorizontalDivider' \
    'import androidx.compose.material3.OutlinedTextField' \
    'import androidx.compose.material3.Text' \
    'import androidx.compose.material3.TextButton' \
    'import androidx.compose.runtime.Composable' \
    'import androidx.compose.runtime.getValue' \
    'import androidx.compose.runtime.mutableStateOf' \
    'import androidx.compose.runtime.remember' \
    'import androidx.compose.runtime.setValue' \
    'import androidx.compose.ui.Alignment' \
    'import androidx.compose.ui.Modifier' \
    'import androidx.compose.ui.draw.clip' \
    'import androidx.compose.ui.graphics.Color' \
    'import androidx.compose.ui.unit.dp' \
    'import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel' \
    'import androidx.lifecycle.compose.collectAsStateWithLifecycle' \
    'import com.bidunnn.musehub.core.database.AccountEntity' \
    'import com.bidunnn.musehub.core.database.IsolationMode' \
    'import com.bidunnn.musehub.core.ui.components.MusePinIcon' \
    'import com.bidunnn.musehub.core.ui.components.MusePlusIcon' \
    'import com.bidunnn.musehub.core.ui.components.MuseSplitIcon' \
    'import com.bidunnn.musehub.core.ui.components.QuotaRingAvatar' \
    'import com.bidunnn.musehub.core.ui.components.RouteStatusPill' \
    'import com.bidunnn.musehub.core.ui.components.SlimSearchBar' \
    'import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles' \
    'import com.bidunnn.musehub.core.ui.theme.MuseHubTheme' \
    '' \
    'private val AvatarPalette = listOf(' \
    '    Color(0xFF3E5C52), Color(0xFF2E547A), Color(0xFF6B5344),' \
    '    Color(0xFF534868), Color(0xFF4F5D6B), Color(0xFF6B5B3E),' \
    ')' \
    '' \
    '@Composable' \
    'fun HubRoute(' \
    '    onOpenAccount: (String) -> Unit,' \
    '    onOpenSplit: () -> Unit,' \
    '    onOpenNetwork: () -> Unit,' \
    '    viewModel: HubViewModel = hiltViewModel(),' \
    ') {' \
    '    val state by viewModel.uiState.collectAsStateWithLifecycle()' \
    '    val colors = MuseHubTheme.colors' \
    '' \
    '    LazyColumn(' \
    '        modifier = Modifier.fillMaxSize().background(colors.bgCanvas),' \
    '        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),' \
    '        verticalArrangement = Arrangement.spacedBy(12.dp),' \
    '    ) {' \
    '        item {' \
    '            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {' \
    '                Text("Muse Hub", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)' \
    '                Spacer(Modifier.weight(1f))' \
    '                RouteStatusPill(label = "No tunnel", isVerified = false, onClick = onOpenNetwork)' \
    '                Spacer(Modifier.width(8.dp))' \
    '                Box(' \
    '                    modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.ctaContainer).clickable(onClick = viewModel::openAddDialog),' \
    '                    contentAlignment = Alignment.Center,' \
    '                ) {' \
    '                    MusePlusIcon(tint = colors.ctaOnContainer, size = 16.dp)' \
    '                }' \
    '            }' \
    '        }' \
    '        item {' \
    '            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {' \
    '                SlimSearchBar(' \
    '                    query = state.query,' \
    '                    onQueryChange = viewModel::onQueryChange,' \
    '                    placeholder = "Search chats, accounts, /skills",' \
    '                    modifier = Modifier.weight(1f),' \
    '                )' \
    '                Box(' \
    '                    modifier = Modifier' \
    '                        .size(36.dp)' \
    '                        .clip(RoundedCornerShape(11.dp))' \
    '                        .background(colors.bgSurface)' \
    '                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(11.dp))' \
    '                        .clickable(onClick = onOpenSplit),' \
    '                    contentAlignment = Alignment.Center,' \
    '                ) {' \
    '                    MuseSplitIcon(tint = colors.textSecondary, size = 16.dp)' \
    '                }' \
    '            }' \
    '        }' \
    '        item {' \
    '            Row(' \
    '                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),' \
    '                horizontalArrangement = Arrangement.spacedBy(6.dp),' \
    '            ) {' \
    '                FilterChipPill("All", state.filter == HubFilter.All) { viewModel.onFilterChange(HubFilter.All) }' \
    '                state.folders.forEach { folder ->' \
    '                    FilterChipPill(folder.name, state.filter == HubFilter.Folder(folder.id)) {' \
    '                        viewModel.onFilterChange(HubFilter.Folder(folder.id))' \
    '                    }' \
    '                }' \
    '                FilterChipPill("Pinned", state.filter == HubFilter.Pinned) { viewModel.onFilterChange(HubFilter.Pinned) }' \
    '                FilterChipPill("Sleep", state.filter == HubFilter.Sleeping) { viewModel.onFilterChange(HubFilter.Sleeping) }' \
    '            }' \
    '        }' \
    '        if (state.visibleAccounts.isEmpty()) {' \
    '            item {' \
    '                Column(' \
    '                    modifier = Modifier' \
    '                        .fillMaxWidth()' \
    '                        .clip(RoundedCornerShape(18.dp))' \
    '                        .background(colors.bgSurface)' \
    '                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))' \
    '                        .padding(24.dp),' \
    '                    horizontalAlignment = Alignment.CenterHorizontally,' \
    '                    verticalArrangement = Arrangement.spacedBy(8.dp),' \
    '                ) {' \
    '                    Text(' \
    '                        text = if (state.allAccounts.isEmpty()) "No accounts yet" else "No matching accounts",' \
    '                        style = MuseHubTextStyles.RowTitle,' \
    '                        color = colors.textPrimary,' \
    '                    )' \
    '                    Text(' \
    '                        text = "Add an isolated Muse profile to start. WebView engine wires up in Milestone 2.",' \
    '                        style = MuseHubTextStyles.Body,' \
    '                        color = colors.textSecondary,' \
    '                    )' \
    '                    if (state.allAccounts.isEmpty()) {' \
    '                        Spacer(Modifier.height(4.dp))' \
    '                        Box(' \
    '                            modifier = Modifier' \
    '                                .height(38.dp)' \
    '                                .clip(RoundedCornerShape(10.dp))' \
    '                                .background(colors.ctaContainer)' \
    '                                .clickable(onClick = viewModel::openAddDialog)' \
    '                                .padding(horizontal = 18.dp),' \
    '                            contentAlignment = Alignment.Center,' \
    '                        ) {' \
    '                            Text("Add account", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)' \
    '                        }' \
    '                    }' \
    '                }' \
    '            }' \
    '        } else {' \
    '            item {' \
    '                Text("Accounts", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)' \
    '            }' \
    '            item {' \
    '                Column(' \
    '                    modifier = Modifier' \
    '                        .fillMaxWidth()' \
    '                        .clip(RoundedCornerShape(18.dp))' \
    '                        .background(colors.bgSurface)' \
    '                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)),' \
    '                ) {' \
    '                    state.visibleAccounts.forEachIndexed { idx, acc ->' \
    '                        if (idx > 0) {' \
    '                            HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = colors.borderSubtle, thickness = 1.dp)' \
    '                        }' \
    '                        AccountRow(' \
    '                            account = acc,' \
    '                            tint = AvatarPalette[(acc.sortOrder) % AvatarPalette.size],' \
    '                            onOpen = { onOpenAccount(acc.id) },' \
    '                            onToggleSleep = { viewModel.toggleSleep(acc) },' \
    '                        )' \
    '                    }' \
    '                }' \
    '            }' \
    '        }' \
    '    }' \
    '' \
    '    if (state.showAddDialog) {' \
    '        AddAccountDialog(' \
    '            defaultRegion = state.regionPresets.firstOrNull { it.id == "sg-sin" }?.id ?: "us-nyc",' \
    '            onDismiss = viewModel::dismissAddDialog,' \
    '            onCreate = viewModel::createAccount,' \
    '        )' \
    '    }' \
    '}' \
    '' \
    '@Composable' \
    'private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {' \
    '    val colors = MuseHubTheme.colors' \
    '    val shape = RoundedCornerShape(999.dp)' \
    '    Box(' \
    '        modifier = Modifier' \
    '            .height(28.dp)' \
    '            .clip(shape)' \
    '            .background(if (selected) colors.ctaContainer else colors.bgSurface)' \
    '            .then(if (selected) Modifier else Modifier.border(1.dp, colors.borderSubtle, shape))' \
    '            .clickable(onClick = onClick)' \
    '            .padding(horizontal = 12.dp),' \
    '        contentAlignment = Alignment.Center,' \
    '    ) {' \
    '        Text(label, style = MuseHubTextStyles.Control, color = if (selected) colors.ctaOnContainer else colors.textSecondary, maxLines = 1)' \
    '    }' \
    '}' \
    '' \
    '@Composable' \
    'private fun AccountRow(' \
    '    account: AccountEntity,' \
    '    tint: Color,' \
    '    onOpen: () -> Unit,' \
    '    onToggleSleep: () -> Unit,' \
    ') {' \
    '    val colors = MuseHubTheme.colors' \
    '    Row(' \
    '        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 10.dp),' \
    '        verticalAlignment = Alignment.CenterVertically,' \
    '        horizontalArrangement = Arrangement.spacedBy(12.dp),' \
    '    ) {' \
    '        QuotaRingAvatar(' \
    '            displayName = account.displayName,' \
    '            quotaPercent = account.quotaWeeklyPercent,' \
    '            isSleeping = account.isSleeping,' \
    '            avatarTint = tint,' \
    '            size = 40.dp,' \
    '        )' \
    '        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {' \
    '            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {' \
    '                Text(' \
    '                    text = account.displayName,' \
    '                    style = MuseHubTextStyles.RowTitle,' \
    '                    color = if (account.isSleeping) colors.textTertiary else colors.textPrimary,' \
    '                    maxLines = 1,' \
    '                )' \
    '                if (account.isPinnedKeepAlive) MusePinIcon(tint = colors.textTertiary)' \
    '            }' \
    '            val modeTag = if (account.isolationMode == IsolationMode.DEDICATED_SLOT) "Slot ${account.assignedSlotIndex ?: 1}" else "Shared"' \
    '            Text(' \
    '                text = "${account.regionPresetId.uppercase()} · $modeTag · ${if (account.isSleeping) "Sleeping" else "Ready"}",' \
    '                style = MuseHubTextStyles.Meta,' \
    '                color = colors.textTertiary,' \
    '                maxLines = 1,' \
    '            )' \
    '        }' \
    '        Box(' \
    '            modifier = Modifier' \
    '                .height(30.dp)' \
    '                .clip(RoundedCornerShape(8.dp))' \
    '                .background(colors.bgWell)' \
    '                .clickable(onClick = onToggleSleep)' \
    '                .padding(horizontal = 12.dp),' \
    '            contentAlignment = Alignment.Center,' \
    '        ) {' \
    '            Text(' \
    '                text = if (account.isSleeping) "Wake" else (account.quotaWeeklyPercent?.let { "$it%" } ?: "—"),' \
    '                style = MuseHubTextStyles.Control,' \
    '                color = colors.textSecondary,' \
    '            )' \
    '        }' \
    '    }' \
    '}' \
    '' \
    '@Composable' \
    'private fun AddAccountDialog(' \
    '    defaultRegion: String,' \
    '    onDismiss: () -> Unit,' \
    '    onCreate: (String, String, IsolationMode) -> Unit,' \
    ') {' \
    '    var name by remember { mutableStateOf("") }' \
    '    var region by remember { mutableStateOf(defaultRegion) }' \
    '    var dedicated by remember { mutableStateOf(false) }' \
    '    val colors = MuseHubTheme.colors' \
    '    AlertDialog(' \
    '        onDismissRequest = onDismiss,' \
    '        containerColor = colors.bgSurface,' \
    '        title = { Text("Add account", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },' \
    '        text = {' \
    '            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {' \
    '                OutlinedTextField(' \
    '                    value = name,' \
    '                    onValueChange = { name = it },' \
    '                    label = { Text("Display name") },' \
    '                    singleLine = true,' \
    '                    modifier = Modifier.fillMaxWidth(),' \
    '                )' \
    '                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {' \
    '                    listOf("sg-sin", "us-nyc", "jp-tyo", "gb-lon").forEach { preset ->' \
    '                        FilterChipPill(preset.substringBefore("-").uppercase(), region == preset) { region = preset }' \
    '                    }' \
    '                }' \
    '                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {' \
    '                    FilterChipPill("Shared pool", !dedicated) { dedicated = false }' \
    '                    FilterChipPill("Dedicated slot", dedicated) { dedicated = true }' \
    '                }' \
    '                Text(' \
    '                    text = "Dedicated slot isolates proxy/VPN routing in its own OS process.",' \
    '                    style = MuseHubTextStyles.Meta,' \
    '                    color = colors.textTertiary,' \
    '                )' \
    '            }' \
    '        },' \
    '        confirmButton = {' \
    '            TextButton(' \
    '                onClick = { onCreate(name, region, if (dedicated) IsolationMode.DEDICATED_SLOT else IsolationMode.SHARED_POOL) },' \
    '                enabled = name.isNotBlank(),' \
    '            ) { Text("Create", color = colors.textPrimary) }' \
    '        },' \
    '        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) } },' \
    '    )' \
    '}' \
    > "$hub_src/HubScreen.kt"

printf '%s\n' \
    'package com.bidunnn.musehub.feature.hub' \
    '' \
    'import com.bidunnn.musehub.core.database.AccountEntity' \
    'import org.junit.Assert.assertEquals' \
    'import org.junit.Assert.assertFalse' \
    'import org.junit.Assert.assertTrue' \
    'import org.junit.Test' \
    '' \
    'class HubFiltersTest {' \
    '    private fun acc(id: String, name: String, folder: String? = null, pinned: Boolean = false, sleep: Boolean = false, region: String = "sg-sin") =' \
    '        AccountEntity(id = id, displayName = name, folderId = folder, profileKey = "mh_$id", isPinnedKeepAlive = pinned, isSleeping = sleep, regionPresetId = region, createdAtMs = 0L)' \
    '' \
    '    @Test' \
    '    fun filtersByCategoryAndQuery() {' \
    '        val list = listOf(' \
    '            acc("1", "Main", folder = "work", pinned = true, region = "us-nyc"),' \
    '            acc("2", "Archive", sleep = true, region = "sg-sin"),' \
    '        )' \
    '        assertEquals(listOf("1"), HubFilters.apply(list, HubFilter.Pinned, "").map { it.id })' \
    '        assertEquals(listOf("2"), HubFilters.apply(list, HubFilter.Sleeping, "").map { it.id })' \
    '        assertEquals(listOf("1"), HubFilters.apply(list, HubFilter.Folder("work"), "").map { it.id })' \
    '        assertEquals(listOf("1"), HubFilters.apply(list, HubFilter.All, "us-nyc").map { it.id })' \
    '    }' \
    '' \
    '    @Test' \
    '    fun enforcesMaxFourKeepAlivePins() {' \
    '        val four = (1..4).map { acc("$it", "A$it", pinned = true) }' \
    '        assertFalse(HubFilters.canPinAnother(four))' \
    '        assertTrue(HubFilters.canPinAnother(four.drop(1)))' \
    '    }' \
    '}' \
    > "$hub_test/HubFiltersTest.kt"

# ─── Sibling :feature:* minimal honest DESIGN.md screens ──────────────────────
function write_feature_stub --argument-names mod pkg fn title subtitle
    set -l dir "feature/$mod/src/main/kotlin/com/bidunnn/musehub/feature/$pkg"
    mkdir -p $dir
    printf '%s\n' \
        'plugins {' \
        '    alias(libs.plugins.android.library)' \
        '    alias(libs.plugins.kotlin.compose)' \
        '}' \
        '' \
        'kotlin { jvmToolchain(21) }' \
        '' \
        'android {' \
        "    namespace = \"com.bidunnn.musehub.feature.$pkg\"" \
        '    compileSdk = 36' \
        '    defaultConfig { minSdk = 29 }' \
        '    buildFeatures { compose = true }' \
        '}' \
        '' \
        'dependencies {' \
        '    implementation(project(":core:ui"))' \
        '    implementation(platform(libs.androidx.compose.bom))' \
        '    implementation(libs.androidx.compose.ui)' \
        '    implementation(libs.androidx.compose.foundation)' \
        '    implementation(libs.androidx.compose.material3)' \
        '}' \
        > "feature/$mod/build.gradle.kts"

    printf '%s\n' \
        "package com.bidunnn.musehub.feature.$pkg" \
        '' \
        'import androidx.compose.foundation.background' \
        'import androidx.compose.foundation.border' \
        'import androidx.compose.foundation.layout.Arrangement' \
        'import androidx.compose.foundation.layout.Column' \
        'import androidx.compose.foundation.layout.fillMaxSize' \
        'import androidx.compose.foundation.layout.fillMaxWidth' \
        'import androidx.compose.foundation.layout.padding' \
        'import androidx.compose.foundation.shape.RoundedCornerShape' \
        'import androidx.compose.material3.Text' \
        'import androidx.compose.runtime.Composable' \
        'import androidx.compose.ui.Modifier' \
        'import androidx.compose.ui.draw.clip' \
        'import androidx.compose.ui.unit.dp' \
        'import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles' \
        'import com.bidunnn.musehub.core.ui.theme.MuseHubTheme' \
        '' \
        '@Composable' \
        "fun $fn() {" \
        '    val colors = MuseHubTheme.colors' \
        '    Column(' \
        '        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).padding(16.dp),' \
        '        verticalArrangement = Arrangement.spacedBy(12.dp),' \
        '    ) {' \
        "        Text(\"$title\", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)" \
        '        Column(' \
        '            modifier = Modifier' \
        '                .fillMaxWidth()' \
        '                .clip(RoundedCornerShape(18.dp))' \
        '                .background(colors.bgSurface)' \
        '                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))' \
        '                .padding(16.dp),' \
        '            verticalArrangement = Arrangement.spacedBy(6.dp),' \
        '        ) {' \
        "            Text(\"$subtitle\", style = MuseHubTextStyles.Body, color = colors.textSecondary)" \
        '        }' \
        '    }' \
        '}' \
        > "$dir/$fn.kt"
end

write_feature_stub workspace workspace WorkspacePlaceholderScreen "Workspace" "Multi-profile WebView pool and zero-reload resume activate in Milestone 2."
write_feature_stub queue     queue     QueuePlaceholderScreen     "Queue"     "Auto-approve engine, unopened card watcher, Agent Radar, and Audit Log activate in Milestone 4."
write_feature_stub network   network   NetworkPlaceholderScreen   "Network"   "Local proxy relay and WireGuard/AmneziaWG activate in Milestone 3; built-in WARP MASQUE in Milestone 6."
write_feature_stub spoof     spoof     SpoofPlaceholderScreen     "Spoof & identity" "Coherent region bundles and Live Leak Check activate in Milestone 3."
write_feature_stub vault     vault     VaultPlaceholderScreen     "Vault & skills" "Skills (.md/.txt/.json), Prompts, Broadcast, and Task Board activate in Milestone 5."
functions -e write_feature_stub

# :feature:more — real Follow System / Light / Dark / OLED theme + FLAG_SECURE toggles!
set -l more_src feature/more/src/main/kotlin/com/bidunnn/musehub/feature/more
mkdir -p $more_src
printf '%s\n' \
    'plugins {' \
    '    alias(libs.plugins.android.library)' \
    '    alias(libs.plugins.kotlin.compose)' \
    '}' \
    '' \
    'kotlin { jvmToolchain(21) }' \
    '' \
    'android {' \
    '    namespace = "com.bidunnn.musehub.feature.more"' \
    '    compileSdk = 36' \
    '    defaultConfig { minSdk = 29 }' \
    '    buildFeatures { compose = true }' \
    '}' \
    '' \
    'dependencies {' \
    '    implementation(project(":core:ui"))' \
    '    implementation(platform(libs.androidx.compose.bom))' \
    '    implementation(libs.androidx.compose.ui)' \
    '    implementation(libs.androidx.compose.foundation)' \
    '    implementation(libs.androidx.compose.material3)' \
    '}' \
    > feature/more/build.gradle.kts

printf '%s\n' \
    'package com.bidunnn.musehub.feature.more' \
    '' \
    'import androidx.compose.foundation.background' \
    'import androidx.compose.foundation.border' \
    'import androidx.compose.foundation.clickable' \
    'import androidx.compose.foundation.layout.Arrangement' \
    'import androidx.compose.foundation.layout.Box' \
    'import androidx.compose.foundation.layout.Column' \
    'import androidx.compose.foundation.layout.Row' \
    'import androidx.compose.foundation.layout.fillMaxSize' \
    'import androidx.compose.foundation.layout.fillMaxWidth' \
    'import androidx.compose.foundation.layout.height' \
    'import androidx.compose.foundation.layout.heightIn' \
    'import androidx.compose.foundation.layout.padding' \
    'import androidx.compose.foundation.shape.RoundedCornerShape' \
    'import androidx.compose.material3.HorizontalDivider' \
    'import androidx.compose.material3.Text' \
    'import androidx.compose.runtime.Composable' \
    'import androidx.compose.ui.Alignment' \
    'import androidx.compose.ui.Modifier' \
    'import androidx.compose.ui.draw.clip' \
    'import androidx.compose.ui.unit.dp' \
    'import com.bidunnn.musehub.core.ui.components.MuseSwitch' \
    'import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles' \
    'import com.bidunnn.musehub.core.ui.theme.MuseHubTheme' \
    'import com.bidunnn.musehub.core.ui.theme.ThemeMode' \
    '' \
    '@Composable' \
    'fun MoreScreen(' \
    '    themeMode: ThemeMode,' \
    '    flagSecureEnabled: Boolean,' \
    '    onThemeChange: (ThemeMode) -> Unit,' \
    '    onFlagSecureChange: (Boolean) -> Unit,' \
    ') {' \
    '    val colors = MuseHubTheme.colors' \
    '    Column(' \
    '        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).padding(16.dp),' \
    '        verticalArrangement = Arrangement.spacedBy(14.dp),' \
    '    ) {' \
    '        Text("More", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)' \
    '        Text("Appearance", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)' \
    '        Row(' \
    '            modifier = Modifier' \
    '                .fillMaxWidth()' \
    '                .clip(RoundedCornerShape(14.dp))' \
    '                .background(colors.bgSurface)' \
    '                .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))' \
    '                .padding(4.dp),' \
    '            horizontalArrangement = Arrangement.spacedBy(4.dp),' \
    '        ) {' \
    '            listOf(' \
    '                ThemeMode.SYSTEM to "System",' \
    '                ThemeMode.LIGHT to "Light",' \
    '                ThemeMode.DARK to "Dark",' \
    '                ThemeMode.OLED to "OLED",' \
    '            ).forEach { (mode, label) ->' \
    '                val selected = themeMode == mode' \
    '                Box(' \
    '                    modifier = Modifier' \
    '                        .weight(1f)' \
    '                        .height(34.dp)' \
    '                        .clip(RoundedCornerShape(10.dp))' \
    '                        .background(if (selected) colors.ctaContainer else colors.bgSurface)' \
    '                        .clickable { onThemeChange(mode) },' \
    '                    contentAlignment = Alignment.Center,' \
    '                ) {' \
    '                    Text(label, style = MuseHubTextStyles.Control, color = if (selected) colors.ctaOnContainer else colors.textSecondary)' \
    '                }' \
    '            }' \
    '        }' \
    '        Text("Privacy & modules", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)' \
    '        Column(' \
    '            modifier = Modifier' \
    '                .fillMaxWidth()' \
    '                .clip(RoundedCornerShape(18.dp))' \
    '                .background(colors.bgSurface)' \
    '                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)),' \
    '        ) {' \
    '            Row(' \
    '                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),' \
    '                verticalAlignment = Alignment.CenterVertically,' \
    '            ) {' \
    '                Column(Modifier.weight(1f)) {' \
    '                    Text("Screen privacy (FLAG_SECURE)", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)' \
    '                    Text("Block screenshots and app-switcher preview", style = MuseHubTextStyles.Meta, color = colors.textTertiary)' \
    '                }' \
    '                MuseSwitch(checked = flagSecureEnabled, onCheckedChange = onFlagSecureChange)' \
    '            }' \
    '            HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)' \
    '            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {' \
    '                Text("Backup (.mhbak AES-256), Vault & Diagnostics", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)' \
    '                Text("Arrives in Milestones 2–5. Session cookie export stays OFF by default.", style = MuseHubTextStyles.Meta, color = colors.textTertiary)' \
    '            }' \
    '        }' \
    '    }' \
    '}' \
    > "$more_src/MoreScreen.kt"

# ─── :app — Application, Process Guard, Adaptive Nav, Zero-Flash Theme & Icons ─
set -l app_src app/src/main/kotlin/com/bidunnn/musehub
mkdir -p $app_src app/src/main/res/values app/src/main/res/values-night app/src/main/res/drawable app/src/main/res/mipmap-anydpi

# Ensure :app has datastore-preferences dep for AppPreferences
if not grep -q datastore.preferences app/build.gradle.kts
    sed -i '/implementation(libs.androidx.webkit)/a\    implementation(libs.androidx.datastore.preferences)' app/build.gradle.kts
end

printf '%s\n' \
    'package com.bidunnn.musehub' \
    '' \
    'import android.app.Application' \
    'import androidx.webkit.ProcessGlobalConfig' \
    'import dagger.hilt.android.HiltAndroidApp' \
    '' \
    '@HiltAndroidApp' \
    'class MuseHubApplication : Application() {' \
    '    override fun onCreate() {' \
    '        configureIsolatedProcessDataDir()' \
    '        super.onCreate()' \
    '    }' \
    '' \
    '    private fun configureIsolatedProcessDataDir() {' \
    '        val proc = getProcessName()' \
    '        val suffixIndex = proc.indexOf(":slot")' \
    '        if (suffixIndex < 0) return' \
    '        val suffix = proc.substring(suffixIndex + 1)' \
    '        if (suffix.matches(Regex("slot[1-8]"))) {' \
    '            val config = ProcessGlobalConfig().setDataDirectorySuffix(this, suffix)' \
    '            ProcessGlobalConfig.apply(config)' \
    '        }' \
    '    }' \
    '}' \
    > "$app_src/MuseHubApplication.kt"

printf '%s\n' \
    'package com.bidunnn.musehub' \
    '' \
    'import androidx.datastore.core.DataStore' \
    'import androidx.datastore.preferences.core.Preferences' \
    'import androidx.datastore.preferences.core.booleanPreferencesKey' \
    'import androidx.datastore.preferences.core.edit' \
    'import androidx.datastore.preferences.core.stringPreferencesKey' \
    'import com.bidunnn.musehub.core.ui.theme.ThemeMode' \
    'import javax.inject.Inject' \
    'import javax.inject.Singleton' \
    'import kotlinx.coroutines.flow.Flow' \
    'import kotlinx.coroutines.flow.map' \
    '' \
    '@Singleton' \
    'class AppPreferences @Inject constructor(' \
    '    private val dataStore: DataStore<Preferences>,' \
    ') {' \
    '    private val themeKey = stringPreferencesKey("theme_mode")' \
    '    private val flagSecureKey = booleanPreferencesKey("flag_secure")' \
    '' \
    '    val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->' \
    '        prefs[themeKey]?.let { raw -> runCatching { ThemeMode.valueOf(raw) }.getOrNull() } ?: ThemeMode.SYSTEM' \
    '    }' \
    '' \
    '    val flagSecureEnabled: Flow<Boolean> = dataStore.data.map { prefs ->' \
    '        prefs[flagSecureKey] ?: false' \
    '    }' \
    '' \
    '    suspend fun setThemeMode(mode: ThemeMode) {' \
    '        dataStore.edit { it[themeKey] = mode.name }' \
    '    }' \
    '' \
    '    suspend fun setFlagSecure(enabled: Boolean) {' \
    '        dataStore.edit { it[flagSecureKey] = enabled }' \
    '    }' \
    '}' \
    > "$app_src/AppPreferences.kt"

printf '%s\n' \
    'package com.bidunnn.musehub' \
    '' \
    'import androidx.activity.compose.BackHandler' \
    'import androidx.compose.foundation.background' \
    'import androidx.compose.foundation.clickable' \
    'import androidx.compose.foundation.layout.Arrangement' \
    'import androidx.compose.foundation.layout.Box' \
    'import androidx.compose.foundation.layout.BoxWithConstraints' \
    'import androidx.compose.foundation.layout.Column' \
    'import androidx.compose.foundation.layout.Row' \
    'import androidx.compose.foundation.layout.WindowInsets' \
    'import androidx.compose.foundation.layout.fillMaxHeight' \
    'import androidx.compose.foundation.layout.fillMaxSize' \
    'import androidx.compose.foundation.layout.fillMaxWidth' \
    'import androidx.compose.foundation.layout.height' \
    'import androidx.compose.foundation.layout.navigationBars' \
    'import androidx.compose.foundation.layout.padding' \
    'import androidx.compose.foundation.layout.statusBars' \
    'import androidx.compose.foundation.layout.width' \
    'import androidx.compose.foundation.layout.windowInsetsPadding' \
    'import androidx.compose.foundation.shape.RoundedCornerShape' \
    'import androidx.compose.material3.HorizontalDivider' \
    'import androidx.compose.material3.Text' \
    'import androidx.compose.material3.VerticalDivider' \
    'import androidx.compose.runtime.Composable' \
    'import androidx.compose.runtime.mutableStateListOf' \
    'import androidx.compose.runtime.remember' \
    'import androidx.compose.ui.Alignment' \
    'import androidx.compose.ui.Modifier' \
    'import androidx.compose.ui.draw.clip' \
    'import androidx.compose.ui.graphics.Color' \
    'import androidx.compose.ui.unit.dp' \
    'import com.bidunnn.musehub.core.ui.components.MuseGridIcon' \
    'import com.bidunnn.musehub.core.ui.components.MuseInboxIcon' \
    'import com.bidunnn.musehub.core.ui.components.MuseMoreIcon' \
    'import com.bidunnn.musehub.core.ui.components.MuseShieldIcon' \
    'import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles' \
    'import com.bidunnn.musehub.core.ui.theme.MuseHubTheme' \
    'import com.bidunnn.musehub.core.ui.theme.ThemeMode' \
    'import com.bidunnn.musehub.feature.hub.HubRoute' \
    'import com.bidunnn.musehub.feature.more.MoreScreen' \
    'import com.bidunnn.musehub.feature.network.NetworkPlaceholderScreen' \
    'import com.bidunnn.musehub.feature.queue.QueuePlaceholderScreen' \
    'import com.bidunnn.musehub.feature.workspace.WorkspacePlaceholderScreen' \
    '' \
    'private enum class TopTab(val label: String) { HUB("Hub"), QUEUE("Queue"), NETWORK("Network"), MORE("More") }' \
    '' \
    'private sealed interface AppRoute {' \
    '    data class Tab(val tab: TopTab) : AppRoute' \
    '    data class Workspace(val accountId: String) : AppRoute' \
    '}' \
    '' \
    '@Composable' \
    'fun MuseHubAppShell(' \
    '    themeMode: ThemeMode,' \
    '    flagSecureEnabled: Boolean,' \
    '    onThemeChange: (ThemeMode) -> Unit,' \
    '    onFlagSecureChange: (Boolean) -> Unit,' \
    ') {' \
    '    val backStack = remember { mutableStateListOf<AppRoute>(AppRoute.Tab(TopTab.HUB)) }' \
    '    val current = backStack.last()' \
    '    val activeTab = (current as? AppRoute.Tab)?.tab' \
    '    val colors = MuseHubTheme.colors' \
    '' \
    '    BackHandler(enabled = backStack.size > 1) {' \
    '        backStack.removeAt(backStack.lastIndex)' \
    '    }' \
    '' \
    '    fun selectTab(tab: TopTab) {' \
    '        backStack.clear()' \
    '        backStack.add(AppRoute.Tab(tab))' \
    '    }' \
    '' \
    '    val body: @Composable () -> Unit = {' \
    '        when (current) {' \
    '            is AppRoute.Tab -> when (current.tab) {' \
    '                TopTab.HUB -> HubRoute(' \
    '                    onOpenAccount = { id -> backStack.add(AppRoute.Workspace(id)) },' \
    '                    onOpenSplit = { backStack.add(AppRoute.Workspace("split")) },' \
    '                    onOpenNetwork = { selectTab(TopTab.NETWORK) },' \
    '                )' \
    '                TopTab.QUEUE -> QueuePlaceholderScreen()' \
    '                TopTab.NETWORK -> NetworkPlaceholderScreen()' \
    '                TopTab.MORE -> MoreScreen(' \
    '                    themeMode = themeMode,' \
    '                    flagSecureEnabled = flagSecureEnabled,' \
    '                    onThemeChange = onThemeChange,' \
    '                    onFlagSecureChange = onFlagSecureChange,' \
    '                )' \
    '            }' \
    '            is AppRoute.Workspace -> WorkspacePlaceholderScreen()' \
    '        }' \
    '    }' \
    '' \
    '    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(colors.bgCanvas).windowInsetsPadding(WindowInsets.statusBars)) {' \
    '        val useRail = maxWidth >= 600.dp && activeTab != null' \
    '        if (useRail) {' \
    '            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {' \
    '                Column(' \
    '                    modifier = Modifier.width(80.dp).fillMaxHeight().background(colors.bgSurface).padding(vertical = 12.dp),' \
    '                    horizontalAlignment = Alignment.CenterHorizontally,' \
    '                    verticalArrangement = Arrangement.spacedBy(8.dp),' \
    '                ) {' \
    '                    TopTab.entries.forEach { tab ->' \
    '                        NavItem(tab = tab, selected = activeTab == tab, onClick = { selectTab(tab) })' \
    '                    }' \
    '                }' \
    '                VerticalDivider(color = colors.borderSubtle, thickness = 1.dp)' \
    '                Box(Modifier.weight(1f).fillMaxHeight()) { body() }' \
    '            }' \
    '        } else {' \
    '            Column(Modifier.fillMaxSize()) {' \
    '                Box(Modifier.weight(1f).fillMaxWidth()) { body() }' \
    '                if (activeTab != null) {' \
    '                    Column(Modifier.fillMaxWidth().background(colors.bgSurface).windowInsetsPadding(WindowInsets.navigationBars)) {' \
    '                        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)' \
    '                        Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {' \
    '                            TopTab.entries.forEach { tab ->' \
    '                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {' \
    '                                    NavItem(tab = tab, selected = activeTab == tab, onClick = { selectTab(tab) })' \
    '                                }' \
    '                            }' \
    '                        }' \
    '                    }' \
    '                }' \
    '            }' \
    '        }' \
    '    }' \
    '}' \
    '' \
    '@Composable' \
    'private fun NavItem(tab: TopTab, selected: Boolean, onClick: () -> Unit) {' \
    '    val colors = MuseHubTheme.colors' \
    '    val iconTint: Color = if (selected) colors.textPrimary else colors.textTertiary' \
    '    Column(' \
    '        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),' \
    '        horizontalAlignment = Alignment.CenterHorizontally,' \
    '        verticalArrangement = Arrangement.spacedBy(3.dp),' \
    '    ) {' \
    '        Box(' \
    '            modifier = Modifier' \
    '                .width(48.dp)' \
    '                .height(28.dp)' \
    '                .clip(RoundedCornerShape(14.dp))' \
    '                .background(if (selected) colors.navIndicator else Color.Transparent),' \
    '            contentAlignment = Alignment.Center,' \
    '        ) {' \
    '            when (tab) {' \
    '                TopTab.HUB -> MuseGridIcon(iconTint)' \
    '                TopTab.QUEUE -> MuseInboxIcon(iconTint)' \
    '                TopTab.NETWORK -> MuseShieldIcon(iconTint)' \
    '                TopTab.MORE -> MuseMoreIcon(iconTint)' \
    '            }' \
    '        }' \
    '        Text(tab.label, style = MuseHubTextStyles.Meta, color = if (selected) colors.textPrimary else colors.textTertiary, maxLines = 1)' \
    '    }' \
    '}' \
    > "$app_src/MuseHubAppShell.kt"

printf '%s\n' \
    'package com.bidunnn.musehub' \
    '' \
    'import android.os.Bundle' \
    'import androidx.activity.ComponentActivity' \
    'import androidx.activity.compose.setContent' \
    'import androidx.activity.enableEdgeToEdge' \
    'import androidx.compose.runtime.getValue' \
    'import androidx.lifecycle.compose.collectAsStateWithLifecycle' \
    'import androidx.lifecycle.lifecycleScope' \
    'import com.bidunnn.musehub.core.security.PrivacyWindowHelper' \
    'import com.bidunnn.musehub.core.ui.theme.MuseHubTheme' \
    'import com.bidunnn.musehub.core.ui.theme.ThemeMode' \
    'import dagger.hilt.android.AndroidEntryPoint' \
    'import javax.inject.Inject' \
    'import kotlinx.coroutines.launch' \
    '' \
    '@AndroidEntryPoint' \
    'class MainActivity : ComponentActivity() {' \
    '    @Inject lateinit var prefs: AppPreferences' \
    '' \
    '    override fun onCreate(savedInstanceState: Bundle?) {' \
    '        super.onCreate(savedInstanceState)' \
    '        enableEdgeToEdge()' \
    '        setContent {' \
    '            val themeMode by prefs.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)' \
    '            val flagSecure by prefs.flagSecureEnabled.collectAsStateWithLifecycle(initialValue = false)' \
    '            PrivacyWindowHelper.setSecureFlag(this, flagSecure)' \
    '            MuseHubTheme(themeMode = themeMode) {' \
    '                MuseHubAppShell(' \
    '                    themeMode = themeMode,' \
    '                    flagSecureEnabled = flagSecure,' \
    '                    onThemeChange = { mode -> lifecycleScope.launch { prefs.setThemeMode(mode) } },' \
    '                    onFlagSecureChange = { enabled -> lifecycleScope.launch { prefs.setFlagSecure(enabled) } },' \
    '                )' \
    '            }' \
    '        }' \
    '    }' \
    '}' \
    > "$app_src/MainActivity.kt"

# Zero-flash DayNight window backgrounds matching DESIGN.md bg.canvas
printf '%s\n' \
    '<?xml version="1.0" encoding="utf-8"?>' \
    '<resources>' \
    '    <style name="Theme.MuseHub" parent="android:Theme.DeviceDefault.DayNight.NoActionBar">' \
    '        <item name="android:windowBackground">@color/musehub_canvas</item>' \
    '    </style>' \
    '    <color name="musehub_canvas">#F2F3F5</color>' \
    '</resources>' \
    > app/src/main/res/values/themes.xml

printf '%s\n' \
    '<?xml version="1.0" encoding="utf-8"?>' \
    '<resources>' \
    '    <color name="musehub_canvas">#111214</color>' \
    '</resources>' \
    > app/src/main/res/values-night/themes.xml

# Monochrome adaptive icon & 24dp notification icon (DESIGN.md §9)
printf '%s\n' \
    '<?xml version="1.0" encoding="utf-8"?>' \
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"' \
    '    android:width="108dp"' \
    '    android:height="108dp"' \
    '    android:viewportWidth="108"' \
    '    android:viewportHeight="108">' \
    '    <path android:fillColor="#14161A" android:fillAlpha="0.35"' \
    '        android:pathData="M34,34h24a10,10 0 0 1 10,10v28a10,10 0 0 1 -10,10h-24a10,10 0 0 1 -10,-10v-28a10,10 0 0 1 10,-10z" />' \
    '    <path android:fillColor="#14161A"' \
    '        android:pathData="M50,26h24a10,10 0 0 1 10,10v28a10,10 0 0 1 -10,10h-24a10,10 0 0 1 -10,-10v-28a10,10 0 0 1 10,-10z" />' \
    '</vector>' \
    > app/src/main/res/drawable/ic_launcher_foreground.xml

printf '%s\n' \
    '<?xml version="1.0" encoding="utf-8"?>' \
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"' \
    '    android:width="108dp"' \
    '    android:height="108dp"' \
    '    android:viewportWidth="108"' \
    '    android:viewportHeight="108">' \
    '    <path android:fillColor="#F2F3F5" android:pathData="M0,0h108v108h-108z" />' \
    '</vector>' \
    > app/src/main/res/drawable/ic_launcher_background.xml

printf '%s\n' \
    '<?xml version="1.0" encoding="utf-8"?>' \
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"' \
    '    android:width="24dp"' \
    '    android:height="24dp"' \
    '    android:viewportWidth="24"' \
    '    android:viewportHeight="24">' \
    '    <path android:fillColor="#FFFFFF"' \
    '        android:pathData="M4,6h8a2,2 0 0 1 2,2v10a2,2 0 0 1 -2,2h-8a2,2 0 0 1 -2,-2v-10a2,2 0 0 1 2,-2zM11,4h9a2,2 0 0 1 2,2v10a2,2 0 0 1 -2,2h-2v-10a4,4 0 0 0 -4,-4h-3z" />' \
    '</vector>' \
    > app/src/main/res/drawable/ic_stat_muse.xml

printf '%s\n' \
    '<?xml version="1.0" encoding="utf-8"?>' \
    '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">' \
    '    <background android:drawable="@drawable/ic_launcher_background" />' \
    '    <foreground android:drawable="@drawable/ic_launcher_foreground" />' \
    '    <monochrome android:drawable="@drawable/ic_launcher_foreground" />' \
    '</adaptive-icon>' \
    > app/src/main/res/mipmap-anydpi/ic_launcher.xml

cp app/src/main/res/mipmap-anydpi/ic_launcher.xml app/src/main/res/mipmap-anydpi/ic_launcher_round.xml

printf '%s\n' \
    '<?xml version="1.0" encoding="utf-8"?>' \
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android">' \
    '' \
    '    <uses-permission android:name="android.permission.INTERNET" />' \
    '    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />' \
    '' \
    '    <application' \
    '        android:name=".MuseHubApplication"' \
    '        android:allowBackup="false"' \
    '        android:dataExtractionRules="@xml/data_extraction_rules"' \
    '        android:fullBackupContent="@xml/backup_rules"' \
    '        android:icon="@mipmap/ic_launcher"' \
    '        android:roundIcon="@mipmap/ic_launcher_round"' \
    '        android:label="@string/app_name"' \
    '        android:supportsRtl="true"' \
    '        android:theme="@style/Theme.MuseHub"' \
    '        android:usesCleartextTraffic="false">' \
    '' \
    '        <activity' \
    '            android:name=".MainActivity"' \
    '            android:exported="true"' \
    '            android:windowSoftInputMode="adjustResize">' \
    '            <intent-filter>' \
    '                <action android:name="android.intent.action.MAIN" />' \
    '                <category android:name="android.intent.category.LAUNCHER" />' \
    '            </intent-filter>' \
    '        </activity>' \
    '    </application>' \
    '</manifest>' \
    > app/src/main/AndroidManifest.xml

# Full M1 Verification Gate!
termux-wake-lock
env JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$PREFIX/tmp" sh ./gradlew testDebugUnitTest lintDebug assembleDebug
termux-wake-unlock
ls -lh app/build/outputs/apk/debug/