package com.example.chatagent.capability.ai.prompt

/** Bundled UTF-8 documents. Cache templates only, never user data or rendered prompts. */
object PromptRepository {
    private val cache = mutableMapOf<String, String>()
    private val variable = Regex("\\{\\{([A-Z][A-Z0-9_]*)\\}\\}")

    @Synchronized
    fun text(name: String): String {
        require(name.matches(Regex("[a-z][a-z0-9_]*(/[a-z][a-z0-9_]*)*"))) {
            "Invalid prompt path: $name"
        }
        return cache.getOrPut(name) {
            val resource = "/prompt/templates/$name.md"
            checkNotNull(PromptRepository::class.java.getResourceAsStream(resource)) {
                "Missing bundled prompt: $resource"
            }.bufferedReader(Charsets.UTF_8).use { it.readText() }
                .replace("\r\n", "\n").removeSuffix("\n")
                .also { check(it.isNotBlank()) { "Empty prompt: $name" } }
        }
    }

    /** One pass: placeholder-like text inside user input is never evaluated again. */
    fun render(name: String, values: Map<String, String>): String {
        val template = text(name)
        val required = variable.findAll(template).map { it.groupValues[1] }.toSet()
        require(values.keys == required) {
            "Prompt $name variables: missing=${required - values.keys}, unexpected=${values.keys - required}"
        }
        return variable.replace(template) { values.getValue(it.groupValues[1]) }
    }
}
