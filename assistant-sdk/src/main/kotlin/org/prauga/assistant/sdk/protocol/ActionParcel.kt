// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: Apache-2.0

package org.prauga.assistant.sdk.protocol

import android.os.Parcel
import android.os.Parcelable

class ActionParcel(
    @JvmField val id: String,
    @JvmField val name: String,
    @JvmField val description: String,
    @JvmField val slotNames: Array<String>,
    @JvmField val slotKinds: Array<String>,
    @JvmField val examples: Array<String>,
) : Parcelable {
    init {
        require(slotNames.size == slotKinds.size) { "Each slot needs its kind" }
    }

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        ParcelFrame.write(dest) {
            dest.writeString(id)
            dest.writeString(name)
            dest.writeString(description)
            dest.writeStringArray(slotNames)
            dest.writeStringArray(slotKinds)
            dest.writeStringArray(examples)
        }
    }

    companion object {
        @JvmField
        val CREATOR =
            object : Parcelable.Creator<ActionParcel> {
                override fun createFromParcel(source: Parcel): ActionParcel =
                    ParcelFrame.read(source) {
                        val id = source.readString().orEmpty()
                        val name = source.readString().orEmpty()
                        val description = source.readString().orEmpty()
                        val names = source.createStringArray() ?: EMPTY
                        val kinds = source.createStringArray() ?: EMPTY
                        val examples = source.createStringArray() ?: EMPTY
                        val slots = minOf(names.size, kinds.size)
                        ActionParcel(
                            id,
                            name,
                            description,
                            Array(slots) { names[it] ?: "" },
                            Array(slots) { kinds[it] ?: "" },
                            Array(examples.size) { examples[it] ?: "" },
                        )
                    }

                override fun newArray(size: Int): Array<ActionParcel?> = arrayOfNulls(size)
            }

        private val EMPTY = emptyArray<String>()
    }
}
