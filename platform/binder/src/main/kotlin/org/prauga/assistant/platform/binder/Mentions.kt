// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import android.os.Build
import android.util.Patterns
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextClassifier
import android.view.textclassifier.TextLinks
import androidx.annotation.RequiresApi
import java.util.regex.Pattern

/** What a message can mention that a request names: "the address Sam sent". */
enum class MentionKind {
    PLACE,
    LINK,
    NUMBER,
}

/** The [MentionKind]s in a text, in the order they appear. Runs off the main thread. */
fun interface Mentions {
    fun of(kind: MentionKind, text: String): List<String>
}

/**
 * Mentions read on the phone: links and phone numbers by Android's patterns, places by the system's
 * text classifier, which reads addresses offline from Android 10 on.
 */
class AndroidMentions(private val context: Context) : Mentions {
    override fun of(kind: MentionKind, text: String): List<String> =
        when (kind) {
            MentionKind.LINK -> matches(Patterns.WEB_URL, text)
            MentionKind.NUMBER ->
                matches(Patterns.PHONE, text).filter { it.count(Char::isDigit) >= MIN_DIGITS }
            MentionKind.PLACE ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) places(text) else emptyList()
        }

    private fun matches(pattern: Pattern, text: String): List<String> {
        val matcher = pattern.matcher(text)
        val found = ArrayList<String>()
        while (matcher.find()) found += matcher.group().trim()
        return found
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun places(text: String): List<String> {
        val classifier =
            context.getSystemService(TextClassificationManager::class.java)?.textClassifier
                ?: return emptyList()
        val shown = text.take(classifier.maxGenerateLinksTextLength)
        val request =
            TextLinks.Request.Builder(shown)
                .setEntityConfig(
                    TextClassifier.EntityConfig.Builder()
                        .setIncludedTypes(listOf(TextClassifier.TYPE_ADDRESS))
                        .includeTypesFromTextClassifier(false)
                        .build(),
                )
                .build()
        return classifier
            .generateLinks(request)
            .links
            .filter { it.getConfidenceScore(TextClassifier.TYPE_ADDRESS) >= MIN_CONFIDENCE }
            .map { shown.substring(it.start, it.end) }
    }

    private companion object {
        // Fewer digits are a time, a price or a count far more often than a phone number.
        const val MIN_DIGITS = 7
        const val MIN_CONFIDENCE = 0.5f
    }
}
