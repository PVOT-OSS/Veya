// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: Apache-2.0

package org.prauga.assistant.sdk.protocol;

oneway interface IActionCallback {
    void onResult(int status, String text) = 0;
}
