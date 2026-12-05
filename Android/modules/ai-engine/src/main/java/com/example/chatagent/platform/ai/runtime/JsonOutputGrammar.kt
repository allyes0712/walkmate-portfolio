package com.example.chatagent.platform.ai.runtime

/** Constrains syntax only. Field values and intent remain model decisions. */
internal object JsonOutputGrammar {
    val value = """
        root ::= ws object
        object ::= "{" ws (string ":" ws value ("," ws string ":" ws value)*)? "}" ws
        array ::= "[" ws (value ("," ws value)*)? "]" ws
        value ::= object | array | string | number | ("true" | "false" | "null") ws
        string ::= "\"" ([^"\\\x00-\x1F] | "\\" (["\\/bfnrt] | "u" [0-9a-fA-F] [0-9a-fA-F] [0-9a-fA-F] [0-9a-fA-F]))* "\"" ws
        number ::= "-"? ("0" | [1-9] [0-9]*) ("." [0-9]+)? ([eE] [+-]? [0-9]+)? ws
        ws ::= [ \t\n\r]*
    """.trimIndent()
}
