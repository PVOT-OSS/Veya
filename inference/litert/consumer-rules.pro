# SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
# SPDX-License-Identifier: AGPL-3.0-or-later

# LiteRT-LM's native library looks up its Kotlin classes, fields and callbacks by name over JNI,
# and the AAR ships no keep rules of its own.
-keep class com.google.ai.edge.litertlm.** { *; }
