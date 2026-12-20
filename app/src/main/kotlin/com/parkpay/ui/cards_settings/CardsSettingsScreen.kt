package com.parkpay.ui.cards_settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.parkpay.BuildConfig
import com.parkpay.core.model.Account
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.Card
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.CycleStage
import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.data.backup.DetectedLocalBackup
import com.parkpay.sms.SmsPermissionMonitor
import com.parkpay.ui.LocalBackupCheckState
import com.parkpay.ui.ParkPayUiState
import com.parkpay.ui.components.AccountEditorSheet
import com.parkpay.ui.components.CardEditorSheet
import com.parkpay.ui.components.CardRuleEditorSheet
import com.parkpay.ui.components.EmptyPlaceholder
import com.parkpay.ui.components.GlossyCreditCardVisual
import com.parkpay.ui.components.IconBadge
import com.parkpay.ui.components.LocalBackupManageSheet
import com.parkpay.ui.components.MinimalCard
import com.parkpay.ui.components.ObsidianSecondaryButton
import com.parkpay.ui.components.PlatinumPrimaryButton
import com.parkpay.ui.components.PlatinumSwitch
import com.parkpay.ui.components.StatusPill
import com.parkpay.ui.components.StickyScreenHeader
import com.parkpay.ui.components.formatBackupTimestamp
import com.parkpay.ui.components.tabularStyle
import com.parkpay.ui.onboarding.GuidedTourStep
import com.parkpay.ui.onboarding.TourTargetIds
import com.parkpay.ui.onboarding.tourTarget
import com.parkpay.ui.theme.ObsidianColors
import kotlin.math.absoluteValue

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardsSettingsScreen(
    state: ParkPayUiState,
    activeTourStep: GuidedTourStep? = null,
    backupCheckState: LocalBackupCheckState = LocalBackupCheckState.Idle,
    isExportingBackup: Boolean = false,
    onOpenAddPurchase: () -> Unit,
    onCreateCard: (String, String?, String?, Int, Int, Long, String?) -> Unit,
    onUpdateCard: (Card) -> Unit,
    onArchiveCard: (String, Boolean) -> Unit,
    onCreateAccount: (String, AccountKind, String) -> Unit,
    onUpdateAccount: (Account) -> Unit,
    onArchiveAccount: (String, Boolean) -> Unit,
    onSaveCardRule: (String, String?, String?) -> Unit,
    onDeleteCardRule: (String) -> Unit,
    onSetSmsEnabled: (Boolean) -> Unit,
    onSetNotificationsEnabled: (Boolean) -> Unit,
    onExportLocalBackup: (Uri?) -> Unit = {},
    onCheckLocalBackup: () -> Unit = {},
    onInspectBackupFile: (Uri) -> Unit = {},
    onConfirmRestoreBackup: (DetectedLocalBackup) -> Unit = {},
    onResetBackupCheck: () -> Unit = {},
    onReplayTour: () -> Unit,
    onTestSmsInMemory: (String, String) -> ParsedSmsResult,
    onLoadSampleData: () -> Unit,
    onClearSampleData: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasSmsPermission by remember {
        mutableStateOf(SmsPermissionMonitor.hasReceiveSmsPermission(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasSmsPermission = SmsPermissionMonitor.hasReceiveSmsPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var editingCard by remember { mutableStateOf<Card?>(null) }
    var showCreateCard by remember { mutableStateOf(false) }

    var editingAccount by remember { mutableStateOf<Account?>(null) }
    var showCreateAccount by remember { mutableStateOf(false) }

    var showCreateRule by remember { mutableStateOf(false) }
    var showLocalBackupSheet by remember { mutableStateOf(false) }
    var showSandbox by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var showRestrictedGuide by remember { mutableStateOf(false) }

    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasSmsPermission = granted
        onSetSmsEnabled(granted)
        if (!granted) {
            showRestrictedGuide = true
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        onSetNotificationsEnabled(granted)
    }

    val snapshot = state.snapshot
    val currencyCode = state.settings.defaultCurrencyCode
    val headerTotals = remember(snapshot.activeCurrencyTotals, currencyCode) {
        snapshot.activeCurrencyTotals.firstOrNull { it.currencyCode == currencyCode }
            ?: snapshot.activeCurrencyTotals.firstOrNull()
    }
    val parkedMinor = headerTotals?.totalSetAsideMinor ?: 0L
    val remainingMinor = headerTotals?.totalRemainingToSetAsideMinor ?: 0L

    val allCards = state.cards
    val pagerState = rememberPagerState(pageCount = { allCards.size.coerceAtLeast(1) })
    val selectedCard = allCards.getOrNull(pagerState.currentPage)

    val parkedByAccountId = remember(snapshot.parkedByAccount) {
        snapshot.parkedByAccount.associateBy { it.account.id }
    }

    val unpaidByCardId = remember(state.allUnpaidCycles) {
        state.allUnpaidCycles.groupBy { it.card.id }
    }
    val listState = rememberLazyListState()

    LaunchedEffect(activeTourStep, allCards.isEmpty()) {
        if (activeTourStep == GuidedTourStep.STEP_5_CARDS_PRIVACY) {
            val targetIdx = if (allCards.isEmpty()) 2 else 3
            listState.scrollToItem(targetIdx)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.Background)
    ) {
        StickyScreenHeader(
            title = "Cards",
            parkedMinor = parkedMinor,
            remainingMinor = remainingMinor,
            currencyCode = currencyCode,
            onAddEntryClick = onOpenAddPurchase
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianColors.Background),
            contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Section 1: Your cards (swipeable smoked obsidian glass deck)
            item("cards_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Your cards",
                        style = MaterialTheme.typography.titleMedium,
                        color = ObsidianColors.Platinum
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (allCards.size > 1) {
                            Text(
                                text = "Swipe to inspect",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Muted
                            )
                        }
                        Text(
                            text = "+ Card",
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianColors.Platinum,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showCreateCard = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (allCards.isEmpty()) {
                item("empty_cards") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        EmptyPlaceholder(
                            title = "No cards added",
                            subtitle = "Add your credit cards with bill and due dates.",
                            actionLabel = "Add card",
                            onAction = { showCreateCard = true }
                        )
                    }
                }
            } else {
                item("card_pager") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(start = 16.dp, end = 44.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) { page ->
                            val card = allCards[page]
                            val cardCycles = unpaidByCardId[card.id].orEmpty()
                            val cardRemainingMinor = cardCycles.sumOf { summary ->
                                summary.totalsByCurrency
                                    .firstOrNull { it.currencyCode == currencyCode }
                                    ?.remainingToSetAsideMinor ?: 0L
                            }
                            val remainingColor = when {
                                card.archived -> ObsidianColors.Muted
                                cardRemainingMinor == 0L -> ObsidianColors.Success
                                cardCycles.any { it.stage == CycleStage.BILLED_DUE } -> ObsidianColors.Warning
                                else -> ObsidianColors.Platinum
                            }

                            val pageOffset = ((pagerState.currentPage - page) +
                                pagerState.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)

                            GlossyCreditCardVisual(
                                card = card,
                                remainingMinor = cardRemainingMinor,
                                remainingColor = remainingColor,
                                currencyCode = currencyCode,
                                onClick = { editingCard = card },
                                modifier = Modifier.graphicsLayer {
                                    val scale = lerp(0.94f, 1f, 1f - pageOffset)
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = lerp(0.7f, 1f, 1f - pageOffset)
                                }
                            )
                        }

                        if (allCards.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                allCards.forEachIndexed { index, _ ->
                                    val active = index == pagerState.currentPage
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .size(if (active) 7.dp else 5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (active) ObsidianColors.Platinum
                                                else ObsidianColors.OutlineVariant
                                            )
                                    )
                                }
                            }
                        }

                        selectedCard?.let { card ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ObsidianSecondaryButton(
                                    text = "Edit ${card.nickname}",
                                    onClick = { editingCard = card },
                                    modifier = Modifier.weight(1f),
                                    height = 36.dp
                                )
                                ObsidianSecondaryButton(
                                    text = if (card.archived) "Restore" else "Archive",
                                    onClick = { onArchiveCard(card.id, !card.archived) },
                                    height = 36.dp
                                )
                            }
                        }
                    }
                }

                // Section 2: SMS matching · [Selected Card]
                item("sms_rules") {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = selectedCard?.let { card ->
                                    val shortName = card.nickname.substringBefore(" ")
                                    val last4 = card.last4Hint?.let { " ••$it" } ?: ""
                                    "SMS matching · $shortName$last4"
                                } ?: "SMS matching",
                                style = MaterialTheme.typography.titleMedium,
                                color = ObsidianColors.Platinum
                            )
                            Text(
                                text = "+ Add rule",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (state.activeCards.isNotEmpty()) {
                                    ObsidianColors.Platinum
                                } else {
                                    ObsidianColors.Muted
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = state.activeCards.isNotEmpty()) {
                                        showCreateRule = true
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        AnimatedContent(
                            targetState = selectedCard?.id,
                            label = "rulesForCard"
                        ) { cardId ->
                            val rulesForCard = state.cardRules.filter { cardId == null || it.cardId == cardId }
                            MinimalCard(contentPadding = 12.dp, cornerRadius = 12.dp) {
                                if (rulesForCard.isEmpty()) {
                                    Text(
                                        text = "No extra rules. Saving last-4 digits on this card automatically matches incoming SMS.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ObsidianColors.Muted
                                    )
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rulesForCard.forEach { rule ->
                                            val label = buildString {
                                                rule.last4Hint?.let { append("••$it") }
                                                if (!rule.last4Hint.isNullOrBlank() &&
                                                    !rule.senderToken.isNullOrBlank()
                                                ) {
                                                    append(" · ")
                                                }
                                                rule.senderToken?.takeIf { it.isNotBlank() }
                                                    ?.let { append(it) }
                                            }
                                            Surface(
                                                onClick = { onDeleteCardRule(rule.id) },
                                                shape = RoundedCornerShape(8.dp),
                                                color = ObsidianColors.SurfaceHigh,
                                                border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(
                                                        horizontal = 10.dp,
                                                        vertical = 6.dp
                                                    ),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = label,
                                                        style = tabularStyle(MaterialTheme.typography.labelMedium),
                                                        color = ObsidianColors.Platinum
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = "Delete rule",
                                                        tint = ObsidianColors.Muted,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section 3 & 4 grouped cleanly so Step 5 highlights Bank accounts + Capture & privacy + Replay tour
            item("tour_accounts_privacy_block") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .tourTarget(TourTargetIds.CARDS_ACCOUNTS_PRIVACY),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Bank accounts",
                            style = MaterialTheme.typography.titleMedium,
                            color = ObsidianColors.Platinum
                        )
                        Text(
                            text = "+ Account",
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianColors.Platinum,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showCreateAccount = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    if (state.accounts.isEmpty()) {
                        EmptyPlaceholder(
                            title = "No bank accounts added",
                            subtitle = "Add the Savings / Set-Aside account where you park money for card bills.",
                            actionLabel = "Add account",
                            onAction = { showCreateAccount = true }
                        )
                    } else {
                        MinimalCard(contentPadding = 0.dp, cornerRadius = 12.dp) {
                            state.accounts.forEachIndexed { idx, account ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = ObsidianColors.OutlineVariant
                                    )
                                }
                                val isSetAside = account.kind == AccountKind.SET_ASIDE
                                val parkedMinorAcc =
                                    parkedByAccountId[account.id]?.totalsByCurrency?.get(currencyCode) ?: 0L

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { editingAccount = account }
                                        .padding(horizontal = 14.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconBadge(
                                        icon = if (isSetAside) Icons.Rounded.Savings else Icons.Rounded.AccountBalance,
                                        tint = if (isSetAside) ObsidianColors.OnSuccessContainer else ObsidianColors.Muted,
                                        backgroundColor = if (isSetAside) ObsidianColors.SuccessContainer else ObsidianColors.SurfaceHigh,
                                        size = 34.dp,
                                        iconSize = 17.dp,
                                        borderColor = if (isSetAside) {
                                            ObsidianColors.Success.copy(alpha = 0.25f)
                                        } else {
                                            ObsidianColors.OutlineVariant
                                        }
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = account.nickname + if (account.archived) " (Archived)" else "",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = ObsidianColors.Platinum
                                        )
                                        Text(
                                            text = when {
                                                isSetAside && parkedMinorAcc > 0L ->
                                                    "Parked: ${CurrencyCatalog.formatMinor(parkedMinorAcc, currencyCode)}"
                                                isSetAside -> "Destination for parked funds"
                                                else -> "Optional source account"
                                            },
                                            style = tabularStyle(MaterialTheme.typography.labelMedium),
                                            color = if (isSetAside && parkedMinorAcc > 0L) {
                                                ObsidianColors.Success
                                            } else {
                                                ObsidianColors.Muted
                                            }
                                        )
                                    }
                                    if (isSetAside && !account.archived) {
                                        StatusPill(
                                            text = "Set-aside destination",
                                            containerColor = ObsidianColors.SuccessContainer,
                                            contentColor = ObsidianColors.OnSuccessContainer,
                                            borderColor = ObsidianColors.Success.copy(alpha = 0.25f)
                                        )
                                    } else {
                                        StatusPill(
                                            text = if (account.archived) "Restore" else "Source",
                                            containerColor = ObsidianColors.SurfaceHigh,
                                            contentColor = ObsidianColors.Muted,
                                            borderColor = ObsidianColors.OutlineVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "Capture & privacy",
                        style = MaterialTheme.typography.titleMedium,
                        color = ObsidianColors.Platinum,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    MinimalCard(contentPadding = 14.dp, cornerRadius = 12.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(
                                icon = Icons.Rounded.Sms,
                                tint = ObsidianColors.Platinum,
                                backgroundColor = ObsidianColors.SurfaceHigh,
                                size = 34.dp,
                                iconSize = 17.dp,
                                borderColor = ObsidianColors.OutlineVariant
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Incoming SMS capture",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.Platinum
                                )
                                Text(
                                    text = when {
                                        !hasSmsPermission -> "Permission not granted · Manual mode active"
                                        state.settings.smsCaptureEnabled -> "Parse bank transaction alerts offline on-device"
                                        else -> "Paused by you"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Muted
                                )
                            }
                            PlatinumSwitch(
                                checked = hasSmsPermission && state.settings.smsCaptureEnabled,
                                onCheckedChange = { wantEnable ->
                                    if (!wantEnable) {
                                        onSetSmsEnabled(false)
                                    } else if (hasSmsPermission) {
                                        onSetSmsEnabled(true)
                                    } else {
                                        smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                                    }
                                }
                            )
                        }

                        if (!hasSmsPermission) {
                            Spacer(modifier = Modifier.height(10.dp))
                            ObsidianSecondaryButton(
                                text = "Permission / Restricted Settings help",
                                onClick = { showRestrictedGuide = true },
                                modifier = Modifier.fillMaxWidth(),
                                height = 36.dp
                            )
                        }
                    }

                    MinimalCard(contentPadding = 14.dp, cornerRadius = 12.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(
                                icon = Icons.Rounded.Notifications,
                                tint = ObsidianColors.OnWarningContainer,
                                backgroundColor = ObsidianColors.WarningContainer,
                                size = 34.dp,
                                iconSize = 17.dp,
                                borderColor = ObsidianColors.Warning.copy(alpha = 0.25f)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Local purchase alerts",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.Platinum
                                )
                                Text(
                                    text = "Notify locally when an incoming SMS alert is captured",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Muted
                                )
                            }
                            PlatinumSwitch(
                                checked = state.settings.notificationsEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !SmsPermissionMonitor.hasNotificationPermission(context)
                                    ) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        onSetNotificationsEnabled(enable)
                                    }
                                }
                            )
                        }
                    }

                    MinimalCard(
                        contentPadding = 14.dp,
                        cornerRadius = 12.dp,
                        onClick = onReplayTour
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(
                                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                                tint = ObsidianColors.Platinum,
                                backgroundColor = ObsidianColors.SurfaceHigh,
                                size = 34.dp,
                                iconSize = 17.dp,
                                borderColor = ObsidianColors.OutlineVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Replay guided tour",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.Platinum
                                )
                                Text(
                                    text = "Walk through Overview, Activity & privacy basics",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Muted
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = ObsidianColors.Muted
                            )
                        }
                    }
                }
            }

            item("report_bug_trigger") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    MinimalCard(
                        contentPadding = 14.dp,
                        cornerRadius = 12.dp,
                        onClick = {
                            val body = buildString {
                                append("Hi Thamizh,\n\nI found an issue in ParkPay:\n\n")
                                append("Steps to reproduce:\n1. \n2. \n\n")
                                append("---\n")
                                append("App version: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
                                append("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
                                append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\n")
                            }
                            val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:thamizhbharathi22@gmail.com")
                                putExtra(Intent.EXTRA_SUBJECT, "ParkPay v${BuildConfig.VERSION_NAME} Bug Report")
                                putExtra(Intent.EXTRA_TEXT, body)
                            }
                            runCatching { context.startActivity(emailIntent) }
                                .onFailure {
                                    Toast.makeText(
                                        context,
                                        "No email app found. Email thamizhbharathi22@gmail.com",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(
                                icon = Icons.Rounded.BugReport,
                                tint = ObsidianColors.Platinum,
                                backgroundColor = ObsidianColors.SurfaceHigh,
                                size = 34.dp,
                                iconSize = 17.dp,
                                borderColor = ObsidianColors.OutlineVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Report a bug",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.Platinum
                                )
                                Text(
                                    text = "Send feedback by email",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Muted
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = ObsidianColors.Muted
                            )
                        }
                    }
                }
            }

            item("local_backup_trigger") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    MinimalCard(
                        contentPadding = 14.dp,
                        cornerRadius = 12.dp,
                        onClick = {
                            onResetBackupCheck()
                            showLocalBackupSheet = true
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(
                                icon = Icons.Rounded.Backup,
                                tint = ObsidianColors.Platinum,
                                backgroundColor = ObsidianColors.SurfaceHigh,
                                size = 34.dp,
                                iconSize = 17.dp,
                                borderColor = ObsidianColors.OutlineVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Local backup",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.Platinum
                                )
                                Text(
                                    text = if (state.settings.lastLocalBackupAtMs > 0L) {
                                        "Last saved: ${formatBackupTimestamp(state.settings.lastLocalBackupAtMs)}"
                                    } else {
                                        "Save on-device or restore .json"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Muted
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = ObsidianColors.Muted
                            )
                        }
                    }
                }
            }

            item("privacy_licenses_trigger") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    MinimalCard(
                        contentPadding = 14.dp,
                        cornerRadius = 12.dp,
                        onClick = { showLicenses = true }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(
                                icon = Icons.Rounded.Policy,
                                tint = ObsidianColors.Muted,
                                backgroundColor = ObsidianColors.SurfaceHigh,
                                size = 34.dp,
                                iconSize = 17.dp,
                                borderColor = ObsidianColors.OutlineVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Privacy & licenses",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.Platinum
                                )
                                Text(
                                    text = "Zero-internet architecture & SQLCipher notices",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Muted
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = ObsidianColors.Muted
                            )
                        }
                    }
                }
            }

            // TEMPORARY DEBUG TOOLS — REMOVE BEFORE MVP RELEASE
            if (BuildConfig.DEBUG) {
                item("debug_tools") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        MinimalCard(
                            containerColor = ObsidianColors.SurfaceLow,
                            contentPadding = 14.dp,
                            cornerRadius = 12.dp
                        ) {
                            Text(
                                text = "Testing tools (Temporary debug stub)",
                                style = MaterialTheme.typography.titleSmall,
                                color = ObsidianColors.Platinum
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Populates sample INR cards, billed/current/paid cycles, partial transfers, and parsed SMS alerts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Muted
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PlatinumPrimaryButton(
                                    text = "Load sample data",
                                    onClick = onLoadSampleData,
                                    modifier = Modifier.weight(1f),
                                    height = 38.dp
                                )
                                ObsidianSecondaryButton(
                                    text = "Reset data",
                                    onClick = onClearSampleData,
                                    modifier = Modifier.weight(1f),
                                    height = 38.dp
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            ObsidianSecondaryButton(
                                text = "In-Memory SMS Test Sandbox",
                                onClick = { showSandbox = true },
                                icon = Icons.Rounded.Terminal,
                                modifier = Modifier.fillMaxWidth(),
                                height = 38.dp
                            )
                        }
                    }
                }
            }

            item("cards_footer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = ObsidianColors.OutlineVariant,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ParkPay",
                            style = MaterialTheme.typography.titleMedium,
                            color = ObsidianColors.Platinum
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = tabularStyle(MaterialTheme.typography.bodySmall),
                            color = ObsidianColors.Muted
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Made with love ❤️ by Thamizh",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                }
            }
        }
    }

    if (showCreateCard || editingCard != null) {
        CardEditorSheet(
            existing = editingCard,
            onDismiss = {
                showCreateCard = false
                editingCard = null
            },
            onCreate = onCreateCard,
            onUpdate = onUpdateCard
        )
    }

    if (showCreateAccount || editingAccount != null) {
        AccountEditorSheet(
            existing = editingAccount,
            defaultCurrencyCode = currencyCode,
            onDismiss = {
                showCreateAccount = false
                editingAccount = null
            },
            onCreate = onCreateAccount,
            onUpdate = onUpdateAccount,
            onToggleArchived = { account ->
                onArchiveAccount(account.id, !account.archived)
            }
        )
    }

    if (showCreateRule) {
        CardRuleEditorSheet(
            activeCards = state.activeCards,
            initialCardId = selectedCard?.id,
            onDismiss = { showCreateRule = false },
            onSave = onSaveCardRule
        )
    }

    if (showSandbox) {
        SmsSandboxSheet(
            cards = state.cards,
            onRunParseInMemory = onTestSmsInMemory,
            onDismiss = { showSandbox = false }
        )
    }

    if (showLocalBackupSheet) {
        LocalBackupManageSheet(
            lastBackupAtMs = state.settings.lastLocalBackupAtMs,
            isExportingBackup = isExportingBackup,
            backupCheckState = backupCheckState,
            onSaveBackupToDevice = { onExportLocalBackup(null) },
            onSaveBackupToUri = { uri -> onExportLocalBackup(uri) },
            onPickRestoreFile = onInspectBackupFile,
            onConfirmRestore = { backup ->
                onConfirmRestoreBackup(backup)
                showLocalBackupSheet = false
            },
            onRetryCheck = onCheckLocalBackup,
            onDismiss = {
                showLocalBackupSheet = false
                onResetBackupCheck()
            }
        )
    }

    if (showLicenses) {
        PrivacyLicensesSheet(onDismiss = { showLicenses = false })
    }

    if (showRestrictedGuide) {
        AlertDialog(
            onDismissRequest = { showRestrictedGuide = false },
            containerColor = ObsidianColors.SurfaceCard,
            titleContentColor = ObsidianColors.Platinum,
            textContentColor = ObsidianColors.Muted,
            title = { Text("Enable SMS access") },
            text = {
                Text(
                    "If SMS permission was denied or greyed out on a sideloaded APK (Android 13+ Restricted Settings):\n\n" +
                        "1. Open App info below\n" +
                        "2. Tap the top-right (⋮) menu -> Allow restricted settings\n" +
                        "3. Go to Permissions -> SMS -> Allow\n\n" +
                        "Manual entry continues to work regardless."
                )
            },
            confirmButton = {
                PlatinumPrimaryButton(
                    text = "Open App info",
                    onClick = {
                        showRestrictedGuide = false
                        context.startActivity(SmsPermissionMonitor.createAppDetailsIntent(context))
                    },
                    height = 36.dp
                )
            },
            dismissButton = {
                TextButton(onClick = { showRestrictedGuide = false }) {
                    Text("Close", color = ObsidianColors.Muted)
                }
            }
        )
    }
}
