// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome

/** What Veya says before and after an app runs an action, and what it offers to do next. */
internal class ActionReplies(private val context: Context) {
    /** One request to an app, with the [ticket] of the choice it came from. */
    class Asked(
        val call: ActionCall,
        val label: String,
        val action: AppAction,
        val texts: Map<String, String>,
        val ticket: Ticket,
    )

    /** Says what is about to happen, with every detail, and asks. */
    fun confirm(
        packageName: String,
        label: String,
        action: AppAction,
        texts: Map<String, String>,
        ticket: Ticket,
    ): IntentOutcome {
        val said =
            texts.entries.joinToString("") {
                "\n" + context.getString(R.string.action_confirm_detail, it.key, it.value)
            }
        return IntentOutcome.Choices(
            context.getString(R.string.action_choice, action.name, label) + said,
            context.getString(R.string.action_confirm),
            listOf(option(action.name, packageName, action, texts, ticket.copy(confirmed = true))),
        )
    }

    fun outcome(asked: Asked, run: ActionRun): IntentOutcome =
        when (run) {
            is ActionRun.Done -> done(asked, run)
            is ActionRun.Choose -> choose(asked, run)
            is ActionRun.TimedOut -> timedOut(asked, run)
            is ActionRun.Failed ->
                if (run.text.isEmpty()) failed(R.string.action_failed, asked.label)
                else failed(R.string.action_failed_reason, asked.label, run.text)
            ActionRun.Unknown -> failed(R.string.action_unknown, asked.label)
            ActionRun.Refused -> failed(R.string.action_refused, asked.label)
            ActionRun.Unreachable -> failed(R.string.action_unreachable, asked.label)
            ActionRun.NotEnabled ->
                IntentOutcome.Reply(context.getString(R.string.action_not_enabled, asked.label))
        }

    private fun failed(text: Int, vararg words: String) =
        IntentOutcome.Failed(context.getString(text, *words))

    private fun done(asked: Asked, run: ActionRun.Done): IntentOutcome {
        val undone = asked.call.undo != null
        val quiet = if (undone) R.string.action_undone else R.string.action_done_quietly
        return IntentOutcome.Reply(
            if (run.text.isEmpty()) context.getString(quiet, asked.action.name, asked.label)
            else context.getString(R.string.action_done, asked.label, run.text),
            listOfNotNull(
                run.link?.let {
                    AppLinks.option(context, asked.label, asked.call.packageName, it)
                },
                run.undo?.let {
                    asked.again(context.getString(R.string.action_undo), Ticket(undo = it))
                },
            ),
        )
    }

    private fun choose(asked: Asked, run: ActionRun.Choose): IntentOutcome {
        val known = asked.action.slots.mapTo(HashSet()) { it.name }
        return IntentOutcome.Choices(
            "",
            context.getString(R.string.action_done, asked.label, run.question),
            run.picks.map { pick ->
                val own = pick.slots.filterKeys { it in known }
                // The user said yes to the action as shown; a pick that changes it is asked again.
                val ticket =
                    Ticket(
                        confirmed = asked.ticket.confirmed && own.isEmpty(),
                        extras = asked.ticket.extras + (pick.slots - own.keys),
                    )
                asked.again(pick.label, ticket, asked.texts + own)
            },
        )
    }

    private fun timedOut(asked: Asked, run: ActionRun.TimedOut): IntentOutcome {
        val text = context.getString(R.string.action_timed_out, asked.label)
        if (!run.repeatable) return IntentOutcome.Failed(text)
        val check =
            asked.again(
                context.getString(R.string.action_check),
                asked.ticket.copy(id = asked.call.id),
            )
        return IntentOutcome.Choices(
            text,
            context.getString(R.string.action_check_question),
            listOf(check),
        )
    }

    private fun Asked.again(name: String, ticket: Ticket, texts: Map<String, String> = this.texts) =
        option(name, call.packageName, action, texts, ticket)

    private fun option(
        label: String,
        packageName: String,
        action: AppAction,
        texts: Map<String, String>,
        ticket: Ticket,
    ) =
        IntentOption(
            label,
            AppActionHandler.ID,
            texts +
                mapOf(
                    AppActionHandler.APP to packageName,
                    AppActionHandler.ACTION to action.id,
                    Ticket.ENTITY to ticket.write(action.id, texts),
                ),
        )
}
