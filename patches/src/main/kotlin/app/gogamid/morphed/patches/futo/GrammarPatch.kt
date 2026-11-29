package app.gogamid.morphed.patches.futo

import app.gogamid.morphed.patches.shared.Constants.COMPATIBILITY_FUTO_KEYBOARD
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import org.w3c.dom.Element

private const val ANDROID = "http://schemas.android.com/apk/res/android"
private const val UI = "Lorg/futo/inputmethod/latin/uix/"
private const val REGISTRY = "${UI}actions/RegistryKt;"
private const val ACTION = "${UI}Action;"
private const val IME = "Lorg/futo/inputmethod/latin/LatinIME;"
private const val EXT = "Lapp/gogamid/morphed/extension/futo/Grammar;"
private const val FUNCTION = "Lkotlin/jvm/functions/Function2;"
private const val LIBRARY_ICON = 0x7f08016a
private const val ASK_ICON = 0x7f0800b3
private const val GRAMMAR_NAME = 0x7f1209cd
private const val GRAMMAR_RESOURCE = "morphed_grammar_title"
private const val SHORTCUTS = "Lapp/gogamid/morphed/extension/futo/PromptShortcuts;"
private const val IMPORTED_ICONS = "Lapp/gogamid/morphed/extension/futo/ImportedIcons;"
private val actionNames = listOf(GRAMMAR_RESOURCE to "AI Actions") +
    (1..64).map { "morphed_prompt_title_$it" to "AI prompt $it" } +
    ("morphed_ask_title" to "Ask AI")

private val grammarResources = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { xml ->
            val root = xml.documentElement
            check(root.getAttribute("package") == "org.futo.inputmethod.latin")
            val app = root.getElementsByTagName("application").item(0) as Element
            val permissions = root.getElementsByTagName("uses-permission")
            if ((0 until permissions.length).none {
                    (permissions.item(it) as Element).getAttributeNS(ANDROID, "name") == "android.permission.INTERNET"
                }) {
                val permission = xml.createElement("uses-permission")
                permission.setAttributeNS(ANDROID, "android:name", "android.permission.INTERNET")
                root.insertBefore(permission, app)
            }
            app.setAttributeNS(ANDROID, "android:usesCleartextTraffic", "true")
            val settings = xml.createElement("activity")
            settings.setAttributeNS(ANDROID, "android:name", "app.gogamid.morphed.extension.futo.GrammarSettings")
            settings.setAttributeNS(ANDROID, "android:exported", "false")
            settings.setAttributeNS(ANDROID, "android:theme", "@style/Theme.Material3.DayNight.NoActionBar")
            app.appendChild(settings)
        }
        document("res/values/public.xml").use { xml ->
            val entries = xml.getElementsByTagName("public")
            actionNames.forEachIndexed { index, (name, _) ->
                val id = "0x${(GRAMMAR_NAME + index).toString(16)}"
                check((0 until entries.length).none {
                    val entry = entries.item(it) as Element
                    entry.getAttribute("id") == id || entry.getAttribute("name") == name
                }) { "FUTO action resource ID already in use: $id" }
                xml.documentElement.appendChild(xml.createElement("public").apply {
                    setAttribute("type", "string")
                    setAttribute("name", name)
                    setAttribute("id", id)
                })
            }
        }
        document("res/values/strings.xml").use { xml ->
            actionNames.forEach { (name, title) ->
                xml.documentElement.appendChild(xml.createElement("string").apply {
                    setAttribute("name", name)
                    textContent = title
                })
            }
        }
    }
}

