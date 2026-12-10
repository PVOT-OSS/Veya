// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.appfunctions

import android.app.appfunctions.AppFunctionException
import org.junit.Assert.assertEquals
import org.junit.Test

class FunctionLabelsTest {
    @Test
    fun anIdBecomesItsWords() {
        assertEquals("create note", FunctionLabels.of("createNote"))
        assertEquals("create note", FunctionLabels.of("com.example.NoteFunctions#createNote"))
        assertEquals("start timer", FunctionLabels.of("start_timer"))
        assertEquals("", FunctionLabels.of(""))
    }

    @Test
    fun theSystemsErrorsSayWhatWentWrong() {
        assertEquals(
            FunctionResult.NeedsMore,
            PlatformAppFunctions.resultOf(AppFunctionException.ERROR_INVALID_ARGUMENT),
        )
        assertEquals(
            FunctionResult.Refused,
            PlatformAppFunctions.resultOf(AppFunctionException.ERROR_DENIED),
        )
        assertEquals(
            FunctionResult.Gone,
            PlatformAppFunctions.resultOf(AppFunctionException.ERROR_DISABLED),
        )
        assertEquals(
            FunctionResult.Gone,
            PlatformAppFunctions.resultOf(AppFunctionException.ERROR_FUNCTION_NOT_FOUND),
        )
        assertEquals(
            FunctionResult.Failed,
            PlatformAppFunctions.resultOf(AppFunctionException.ERROR_SYSTEM_ERROR),
        )
    }
}
