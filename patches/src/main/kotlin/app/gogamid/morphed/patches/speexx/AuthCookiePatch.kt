/*
 * Copyright (C) 2026 gogamid
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Speexx is a Cordova WebView wrapper around https://portal.speexx.com/embedded-app.
 * Its login is carried by the AUTHENTICATION_TOKEN cookie for .portal.speexx.com.
 * This patch sets that cookie (value and expiry supplied as patch options) before
 * MainActivity loads the WebView, so a new app version only needs a rebuilt bundle
 * and a fresh token instead of patch source edits.
 */
package app.gogamid.morphed.patches.speexx

import app.gogamid.morphed.patches.shared.Constants.COMPATIBILITY_SPEEXX
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.stringOption
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val MAIN_ACTIVITY = "Lcom/speexx/speexxapp/MainActivity;"
private const val EXTENSION_CLASS = "Lapp/gogamid/morphed/extension/speexx/AuthCookie;"

@Suppress("unused")
val speexxAuthCookiePatch = bytecodePatch(
    name = "Auth cookie",
    description = "Signs the embedded Speexx portal in automatically by setting the AUTHENTICATION_TOKEN cookie before the WebView loads.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SPEEXX)
    extendWith("extensions/extension.mpe")

    val authToken = stringOption(
        key = "auth_token",
        title = "Authentication token",
        description = "AUTHENTICATION_TOKEN cookie value for portal.speexx.com.",
        required = true,
    )
    val authExpires = stringOption(
        key = "auth_expires",
        title = "Cookie expiry",
        description = "Cookie expiry as ISO-8601 UTC (e.g. 2027-02-22T07:41:33.507Z) or epoch milliseconds.",
        default = "2027-02-22T07:41:33.507Z",
        required = true,
    )

    execute {
        val token = authToken.value?.trim().orEmpty()
        check(token.matches(Regex("[A-Za-z0-9._~+/=-]+"))) {
            "auth_token must be a single cookie value without whitespace or semicolons"
        }
        val expires = authExpires.value?.trim().orEmpty()
        check(expires.matches(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,3})?Z|\\d{10,}"))) {
            "auth_expires must be ISO-8601 UTC (2027-02-22T07:41:33.507Z) or epoch milliseconds"
        }

        val onCreate = mutableClassDefBy(MAIN_ACTIVITY).methods.single { it.name == "onCreate" }
        val loadUrlIndex = onCreate.implementation!!.instructions.indexOfFirst { instruction ->
            val method = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            method?.definingClass == MAIN_ACTIVITY && method.name == "loadUrl"
        }
        check(loadUrlIndex >= 0) { "MainActivity.onCreate loadUrl call not found" }

        // p1 already holds launchUrl; v0/v1 are dead here and free for the injected strings.
        onCreate.addInstructions(
            loadUrlIndex,
            """
                const-string v0, "$token"
                const-string v1, "$expires"
                invoke-static {v0, v1}, $EXTENSION_CLASS->install(Ljava/lang/String;Ljava/lang/String;)V
            """.trimIndent(),
        )
    }
}
