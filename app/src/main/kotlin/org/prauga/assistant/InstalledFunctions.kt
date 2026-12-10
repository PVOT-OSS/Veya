// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.appfunctions.AppFunctionHandler
import org.prauga.assistant.platform.android.appfunctions.DeclaredFunction
import org.prauga.assistant.understanding.ActionCards
import org.prauga.assistant.understanding.model.AppCard
import org.prauga.assistant.understanding.model.ModelAction

/** Other apps' app functions; only the Pvot OS build reads any. */
class InstalledFunctions(
    private val read: () -> List<DeclaredFunction>,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
) {
    private val state = MutableStateFlow<List<DeclaredFunction>>(emptyList())

    val functions: StateFlow<List<DeclaredFunction>> = state.asStateFlow()

    fun refresh() {
        scope.launch { state.value = withContext(io) { read() } }
    }

    companion object {
        /**
         * A card for every function, so the model reaches it by other words; the app's own
         * description says what it does when it gives one, and the app's name in the examples tells
         * two apps' functions apart.
         */
        fun cards(functions: List<DeclaredFunction>): List<AppCard> =
            functions.sortedWith(compareBy({ it.packageName }, { it.id })).map { function ->
                val app = Utterance(function.appLabel).normalized
                val card =
                    ActionCards.card(
                        function.id,
                        function.description ?: function.label,
                        emptyList(),
                        listOf(function.label, "${function.label} $app"),
                    )
                AppCard(
                    ModelAction(
                        AppFunctionHandler.ID,
                        emptySet(),
                        AppFunctionHandler.entities(function),
                    ),
                    card.text,
                )
            }
    }
}
