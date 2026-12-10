// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.intent.Understanding
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict
import org.prauga.assistant.platform.binder.AppActionHandler
import org.prauga.assistant.platform.binder.AppActions
import org.prauga.assistant.understanding.model.AppCard
import org.prauga.assistant.understanding.model.CorrectionFile
import org.prauga.assistant.understanding.model.CorrectionMemory
import org.prauga.assistant.understanding.model.ModelAction
import org.prauga.assistant.understanding.model.ModelUnderstanding
import timber.log.Timber

/**
 * Veya's understanding model, loaded on [scope] so that the main thread never waits for it; then
 * kept in step with the actions of the apps the user turned on. Until it has loaded, and in a build
 * without the model or on a phone that can't run it, it abstains and Veya keeps to its phrase
 * rules.
 *
 * It also keeps the user's [corrections] in [storage]: the model recalls those it read, and without
 * a model Veya still knows a request the user corrected by its words.
 */
class LoadedUnderstanding(
    private val scope: CoroutineScope,
    load: () -> ModelUnderstanding?,
    cards: Flow<List<AppCard>>,
    private val corrections: CorrectionMemory = CorrectionMemory(),
    private val storage: CorrectionFile? = null,
) : Understanding, LearnedCorrections {
    @Volatile private var model: ModelUnderstanding? = null

    /** Orders reading, learning, forgetting and saving corrections. */
    private val changing = Mutex()

    override val learned: StateFlow<Int> = corrections.count

    init {
        scope.launch {
            changing.withLock { storage?.let { corrections.restore(it.read()) } }
            val loaded = usable("Understanding model unusable") { load() } ?: return@launch
            changing.withLock {
                if (corrections.keepVectorsOf(loaded.version)) save()
                loaded.useCorrections(corrections.all, corrections::asks)
                model = loaded
            }
            cards.distinctUntilChanged().collect { cards ->
                usable("App action cards not embedded") { loaded.useAppCards(cards) }
            }
        }
    }

    /**
     * What the user taught Veya for this request, else the model's verdict. A model that fails is
     * put aside for good, so a broken runtime costs one request rather than every one, and never
     * crashes Veya.
     */
    override fun understand(utterance: Utterance): Verdict {
        val current = model
        val taught =
            corrections.recall(utterance, nearby = current == null, unread = current != null)
        if (taught != Verdict.Abstain || current == null) return taught
        return usable("Understanding model failed") { current.understand(utterance) }
            ?: Verdict.Abstain.also { model = null }
    }

    override fun converses(utterance: Utterance): Boolean {
        val current = model ?: return false
        return usable("Understanding model failed") { current.converses(utterance) } ?: false
    }

    /**
     * Remembers the correction off the caller's thread, with the model's embedding if it has one.
     */
    override fun learn(utterance: Utterance, intentId: String, fixed: Map<String, String>) {
        scope.launch {
            changing.withLock {
                val current = model
                val vector = current?.let {
                    usable("Correction not embedded") { it.embed(utterance) }
                }
                corrections.learn(utterance.normalized, intentId, fixed, vector, current?.version)
                current?.useCorrections(corrections.all, corrections::asks)
                save()
            }
        }
    }

    override fun forget() {
        scope.launch {
            changing.withLock {
                corrections.forget()
                model?.useCorrections(emptyList(), corrections::asks)
                storage?.delete()
            }
        }
    }

    private fun save() {
        try {
            storage?.write(corrections.all)
        } catch (e: IOException) {
            Timber.w(e, "Corrections not saved")
        }
    }

    /**
     * [block]'s result, or null when the model's files or runtime let it down: unreadable or
     * rejected files, an interpreter error, or native code missing on this phone.
     */
    private inline fun <T> usable(what: String, block: () -> T): T? =
        try {
            block()
        } catch (e: IOException) {
            Timber.w(e, what)
            null
        } catch (e: IllegalArgumentException) {
            Timber.w(e, what)
            null
        } catch (e: IllegalStateException) {
            Timber.w(e, what)
            null
        } catch (e: LinkageError) {
            Timber.w(e, what)
            null
        }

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
