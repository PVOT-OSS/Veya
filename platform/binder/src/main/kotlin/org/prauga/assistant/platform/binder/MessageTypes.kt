// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import org.prauga.assistant.context.ContextEngine

/**
 * The types connected apps call messages, by the lexicon's [words] for messages, so a note titled
 * "Sam" isn't taken for Sam's message. Empty when no app says, and then any item with text counts.
 */
internal fun ContextEngine.messageTypes(words: Set<String>): Set<String> {
    val types = HashSet<String>()
    for (provider in providers.value.values) {
        for (type in provider.descriptor.vocabulary) {
            if (type.synonyms.any { it in words }) types += type.id
        }
    }
    return types
}
