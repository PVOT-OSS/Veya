// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.Application
import android.app.role.RoleManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AssistantRoleViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val roles = shadowOf(context.getSystemService(RoleManager::class.java))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        roles.addAvailableRole(RoleManager.ROLE_ASSISTANT)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = AssistantRoleViewModel(AssistantRole(context), dispatcher)

    @Test
    fun offersTheRoleUntilVeyaHoldsIt() {
        val vm = viewModel()
        vm.onEvent(AssistantRoleEvent.Check)
        assertTrue(vm.state.value.offer)
        roles.addHeldRole(RoleManager.ROLE_ASSISTANT)
        vm.onEvent(AssistantRoleEvent.Check)
        assertFalse(vm.state.value.offer)
    }

    @Test
    fun saysNothingBeforeItHasCheckedThenWhetherVeyaHoldsTheRole() {
        val vm = viewModel()
        assertFalse(vm.state.value.checked)
        assertFalse(vm.state.value.offer)
        roles.addHeldRole(RoleManager.ROLE_ASSISTANT)
        vm.onEvent(AssistantRoleEvent.Check)
        assertEquals(AssistantRoleUiState(checked = true, held = true), vm.state.value)
    }

    @Test
    fun changingTheAssistantOpensSettings() =
        runTest(dispatcher) {
            roles.addHeldRole(RoleManager.ROLE_ASSISTANT)
            val vm = viewModel()
            val effects = mutableListOf<AssistantRoleEffect>()
            backgroundScope.launch { vm.effect.collect { effects += it } }
            vm.onEvent(AssistantRoleEvent.Change)
            assertEquals(listOf(AssistantRoleEffect.OpenSettings), effects)
        }

    @Test
    fun asksTheSystemThenOpensSettingsWhenTheRoleIsStillNotHeld() =
        runTest(dispatcher) {
            val vm = viewModel()
            val effects = mutableListOf<AssistantRoleEffect>()
            backgroundScope.launch { vm.effect.collect { effects += it } }
            vm.onEvent(AssistantRoleEvent.Make)
            assertTrue(effects.single() is AssistantRoleEffect.Request)
            vm.onEvent(AssistantRoleEvent.Requested)
            assertEquals(AssistantRoleEffect.OpenSettings, effects.last())
        }

    @Test
    fun aGrantedRequestOpensNothingMore() =
        runTest(dispatcher) {
            val vm = viewModel()
            val effects = mutableListOf<AssistantRoleEffect>()
            backgroundScope.launch { vm.effect.collect { effects += it } }
            roles.addHeldRole(RoleManager.ROLE_ASSISTANT)
            vm.onEvent(AssistantRoleEvent.Requested)
            assertTrue(effects.isEmpty())
            assertFalse(vm.state.value.offer)
        }

    @Test
    fun opensSettingsWhereTheRoleCantBeRequested() =
        runTest(dispatcher) {
            roles.removeAvailableRole(RoleManager.ROLE_ASSISTANT)
            val vm = viewModel()
            val effects = mutableListOf<AssistantRoleEffect>()
            backgroundScope.launch { vm.effect.collect { effects += it } }
            vm.onEvent(AssistantRoleEvent.Make)
            assertEquals(listOf(AssistantRoleEffect.OpenSettings), effects)
        }
}
