// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Provider
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.prauga.assistant.capabilities.CapabilityRepository
import org.prauga.assistant.capabilities.CapabilityScanner
import org.prauga.assistant.capabilities.PreferredApps
import org.prauga.assistant.capabilities.commands.CapabilityCommands
import org.prauga.assistant.capabilities.commands.ContactCommand
import org.prauga.assistant.capabilities.commands.ContactPhoneNumbers
import org.prauga.assistant.capabilities.reminders.ReminderAccess
import org.prauga.assistant.capabilities.search.PhoneSearch
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.MyInformationStore
import org.prauga.assistant.context.ReminderStore
import org.prauga.assistant.core.Assistant
import org.prauga.assistant.core.ConversationStore
import org.prauga.assistant.inference.litert.UnderstandingModels
import org.prauga.assistant.intent.ConversationCues
import org.prauga.assistant.intent.FollowUps
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.Joiners
import org.prauga.assistant.intent.LanguageEngines
import org.prauga.assistant.intent.Rejections
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.lockscreen.LockScreenPolicy
import org.prauga.assistant.me.ContactCardReader
import org.prauga.assistant.memory.DonatedContextStore
import org.prauga.assistant.memory.HistoryRetention
import org.prauga.assistant.memory.MemoryEngine
import org.prauga.assistant.memory.Moment
import org.prauga.assistant.memory.RoomAccessLog
import org.prauga.assistant.memory.RoomHabits
import org.prauga.assistant.memory.RoomMyInformationStore
import org.prauga.assistant.model.LearningSettings
import org.prauga.assistant.platform.android.AndroidPlatformGate
import org.prauga.assistant.platform.android.DeviceHandlers
import org.prauga.assistant.platform.android.appfunctions.AppFunctionHandler
import org.prauga.assistant.platform.android.appfunctions.AppFunctions
import org.prauga.assistant.platform.android.handlers.WriterAnswerHandler
import org.prauga.assistant.platform.android.settings.SettingsIndex
import org.prauga.assistant.platform.android.settings.SettingsSearchHandler
import org.prauga.assistant.platform.android.shortcuts.InstalledShortcuts
import org.prauga.assistant.platform.binder.ActionPerformer
import org.prauga.assistant.platform.binder.ActionStore
import org.prauga.assistant.platform.binder.AppActionHandler
import org.prauga.assistant.platform.binder.ContextHandlers
import org.prauga.assistant.platform.binder.ContextLookup
import org.prauga.assistant.platform.binder.IntegrationGrants
import org.prauga.assistant.platform.binder.LiveProviders
import org.prauga.assistant.platform.binder.MessageReferences
import org.prauga.assistant.platform.binder.QuickReplyHandler
import org.prauga.assistant.platform.binder.SignalFollower
import org.prauga.assistant.platform.binder.SignalNotificationSettings
import org.prauga.assistant.platform.binder.VocabularyStore
import org.prauga.assistant.suggest.AndroidSuggestionNotifier
import org.prauga.assistant.suggest.SignalSuggestions
import org.prauga.assistant.suggest.SuggestedForNow
import org.prauga.assistant.suggest.SuggestedSignals
import org.prauga.assistant.suggest.SuggestionInbox
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Writer
import org.prauga.assistant.understanding.model.AdapterFile
import org.prauga.assistant.understanding.model.CorrectionFile
import org.prauga.assistant.understanding.model.CorrectionMemory
import org.prauga.assistant.understanding.model.Opposites
import org.prauga.assistant.understanding.model.PersonalLayer

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class IoDispatcher

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AssistantModule {
    @Provides
    @Singleton
    fun memoryEngine(@ApplicationContext context: Context): MemoryEngine =
        MemoryEngine.create(context)

    @Provides
    @Singleton
    fun conversationStore(memory: MemoryEngine): ConversationStore = memory.conversations

    @Provides
    @Singleton
    fun historyRetention(memory: MemoryEngine): HistoryRetention = memory.retention

    @Provides
    @Singleton
    fun roomMyInformation(memory: MemoryEngine): RoomMyInformationStore = memory.myInformation

    @Provides
    @Singleton
    fun myInformation(store: RoomMyInformationStore): MyInformationStore = store

    @Provides
    fun contactCardReader(@ApplicationContext context: Context): ContactCardReader =
        ContactCardReader(context.contentResolver)

    @Provides
    @Singleton
    fun languageEngines(
        @ApplicationContext context: Context,
        preferred: PreferredApps,
        contextEngine: ContextEngine,
        live: LiveProviders,
        vocabulary: VocabularyStore,
        grants: IntegrationGrants,
        writer: Writer,
        actions: ActionStore,
        performer: ActionPerformer,
        understanding: LoadedUnderstanding,
        myInformation: MyInformationStore,
        installed: InstalledActions,
        installedFunctions: InstalledFunctions,
        functions: AppFunctions,
        settingsIndex: SettingsIndex,
        reminders: ReminderStore,
        reminderAccess: ReminderAccess,
    ): LanguageEngines =
        LanguageEngines(
            locales = {
                val locales = context.resources.configuration.locales
                (0 until locales.size()).map { locales[it] }
            },
        ) { lexicon ->
            val lookup = ContextLookup(contextEngine, live)
            IntentEngine(
                DeviceHandlers.create(
                    context,
                    lexicon,
                    writer = writer,
                    installed = { installed.apps.value },
                    numbers = ContactPhoneNumbers(context),
                ) +
                    CapabilityCommands.create(
                        context,
                        lexicon,
                        writer = writer,
                        preferred = preferred::of,
                        myInformation = myInformation,
                        reminders = reminders,
                        reminderAccess = reminderAccess,
                    ) +
                    ContextHandlers.create(
                        context,
                        lexicon,
                        contextEngine,
                        live,
                        vocabulary,
                        grants,
                        writer,
                    ) +
                    PhoneSearch.create(context, lexicon, lookup::find) +
                    QuickReplyHandler(
                        context,
                        lexicon,
                        contextEngine,
                        live,
                        writer,
                        ContactCommand::textOption,
                    ) +
                    AppActionHandler(context, lexicon, actions, grants, performer) +
                    functionHandlers(context, lexicon, functions, installedFunctions) +
                    settingsHandlers(context, lexicon, settingsIndex),
                AndroidPlatformGate(context),
                Utterance.Fillers.of(lexicon),
                understanding = understanding,
                followUps = FollowUps.of(lexicon),
                conversation = ConversationCues.of(lexicon),
                rejections = Rejections.of(lexicon),
                joiners = Joiners.of(lexicon),
                references = MessageReferences(context, lexicon, contextEngine, live),
            )
        }

    @Provides
    @Singleton
    fun understanding(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        actions: ActionStore,
        grants: IntegrationGrants,
        writer: Writer,
        installed: InstalledActions,
        functions: InstalledFunctions,
        learning: LearningSettings,
    ): LoadedUnderstanding {
        val lexicon by lazy {
            val locales = context.resources.configuration.locales
            Lexicon.load((0 until locales.size()).map { locales[it] })
        }
        val installedCards =
            combine(installed.apps, functions.functions) { apps, declared ->
                InstalledActions.cards(apps, lexicon) + InstalledFunctions.cards(declared)
            }
        return LoadedUnderstanding(
            scope,
            load = {
                UnderstandingModels.fromAssets(context.assets)?.also { model ->
                    model.writerReady = { writer.ready }
                }
            },
            cards =
                combine(LoadedUnderstanding.cards(actions.apps, grants.all), installedCards) {
                    connected,
                    declared ->
                    connected + declared
                },
            corrections =
                CorrectionMemory(
                    CorrectionMemory.needsConfirmation(),
                    opposites = Opposites.load(),
                ),
            storage = CorrectionFile(File(context.noBackupFilesDir, CORRECTIONS_FILE)),
            personal = PersonalLayer(AdapterFile(File(context.noBackupFilesDir, ADAPTER_FILE))),
            learns = { learning.fromChoices.value },
        )
    }

    @Provides
    fun learnedCorrections(understanding: LoadedUnderstanding): LearnedCorrections = understanding

    @Provides
    @Singleton
    fun assistant(
        engines: LanguageEngines,
        store: ConversationStore,
        lockScreen: LockScreenPolicy,
        writer: Writer,
        habits: RoomHabits,
    ): Assistant =
        Assistant(
            engines,
            store,
            allows = lockScreen::allows,
            log = habits,
            order = habits.prior,
        ) { request ->
            if (!writer.ready) null
            else
                IntentMatch(
                    WriterAnswerHandler.ID,
                    1f,
                    mapOf(WriterAnswerHandler.SUBJECT to request),
                )
        }

    @Provides
    @Singleton
    fun installedShortcuts(@ApplicationContext context: Context): InstalledShortcuts =
        InstalledShortcuts(context)

    @Provides
    @Singleton
    fun installedActions(
        shortcuts: InstalledShortcuts,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher io: CoroutineDispatcher,
    ): InstalledActions = InstalledActions(shortcuts::read, scope, io)

    @Provides
    @Singleton
    fun installedFunctions(
        functions: AppFunctions,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher io: CoroutineDispatcher,
    ): InstalledFunctions = InstalledFunctions(functions::read, scope, io)

    /** Only a build that can run other apps' functions gets their handler. */
    private fun functionHandlers(
        context: Context,
        lexicon: Lexicon,
        functions: AppFunctions,
        installed: InstalledFunctions,
    ): List<AppFunctionHandler> =
        if (functions === AppFunctions.NONE) emptyList()
        else listOf(AppFunctionHandler(context, lexicon, functions, { installed.functions.value }))

    /** Only a build that can read the phone's settings index searches it. */
    private fun settingsHandlers(
        context: Context,
        lexicon: Lexicon,
        index: SettingsIndex,
    ): List<SettingsSearchHandler> =
        if (index === SettingsIndex.NONE) emptyList()
        else listOf(SettingsSearchHandler(context, lexicon, index))

    @Provides @IoDispatcher fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(@IoDispatcher io: CoroutineDispatcher): CoroutineScope =
        CoroutineScope(SupervisorJob() + io)

    @Provides
    @Singleton
    fun preferredApps(@ApplicationContext context: Context): PreferredApps = PreferredApps(context)

    @Provides
    @Singleton
    fun capabilityRepository(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher io: CoroutineDispatcher,
    ): CapabilityRepository {
        val scanner = CapabilityScanner(context.packageManager, context.packageName)
        return CapabilityRepository(scanner::scan, scope, io)
    }

    @Provides
    @Singleton
    fun contextEngine(grants: IntegrationGrants, accessLog: RoomAccessLog): ContextEngine =
        ContextEngine(grants, accessLog = accessLog)

    @Provides
    @Singleton
    fun accessLog(memory: MemoryEngine, @ApplicationScope scope: CoroutineScope): RoomAccessLog =
        memory.accessLog(scope)

    @Provides
    @Singleton
    fun learningSettings(@ApplicationContext context: Context): LearningSettings =
        LearningSettings(context)

    @Provides
    @Singleton
    fun habits(memory: MemoryEngine, @ApplicationScope scope: CoroutineScope): RoomHabits =
        memory.habits(scope)

    @Provides
    @Singleton
    fun suggestedForNow(
        habits: RoomHabits,
        engines: LanguageEngines,
        @IoDispatcher io: CoroutineDispatcher,
    ): SuggestedForNow =
        SuggestedForNow(
            habits.prior,
            habits.current,
            SuggestedForNow.quarterHours(),
            SuggestedForNow.labelBy { engines() },
            io,
        )

    @Provides @Singleton fun suggestionInbox(): SuggestionInbox = SuggestionInbox()

    @Provides
    @Singleton
    fun signalSuggestions(
        @ApplicationContext context: Context,
        settings: SignalNotificationSettings,
        habits: RoomHabits,
        // The engines reach the signal intake through the live providers, which need this.
        engines: Provider<LanguageEngines>,
        inbox: SuggestionInbox,
        @ApplicationScope scope: CoroutineScope,
    ): SignalFollower =
        SignalSuggestions(
            allowed = settings::suggests,
            habits = { habits.current.value },
            now = { Moment.at(System.currentTimeMillis()) },
            label = SuggestedForNow.labelBy { engines.get()() },
            firstTime = SuggestedSignals(context)::firstTime,
            notifier = AndroidSuggestionNotifier(context, inbox),
            scope = scope,
        )

    @Provides
    @Singleton
    fun donatedContext(memory: MemoryEngine, engine: ContextEngine): DonatedContextStore =
        memory.donatedContext(engine)

    /** The user's corrections, never backed up or moved to another phone. */
    private const val CORRECTIONS_FILE = "corrections.bin"
    private const val ADAPTER_FILE = "adapter.bin"
}
