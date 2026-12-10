// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.prauga.assistant.capabilities.CapabilityRepository
import org.prauga.assistant.intent.LanguageEngines
import org.prauga.assistant.memory.DonatedContextStore
import org.prauga.assistant.memory.HistoryRetention
import org.prauga.assistant.memory.RoomAccessLog
import org.prauga.assistant.memory.RoomHabits
import org.prauga.assistant.memory.RoomMyInformationStore
import org.prauga.assistant.model.WarmUpSchedule
import org.prauga.assistant.platform.binder.LiveProviders
import org.prauga.assistant.platform.binder.PackageChanges
import timber.log.Timber

@HiltAndroidApp
class VeyaApplication : Application() {
    @Inject lateinit var donatedContext: DonatedContextStore

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    @Inject lateinit var liveProviders: LiveProviders

    @Inject lateinit var packageChanges: PackageChanges

    @Inject lateinit var capabilities: CapabilityRepository

    @Inject lateinit var installedActions: InstalledActions

    @Inject lateinit var installedFunctions: InstalledFunctions

    @Inject lateinit var engines: LanguageEngines

    @Inject lateinit var warmUp: WarmUpSchedule
    @Inject lateinit var myInformation: RoomMyInformationStore

    @Inject lateinit var retention: HistoryRetention

    @Inject lateinit var accessLog: RoomAccessLog

    @Inject lateinit var habits: RoomHabits

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
        scope.launch { donatedContext.start() }
        scope.launch { myInformation.load() }
        scope.launch { pruneDaily() }
        scope.launch { engines() }
        liveProviders.start()
        packageChanges.watch(liveProviders::refreshDirectory)
        capabilities.refresh()
        packageChanges.watch(capabilities::refresh)
        installedActions.refresh()
        packageChanges.watch(installedActions::refresh)
        installedFunctions.refresh()
        packageChanges.watch(installedFunctions::refresh)
        warmUp.start()
    }

    /** Veya has no WorkManager: old items go when the app starts and once a day while it runs. */
    private suspend fun pruneDaily() {
        while (scope.isActive) {
            retention.prune()
            accessLog.prune()
            habits.prune()
            delay(DAY_MILLIS)
        }
    }

    private companion object {
        val DAY_MILLIS = TimeUnit.DAYS.toMillis(1)
    }
}
