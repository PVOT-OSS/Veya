// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.context

/** Who the user is, as they told Veya; blank fields are unknown. */
data class MyCard(val name: String = "", val phone: String = "", val email: String = "") {
    val isEmpty: Boolean
        get() = name.isBlank() && phone.isBlank() && email.isBlank()
}

/**
 * A person or place the user named by its relation to them: [name] is the relation as they say it
 * ("mom", "office"), [value] who or where it is (a contact's name, a number or an address).
 */
data class Relation(val name: String, val value: String) {
    companion object {
        /** How a relation's name is stored and looked up: lower case, single spaces. */
        fun key(name: String): String = name.trim().lowercase().split(SPACES).joinToString(" ")

        private val SPACES = Regex("\\s+")
    }
}

data class MyInformation(val card: MyCard = MyCard(), val relations: List<Relation> = emptyList()) {
    fun relation(name: String): Relation? {
        val key = Relation.key(name)
        return relations.firstOrNull { it.name == key }
    }

    val isEmpty: Boolean
        get() = card.isEmpty && relations.isEmpty()
}
