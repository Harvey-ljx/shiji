package com.harvey.shiji.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.harvey.shiji.data.TxType
import com.harvey.shiji.ui.screens.AddEditScreen
import com.harvey.shiji.ui.screens.ArchivedTxnHistoryScreen
import com.harvey.shiji.ui.screens.AssetsScreen
import com.harvey.shiji.ui.screens.DiagnosticsScreen
import com.harvey.shiji.ui.screens.HomeScreen
import com.harvey.shiji.ui.screens.InboxScreen
import com.harvey.shiji.ui.screens.RecordsScreen
import com.harvey.shiji.ui.screens.SettingsScreen
import com.harvey.shiji.ui.screens.StatsScreen

sealed interface Overlay {
    data class Add(
        val id: Long? = null,
        val catKey: String? = null,
        val type: TxType = TxType.EXPENSE,
        val fromInbox: Boolean = false
    ) : Overlay

    data object Settings : Overlay
    data object Inbox : Overlay
    data object Diagnostics : Overlay
    data object ArchivedHistory : Overlay
}

@Composable
fun AppRoot(
    requestedScreen: String? = null,
    onScreenConsumed: () -> Unit = {}
) {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }

    LaunchedEffect(requestedScreen) {
        when (requestedScreen) {
            "inbox" -> { overlay = Overlay.Inbox; onScreenConsumed() }
            "settings" -> { overlay = Overlay.Settings; onScreenConsumed() }
            "records" -> { overlay = null; tab = Tab.RECORDS; onScreenConsumed() }
            "home" -> { overlay = null; tab = Tab.HOME; onScreenConsumed() }
            null -> Unit
            else -> onScreenConsumed()
        }
    }

    BackHandler(enabled = overlay != null) {
        overlay = when (val old = overlay) {
            Overlay.ArchivedHistory, Overlay.Diagnostics -> Overlay.Settings
            is Overlay.Add -> if (old.fromInbox) Overlay.Inbox else null
            else -> null
        }
    }

    Box(Modifier.fillMaxSize().background(Shiji.colors.bg)) {
        Box(Modifier.fillMaxSize()) {
            when (tab) {
                Tab.HOME -> HomeScreen(
                    onOpenRecords = { tab = Tab.RECORDS },
                    onOpenInbox = { overlay = Overlay.Inbox },
                    onOpenSettings = { overlay = Overlay.Settings },
                    onAddWithCat = { overlay = Overlay.Add(catKey = it) },
                    onEdit = { overlay = Overlay.Add(id = it) }
                )
                Tab.RECORDS -> RecordsScreen(
                    onEdit = { overlay = Overlay.Add(id = it) },
                    onOpenSettings = { overlay = Overlay.Settings }
                )
                Tab.STATS -> StatsScreen()
                Tab.ASSETS -> AssetsScreen(
                    onTransfer = { overlay = Overlay.Add(type = TxType.TRANSFER) }
                )
            }
        }

        LedgerBottomBar(
            selected = tab,
            onSelect = { tab = it },
            onAdd = { overlay = Overlay.Add() },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        AnimatedContent(
            targetState = overlay,
            transitionSpec = {
                if (targetState != null) {
                    (slideInVertically(initialOffsetY = { it / 4 }) + fadeIn()) togetherWith fadeOut()
                } else {
                    fadeIn() togetherWith (slideOutVertically(targetOffsetY = { it / 4 }) + fadeOut())
                }
            },
            label = "overlay",
            modifier = Modifier.fillMaxSize()
        ) { ov ->
            when (ov) {
                is Overlay.Add -> AddEditScreen(
                    txnId = ov.id,
                    initialCat = ov.catKey,
                    initialType = ov.type,
                    onClose = { overlay = if (ov.fromInbox) Overlay.Inbox else null }
                )
                Overlay.Settings -> SettingsScreen(
                    onBack = { overlay = null },
                    onOpenDiagnostics = { overlay = Overlay.Diagnostics },
                    onOpenHistory = { overlay = Overlay.ArchivedHistory }
                )
                Overlay.ArchivedHistory -> ArchivedTxnHistoryScreen(onBack = { overlay = Overlay.Settings })
                Overlay.Diagnostics -> DiagnosticsScreen(onBack = { overlay = Overlay.Settings })
                Overlay.Inbox -> InboxScreen(
                    onBack = { overlay = null },
                    onEdit = { id -> overlay = Overlay.Add(id = id, fromInbox = true) }
                )
                null -> Box(Modifier.fillMaxSize())
            }
        }
    }
}
