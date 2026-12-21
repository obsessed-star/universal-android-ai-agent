package com.universal.agent.core

import java.time.ZonedDateTime
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class OrbitV5Test {
    private fun parse(s: String) = RemotePlan().parseCandidate("request", """{"steps":[$s]}""")
    private val create = """{"type":"document","filename":"a.html","goal":"build"}"""
    private val open = """{"type":"ai","app":"Browser","goal":"test","inputFile":"a.html"}"""

    @Test fun prerequisiteBeforeConsumer() {
        assertEquals(listOf("Document","Ai"),parse("$open,$create")!!.map { it.javaClass.simpleName })
        val plan = parse("""{"type":"web","query":"two","dependsOn":[1]},{"type":"web","query":"one"}""")
        assertEquals(LightStep.Web("one"),plan!!.first())
    }
    @Test fun rejectCyclesUnknownDependenciesAndRepeatedWrites() {
        for (edge in listOf("[0]","[3]","[1]","[-1]","[true]","4")) {
            assertNull(parse("""{"type":"web","query":"a","dependsOn":$edge},{"type":"web","query":"b","dependsOn":[0]}"""))
        }
        assertNull(parse("$create,$create"))
    }
    @Test fun recoveryCanReadButCannotRecreate() {
        val mission = Mission.parse("build","{}","now")
        assertFalse(mission.admissible(parse(open)!!))
        mission.files.add("a.html")
        assertTrue(mission.admissible(parse(open)!!))
        assertFalse(mission.admissible(parse(create)!!))
    }
    @Test fun countingDoesNotLimitCallsAcrossThreads() {
        val counter = ProviderCallCounter()
        val workers = Executors.newFixedThreadPool(4)
        try {
            val attempts = List(200) { workers.submit { counter.record() } }
            attempts.forEach { it.get(5,TimeUnit.SECONDS) }
            assertEquals(200,counter.used)
        } finally {
            workers.shutdownNow()
        }
    }
    @Test fun appealRequiresEvidenceAndBudget() {
        val mission = Mission.parse("go","{}","now")
        assertFalse(mission.appeal(0,false))
        assertFalse(mission.appeal(mission.cap,true))
        repeat(2) { assertTrue(mission.appeal(0,true)) }
        assertFalse(mission.appeal(0,true))
    }
    @Test fun noConflictingCalendarProof() {
        assertNull(DeviceProof.calendarConflict(0,1))
        assertNull(DeviceProof.calendarConflict(null,null))
        for (n in listOf(0,2,3)) assertNotNull(DeviceProof.calendarConflict(0,n))
        assertNotNull(DeviceProof.calendarConflict(1,1))
    }
    @Test fun observationsAreTypedAndReviewed() {
        val a = parse("""{"type":"ai","app":"A","goal":"inspect","checks":["NEXT_ALARM"],"verifyPackage":"org.sample.clock"}""")!!.single() as LightStep.Ai
        assertEquals("org.sample.clock", RemotePlan.encodeStep(a).getString("verifyPackage"))
        assertEquals(setOf(Probe.NEXT_ALARM),a.checks)
        assertNull(parse("""{"type":"ai","goal":"inspect","checks":["arbitrary"]}"""))
        assertNull(parse("""{"type":"ai","goal":"inspect","verifyPackage":"http://x"}"""))
    }
    private val time = ZonedDateTime.parse("2026-08-12T10:00:00+03:00")
    private val sample = PageProof("https://a.example.org/report","12 Ağustos 2026 value 870",time)
    private val alt = PageProof("https://example.net/report","2026-08-12 value 870",time)
    @Test fun separateSitesAndDatedBodies() {
        assertEquals(2,SourceEvidence.compare(listOf(sample,alt)).size)
        for (wrong in listOf(alt.copy(url="https://b.example.org/page"),
            alt.copy(text="11 August 2026 870"), alt.copy(text=sample.text),alt.copy(text="value 870"),
            alt.copy(url="http://localhost/"))) {
            assertTrue(runCatching { SourceEvidence.compare(listOf(sample,wrong)) }.isFailure)
        }
    }
    @Test fun provenanceDoesNotBreakStructuredOutput() {
        val cited = SourceEvidence.cite("text","f.txt",listOf(alt,alt))
        assertTrue(cited.contains(alt.url))
        assertTrue(cited.contains("10:00"))
        assertEquals("{}",SourceEvidence.cite("{}","f.json",listOf(sample)))
    }
    @Test fun dateCannotBeInsertedByModel() {
        assertFalse(alt.copy(text="old 12026-08-12").datedToday())
        assertFalse(alt.copy(text="unknown").datedToday())
        assertTrue(Mission.parse("live","""{"requiresLiveSources":true}""","now").requiresLiveSources)
        assertNull(parse("""{"type":"web","query":"x","live":"true"}"""))
    }
    @Test fun reinforcementAndDecay() {
        val now = 1_800_000_000_000L
        val known = Experience.update(emptySet(),setOf("NATIVE"),true,now)
        val stronger = Experience.update(known,setOf("NATIVE"),true,now)
        val later = now + 30 * 86_400_000L
        assertTrue(Experience.active(known,later).isEmpty())
        assertEquals(setOf("NATIVE"),Experience.active(stronger,later))
        assertTrue(Experience.active(stronger,now+90 * 86_400_000L).isEmpty())
        val fail = Experience.update(known,setOf("failed:LOOP"),false,now)
        val more = Experience.update(fail,setOf("failed:LOOP"),false,now)
        assertEquals(setOf("failed:LOOP"),Experience.active(more,now))
        assertTrue(Experience.active(setOf("untrusted"),now).isEmpty())
    }
}
