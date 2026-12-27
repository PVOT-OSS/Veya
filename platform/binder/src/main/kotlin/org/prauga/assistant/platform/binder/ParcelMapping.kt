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
        id = id.take(Protocol.MAX_ID_CHARS),
        type = type.take(Protocol.MAX_TYPE_CHARS),
        title = title.trim().take(Protocol.MAX_TITLE_CHARS),
        content = content.trim().take(Protocol.MAX_CONTENT_CHARS),
        source = source,
        timestamp = timestamp,
        expiresAt = expiresAt.takeIf { it != Protocol.NO_EXPIRY },
        sensitivity = sensitivity.toSensitivity(),
        metadata = metadata(),
        link = AppLinks.checked(link),
    )

/** Arrays read off a parcel can hold nulls and differ in length whatever their Kotlin type says. */
private fun ContextItemParcel.metadata(): Map<String, String> {
    val count = minOf(metadataKeys.size, metadataValues.size, Protocol.MAX_METADATA_ENTRIES)
    return buildMap(count) {
        for (i in 0 until count) {
            val key = metadataKeys.getOrNull(i) ?: continue
            val value = metadataValues.getOrNull(i) ?: continue
            put(key.take(Protocol.MAX_METADATA_CHARS), value.take(Protocol.MAX_METADATA_CHARS))
        }
    }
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
    val count = minOf(flagKeys.size, flagSynonyms.size, Protocol.MAX_FLAGS)
    return ContextTypeInfo(
        id = typeId,
        label = label.trim().take(Protocol.MAX_TITLE_CHARS).ifEmpty { typeId },
        synonyms = (synonyms.filterIsInstance<String>() + typeId).cleanWords(),
        flags =
            (0 until count).mapNotNull { i ->
                val key = flagKeys.getOrNull(i)?.trim()?.take(Protocol.MAX_TYPE_CHARS)
                if (key.isNullOrEmpty()) null
                else {
                    val words = flagSynonyms.getOrNull(i)?.filterIsInstance<String>().orEmpty()
                    ContextFlagInfo(key, (words + key).cleanWords())
                }
            },
    )
}

internal fun bareTypeInfo(id: String): ContextTypeInfo? {
    val typeId = id.trim().take(Protocol.MAX_TYPE_CHARS)
    return if (typeId.isEmpty()) null
    else ContextTypeInfo(typeId, typeId, listOf(typeId).cleanWords())
}

private val ACTION_ID = Regex("[a-z][a-z0-9._-]*")
internal val SLOT_NAME = Regex("[a-z][a-z0-9]*")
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
            .mapNotNull { i ->
                val slot = slotNames.getOrNull(i) ?: return@mapNotNull null
                val kind = slotKinds.getOrNull(i) ?: return@mapNotNull null
                CardSlot(slot.trim(), kind.trim())
            }
            .filter { it.name.length <= Protocol.MAX_SLOT_NAME_CHARS && SLOT_NAME.matches(it.name) }
            .distinctBy { it.name }
            .take(Protocol.MAX_SLOTS)
            .map { if (it.kind in ActionCards.KINDS) it else it.copy(kind = ActionCards.TEXT) }
            .toList()
    val declared = slots.mapTo(HashSet()) { it.name }
    val usable =
        examples
            .asSequence()
            .filterIsInstance<String>()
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
        confirm = effect != Protocol.EFFECT_READS && effect != Protocol.EFFECT_CHANGES,
        details = details(declared),
    )
}

private fun ActionParcel.details(declared: Set<String>): Map<String, SlotDetail> = buildMap {
    slotNames.indices.forEach { i ->
        val name = slotNames.getOrNull(i)?.trim()
        val detail = slotDetails.getOrNull(i)
        if (name == null || detail == null) return@forEach
        if (name !in declared || name in this) return@forEach
        val question =
            detail.question
                ?.let { LINE_BREAKS.replace(it, " ").trim() }
                ?.take(Protocol.MAX_QUESTION_CHARS)
                ?.ifEmpty { null }
        val choices =
            detail.choices
                .filterIsInstance<String>()
                .map { LINE_BREAKS.replace(it, " ").trim().take(Protocol.MAX_CHOICE_CHARS) }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(Protocol.MAX_SLOT_CHOICES)
        val told = SlotDetail(detail.required, question, choices)
        if (told != SlotDetail()) put(name, told)
    }
}

private fun List<String>.cleanWords(): List<String> =
    asSequence()
        .map { it.trim().lowercase().take(Protocol.MAX_WORD_CHARS) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(Protocol.MAX_SYNONYMS)
        .toList()
