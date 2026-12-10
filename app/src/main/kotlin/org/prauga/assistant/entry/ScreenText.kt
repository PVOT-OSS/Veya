// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View

/** One view of the app in front, as much as [ScreenText] needs of it. */
interface ScreenNode {
    val text: CharSequence?
    val visible: Boolean

    /** A password field, whatever it shows. */
    val secret: Boolean
    val children: List<ScreenNode>
}

/**
 * The text of the app in front, read when the user pressed assist: visible text only, no password
 * fields, each line once, cut at [Entries.MAX_SHARED_CHARS] like shared text.
 */
object ScreenText {
    fun read(roots: List<ScreenNode>): String {
        val lines = LinkedHashSet<String>()
        var length = 0
        fun visit(node: ScreenNode) {
            if (!node.visible || node.secret || length >= Entries.MAX_SHARED_CHARS) return
            node.text
                ?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { line -> if (lines.add(line)) length += line.length + 1 }
            node.children.forEach(::visit)
        }
        roots.forEach(::visit)
        val text = lines.joinToString("\n")
        return if (text.length <= Entries.MAX_SHARED_CHARS) text
        else text.substring(0, Entries.MAX_SHARED_CHARS).trimEnd()
    }

    /** The text of [structure]'s windows; empty when it is null, as for secure screens. */
    fun of(structure: AssistStructure?): String {
        if (structure == null) return ""
        return read(
            (0 until structure.windowNodeCount).map {
                Node(structure.getWindowNodeAt(it).rootViewNode)
            },
        )
    }

    private class Node(private val view: AssistStructure.ViewNode) : ScreenNode {
        override val text: CharSequence?
            get() = view.text

        override val visible: Boolean
            get() = view.visibility == View.VISIBLE

        override val secret: Boolean
            get() = isPassword(view.inputType)

        override val children: List<ScreenNode>
            get() = (0 until view.childCount).map { Node(view.getChildAt(it)) }
    }

    internal fun isPassword(inputType: Int): Boolean {
        val variation = inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
        return variation == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation ==
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }
}
