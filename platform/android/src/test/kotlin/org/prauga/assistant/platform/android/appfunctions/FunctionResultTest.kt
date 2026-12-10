// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.appfunctions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FunctionResultTest {
    @Test
    fun anAppsReplyIsSaidOnOneLineAndCut() {
        assertEquals("Note saved in Inbox", FunctionResult.tidy("  Note saved\n\tin   Inbox \n"))
        assertEquals(FunctionResult.MAX_REPLY, FunctionResult.tidy("a".repeat(10_000))?.length)
    }

    @Test
    fun aBlankReplyIsNoReply() {
        assertNull(FunctionResult.tidy(" \n\t "))
    }
}
