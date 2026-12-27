// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import org.json.JSONException
import org.json.JSONObject
import timber.log.Timber

/**
 * What an offered choice carries besides the request itself: the [id] to send again, whether the
 * user [confirmed] it, what to [undo], and slots only the app knows of ([extras]). It is good only
 * for the very request it was made for: a follow-up that changes a detail ("make it 15") runs the
 * last action again, and must not take the user's yes, or the old answer, with it.
 */
internal data class Ticket(
    val id: String = "",
    val confirmed: Boolean = false,
    val undo: String? = null,
    val extras: Map<String, String> = emptyMap(),
) {
    fun write(actionId: String, texts: Map<String, String>): String =
        JSONObject()
            .put(ID, id)
            .put(CONFIRMED, confirmed)
            .putOpt(UNDO, undo)
            .put(EXTRAS, JSONObject(extras))
            .put(FOR, content(actionId, texts))
            .toString()

    companion object {
        /** Not an action entity ("@"), so it never becomes part of a habit or a correction. */
        const val ENTITY = "run.ticket"
        private const val ID = "id"
        private const val CONFIRMED = "confirmed"
        private const val UNDO = "undo"
        private const val EXTRAS = "extras"
        private const val FOR = "for"

        fun read(text: String?, actionId: String, texts: Map<String, String>): Ticket? {
            val json = parse(text) ?: return null
            if (json.optString(FOR) != content(actionId, texts)) return null
            val extras = json.optJSONObject(EXTRAS) ?: JSONObject()
            return Ticket(
                json.optString(ID),
                json.optBoolean(CONFIRMED),
                json.optString(UNDO).ifEmpty { null },
                extras.keys().asSequence().associateWith(extras::getString),
            )
        }

        fun isOne(text: String): Boolean = parse(text) != null

        private fun content(actionId: String, texts: Map<String, String>): String =
            JSONObject().put(actionId, JSONObject(texts.toSortedMap() as Map<*, *>)).toString()

        private fun parse(text: String?): JSONObject? =
            try {
                text?.let(::JSONObject)
            } catch (e: JSONException) {
                Timber.d(e, "Not a ticket")
                null
            }
    }
}
