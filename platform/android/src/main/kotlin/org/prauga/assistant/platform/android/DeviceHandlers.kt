// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android

import android.content.Context
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.platform.android.handlers.AndroidCalendarEvents
import org.prauga.assistant.platform.android.handlers.BatteryHandler
import org.prauga.assistant.platform.android.handlers.CalculateHandler
import org.prauga.assistant.platform.android.handlers.CalendarEvents
import org.prauga.assistant.platform.android.handlers.CalendarHandler
import org.prauga.assistant.platform.android.handlers.ConvertHandler
import org.prauga.assistant.platform.android.handlers.DateHandler
import org.prauga.assistant.platform.android.handlers.DateMathHandler
import org.prauga.assistant.platform.android.handlers.DeviceInfoHandler
import org.prauga.assistant.platform.android.handlers.FindDeviceHandler
import org.prauga.assistant.platform.android.handlers.OpenAppHandler
import org.prauga.assistant.platform.android.handlers.OpenSettingsHandler
import org.prauga.assistant.platform.android.handlers.SmallTalkHandler
import org.prauga.assistant.platform.android.handlers.TimeHandler
import org.prauga.assistant.platform.android.handlers.TorchHandler
import org.prauga.assistant.platform.android.handlers.WriterAnswerHandler
import org.prauga.assistant.platform.android.shortcuts.AppCapabilityHandler
import org.prauga.assistant.platform.android.shortcuts.AppDeclared
import org.prauga.assistant.platform.android.shortcuts.AppShortcutHandler
import org.prauga.assistant.platform.android.shortcuts.ContactNumbers
import org.prauga.assistant.platform.android.shortcuts.InstalledShortcuts
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Writer

object DeviceHandlers {
    fun create(
        context: Context,
        lexicon: Lexicon,
        calendar: CalendarEvents = AndroidCalendarEvents(context),
        writer: Writer = Writer.None,
        installed: () -> List<AppDeclared> = InstalledShortcuts(context).readOnce(),
        numbers: ContactNumbers = ContactNumbers.NONE,
    ): List<IntentHandler> {
        val launcher = ActivityLauncher(context)
        return listOf(
            BatteryHandler(context, lexicon),
            TorchHandler(context, lexicon, on = true),
            TorchHandler(context, lexicon, on = false),
            OpenAppHandler(context, launcher, lexicon),
            AppShortcutHandler(context, lexicon, installed),
            AppCapabilityHandler(context, lexicon, installed, numbers = numbers),
            FindDeviceHandler(context, launcher, lexicon),
            OpenSettingsHandler(context, launcher, lexicon),
            TimeHandler(context, lexicon),
            DateHandler(context, lexicon),
            DeviceInfoHandler(context, lexicon),
            CalculateHandler(context, lexicon),
            ConvertHandler(context, lexicon),
            DateMathHandler(context, lexicon, until = true),
            DateMathHandler(context, lexicon, until = false),
            CalendarHandler(context, lexicon, calendar, next = true),
            CalendarHandler(context, lexicon, calendar, next = false),
            WriterAnswerHandler(context, lexicon, writer),
        ) + SmallTalkHandler.all(context, lexicon)
    }
}
