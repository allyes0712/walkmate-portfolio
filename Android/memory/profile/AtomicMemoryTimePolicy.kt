package com.example.chatagent.feature.memory.profile

/** The linked event time takes precedence over when the user mentioned or extracted it. */
object AtomicMemoryTimePolicy {
    fun resolve(historyAt: Long?, messageAt: Long?, generatedAt: Long): Long =
        historyAt?.takeIf { it > 0 } ?: messageAt?.takeIf { it > 0 } ?: generatedAt
}
