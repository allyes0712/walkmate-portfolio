package com.example.colorfind

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorFamilyMatcherTest {
    @Test fun acceptsShadesAcrossTheHueWrap() {
        val matcher = ColorFamilyMatcher()
        assertTrue(matcher.matches(355f, 8f, 0.5f, 0.95f))
        assertTrue(matcher.matches(215f, 225f, 0.9f, 0.16f))
    }

    @Test fun excludesNeutralAndDifferentFamilies() {
        val matcher = ColorFamilyMatcher()
        assertFalse(matcher.matches(215f, 225f, 0.05f, 0.9f))
        assertFalse(matcher.matches(215f, 225f, 0.9f, 0.05f))
        assertFalse(matcher.matches(215f, 120f, 0.8f, 0.7f))
    }

    @Test fun adjacentHueAndWeakColorCastDoNotCountAsTheTarget() {
        val matcher = ColorFamilyMatcher()
        assertFalse(matcher.matches(215f, 190f, 0.8f, 0.7f))
        assertFalse(matcher.matches(215f, 215f, 0.2f, 0.9f))
    }

    @Test fun aHostCanSetStricterFamilyTolerance() {
        val matcher = ColorFamilyMatcher(ColorFamilyConfig(maxHueDistance = 10f))
        assertFalse(matcher.matches(355f, 8f, 0.8f, 0.7f))
    }
}
