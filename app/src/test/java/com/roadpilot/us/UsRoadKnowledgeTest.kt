package com.roadpilot.us

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.OvernightStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsRoadKnowledgeTest {

    @Test
    fun stateOvernightRulesDistinguishProhibitedAndAllowed() {
        val va = UsRoadKnowledge.overnightRuleForState("VA")
        assertEquals(OvernightStatus.PROHIBITED, va.status)

        val ia = UsRoadKnowledge.overnightRuleForState("IA")
        assertEquals(OvernightStatus.ALLOWED, ia.status)

        val fl = UsRoadKnowledge.overnightRuleForState("FL")
        assertEquals(OvernightStatus.TIME_LIMITED, fl.status)
        assertEquals(3, fl.maxHours)
    }

    @Test
    fun scannerLawStatesFlagRestrictedStatesOnly() {
        assertNotNull(UsRoadKnowledge.scannerLawWarningForState("NY"))
        assertNotNull(UsRoadKnowledge.scannerLawWarningForState("IN"))
        assertNotNull(UsRoadKnowledge.scannerLawWarningForState("MN"))
        assertNull(UsRoadKnowledge.scannerLawWarningForState("IA"))
    }

    @Test
    fun chicagoWinterRuleIsPreSeededForMidnightTo4Am() {
        val chicago = UsRoadKnowledge.defaultCityTimingRules().firstOrNull { it.id == "chicago" }
        assertNotNull(chicago)
        assertEquals(0, chicago!!.preferredStartHour)
        assertEquals(4, chicago.preferredEndHour)
        assertTrue(chicago.winterOnly)
    }

    @Test
    fun mountainPassAndFuelGapMatchingWorks() {
        val wyHazards = UsRoadKnowledge.findNearbyHazards(41.6820, -106.2150)
        assertTrue(wyHazards.any { it.highway == "I-80" && it.stateCode == "WY" })

        val utGaps = UsRoadKnowledge.findNearbyFuelGaps(38.8930, -110.9000)
        assertTrue(utGaps.any { it.gapMiles == 106 })
    }
}