@Suppress("unused")
val grammarWritingActionPatch = bytecodePatch(
    name = "AI writing actions",
    description = "Add editable AI prompts, provider profiles, and individual one-tap shortcuts in FUTO's action editor.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_FUTO_KEYBOARD)
    dependsOn(grammarResources)
    extendWith("extensions/extension.mpe")

    execute {
        val registry = mutableClassDefBy(REGISTRY).methods.single { it.name == "<clinit>" }
        val instructions = registry.implementation!!.instructions
        val index = instructions.indices.single { i ->
            val instruction = instructions[i]
            instruction.opcode == Opcode.SPUT_OBJECT &&
                (instruction as ReferenceInstruction).reference.toString() ==
                "$REGISTRY->AllActionsMap:Ljava/lang/Object;"
        }
        check((instructions[index] as OneRegisterInstruction).registerA == 0)
        check(instructions[index - 1].opcode == Opcode.MOVE_RESULT_OBJECT)
        check((instructions[index - 2] as? ReferenceInstruction)?.reference.toString() ==
            "Lkotlin/collections/MapsKt;->mapOf([Lkotlin/Pair;)Ljava/util/Map;")
        val constructor = "II$FUNCTION${FUNCTION}Lkotlin/jvm/functions/Function1;" +
            "${FUNCTION}${UI}settings/UserSettingsMenu;I"
        check(classDefBy(ACTION).methods.any {
            it.name == "<init>" && it.parameterTypes.joinToString("") == constructor
        })
        // Build the additional action after the stock map is initialized, before its entries
        // are assigned stable numeric IDs. v1..v9 are dead after the stock mapOf call.
        registry.addInstructions(index, """
            new-instance v1, $ACTION
            const v2, $LIBRARY_ICON
            const v3, $GRAMMAR_NAME
            const/4 v4, 0x0
            new-instance v5, ${EXT.removeSuffix(";")}${'$'}Press;
            invoke-direct {v5}, ${EXT.removeSuffix(";")}${'$'}Press;-><init>()V
            const/4 v6, 0x0
            const/4 v7, 0x0
            const/4 v8, 0x0
            const/16 v9, 0x6cc
            invoke-direct/range {v1 .. v9}, $ACTION-><init>($constructor)V
            move-object v10, v1
            new-instance v1, $ACTION
            const v2, $ASK_ICON
            const v3, ${GRAMMAR_NAME + 65}
            const/4 v4, 0x0
            new-instance v5, ${EXT.removeSuffix(";")}${'$'}Ask;
            invoke-direct {v5}, ${EXT.removeSuffix(";")}${'$'}Ask;-><init>()V
            const/4 v6, 0x0
            const/4 v7, 0x0
            const/4 v8, 0x0
            const/16 v9, 0x6cc
            invoke-direct/range {v1 .. v9}, $ACTION-><init>($constructor)V
            invoke-static {v0, v10, v1}, $EXT->appendAction(Ljava/util/Map;Ljava/lang/Object;Ljava/lang/Object;)Ljava/util/Map;
            move-result-object v0
        """.trimIndent())

        val attach = mutableClassDefBy("Lorg/futo/inputmethod/latin/CrashLoggingApplication;")
            .methods.single { it.name == "attachBaseContext" }
        attach.addInstructions(0, "invoke-static/range {p1 .. p1}, $SHORTCUTS->attach(Landroid/content/Context;)V")

        // Preserve stock resource lookups. Only the IDs reserved for active prompts use custom titles.
        val resource = "Landroid/content/res/Resources;"
        val context = "Landroid/content/Context;"
        var labelCalls = 0
        listOf(
            "Lorg/acra/util/Installation;",
            "Lorg/futo/inputmethod/engine/IMEHelper;",
            "Lorg/futo/inputmethod/accessibility/KeyboardAccessibilityDelegate;",
            "${UI}UixManager;",
        ).forEach { type ->
            mutableClassDefBy(type).methods.forEach { method ->
                method.implementation?.instructions?.forEachIndexed { i, instruction ->
                    if (instruction.opcode != Opcode.INVOKE_VIRTUAL) return@forEachIndexed
                    val ref = (instruction as ReferenceInstruction).reference.toString()
                    val owner = when (ref) {
                        "$resource->getString(I)Ljava/lang/String;" -> resource
                        "$context->getString(I)Ljava/lang/String;" -> context
                        else -> return@forEachIndexed
                    }
                    val call = instruction as FiveRegisterInstruction
                    check(call.registerCount == 2)
                    method.replaceInstruction(i, "invoke-static {v${call.registerC}, v${call.registerD}}, " +
                        "$SHORTCUTS->label(${owner}I)Ljava/lang/String;")
                    labelCalls++
                }
            }
        }
        check(labelCalls >= 4) { "FUTO action label lookups changed" }

        // Keep the stock Compose painter (its cache, sizing and tint). Only swap the
        // resolution of our private icon tokens; regular packaged icons are unchanged.
        val painter = mutableClassDefBy("Landroidx/compose/ui/unit/DpKt;").methods.single {
            it.name == "painterResource" &&
                it.parameterTypes.joinToString("") == "ILandroidx/compose/runtime/GapComposer;I"
        }
        val themeIcon = mutableClassDefBy("Lorg/acra/util/StubCreator;").methods.single {
            it.name == "getDrawable" && it.parameterTypes.joinToString("") == "${context}I" &&
                it.returnType == "Landroid/graphics/drawable/Drawable;"
        }
        fun hookIconLoad(method: app.morphe.patcher.util.proxy.mutableTypes.MutableMethod, from: String, to: String) {
            val instructions = method.implementation!!.instructions
            val at = instructions.indices.single {
                ((instructions[it] as? ReferenceInstruction)?.reference?.toString() == from)
            }
            val invoke = instructions[at] as FiveRegisterInstruction
            val registers = listOf(invoke.registerC, invoke.registerD, invoke.registerE, invoke.registerF, invoke.registerG)
                .take(invoke.registerCount).joinToString(", ") { "v$it" }
            method.replaceInstruction(at, "invoke-static {$registers}, $IMPORTED_ICONS->$to")
        }
        val drawable = "Landroid/graphics/drawable/Drawable;"
        hookIconLoad(painter, "$resource->getValue(ILandroid/util/TypedValue;Z)V",
            "resourceValue(${resource}ILandroid/util/TypedValue;Z)V")
        hookIconLoad(painter, "$resource->getDrawable(ILandroid/content/res/Resources\$Theme;)$drawable",
            "drawable(${resource}ILandroid/content/res/Resources\$Theme;)$drawable")
        themeIcon.addInstructions(0, """
            invoke-static/range {p0 .. p1}, $IMPORTED_ICONS->shortcutDrawable(${context}I)$drawable
            move-result-object v0
            if-eqz v0, :stock_drawable
            return-object v0
            :stock_drawable
            nop
        """.trimIndent())

        val methods = mutableClassDefBy(IME).methods
        fun hook(name: String, params: String, code: String) {
            val method = methods.single {
                it.name == name && it.parameterTypes.joinToString("") == params && it.returnType == "V"
            }
            method.addInstructions(0, code)
        }
        hook("onStartInput", "Landroid/view/inputmethod/EditorInfo;Z",
            "invoke-static/range {p0 .. p1}, $EXT->editorStarted(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/EditorInfo;)V")
        hook("onStartInputView", "Landroid/view/inputmethod/EditorInfo;Z",
            "invoke-static/range {p0 .. p1}, $EXT->editorStarted(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/EditorInfo;)V")
        listOf("onWindowHidden" to "", "onFinishInput" to "", "onFinishInputView" to "Z").forEach { (name, params) ->
            hook(name, params, "invoke-static {}, $EXT->editorFinished()V")
        }
        hook("onUpdateSelection", "IIIIII",
            "invoke-static/range {p1 .. p4}, $EXT->selectionChanged(IIII)V")
        hook("overrideInputConnection", "Landroid/view/inputmethod/InputConnection;Landroid/view/inputmethod/EditorInfo;",
            "invoke-static/range {p1 .. p1}, $EXT->overrideChanged(Landroid/view/inputmethod/InputConnection;)V")
    }
}
