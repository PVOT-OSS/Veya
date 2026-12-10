// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.content.ComponentName
import android.content.Intent
import android.net.Uri

/** Fills an App Actions capability with the values a request gave, the way Assistant does. */
object CapabilityIntent {
    /**
     * The first intent whose required parameters [values] (keyed by parameter name) all has; apps
     * end with one that needs none, so a request without values still opens the feature.
     */
    fun pick(capability: DeclaredCapability, values: Map<String, String>): DeclaredIntent? =
        capability.intents.firstOrNull { intent ->
            intent.parameters.all { !it.required || !values[it.name].isNullOrBlank() }
        }

    fun build(intent: DeclaredIntent, values: Map<String, String>): Intent {
        val byKey =
            intent.parameters
                .mapNotNull { p -> values[p.name]?.takeIf { it.isNotBlank() }?.let { p.key to it } }
                .toMap()
        val out = Intent(intent.action ?: Intent.ACTION_VIEW)
        val template = intent.urlTemplate
        if (template != null) {
            out.data = Uri.parse(expand(template, byKey))
        } else {
            intent.data?.let { out.data = Uri.parse(it) }
            byKey.forEach { (key, value) -> out.putExtra(key, value) }
        }
        val target = intent.targetPackage
        val cls = intent.targetClass
        if (target != null && cls != null) out.component = ComponentName(target, cls)
        else if (target != null) out.setPackage(target)
        intent.extras.forEach { (key, value) -> out.putExtra(key, value) }
        return out.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * RFC 6570 level-3 expansion of the forms App Actions templates use: `{name}`, `{?a,b}` and
     * `{&a}`; a missing value drops its part.
     */
    fun expand(template: String, values: Map<String, String>): String =
        EXPRESSION.replace(template) { match ->
            val operator = match.groupValues[1]
            val names = match.groupValues[2].split(',').map { it.trim() }
            when (operator) {
                "?",
                "&" -> {
                    val pairs = names.mapNotNull { name ->
                        values[name]?.let { "$name=${Uri.encode(it)}" }
                    }
                    if (pairs.isEmpty()) "" else operator + pairs.joinToString("&")
                }
                else -> names.mapNotNull { values[it]?.let(Uri::encode) }.joinToString(",")
            }
        }

    private val EXPRESSION = Regex("""\{([?&]?)([^}]+)}""")
}
