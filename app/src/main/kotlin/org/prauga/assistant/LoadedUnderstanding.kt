// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.intent.Understanding
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict
import org.prauga.assistant.platform.binder.AppActionHandler
import org.prauga.assistant.platform.binder.AppActions
import org.prauga.assistant.understanding.model.AppCard
import org.prauga.assistant.understanding.model.ModelAction
import org.prauga.assistant.understanding.model.ModelUnderstanding
import timber.log.Timber

/**
 * Veya's understanding model, loaded on [scope] so that the main thread never waits for it; then
 * kept in step with the actions of the apps the user turned on. Until it has loaded, and in a build
 * without the model or on a phone that can't run it, it abstains and Veya keeps to its phrase
 * rules.
 */
class LoadedUnderstanding(
    scope: CoroutineScope,
    load: () -> ModelUnderstanding?,
    cards: Flow<List<AppCard>>,
) : Understanding {
    @Volatile private var model: ModelUnderstanding? = null

    init {
        scope.launch {
            val loaded =
                try {
                    load()
                } catch (e: IOException) {
                    Timber.w(e, "Understanding model unreadable")
                    null
                } catch (e: IllegalArgumentException) {
                    Timber.w(e, "Understanding model rejected")
                    null
                } catch (e: UnsatisfiedLinkError) {
                    Timber.w(e, "Understanding model runtime missing")
                    null
                } ?: return@launch
            model = loaded
            cards.distinctUntilChanged().collect(loaded::useAppCards)
        }
    }

    override fun understand(utterance: Utterance): Verdict =
        model?.understand(utterance) ?: Verdict.Abstain

    companion object {
        /** The cards of the actions [apps] declare, for the apps [grants] turned on. */
        fun cards(
            apps: Flow<Map<String, AppActions>>,
            grants: Flow<Map<String, ContextGrant>>,
        ): Flow<List<AppCard>> =
            combine(apps, grants) { declared, granted ->
                declared.values
                    .filter { granted[it.packageName]?.enabled == true }
                    .sortedBy { it.packageName }
                    .flatMap { app ->
                        app.actions.map { action ->
                            AppCard(
                                ModelAction(
                                    AppActionHandler.ID,
                                    action.slots.map { it.name }.toSet(),
                                    mapOf(
                                        AppActionHandler.APP to app.packageName,
                                        AppActionHandler.ACTION to action.id,
                                    ),
                                ),
                                action.card.text,
                            )
                        }
                    }
            }
    }
}
