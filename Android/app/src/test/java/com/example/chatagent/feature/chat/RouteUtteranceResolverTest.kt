package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.domain.ContextEntityRef
import com.example.chatagent.feature.memory.domain.ContextEntityType
import com.example.chatagent.feature.memory.extraction.ExtractedAtomicClaim
import com.example.chatagent.feature.memory.extraction.MemoryEntityLinker
import com.example.chatagent.feature.memory.extraction.RouteUtteranceResolver

import org.junit.Assert.*
import org.junit.Test

class RouteUtteranceResolverTest {
    private fun claim(field: String, historyId: String? = "walk", profile: String = "none") =
        ExtractedAtomicClaim("그늘이 많아 좋았다", "그늘이 많아", "그늘", listOf(field),
            "positive", historyId, profileType = profile)

    @Test fun extractedLocationWalkAndRouteFieldsLinkWithoutAnyRouteKeyword() {
        for (field in listOf("LOCATION", "WALK", "ROUTE")) {
            for (profile in listOf("none", "current", "preference")) {
                val ref = RouteUtteranceResolver.forClaim(claim(field, profile = profile), null, emptyList())!!
                assertEquals("history:walk", ref.key)
                assertEquals("그늘이 많아", ref.evidence)
            }
        }
    }

    @Test fun missingIdentityStaysUnresolvedAndOtherFieldsDoNotCreateRouteLinks() {
        assertNull(RouteUtteranceResolver.forClaim(claim("LOCATION", null), null, emptyList()))
        assertNull(RouteUtteranceResolver.forClaim(claim("MEDIA"), "walk", emptyList()))
        assertNull(RouteUtteranceResolver.forClaim(claim("WEATHER"), "walk", emptyList()))
    }

    @Test fun identityIsResolvedPerClaimRatherThanUsingFirstRouteInMessage() {
        val first = RouteUtteranceResolver.forClaim(claim("LOCATION", "a"), "fallback", emptyList())!!
        val second = RouteUtteranceResolver.forClaim(claim("WALK", "b"), "fallback", emptyList())!!
        assertEquals("a", first.historyId)
        assertEquals("b", second.historyId)
    }

    @Test fun ambiguousExplicitLocationsAreNotReplacedByBackgroundHistory() {
        val links = listOf("a", "b").map {
            ContextEntityRef.of(ContextEntityType.LOCATION, "그늘", it)
        }
        assertNull(RouteUtteranceResolver.forClaim(claim("LOCATION"), "fallback", links))
    }

    @Test fun linksWalkClaimButDoesNotAttachOtherClaimsFromSameUtterance() {
        val refs = listOf(RouteUtteranceResolver.forHistory("walk", "그 길"))
        assertEquals(refs, MemoryEntityLinker.forClaim(claim("WALK"), refs))
        assertTrue(MemoryEntityLinker.forClaim(claim("MEDIA"), refs).isEmpty())
    }
}
