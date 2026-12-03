// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.writer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.inference.api.LocalModel
import org.prauga.assistant.inference.api.ModelFormat
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GpuRecordTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val model = model(10)

    private fun model(size: Long) =
        LocalModel("a.litertlm", "a", "/models/a.litertlm", size, ModelFormat.LITERT_LM)

    private fun records(): List<() -> GpuRecord> {
        val memory = GpuRecord.InMemory()
        return listOf({ memory }, { PreferencesGpuRecord(context) })
    }

    @Test
    fun aNewModelMayUseTheGpu() {
        for (record in records()) assertTrue(record().usable(model))
    }

    @Test
    fun aFailureIsRememberedUntilTheModelIsForgotten() {
        for (record in records()) {
            record().failed(model)
            assertFalse(record().usable(model))
            assertTrue(record().usable(model(11)))
            record().trying(model)
            assertFalse(record().usable(model))
            record().forget(model)
            assertTrue(record().usable(model))
        }
    }

    @Test
    fun loadsThatNeverFinishCountAsAFailureAfterTwo() {
        for (record in records()) {
            record().trying(model)
            assertTrue(record().usable(model))
            record().trying(model)
            assertFalse(record().usable(model))
            record().forget(model)
        }
    }

    @Test
    fun aFinishedOrCancelledLoadIsNotCounted() {
        for (record in records()) {
            record().trying(model)
            record().worked(model)
            record().trying(model)
            record().abandoned(model)
            record().trying(model)
            assertTrue(record().usable(model))
            record().forget(model)
        }
    }
}
