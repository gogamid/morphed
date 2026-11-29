package app.gogamid.morphed.patches.futo

import app.gogamid.morphed.patches.shared.Constants.COMPATIBILITY_FUTO_KEYBOARD
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import org.w3c.dom.Element

private const val ANDROID = "http://schemas.android.com/apk/res/android"
private const val UI = "Lorg/futo/inputmethod/latin/uix/"
private const val REGISTRY = "${UI}actions/RegistryKt;"
private const val ACTION = "${UI}Action;"
private const val IME = "Lorg/futo/inputmethod/latin/LatinIME;"
private const val EXT = "Lapp/gogamid/morphed/extension/futo/Grammar;"
private const val FUNCTION = "Lkotlin/jvm/functions/Function2;"
private const val SPELLCHECK_ICON = 0x7f08012b
private const val GRAMMAR_NAME = 0x7f1209cd
private const val GRAMMAR_RESOURCE = "morphed_grammar_title"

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
            val id = "0x${GRAMMAR_NAME.toString(16)}"
            check((0 until entries.length).none {
                val entry = entries.item(it) as Element
                entry.getAttribute("id") == id || entry.getAttribute("name") == GRAMMAR_RESOURCE
            }) { "FUTO Grammar resource ID already in use" }
            xml.documentElement.appendChild(xml.createElement("public").apply {
                setAttribute("type", "string")
                setAttribute("name", GRAMMAR_RESOURCE)
                setAttribute("id", id)
            })
        }
        document("res/values/strings.xml").use { xml ->
            xml.documentElement.appendChild(xml.createElement("string").apply {
                setAttribute("name", GRAMMAR_RESOURCE)
                textContent = "AI Actions"
            })
        }
    }
}

@Suppress("unused")
val grammarWritingActionPatch = bytecodePatch(
    name = "AI writing actions",
    description = "Add an editable prompt library and provider profiles. Preview selected-text rewrites, then replace, copy, or both.",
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
            const v2, $SPELLCHECK_ICON
            const v3, $GRAMMAR_NAME
            const/4 v4, 0x0
            new-instance v5, ${EXT.removeSuffix(";")}${'$'}Press;
            invoke-direct {v5}, ${EXT.removeSuffix(";")}${'$'}Press;-><init>()V
            const/4 v6, 0x0
            const/4 v7, 0x0
            const/4 v8, 0x0
            const/16 v9, 0x6cc
            invoke-direct/range {v1 .. v9}, $ACTION-><init>($constructor)V
            invoke-static {v0, v1}, $EXT->appendAction(Ljava/util/Map;Ljava/lang/Object;)Ljava/util/Map;
            move-result-object v0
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
