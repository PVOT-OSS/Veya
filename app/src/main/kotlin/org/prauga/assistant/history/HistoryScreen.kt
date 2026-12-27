// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.history

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.coreui.PvotEmptyContent
import com.prauga.pvot.coreui.PvotErrorContent
import com.prauga.pvot.coreui.PvotLoadingContent
import com.prauga.pvot.coreui.UiState
import com.prauga.pvot.designsystem.components.PvotCardDefaults
import com.prauga.pvot.designsystem.components.PvotSubScreen
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotSwipeRow
import com.prauga.pvot.designsystem.components.list.PvotSwipeRowDefaults
import com.prauga.pvot.designsystem.theme.PvotSpacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.prauga.assistant.R
import org.prauga.assistant.core.ConversationSummary
import org.prauga.assistant.ui.GroupHeading
import org.prauga.assistant.ui.centered

@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val conversations = (state as? UiState.Success)?.data.orEmpty()
    val groups =
        remember(conversations) {
            val today = LocalDate.now()
            conversations.groupBy { period(it.updatedAt, today) }.toSortedMap()
        }
    PvotSubScreen(
        stringResource(R.string.history_title),
        onBack,
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
    ) {
        when {
            state is UiState.Loading -> centered("loading") { PvotLoadingContent() }
            state is UiState.Error ->
                centered("error") {
                    PvotErrorContent(
                        title = stringResource(R.string.history_error_title),
                        message = stringResource(R.string.history_error_message),
                        onRetry = { viewModel.onEvent(HistoryEvent.Retry) },
                    )
                }
            conversations.isEmpty() ->
                centered("empty") {
                    PvotEmptyContent(
                        stringResource(R.string.history_empty),
                        icon = { Icon(painterResource(R.drawable.ic_history), null) },
                    )
                }
        }
        groups.forEach { (period, items) ->
            item(key = period.name, contentType = "period") {
                GroupHeading(stringResource(period.title), Modifier.padding(top = PvotSpacing.S))
            }
            items(items, key = { it.id }, contentType = { "conversation" }) { conversation ->
                ConversationRow(
                    conversation,
                    period,
                    onOpen = { onOpen(conversation.id) },
                    onDelete = { viewModel.onEvent(HistoryEvent.Delete(conversation.id)) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: ConversationSummary,
    period: Period,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    PvotSwipeRow(
        modifier = modifier,
        endAction =
            PvotSwipeRowDefaults.destructiveAction(
                label = stringResource(R.string.action_delete_conversation),
                icon = painterResource(R.drawable.ic_delete),
                onSwipe = onDelete,
            ),
        // As a card's fill, but opaque: the row hides its delete action until swiped.
        containerColor =
            colors.surfaceVariant
                .copy(alpha = PvotCardDefaults.ContainerAlpha)
                .compositeOver(colors.background),
    ) {
        PvotListRow(
            title = conversation.title,
            supportingText = whenSaid(conversation.updatedAt, period),
            onClick = onOpen,
            modifier = Modifier.padding(PvotSpacing.XS),
        )
    }
}

/** Groups conversations the way people think of them, newest first. */
private enum class Period(@StringRes val title: Int) {
    TODAY(R.string.history_today),
    YESTERDAY(R.string.history_yesterday),
    WEEK(R.string.history_week),
    EARLIER(R.string.history_earlier),
}

private fun period(at: Long, today: LocalDate): Period {
    val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val days = ChronoUnit.DAYS.between(day, today)
    return when {
        days <= 0 -> Period.TODAY
        days == 1L -> Period.YESTERDAY
        days < WEEK_DAYS -> Period.WEEK
        else -> Period.EARLIER
    }
}

@Composable
private fun whenSaid(at: Long, period: Period): String {
    val context = LocalContext.current
    val flags =
        when (period) {
            Period.TODAY,
            Period.YESTERDAY -> DateUtils.FORMAT_SHOW_TIME
            Period.WEEK -> DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_TIME
            Period.EARLIER -> DateUtils.FORMAT_SHOW_DATE
        }
    return DateUtils.formatDateTime(context, at, flags)
}

private const val WEEK_DAYS = 7L
