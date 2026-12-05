// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.me

import android.net.Uri
import org.prauga.assistant.context.MyCard

sealed interface MyInformationEvent {
    data class SaveCard(val card: MyCard) : MyInformationEvent

    data object UseProfile : MyInformationEvent

    data class UseContact(val contact: Uri) : MyInformationEvent

    data class SaveRelation(val name: String, val value: String) : MyInformationEvent

    data class RemoveRelation(val name: String) : MyInformationEvent

    data object Clear : MyInformationEvent
}
