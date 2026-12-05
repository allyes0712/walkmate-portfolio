package com.example.chatagent.platform.ai.runtime

internal object ContextPlanGrammar {
    val value = JsonOutputGrammar.value.lineSequence().filterNot {
        it.startsWith("root ::=") || it.startsWith("ws ::=")
    }.joinToString("\n") + "\n" + """
        root ::= "{" ws "\"tool\"" ws ":" ws "\"manage_context\"" ws "," ws "\"arguments\"" ws ":" ws "{" ws "\"history\"" ws ":" ws action ws "," ws "\"profile\"" ws ":" ws action ws "," ws "\"update\"" ws ":" ws update ws "," ws "\"evidence\"" ws ":" ws string "}" ws "}"
        action ::= "\"keep\"" | "\"search\"" | "\"clear\""
        update ::= "\"none\"" | "\"extract\""
        ws ::= [ \t\n\r]?
    """.trimIndent()
}
