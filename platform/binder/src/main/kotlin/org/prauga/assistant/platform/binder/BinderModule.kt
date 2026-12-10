// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import android.content.pm.PackageManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.memory.DonatedContextStore
import org.prauga.assistant.sdk.protocol.Protocol

@Module
@InstallIn(SingletonComponent::class)
object BinderModule {
    @Provides
    @Singleton
    fun integrationGrants(@ApplicationContext context: Context) = IntegrationGrants(context)

    @Provides
    @Singleton
    fun donationGate(
        @ApplicationContext context: Context,
        grants: IntegrationGrants,
        store: DonatedContextStore,
        live: LiveProviders,
    ): DonationGate {
        val packages = context.packageManager
        return DonationGate(
            packagesForUid = packages::getPackagesForUid,
            labelFor = { name -> label(packages, name) },
            access = grants,
            limiter = RateLimiter(),
            sink = StoreDonationSink(store),
            invalidate = { packageName ->
                store.invalidate(packageName)
                live.invalidate(packageName)
            },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )
    }

    @Provides
    @Singleton
    fun liveProviders(
        @ApplicationContext context: Context,
        engine: ContextEngine,
        grants: IntegrationGrants,
        vocabulary: VocabularyStore,
        actions: ActionStore,
        intake: SignalIntake,
        signals: SignalStore,
    ): LiveProviders =
        LiveProviders(
            directory = PackageManagerDirectory(context.packageManager, context.packageName),
            binder = ContextProviderBinder(context),
            engine = engine,
            grants = grants,
            vocabulary = vocabulary,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            io = Dispatchers.IO,
            actions = actions,
            signalSinks = IntakeSignalSinks(intake),
            signals = signals,
        )

    @Provides
    @Singleton
    fun signalStore(@ApplicationContext context: Context, engine: ContextEngine) =
        SignalStore(context, engine)

    @Provides
    @Singleton
    fun signalNotificationSettings(@ApplicationContext context: Context) =
        SignalNotificationSettings(context)

    @Provides
    @Singleton
    fun signalIntake(
        @ApplicationContext context: Context,
        grants: IntegrationGrants,
        store: SignalStore,
        notifications: SignalNotificationSettings,
        follower: SignalFollower,
    ): SignalIntake {
        val packages = context.packageManager
        return SignalIntake(
            packagesForUid = packages::getPackagesForUid,
            labelFor = { name -> label(packages, name) },
            grants = grants::grant,
            limiter =
                RateLimiter(
                    capacity = Protocol.SIGNAL_BURST,
                    refillPerSecond = MILLIS_PER_SECOND / Protocol.SIGNAL_REFILL_MILLIS,
                ),
            log = store,
            mayNotify = notifications::isOn,
            notifier = AndroidSignalNotifier(context),
            retentionMillis = store.retentionMillis,
            follower = follower,
        )
    }

    @Provides fun contextWarmUp(live: LiveProviders): ContextWarmUp = live

    @Provides fun actionPerformer(live: LiveProviders): ActionPerformer = live

    @Provides
    @Singleton
    fun vocabularyStore(@ApplicationContext context: Context) = VocabularyStore(context)

    @Provides
    @Singleton
    fun actionStore(@ApplicationContext context: Context) = ActionStore(context)

    @Provides
    @Singleton
    fun packageChanges(@ApplicationContext context: Context) = PackageChanges(context)

    private const val MILLIS_PER_SECOND = 1_000.0

    private fun label(packages: PackageManager, packageName: String): String =
        try {
            packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName
        }
}
