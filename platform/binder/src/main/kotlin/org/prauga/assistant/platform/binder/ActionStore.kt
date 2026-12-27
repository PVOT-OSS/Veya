// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.prauga.assistant.understanding.ActionCard
import org.prauga.assistant.understanding.ActionCards
import org.prauga.assistant.understanding.CardSlot

/** An action an app declared through the SDK, already checked against the protocol's limits. */
data class AppAction(
    val id: String,
    val name: String,
    val description: String,
    val slots: List<CardSlot>,
    val examples: List<String>,
    /** Hard to take back: Veya asks the user before the app runs it. */
    val confirm: Boolean = false,
    /** By slot name, for the slots the app says more about. */
    val details: Map<String, SlotDetail> = emptyMap(),
) {
    val card: ActionCard
        get() = ActionCards.card(id, name, slots, examples)
}

/** What an app says of a slot: whether to ask for it, how, and what it can be. */
data class SlotDetail(
    val required: Boolean = true,
    val question: String? = null,
    val choices: List<String> = emptyList(),
)

data class AppActions(val packageName: String, val label: String, val actions: List<AppAction>)

interface ActionSource {
    val apps: StateFlow<Map<String, AppActions>>
}

/** The actions connected apps declared, kept across restarts so Veya knows them before binding. */
class ActionStore(context: Context) : ActionSource {
    private val preferences: SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val entries = ConcurrentHashMap<String, AppActions>()
    private val snapshot = MutableStateFlow<Map<String, AppActions>>(emptyMap())

    override val apps: StateFlow<Map<String, AppActions>> = snapshot.asStateFlow()

    init {
        preferences.all.forEach { (packageName, value) ->
            (value as? String)?.let { decode(packageName, it) }?.let { entries[packageName] = it }
        }
        snapshot.value = HashMap(entries)
    }

    /**
     * Replaces what [actions]'s app declared; an app that declares nothing is forgotten. Connected
     * apps report on a background thread while uninstalls are handled on the main one, so changes
     * are serialized to keep [apps] from publishing a stale copy.
     */
    @Synchronized
    fun put(actions: AppActions) {
        if (actions.actions.isEmpty()) {
            if (entries.remove(actions.packageName) == null) return
            snapshot.value = HashMap(entries)
            preferences.edit { remove(actions.packageName) }
            return
        }
        if (entries[actions.packageName] == actions) return
        entries[actions.packageName] = actions
        snapshot.value = HashMap(entries)
        preferences.edit { putString(actions.packageName, encode(actions)) }
    }

    @Synchronized
    fun retainOnly(packageNames: Set<String>) {
        val gone = entries.keys - packageNames
        if (gone.isEmpty()) return
        gone.forEach { entries.remove(it) }
        snapshot.value = HashMap(entries)
        preferences.edit { gone.forEach { remove(it) } }
    }

    private fun encode(app: AppActions): String =
        JSONObject()
            .put(LABEL, app.label)
            .put(
                ACTIONS,
                JSONArray(
                    app.actions.map { action ->
                        JSONObject()
                            .put(ID, action.id)
                            .put(NAME, action.name)
                            .put(DESCRIPTION, action.description)
                            .put(
                                SLOTS,
                                JSONArray(
                                    action.slots.map {
                                        JSONObject().put(NAME, it.name).put(KIND, it.kind)
                                    },
                                ),
                            )
                            .put(EXAMPLES, JSONArray(action.examples))
                            .put(CONFIRM, action.confirm)
                            .put(DETAILS, encodeDetails(action.details))
                    },
                ),
            )
            .toString()

    private fun decode(packageName: String, text: String): AppActions? =
        try {
            val json = JSONObject(text)
            val actions = json.getJSONArray(ACTIONS)
            AppActions(
                packageName,
                json.getString(LABEL),
                (0 until actions.length()).map { i ->
                    val action = actions.getJSONObject(i)
                    val slots = action.getJSONArray(SLOTS)
                    val examples = action.getJSONArray(EXAMPLES)
                    AppAction(
                        id = action.getString(ID),
                        name = action.getString(NAME),
                        description = action.getString(DESCRIPTION),
                        slots =
                            (0 until slots.length()).map { j ->
                                val slot = slots.getJSONObject(j)
                                CardSlot(slot.getString(NAME), slot.getString(KIND))
                            },
                        examples = (0 until examples.length()).map { examples.getString(it) },
                        confirm = action.optBoolean(CONFIRM),
                        details = decodeDetails(action.optJSONObject(DETAILS)),
                    )
                },
            )
        } catch (e: JSONException) {
            null
        }

    private fun encodeDetails(details: Map<String, SlotDetail>): JSONObject =
        JSONObject().apply {
            details.forEach { (slot, detail) ->
                put(
                    slot,
                    JSONObject()
                        .put(REQUIRED, detail.required)
                        .putOpt(QUESTION, detail.question)
                        .put(CHOICES, JSONArray(detail.choices)),
                )
            }
        }

    private fun decodeDetails(json: JSONObject?): Map<String, SlotDetail> {
        json ?: return emptyMap()
        return json.keys().asSequence().associateWith { slot ->
            val detail = json.getJSONObject(slot)
            val choices = detail.getJSONArray(CHOICES)
            SlotDetail(
                detail.getBoolean(REQUIRED),
                detail.optString(QUESTION).ifEmpty { null },
                (0 until choices.length()).map { choices.getString(it) },
            )
        }
    }

    companion object {
        const val FILE = "actions"
        private const val LABEL = "label"
        private const val ACTIONS = "actions"
        private const val ID = "id"
        private const val NAME = "name"
        private const val DESCRIPTION = "description"
        private const val SLOTS = "slots"
        private const val KIND = "kind"
        private const val EXAMPLES = "examples"
        private const val CONFIRM = "confirm"
        private const val DETAILS = "details"
        private const val REQUIRED = "required"
        private const val QUESTION = "question"
        private const val CHOICES = "choices"
    }
}
