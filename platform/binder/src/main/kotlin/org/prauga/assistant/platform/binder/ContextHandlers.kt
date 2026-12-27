// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Summarizer
import org.prauga.assistant.understanding.Writer

object ContextHandlers {
    fun create(
        context: Context,
        lexicon: Lexicon,
        engine: ContextEngine,
        readiness: ContextReadiness,
        vocabulary: VocabularySource,
        grants: IntegrationGrants,
        writer: Writer = Writer.None,
        clock: () -> Long = System::currentTimeMillis,
    ): List<IntentHandler> {
        val provenance = Provenance(context, clock)
        val replies = ContextReplies(context, engine, readiness, provenance)
        val summaries = Summaries(context, Summarizer(lexicon), writer, provenance)
        return listOf(
            VocabularyHandler(context, lexicon, vocabulary, grants, replies),
            SummarizeTextHandler(context, lexicon, summaries),
            SummarizeContextHandler(context, lexicon, vocabulary, grants, replies, summaries),
            SignalsHandler(context, lexicon, engine, grants, provenance, clock),
            OpenLinkHandler(context),
        )
    }
}
