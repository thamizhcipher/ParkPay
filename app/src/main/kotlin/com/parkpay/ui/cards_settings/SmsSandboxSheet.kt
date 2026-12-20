package com.parkpay.ui.cards_settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.parkpay.core.model.Card
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.ui.components.MinimalCard
import com.parkpay.ui.components.ObsidianSecondaryButton
import com.parkpay.ui.components.PlatinumPrimaryButton
import com.parkpay.ui.components.tabularStyle
import com.parkpay.ui.theme.ObsidianColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsSandboxSheet(
    cards: List<Card>,
    onRunParseInMemory: (senderHeader: String, sampleBody: String) -> ParsedSmsResult,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var senderHeader by remember { mutableStateOf("") }
    var sampleBody by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ParsedSmsResult?>(null) }

    // Ensure transient test buffer is cleared as soon as the sheet leaves composition.
    DisposableEffect(Unit) {
        onDispose {
            senderHeader = ""
            sampleBody = ""
            result = null
        }
    }

    val cardsById = remember(cards) { cards.associateBy { it.id } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.SurfaceCard,
        contentColor = ObsidianColors.Platinum,
        scrimColor = ObsidianColors.Scrim,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(ObsidianColors.SurfaceBright, RoundedCornerShape(999.dp))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "SMS format test sandbox",
                style = MaterialTheme.typography.headlineMedium,
                color = ObsidianColors.Platinum
            )
            Text(
                text = "Runs locally in memory only. Pasted text is discarded immediately and never saved.",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.Muted
            )

            OutlinedTextField(
                value = senderHeader,
                onValueChange = { senderHeader = it },
                label = { Text("Sender header (optional, e.g. AX-CARD)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = sampleBody,
                onValueChange = { sampleBody = it },
                label = { Text("Paste a sample bank SMS alert") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ObsidianSecondaryButton(
                    text = "Clear",
                    onClick = {
                        senderHeader = ""
                        sampleBody = ""
                        result = null
                    },
                    modifier = Modifier.weight(0.4f)
                )
                PlatinumPrimaryButton(
                    text = "Test parse",
                    onClick = {
                        result = onRunParseInMemory(senderHeader, sampleBody)
                    },
                    modifier = Modifier.weight(0.6f)
                )
            }

            result?.let { parsed ->
                MinimalCard(containerColor = ObsidianColors.SurfaceLow, contentPadding = 14.dp) {
                    when (parsed) {
                        is ParsedSmsResult.Ignored -> {
                            Text(
                                text = "Ignored (${parsed.reason.name.lowercase().replace('_', ' ')})",
                                style = MaterialTheme.typography.titleSmall,
                                color = ObsidianColors.Muted
                            )
                        }
                        is ParsedSmsResult.Detected -> {
                            val cardName = parsed.matchedCardId?.let { cardsById[it]?.nickname }
                                ?: "Unassigned"
                            Text(
                                text = "${parsed.kind.name} · ${parsed.recommendedStatus.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ObsidianColors.Success
                            )
                            Text(
                                text = "${CurrencyCatalog.formatMinor(parsed.amountMinor, parsed.currencyCode)} at ${parsed.merchant}",
                                style = tabularStyle(MaterialTheme.typography.titleSmall),
                                fontWeight = FontWeight.SemiBold,
                                color = ObsidianColors.Platinum
                            )
                            Text(
                                text = "Card: $cardName${parsed.capturedLast4Hint?.let { " (••$it)" }.orEmpty()} · Confidence: ${parsed.confidence.name}",
                                style = tabularStyle(MaterialTheme.typography.bodySmall),
                                color = ObsidianColors.Muted
                            )
                        }
                    }
                }
            }
        }
    }
}
