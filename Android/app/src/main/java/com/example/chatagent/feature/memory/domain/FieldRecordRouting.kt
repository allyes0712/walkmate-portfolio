package com.example.chatagent.feature.memory.domain

import com.example.chatagent.feature.memory.extraction.ExtractedAtomicClaim

/** One-off facts retain field tags and also participate in the topic graph. */
object FieldRecordRouting {
    val supportedFields = setOf("WEATHER", "LOCATION", "MEDIA", "ROUTE", "WALK")

    fun tagsFor(claim: ExtractedAtomicClaim): List<String> =
        if (claim.profileType == "none") claim.historyFields.filter { it in supportedFields }.distinct()
        else emptyList()

    fun keepsAtomicMemory(claim: ExtractedAtomicClaim): Boolean = true
}
