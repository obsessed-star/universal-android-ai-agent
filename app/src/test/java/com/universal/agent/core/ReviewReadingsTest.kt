package com.universal.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewReadingsTest {
    private val observation = "Foreground: com.android.chrome\nbbc.com"
    private val request = ReviewRequest(
        originalGoal = "Open Chrome, go to bbc.com, and tell me the battery percentage",
        stepGoal = "Type bbc.com in Chrome address bar",
        observation = observation,
        actions = listOf("type_text"),
        claim = "",
        completed = listOf("Check the battery percentage → Battery at 93%"),
        finalStep = true,
        priorEvidence = listOf("Storage free: 42 GB")
    )

    @Test fun acceptsReadingsFromCurrentObservationCompletedAndPriorEvidence() {
        val reply = """{"verified":true,"reason":"All done","evidence":"bbc.com","readings":["bbc.com","Battery at 93%","Storage free: 42 GB"]}"""
        val decision = RemotePlan.parseReviewDecision(reply, observation, request)
        requireNotNull(decision)
        assertTrue(decision.verified)
        assertEquals(listOf("bbc.com", "Battery at 93%", "Storage free: 42 GB"), decision.readings)
    }

    @Test fun rejectsReadingsAbsentFromAllEvidenceAndRedactedValues() {
        val missingReply = """{"verified":true,"reason":"All done","evidence":"bbc.com","readings":["Battery at 50%"]}"""
        val missingDecision = RemotePlan.parseReviewDecision(missingReply, observation, request)
        requireNotNull(missingDecision)
        assertFalse(missingDecision.verified)

        val redactedReply = """{"verified":true,"reason":"All done","evidence":"bbc.com","readings":["[redacted]"]}"""
        val redactedDecision = RemotePlan.parseReviewDecision(redactedReply, observation, request)
        requireNotNull(redactedDecision)
        assertFalse(redactedDecision.verified)
    }

    @Test fun acceptsCombinedTitleAndPriceReadingWhenBothPartsExistInObservation() {
        val listingsObs = "Foreground: com.sahibinden\n2011 Model Opel Meriva\n595.000 TL"
        val reply = """{"verified":true,"reason":"Listed","evidence":"595.000 TL","readings":["2011 Model Opel Meriva - 595.000 TL"]}"""
        val decision = RemotePlan.parseReviewDecision(reply, listingsObs, null)
        requireNotNull(decision)
        assertTrue(decision.verified)
        assertEquals(listOf("2011 Model Opel Meriva - 595.000 TL"), decision.readings)
    }

    @Test fun rejectsCombinedReadingWhenPricePartIsFabricated() {
        val listingsObs = "Foreground: com.sahibinden\n2011 Model Opel Meriva\n595.000 TL"
        val reply = """{"verified":true,"reason":"Listed","evidence":"595.000 TL","readings":["2011 Model Opel Meriva - 123.000 TL"]}"""
        val decision = RemotePlan.parseReviewDecision(reply, listingsObs, null)
        requireNotNull(decision)
        assertFalse(decision.verified)
        assertEquals("A requested reading is missing from the current observation.", decision.reason)
    }

    @Test fun acceptsCombinedEvidenceWhenAllPartsExistInCurrentObservation() {
        val cartObs = "Foreground: com.trendyol.go\nSepetim\nSütaş Yarım Yağlı Süt 1 Lt\n78 TL\nToplam 352 TL"
        val reply = """{"verified":true,"reason":"Cart ready","evidence":"Sütaş Yarım Yağlı Süt 1 Lt - 78 TL, Toplam 352 TL"}"""
        val decision = RemotePlan.parseReviewDecision(reply, cartObs, null)
        requireNotNull(decision)
        assertTrue(decision.verified)
    }

    @Test fun rejectsCombinedEvidenceWhenAnyPartIsMissingFromCurrentObservation() {
        val cartObs = "Foreground: com.trendyol.go\nSepetim\nSütaş Yarım Yağlı Süt 1 Lt\n78 TL\nToplam 352 TL"
        val reply = """{"verified":true,"reason":"Cart ready","evidence":"Sütaş Yarım Yağlı Süt 1 Lt - 78 TL, Toplam 999 TL"}"""
        val decision = RemotePlan.parseReviewDecision(reply, cartObs, null)
        requireNotNull(decision)
        assertFalse(decision.verified)
        assertEquals("The review cites no matching observation. Check the actual result again.", decision.reason)
    }

    @Test fun acceptsWhitespaceNormalizedAndEllipsizedEvidence() {
        val listingsObs = "Foreground: com.sahibinden\nRUHSAT SAHİBİNDN 2023 KİA PİCANTO\n1.0L FEEL SADECE 38.00...\n845.000 TL"
        val reply = """{"verified":true,"reason":"Listed","evidence":"RUHSAT SAHİBİNDN 2023 KİA PİCANTO 1.0L FEEL SADECE 38.00... | 845.000 TL"}"""
        val decision = RemotePlan.parseReviewDecision(reply, listingsObs, null)
        requireNotNull(decision)
        assertTrue(decision.verified)
    }

    @Test fun rejectsFabricatedEllipsizedEvidence() {
        val listingsObs = "Foreground: com.sahibinden\nRUHSAT SAHİBİNDN 2023 KİA PİCANTO\n1.0L FEEL SADECE 38.00...\n845.000 TL"
        val reply = """{"verified":true,"reason":"Listed","evidence":"NONEXISTENT CAR TITLE... | 845.000 TL"}"""
        val decision = RemotePlan.parseReviewDecision(reply, listingsObs, null)
        requireNotNull(decision)
        assertFalse(decision.verified)
        assertEquals("The review cites no matching observation. Check the actual result again.", decision.reason)
    }
}
