package com.parkpay.ui.cards_settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.parkpay.ui.components.PlatinumPrimaryButton
import com.parkpay.ui.theme.ObsidianColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyLicensesSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Privacy & open-source licenses",
                style = MaterialTheme.typography.headlineMedium,
                color = ObsidianColors.Platinum
            )

            Text(
                text = "Privacy Architecture",
                style = MaterialTheme.typography.titleMedium,
                color = ObsidianColors.Platinum
            )
            Text(
                text = "• ParkPay has no internet permission and cannot upload SMS or financial data.\n" +
                    "• Only incoming RECEIVE_SMS is requested; past inbox messages are never scanned.\n" +
                    "• Original SMS text is parsed strictly in RAM and discarded immediately.\n" +
                    "• Local SQLite records are encrypted with SQLCipher using an Android Keystore key.\n" +
                    "• Cloud backups and device transfers are disabled.",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.Muted
            )

            HorizontalDivider(color = ObsidianColors.OutlineVariant)

            Text(
                text = "SQLCipher for Android (BSD License)",
                style = MaterialTheme.typography.titleMedium,
                color = ObsidianColors.Platinum
            )
            Text(
                text = "Copyright (c) 2008-2026, ZETETIC LLC\n" +
                    "All rights reserved.\n\n" +
                    "Redistribution and use in source and binary forms, with or without modification, " +
                    "are permitted provided that the following conditions are met:\n" +
                    "• Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.\n" +
                    "• Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.\n" +
                    "• Neither the name of ZETETIC LLC nor the names of its contributors may be used to endorse or promote products derived from this software without specific prior written permission.",
                style = MaterialTheme.typography.labelMedium,
                color = ObsidianColors.Muted
            )

            PlatinumPrimaryButton(
                text = "Close",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
