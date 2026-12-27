// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.sdk.protocol.Protocol
import timber.log.Timber

/** Links apps give Veya to what they shared or did. */
object AppLinks {
    private val URI = Regex("[A-Za-z][A-Za-z0-9+.-]*:\\S+")

    /** [link] when it is one, else null: an app can send anything. */
    fun checked(link: String?): String? =
        link?.trim()?.takeIf {
            it.length <= Protocol.MAX_LINK_CHARS && URI.matches(it)
        }

    /** Opens [link] in [packageName] and nowhere else, whatever the link says. */
    fun intent(packageName: String, link: String): Intent =
        Intent(Intent.ACTION_VIEW, link.toUri())
            .setPackage(packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    internal fun option(context: Context, what: String, packageName: String, link: String) =
        IntentOption(
            context.getString(R.string.link_open, shorten(what)),
            OpenLinkHandler.ID,
            mapOf(OpenLinkHandler.APP to packageName, OpenLinkHandler.LINK to link),
        )

    private fun shorten(what: String): String =
        if (what.length <= SHOWN) what else what.take(SHOWN).trimEnd() + "…"

    private const val SHOWN = 24
}

/** Opens a link the user picked after an answer; no request reaches it by words. */
class OpenLinkHandler(private val context: Context) : IntentHandler {
    override val descriptor =
        IntentDescriptor(ID, context.getString(R.string.intent_app_link), habit = false)

    override fun match(utterance: Utterance): IntentMatch? = null

    override fun teachable(): List<IntentMatch> = emptyList()

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val app = match.entities[APP].orEmpty()
        val link = AppLinks.checked(match.entities[LINK])
        if (app.isEmpty() || link == null) return failed()
        return try {
            context.startActivity(AppLinks.intent(app, link))
            IntentOutcome.Reply(context.getString(R.string.link_opening))
        } catch (e: ActivityNotFoundException) {
            Timber.d(e, "%s opens no such link", app)
            failed()
        } catch (e: SecurityException) {
            Timber.d(e, "%s keeps that screen to itself", app)
            failed()
        }
    }

    private fun failed() = IntentOutcome.Failed(context.getString(R.string.link_failed))

    companion object {
        const val ID = "app.link"
        const val APP = "app"
        const val LINK = "link"
    }
}
