package com.example.chatagent.platform.ai.runtime

/** Typed tool arguments: field names and enums are constrained; evidence remains model-selected. */
internal object ToolCallGrammar {
    val value = JsonOutputGrammar.value.lineSequence().filterNot {
        it.startsWith("root ::=") || it.startsWith("ws ::=")
    }.joinToString("\n") + "\n" + """
        root ::= "{" ws "\"tool\"" ws ":" ws (terminal | invocation) "}"
        terminal ::= terminal-name ws "," ws context-member "," ws "\"arguments\"" ws ":" ws "{" ws "\"text\"" ws ":" ws string "}" ws
        terminal-name ::= "\"finish\"" | "\"ask_user\""
        invocation ::= search-tool ws call-fields search-arguments | "\"recommend\"" ws call-fields recommend-arguments | "\"continue_conversation\"" ws call-fields arguments
        call-fields ::= "," ws context-member "," ws "\"arguments\"" ws ":" ws
        search-tool ::= "\"search_history\"" | "\"aggregate_history\"" | "\"history_exists\"" | "\"summarize_history\""
        search-arguments ::= "{" ws search-argument ("," ws search-argument)* "}" ws
        search-argument ::= request | temporal | condition
        recommend-arguments ::= "{" ws recommendation ("," ws (temporal | condition | ids | reference))* "}" ws
        tool ::= "\"recommend\"" | "\"search_history\"" | "\"aggregate_history\"" | "\"history_exists\"" | "\"summarize_history\"" | "\"continue_conversation\""
        context-member ::= "\"context\"" ws ":" ws context ws
        context ::= "\"auto\"" | "\"keep\"" | "\"clear\""
        arguments ::= "{" ws (argument ("," ws argument)*)? "}" ws
        argument ::= request | temporal | condition | recommendation | ids | reference
        request ::= "\"request\"" ws ":" ws "{" ws request-field ("," ws request-field)* "}" ws
        request-field ::= "\"outputs\"" ws ":" ws "[" ws output ("," ws output)* "]" ws | "\"aggregations\"" ws ":" ws "[" ws aggregation ("," ws aggregation)* "]" ws
        output ::= "\"record\"" ws | "\"date\"" ws | "\"time\"" ws | "\"activity\"" ws | "\"location\"" ws | "\"media\"" ws | "\"weather\"" ws | "\"route\"" ws | "\"mood\"" ws | "\"distance\"" ws | "\"duration\"" ws
        aggregation ::= "{" ws "\"operator\"" ws ":" ws operator ws "," ws "\"field\"" ws ":" ws field ws ("," ws "\"limit\"" ws ":" ws limit ws)? "}" ws
        operator ::= "\"count\"" | "\"sum\"" | "\"average\"" | "\"max\"" | "\"min\"" | "\"top_count\""
        field ::= "\"record\"" | "\"media\"" | "\"location\"" | "\"distance\"" | "\"duration\""
        limit ::= [1-9] | "10"
        temporal ::= ("\"date\"" | "\"time\"") ws ":" ws "{" ws evidence ("," ws "\"scope\"" ws ":" ws ("\"point\"" | "\"span\"" | "\"recurring\"") ws)? "}" ws
        condition ::= ("\"activity\"" | "\"location\"" | "\"media\"" | "\"weather\"" | "\"route\"" | "\"mood\"") ws ":" ws "{" ws evidence "}" ws
        evidence ::= "\"evidence\"" ws ":" ws strings
        strings ::= "[" ws string ("," ws string)* "]" ws
        recommendation ::= "\"recommend\"" ws ":" ws "{" ws "\"domains\"" ws ":" ws "[" ws domain ("," ws domain)* "]" ws ("," ws "\"action\"" ws ":" ws action ws)? ("," ws "\"sentiment\"" ws ":" ws sentiment ws)? "}" ws
        domain ::= "\"ROUTE\"" ws | "\"MUSIC\"" ws | "\"OUTFIT\"" ws | "\"OTHER\"" ws
        action ::= "\"NEW\"" | "\"ALTERNATIVE\"" | "\"CLOSER\"" | "\"SHORTER\"" | "\"REFINE\"" | "\"FEEDBACK\""
        sentiment ::= "\"NONE\"" | "\"POSITIVE\"" | "\"NEGATIVE\"" | "\"NEUTRAL\"" | "\"MIXED\""
        ids ::= ("\"history_ids\"" | "\"exclude_history_ids\"") ws ":" ws strings
        reference ::= "\"reference_history_id\"" ws ":" ws string
        ws ::= [ \t\n\r]?
    """.trimIndent()
}
