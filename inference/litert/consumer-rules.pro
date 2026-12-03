# SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
# SPDX-License-Identifier: AGPL-3.0-or-later

# LiteRT-LM's native library looks up its Kotlin classes, fields and callbacks by name over JNI,
# and the AAR ships no keep rules of its own.
-keep class com.google.ai.edge.litertlm.** { *; }

# Only LiteRT's Google Play model download uses these, and that library is left out.
-dontwarn com.google.android.play.**
-dontwarn com.google.android.gms.**

# LiteRT finds its interpreter factory by class name and calls back into its tensors over JNI.
-keep class org.tensorflow.lite.** { *; }
