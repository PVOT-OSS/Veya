// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Phrase

/**
 * The phrases of [intent] (and of [messageIntent] when an app shares messages) built with the words
 * that connected apps the user turned on declared, rebuilt when apps or grants change.
 */
internal class VocabularyPhrases(
    private val lexicon: Lexicon,
    private val vocabulary: VocabularySource,
    private val grants: IntegrationGrants,
    private val intent: String,
    private val messageIntent: String,
) {
    class Request(
        val typeIds: Set<String>,
        val typeWord: String?,
        val flagWord: String?,
        val flagKeys: Set<String>,
        val subject: String?,
        val app: String?,
    ) {
        val asked: String
            get() =
                listOfNotNull(flagWord, typeWord).joinToString(" ").ifEmpty { subject.orEmpty() }

        fun query(limit: Int) = ContextQuery(text = subject, types = typeIds, limit = limit)

        fun keeps(item: ContextItem): Boolean =
            (app == null || item.source.label.contains(app, ignoreCase = true)) &&
                flagKeys.all { item.metadata[it] == true.toString() }

        fun flagged(item: ContextItem): Boolean = flagKeys.any { key ->
            item.metadata[key] == true.toString()
        }
    }

    private class Index(
        val apps: Map<String, AppVocabulary>,
        val granted: Map<String, ContextGrant>,
        val types: Map<String, Set<String>>,
        val flags: Map<String, Set<String>>,
        val phrases: List<Phrase>,
        val matcher: PatternMatcher,
    )

    private val messageWords = lexicon.words(MESSAGE_WORDS)

    @Volatile private var index: Index? = null

    fun match(utterance: Utterance, id: String): IntentMatch? {
        val current = currentIndex() ?: return null
        val text = utterance.normalized
        for (phrase in current.phrases) {
            if (!phrase.mayMatch(text)) continue
            val found = phrase.pattern.matchEntire(text) ?: continue
            val entities = HashMap<String, String>(4)
            phrase.slots.forEach { name ->
                found.groups[name]
                    ?.value
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { entities[name] = it }
            }
            if (TYPE !in entities && FLAG !in entities && SUBJECT !in entities) continue
            return IntentMatch(id, phrase.confidence, entities)
        }
        return null
    }

    fun closeness(utterance: Utterance): Float = currentIndex()?.matcher?.closeness(utterance) ?: 0f

    /** The request [match] makes, or null when no app the user turned on declared words. */
    fun request(match: IntentMatch): Request? {
        val current = currentIndex() ?: return null
        val typeWord = match.entities[TYPE]
        val flagWord = match.entities[FLAG]
        val typeIds =
            typeWord?.let { current.types[it] }
                ?: current.types[messageWords.firstOrNull { it in current.types }].orEmpty()
        return Request(
            typeIds,
            typeWord,
            flagWord,
            flagWord?.let { current.flags[it] }.orEmpty(),
            match.entities[SUBJECT],
            match.entities[APP],
        )
    }

    private fun currentIndex(): Index? {
        val apps = vocabulary.apps.value
        val granted = grants.all.value
        index?.let {
            if (it.apps === apps && it.granted === granted)
                return it.takeIf { built -> built.types.isNotEmpty() }
        }
        val built = build(apps, granted)
        index = built
        return built.takeIf { it.types.isNotEmpty() }
    }

    private fun build(apps: Map<String, AppVocabulary>, granted: Map<String, ContextGrant>): Index {
        val types = HashMap<String, MutableSet<String>>()
        val flags = HashMap<String, MutableSet<String>>()
        apps.values.forEach { app ->
            if (granted[app.packageName]?.enabled != true) return@forEach
            app.types.forEach { type ->
                type.synonyms.forEach { types.getOrPut(it) { HashSet() } += type.id }
                type.flags.forEach { flag ->
                    flag.synonyms.forEach { flags.getOrPut(it) { HashSet() } += flag.key }
                }
            }
        }
        if (types.isEmpty()) {
            return Index(apps, granted, emptyMap(), emptyMap(), emptyList(), NO_MATCHER)
        }
        val lists = mapOf(TYPES to types.keys, FLAGS to flags.keys)
        val phrases =
            lexicon.phrases(intent, lists) +
                if (messageWords.any { it in types }) lexicon.phrases(messageIntent, lists)
                else emptyList()
        return Index(apps, granted, types, flags, phrases, PatternMatcher.from(intent, phrases))
    }

    private companion object {
        const val TYPE = "type"
        const val FLAG = "flag"
        const val SUBJECT = "subject"
        const val APP = "app"
        const val TYPES = "types"
        const val FLAGS = "flags"
        const val MESSAGE_WORDS = "vocabulary.message"
        val NO_MATCHER = PatternMatcher("", emptyList())
    }
}
