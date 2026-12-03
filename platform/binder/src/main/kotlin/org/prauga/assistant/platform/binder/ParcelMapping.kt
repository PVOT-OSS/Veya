// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import org.prauga.assistant.context.ContextFlagInfo
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextSource
import org.prauga.assistant.context.ContextTypeInfo
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.memory.Donation
import org.prauga.assistant.sdk.protocol.ActionParcel
import org.prauga.assistant.sdk.protocol.ContextItemParcel
import org.prauga.assistant.sdk.protocol.ContextTypeParcel
import org.prauga.assistant.sdk.protocol.Protocol
import org.prauga.assistant.understanding.ActionCards
import org.prauga.assistant.understanding.CardSlot
import org.prauga.assistant.understanding.ExamplePhrases

internal fun Int.toSensitivity(): Sensitivity =
    when (this) {
        Protocol.SENSITIVITY_PUBLIC -> Sensitivity.PUBLIC
        Protocol.SENSITIVITY_PERSONAL -> Sensitivity.PERSONAL
        else -> Sensitivity.SENSITIVE
    }

internal fun ContextItemParcel.toContextItem(source: ContextSource): ContextItem =
    ContextItem(
        id = id,
        type = type,
        title = title,
        content = content,
        source = source,
        timestamp = timestamp,
        expiresAt = expiresAt.takeIf { it != Protocol.NO_EXPIRY },
        sensitivity = sensitivity.toSensitivity(),
        metadata = metadata(),
    )

private fun ContextItemParcel.metadata(): Map<String, String> {
    val count = minOf(metadataKeys.size, Protocol.MAX_METADATA_ENTRIES)
    return buildMap(count) { for (i in 0 until count) put(metadataKeys[i], metadataValues[i]) }
}

internal fun ContextItemParcel.toDonation(): Donation =
    Donation(
        itemId = id,
        type = type,
        title = title,
        content = content,
        timestamp = timestamp,
        sensitivity = sensitivity.toSensitivity(),
        expiresAt = expiresAt.takeIf { it != Protocol.NO_EXPIRY },
        metadata = metadata(),
    )

internal fun ContextTypeParcel.toTypeInfo(): ContextTypeInfo? {
    val typeId = id.trim().take(Protocol.MAX_TYPE_CHARS)
    if (typeId.isEmpty()) return null
    val count = minOf(flagKeys.size, Protocol.MAX_FLAGS)
    return ContextTypeInfo(
        id = typeId,
        label = label.trim().take(Protocol.MAX_TITLE_CHARS).ifEmpty { typeId },
        synonyms = (synonyms.asList() + typeId).cleanWords(),
        flags =
            (0 until count).mapNotNull { i ->
                val key = flagKeys[i].trim().take(Protocol.MAX_TYPE_CHARS)
                if (key.isEmpty()) null
                else ContextFlagInfo(key, (flagSynonyms[i].asList() + key).cleanWords())
            },
    )
}

internal fun bareTypeInfo(id: String): ContextTypeInfo? {
    val typeId = id.trim().take(Protocol.MAX_TYPE_CHARS)
    return if (typeId.isEmpty()) null
    else ContextTypeInfo(typeId, typeId, listOf(typeId).cleanWords())
}

private val ACTION_ID = Regex("[a-z][a-z0-9._-]*")
private val SLOT_NAME = Regex("[a-z][a-z0-9]*")
private val LINE_BREAKS = Regex("[\\r\\n]+")

/**
 * The action [this] declares, kept to the protocol's limits, or null when it is unusable: a bad id,
 * no name, or fewer than [Protocol.MIN_EXAMPLES] examples that name only its own slots.
 */
internal fun ActionParcel.toAppAction(): AppAction? {
    val actionId = id.trim()
    if (actionId.length > Protocol.MAX_ACTION_ID_CHARS || !ACTION_ID.matches(actionId)) return null
    val label = LINE_BREAKS.replace(name, " ").trim().take(Protocol.MAX_ACTION_NAME_CHARS)
    if (label.isEmpty()) return null
    val slots =
        slotNames.indices
            .asSequence()
            .map { CardSlot(slotNames[it].trim(), slotKinds[it].trim()) }
            .filter { it.name.length <= Protocol.MAX_SLOT_NAME_CHARS && SLOT_NAME.matches(it.name) }
            .distinctBy { it.name }
            .take(Protocol.MAX_SLOTS)
            .map { if (it.kind in ActionCards.KINDS) it else it.copy(kind = ActionCards.TEXT) }
            .toList()
    val declared = slots.mapTo(HashSet()) { it.name }
    val usable =
        examples
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= Protocol.MAX_EXAMPLE_CHARS }
            .filter { '|' !in it && '\n' !in it && '\r' !in it }
            .filter { example -> ExamplePhrases.slotsIn(example)?.all { it in declared } == true }
            .distinct()
            .take(Protocol.MAX_EXAMPLES)
            .toList()
    if (usable.size < Protocol.MIN_EXAMPLES) return null
    return AppAction(
        id = actionId,
        name = label,
        description =
            LINE_BREAKS.replace(description, " ").trim().take(Protocol.MAX_DESCRIPTION_CHARS),
        slots = slots,
        examples = usable,
    )
}

private fun List<String>.cleanWords(): List<String> =
    asSequence()
        .map { it.trim().lowercase().take(Protocol.MAX_WORD_CHARS) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(Protocol.MAX_SYNONYMS)
        .toList()
