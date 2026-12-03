// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: Apache-2.0

package org.prauga.assistant.sdk

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.sdk.protocol.IActionCallback
import org.prauga.assistant.sdk.protocol.IContextProvider
import org.prauga.assistant.sdk.protocol.Protocol
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ActionsTest {
    private val add =
        AssistantAction(
            id = "list.add",
            name = "Add to shopping list",
            description = "Adds an item to a shopping list",
            slots = listOf(ActionSlot("item"), ActionSlot("count", SlotKind.NUMBER)),
            examples =
                listOf(
                    "add {item} to my shopping list",
                    "put {count} {item} on the list",
                    "buy {item}",
                ),
        )

    private val provider =
        object : ActionProvider {
            var asked: Map<String, String>? = null

            override val actions = listOf(add)

            override fun perform(actionId: String, slots: Map<String, String>): ActionResult {
                asked = slots
                return when (slots["item"]) {
                    "boom" -> error("broken")
                    "nothing" -> ActionResult.failed("No list is open.")
                    else -> ActionResult.done("  Added ${slots["item"]}.  ")
                }
            }
        }

    @After fun forget() = AssistantSDK.unregisterActionProvider()

    @Test
    fun actionsBecomeParcelsWithTheirSlotKinds() {
        val parcel = add.toParcel()
        assertEquals("list.add", parcel.id)
        assertEquals("Add to shopping list", parcel.name)
        assertArrayEquals(arrayOf("item", "count"), parcel.slotNames)
        assertArrayEquals(arrayOf(Protocol.SLOT_TEXT, Protocol.SLOT_NUMBER), parcel.slotKinds)
        assertEquals(3, parcel.examples.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun tooFewExamplesAreRejected() {
        add.copy(examples = listOf("add {item}", "buy {item}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun examplesMayOnlyUseDeclaredSlots() {
        add.copy(examples = listOf("add {item}", "buy {item}", "order {thing}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aSlotAppearsOnceInAnExample() {
        add.copy(examples = listOf("add {item}", "buy {item}", "{item} and {item}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun anExampleIsMoreThanItsSlots() {
        add.copy(examples = listOf("add {item}", "buy {item}", "{item}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun strayBracesAreRejected() {
        add.copy(examples = listOf("add {item}", "buy {item}", "get {Item}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun idsAreLowercase() {
        add.copy(id = "List.Add")
    }

    @Test(expected = IllegalArgumentException::class)
    fun slotNamesStartWithALetter() {
        ActionSlot("1st")
    }

    @Test
    fun performingPassesTheSlotsAndTrimsTheResult() {
        val outcome =
            ActionRunner.run(provider, "list.add", arrayOf("item", "count"), arrayOf("milk", "2"))
        assertEquals(Protocol.ACTION_DONE, outcome.status)
        assertEquals("Added milk.", outcome.text)
        assertEquals(mapOf("item" to "milk", "count" to "2"), provider.asked)
    }

    @Test
    fun failuresAndCrashesAreReportedNotThrown() {
        val failed = ActionRunner.run(provider, "list.add", arrayOf("item"), arrayOf("nothing"))
        assertEquals(Protocol.ACTION_FAILED, failed.status)
        assertEquals("No list is open.", failed.text)
        val crashed = ActionRunner.run(provider, "list.add", arrayOf("item"), arrayOf("boom"))
        assertEquals(Protocol.ACTION_FAILED, crashed.status)
        assertEquals("", crashed.text)
    }

    @Test
    fun aProviderThatCrashesListingItsActionsStillAnswers() {
        val broken =
            object : ActionProvider {
                override val actions: List<AssistantAction>
                    get() = error("not ready")

                override fun perform(actionId: String, slots: Map<String, String>) =
                    ActionResult.done("")
            }
        val outcome = ActionRunner.run(broken, "list.add", null, null)
        assertEquals(Protocol.ACTION_FAILED, outcome.status)
    }

    @Test
    fun missingSlotNamesOrValuesAreSkipped() {
        val outcome =
            ActionRunner.run(
                provider,
                "list.add",
                arrayOf("item", null, "count"),
                arrayOf("milk", "x", null),
            )
        assertEquals(Protocol.ACTION_DONE, outcome.status)
        assertEquals(mapOf("item" to "milk"), provider.asked)
    }

    @Test
    fun unknownActionsAreNotRun() {
        val outcome = ActionRunner.run(provider, "list.remove", null, null)
        assertEquals(Protocol.ACTION_UNKNOWN, outcome.status)
        assertEquals(null, provider.asked)
    }

    @Test
    fun untrustedCallersSeeNoActionsAndCannotRunThem() {
        AssistantSDK.registerActionProvider(provider)
        val service = Robolectric.buildService(ContextProviderService::class.java).create().get()
        val remote = IContextProvider.Stub.asInterface(service.onBind(null))
        assertEquals(Protocol.VERSION, remote.protocolVersion())
        assertEquals(0, remote.actions().size)
        var status = -1
        remote.perform(
            "list.add",
            arrayOf("item"),
            arrayOf("milk"),
            object : IActionCallback.Stub() {
                override fun onResult(code: Int, text: String?) {
                    status = code
                }
            },
        )
        assertEquals(Protocol.ACTION_REFUSED, status)
        assertEquals(null, provider.asked)
    }
}
