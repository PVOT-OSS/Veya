// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.sdk.protocol.ActionParcel
import org.prauga.assistant.sdk.protocol.Protocol
import org.prauga.assistant.understanding.CardSlot
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ActionStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val shopping =
        AppActions(
            "org.example.shopping",
            "Shopping",
            listOf(
                AppAction(
                    "list.add",
                    "Add to shopping list",
                    "Adds an item",
                    listOf(CardSlot("item", "text")),
                    listOf("add {item} to my list", "buy {item}", "i need {item}"),
                ),
            ),
        )

    @Test
    fun survivesARestart() {
        ActionStore(context).put(shopping)
        assertEquals(mapOf(shopping.packageName to shopping), ActionStore(context).apps.value)
    }

    @Test
    fun anAppThatDeclaresNothingIsForgotten() {
        val store = ActionStore(context)
        store.put(shopping)
        store.put(shopping.copy(actions = emptyList()))
        assertTrue(store.apps.value.isEmpty())
        assertTrue(ActionStore(context).apps.value.isEmpty())
    }

    @Test
    fun forgetsUninstalledApps() {
        val store = ActionStore(context)
        store.put(shopping)
        store.retainOnly(setOf("org.example.notes"))
        assertTrue(ActionStore(context).apps.value.isEmpty())
    }

    @Test
    fun declaredActionsAreCheckedAndCapped() {
        val action =
            parcel(
                    slots = arrayOf("item", "Bad", "item", "count"),
                    kinds = arrayOf("text", "text", "number", "weight"),
                    examples =
                        arrayOf(
                            "  add {item} to my list ",
                            "add {item} to my list",
                            "buy {count} {item}",
                            "order {thing}",
                            "{item}",
                            "a | b",
                            "need {item}",
                            "x".repeat(Protocol.MAX_EXAMPLE_CHARS + 1),
                        ),
                )
                .toAppAction()
        assertEquals("list.add", action?.id)
        assertEquals(listOf(CardSlot("item", "text"), CardSlot("count", "text")), action?.slots)
        assertEquals(
            listOf("add {item} to my list", "buy {count} {item}", "need {item}"),
            action?.examples,
        )
    }

    @Test
    fun actionsWithTooFewUsableExamplesAreDropped() {
        assertNull(parcel(examples = arrayOf("add {item}", "buy {item}", "{item}")).toAppAction())
    }

    @Test
    fun actionsNeedAnIdAndAName() {
        assertNull(parcel(id = "List Add").toAppAction())
        assertNull(parcel(name = " \n ").toAppAction())
    }

    private fun parcel(
        id: String = "list.add",
        name: String = "Add to list",
        slots: Array<String> = arrayOf("item"),
        kinds: Array<String> = arrayOf("text"),
        examples: Array<String> = arrayOf("add {item}", "buy {item}", "get {item}"),
    ) = ActionParcel(id, name, "Adds\nan item", slots, kinds, examples)
}
