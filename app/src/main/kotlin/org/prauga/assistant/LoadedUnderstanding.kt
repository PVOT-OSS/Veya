// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.intent.Understanding
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict
import org.prauga.assistant.platform.binder.AppActionHandler
import org.prauga.assistant.platform.binder.AppActions
import org.prauga.assistant.understanding.model.Adapter
import org.prauga.assistant.understanding.model.AppCard
import org.prauga.assistant.understanding.model.CorrectionFile
import org.prauga.assistant.understanding.model.CorrectionMemory
import org.prauga.assistant.understanding.model.Example
import org.prauga.assistant.understanding.model.Learning
import org.prauga.assistant.understanding.model.ModelAction
import org.prauga.assistant.understanding.model.ModelUnderstanding
import org.prauga.assistant.understanding.model.PersonalLayer
import org.prauga.assistant.understanding.model.Refit
import timber.log.Timber

/**
 * Veya's understanding model, loaded on [scope] so that the main thread never waits for it; then
 * kept in step with the actions of the apps the user turned on. Until it has loaded, and in a build
 * without the model or on a phone that can't run it, it abstains and Veya keeps to its phrase
 * rules.
 *
 * It also keeps the user's [corrections] in [storage]: the model recalls those it read, and without
 * a model Veya still knows a request the user corrected by its words. From them the [personal]
 * layer learns the user's phrasings ([refit]). While [learns] is false, Veya learns nothing new
 * from the user's choices but keeps using what it learned.
 */
class LoadedUnderstanding(
    private val scope: CoroutineScope,
    load: () -> ModelUnderstanding?,
    cards: Flow<List<AppCard>>,
    private val corrections: CorrectionMemory = CorrectionMemory(),
    private val storage: CorrectionFile? = null,
    private val personal: PersonalLayer = PersonalLayer(),
    private val learns: () -> Boolean = { true },
) : Understanding, LearnedCorrections {
    @Volatile private var model: ModelUnderstanding? = null

    /** Orders reading, learning, forgetting and saving corrections. */
    private val changing = Mutex()

    override val learned: StateFlow<Int> = corrections.count

    override val learning: StateFlow<Learning?> = personal.learning

    override val taught: Flow<List<Taught>> =
        corrections.corrections.map { list ->
            list.map { Taught(it.text, it.intentId, it.fixed, it.doubted) }
        }

    init {
        scope.launch {
            changing.withLock { storage?.let { corrections.restore(it.read()) } }
            val loaded = usable("Understanding model unusable") { load() } ?: return@launch
            changing.withLock {
                val stale = corrections.keepVectorsOf(loaded.version)
                val embedded =
                    corrections.embedMissing(loaded.version) { text ->
                        usable("Correction not embedded") { loaded.embed(Utterance(text)) }
                    }
                if (stale || embedded) save()
                loaded.useCorrections(corrections.all, corrections::asks)
                personal.restore(loaded.version)?.let(loaded::useAdapter)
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

    override fun rephrases(
        earlier: Utterance,
        guessed: String,
        later: Utterance,
        meant: String,
    ): Boolean {
        val current = model ?: return false
        return usable("Understanding model failed") {
            current.rephrases(earlier, guessed, later, meant)
        } ?: false
    }

    /**
     * Remembers the correction off the caller's thread, with the model's embedding if it has one.
     */
    override fun learn(utterance: Utterance, intentId: String, fixed: Map<String, String>) =
        remember(utterance, intentId, fixed, CorrectionMemory::learn)

    override fun doubt(utterance: Utterance, intentId: String, fixed: Map<String, String>) =
        remember(utterance, intentId, fixed, CorrectionMemory::doubt)

    private fun remember(
        utterance: Utterance,
        intentId: String,
        fixed: Map<String, String>,
        keep: CorrectionMemory.(String, String, Map<String, String>, FloatArray?, String?) -> Unit,
    ) {
        if (!learns()) return
        scope.launch {
            changing.withLock {
                val current = model
                val vector = current?.let {
                    usable("Correction not embedded") { it.embed(utterance) }
                }
                corrections.keep(utterance.normalized, intentId, fixed, vector, current?.version)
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
                model?.useAdapter(null)
                storage?.delete()
                personal.forget()
            }
        }
    }

    /**
     * Learns the user's phrasings from their corrections when [PersonalLayer.due], with how often
     * they ran each action ([habits], by [Adapter.key]) as a weak prior; a new adapter is used only
     * once it passed its exam. Takes about a second: never call it on the main thread. Null without
     * a model or while Veya may not learn.
     */
    suspend fun refit(habits: Map<String, Int>): Refit? {
        if (!learns()) return null
        val current = model ?: return null
        return changing.withLock {
            if (!personal.due(corrections.all)) return@withLock Refit.NotDue
            usable("Personal layer not learned") {
                val golden =
                    PersonalLayer.goldenRequests().mapNotNull { (text, action) ->
                        current.embed(Utterance(text))?.let { Example(it, action) }
                    }
                personal
                    .refit(current.space, current.version, corrections.all, golden, habits)
                    .also { if (it is Refit.Learned) current.useAdapter(it.adapter) }
            }
        }
    }

    override fun forget(text: String) {
        scope.launch {
            changing.withLock {
                if (corrections.forget(text)) {
                    model?.useCorrections(corrections.all, corrections::asks)
                    model?.useAdapter(null)
                    personal.forget()
                    save()
                }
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
        /** The cards of the actions [apps] declare, for the apps [grants] lets run them. */
        fun cards(
            apps: Flow<Map<String, AppActions>>,
            grants: Flow<Map<String, ContextGrant>>,
        ): Flow<List<AppCard>> =
            combine(apps, grants) { declared, granted ->
                declared.values
                    .filter { granted[it.packageName]?.runsActions == true }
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
