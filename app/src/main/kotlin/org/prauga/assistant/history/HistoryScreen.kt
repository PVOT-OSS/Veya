// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.history

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.coreui.PvotEmptyContent
import com.prauga.pvot.coreui.PvotErrorContent
import com.prauga.pvot.coreui.PvotLoadingContent
import com.prauga.pvot.coreui.UiState
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotSwipeRow
import com.prauga.pvot.designsystem.components.list.PvotSwipeRowDefaults
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.prauga.assistant.R
import org.prauga.assistant.core.ConversationSummary

@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.history_title), onBack = onBack, backdrop = null)
        when (val current = state) {
            UiState.Loading -> PvotLoadingContent()
            is UiState.Error ->
                PvotErrorContent(
                    title = stringResource(R.string.history_error_title),
                    message = stringResource(R.string.history_error_message),
                    onRetry = { viewModel.onEvent(HistoryEvent.Retry) },
                )
            is UiState.Success ->
                if (current.data.isEmpty()) {
                    PvotEmptyContent(stringResource(R.string.history_empty))
                } else {
                    ConversationList(
                        current.data,
                        onOpen,
                        { viewModel.onEvent(HistoryEvent.Delete(it)) },
                    )
                }
        }
    }
}

@Composable
private fun ConversationList(
    conversations: List<ConversationSummary>,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val today = LocalDate.now()
    val groups = conversations.groupBy { period(it.updatedAt, today) }.toSortedMap()
    LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(PvotSpacing.L),
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
    ) {
        groups.forEach { (period, items) ->
            item(key = period.name) {
                Text(
                    stringResource(period.title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier.padding(top = PvotSpacing.M, start = PvotSpacing.S).semantics {
                            heading()
                        },
                )
            }
            items(items, key = { it.id }) { conversation ->
                PvotSwipeRow(
                    modifier = Modifier.animateItem(),
                    endAction =
                        PvotSwipeRowDefaults.destructiveAction(
                            label = stringResource(R.string.action_delete_conversation),
                            icon = painterResource(R.drawable.ic_delete),
                            onSwipe = { onDelete(conversation.id) },
                        ),
                ) {
                    PvotListRow(
                        title = conversation.title,
                        supportingText = whenSaid(conversation.updatedAt, period),
                        onClick = { onOpen(conversation.id) },
                    )
                }
            }
        }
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
