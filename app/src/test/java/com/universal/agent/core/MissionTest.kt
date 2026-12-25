package com.universal.agent.core

import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MissionTest {
    @Test fun multiWordTargetsRequireTheWholeName() {
        assertEquals("blue lake",WorkflowVerifier.extractRequestedInstallApp("Download Blue Lake APK from the official site"))
        assertEquals("tiny ink",WorkflowVerifier.extractRequestedInstallApp("Install \"tiny ink\""))
        assertTrue(DownloadStatusProbe.hasVisibleCandidate("Blue Lake","org.example.bluelake_7.apk\n1 MB"))
        assertFalse(DownloadStatusProbe.hasVisibleCandidate("Blue Lake","org.example.blue_7.apk"))
        assertFalse(DownloadStatusProbe.hasVisibleCandidate("Blue Lake","https://example.org/bluelake.apk"))
        assertFalse(DownloadStatusProbe.hasVisibleCandidate("Blue Lake","org.example.bluelake_7.apk.part"))
    }

    @Test fun intermediateReviewDoesNotDemandProofOfLaterSteps() {
        val partial = RemotePlan.reviewScope(false)
        val final = RemotePlan.reviewScope(true)
        assertFalse(partial.contains("Require proof for every criterion"))
        assertTrue(partial.contains("Only judge stepGoal"))
        assertTrue(final.contains("Require proof for every criterion"))
        assertFalse(final.contains("Only judge stepGoal"))
    }

    @Test fun onlyExplicitResearchRequestWithConcreteRejectionTriggersLookup() {
        fun parse(json: String) = checkNotNull(RemotePlan.parsePlanReview(json)).needsResearch
        assertTrue(parse("""{"approved":false,"critique":"Unknown source","needsResearch":true}"""))
        assertFalse(parse("""{"approved":true,"critique":"Unknown source","needsResearch":true}"""))
        assertFalse(parse("""{"approved":false,"needsResearch":true}"""))
        assertFalse(parse("""{"approved":false,"critique":"Unknown source","needsResearch":"true"}"""))
        assertFalse(parse("""{"approved":false,"critique":"Incomplete"}"""))
    }

    private val goal = "Add workshop tomorrow at 15:00"
    private val request = ReviewRequest(goal, "Inspect saved item", "Workshop\n15:00", emptyList(),
        "saved", listOf("Tomorrow → Calendar"), true, listOf("workshop", "tomorrow at 15:00"), listOf("Calendar"))
    private val valid = """{"verified":true,"reason":"ok","evidence":"Workshop","proofs":[{"id":0,"quote":"Workshop"},{"id":1,"quote":"15:00"}]}"""

    @Test fun panelLayoutIsDataOnlyAndRoundTrips() {
        val data = """{"background":"#142738","rows":[{"text":"Hello","color":"#F3F3F3","size":14},{"format":"EEE HH:mm","color":"#FFEEDD","size":20}]}"""
        val design = checkNotNull(PanelDesign.parse(JSONObject(data)))
        assertEquals(design,PanelDesign.parse(JSONObject(design.encode())))
        for (bad in listOf(data.replace("EEE HH:mm","javascript:"),data.replace("#142738","red"),
            data.replace("20","1000"),data.replace("Hello",""))) {
            assertNull(PanelDesign.parse(JSONObject(bad)))
        }
    }

    @Test fun previewCanOnlyReferToAnHtmlBasename() {
        val planner = RemotePlan()
        val plan = """{"steps":[{"type":"ai","app":"Browser","inputFile":"page.html","goal":"inspect"}]}"""
        assertEquals("page.html",(planner.parseCandidate("inspect",plan)!!.single() as LightStep.Ai).inputFile)
        for (unsafe in listOf("../page.html","https://example.org/page.html","x.txt")) {
            assertNull(planner.parseCandidate("inspect",plan.replace("page.html",unsafe)))
        }
        assertNull(planner.parseCandidate("inspect",plan + " {}"))
    }

    @Test fun draftPreservesDayBoundaryAndRejectsAmbiguousOrInvalidTimes() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        fun draft(start: String, minutes: Int = 45) = CalendarDraftCommand.fromFields("Meeting",start,minutes,zone)
        val d = checkNotNull(draft("2026-02-04T23:30"))
        assertEquals("2026-02-05T00:15",d.end.toLocalDateTime().toString())
        assertNull(draft("2026-10-25T02:30"))
        assertNull(draft("2026-03-29T02:30"))
        assertNull(draft("2026-03-22T00:30",0))
        assertNull(draft("bad"))
    }

    @Test fun uncertaintyAfterAttemptIsReadOnlyEvenWhenTheProposedWordingChanges() {
        val task = Mission(goal,listOf(goal),Effort.MEDIUM,emptyList(),"device")
        task.attempted("action","screen")
        task.failed(listOf(LightStep.Ai("change item")),"cannot confirm",Obstacle.UNCERTAIN)
        assertTrue(task.needsReadOnlyCheck)
        task.completePhase()
        assertFalse(task.needsReadOnlyCheck)
    }

    @Test fun sourcedFactsRetainEachOrigin() {
        val result = LocalWebLookup.WebResult("test","one\ntwo","search",listOf("first","second"))
        assertEquals("Source: first\none\nSource: second\ntwo",result.withSources())
    }

    @Test fun sizeMeasurementsRetainPrecisionAtLargeMagnitudes() {
        assertEquals("1073.74 GB (1073741824000 bytes)",DeviceStorage.quantity(1073741824000L))
        assertEquals("0.00 GB (2 bytes)",DeviceStorage.quantity(2))
    }

    @Test fun criticReceivesExecutableToolArguments() {
        val actions = listOf(LightStep.Ai("inspect", "Browser", inputFile = "test.html"),
            LightStep.Document("note.md","outline"), LightStep.Web("read a source"),
            LightStep.Phone(PhoneTask.Action.APP_INVENTORY))
        val data = actions.map { RemotePlan.encodeStep(it) }
        assertEquals(listOf("ai","document","web","local"),data.map { it.getString("type") })
        assertEquals("test.html",data[0].getString("inputFile"))
        assertEquals("note.md",data[1].getString("filename"))
        assertEquals("APP_INVENTORY",data[3].getString("intent"))
    }

    @Test fun evidenceReaderSkipsNonPublicLinksAndExtractsRelevantBodyText() {
        assertTrue(LocalWebLookup.publicPage("https://example.org/item"))
        for (bad in listOf("http://example.org","https://localhost","https://127.0.0.1","https://internal.local",
            "https://user@example.org","https://example.org:8000","https://example.org/?private")) {
            assertFalse(LocalWebLookup.publicPage(bad))
        }
        val article = "<script>irrelevant</script>" + "menu ".repeat(400) + "Temperatures 17.4 degrees"
        val passage = LocalWebLookup.excerpt(article,"temperatures")
        assertTrue(passage.contains("17.4"))
        assertFalse(passage.contains("irrelevant"))
    }

    @Test fun changesRequireDistinctVisibleValuesInTheSameWindow() {
        fun screen(value: String, window: Int = 1, editable: Boolean = false) = JSONObject()
            .put("package","test.app").put("windowId",window)
            .put("nodes",org.json.JSONArray().put(JSONObject().put("text",value).put("editable",editable)))
        val start = screen("42")
        val changed = IndependentVerifier.changedLabels(start,screen("40"))
        assertTrue(changed.contains("42") && changed.contains("40"))
        assertEquals("",IndependentVerifier.changedLabels(start,start))
        assertEquals("",IndependentVerifier.changedLabels(start,screen("41",2)))
        assertEquals("",IndependentVerifier.changedLabels(start,screen("41",editable=true)))
    }

    @Test fun goalsNeverAdoptModelGeneratedTapsOrOtherSideEffects() {
        val m = Mission.parse(goal, """{"criteria":["tap 1","create an account"],"effort":"SIMPLE"}""", "now")
        assertEquals(listOf(goal), m.criteria)
        assertEquals(listOf(goal), Mission.parse(goal, "broken", "now").criteria)
        assertEquals(listOf("workshop", "tomorrow at 15:00"),
            Mission.parse(goal, """{"criteria":["workshop","tomorrow at 15:00"]}""", "now").criteria)
    }

    @Test fun missingOrFabricatedEvidenceBlocksFinalButNotIntermediateReview() {
        val bad = valid.replace("15:00", "Tomorrow")
        assertFalse(RemotePlan.parseReviewDecision(bad, request.observation, request)!!.verified)
        assertTrue(RemotePlan.parseReviewDecision(bad, request.observation, request.copy(finalStep = false))!!.verified)
        assertTrue(RemotePlan.parseReviewDecision(valid, request.observation, request)!!.verified)
        assertFalse(RemotePlan.parseReviewDecision(valid.replace("\"id\":1","\"id\":0"),request.observation,request)!!.verified)
    }

    @Test fun priorReceiptCanCoverEarlierOutcomeButStepDescriptionCannot() {
        val reply = valid.replace("15:00","Calendar")
        assertTrue(RemotePlan.parseReviewDecision(reply,request.observation,request)!!.verified)
        assertFalse(RemotePlan.parseReviewDecision(reply,request.observation,request.copy(priorEvidence = emptyList()))!!.verified)
    }

    @Test fun failedPlanCannotBeReplayedAndReplanningKeepsVerifiedFacts() {
        val m = Mission(goal, request.criteria, Effort.MEDIUM, listOf("A", "B"), "now")
        m.accept(ReviewDecision(true,"done","Workshop",mapOf(0 to "Workshop")),false)
        val p = listOf(LightStep.Ai("save"), LightStep.Ai("open"))
        assertEquals(Obstacle.LOOP, m.failed(p, "Loop guard", Obstacle.LOOP))
        assertFalse(m.admissible(p))
        assertFalse(m.admissible(p.take(1)))
        assertTrue(m.admissible(listOf(LightStep.Ai("inspect"))))
        assertTrue(m.state().contains("Workshop"))
        assertTrue(m.state().contains("tomorrow at 15:00"))
        assertFalse(m.finalProof)
        m.accept(RemotePlan.parseReviewDecision(valid,request.observation,request)!!,true)
        assertTrue(m.finalProof)
    }

    @Test fun capGrowsOnProgressButNeverExceedsHardLimit() {
        val m = Mission(goal,listOf(goal),Effort.SIMPLE, emptyList(),"now")
        assertEquals(15,m.cap)
        m.receipts.add("opened")
        assertTrue(m.cap > 15)
        m.sizePlan(12)
        assertEquals(150,m.cap)
        val run = TaskRun(UUID.randomUUID(),null,"test",0,0)
        run.mission = m
        run.requests = 150
        assertThrows(TaskFailure::class.java) { run.requests++ }
        assertEquals(150,run.requests)
    }

    @Test fun actionFeedbackCarriesFailureCountsButNoTypedValues() {
        val feedback = ActionFeedback.project(JSONObject().put("ok",false)
            .put("error","Check test@example.org").put("text","secret typed text")
            .put("completed",1).put("requested",3).put("sequenceStopped","UI changed"))
        assertEquals(1,feedback.getInt("completed"))
        assertEquals(3,feedback.getInt("requested"))
        assertEquals("UI changed",feedback.getString("sequenceStopped"))
        assertFalse(feedback.toString().contains("test@example.org"))
        assertFalse(feedback.has("text"))
    }

    @Test fun localFieldReadbackNeverClaimsAnInvisibleValue() {
        assertEquals("matched", ActionFeedback.fieldStatus(true,"A","A"))
        assertEquals("empty", ActionFeedback.fieldStatus(true,"A",""))
        assertEquals("mismatch", ActionFeedback.fieldStatus(true,"A","B"))
        assertEquals("not_observable", ActionFeedback.fieldStatus(false,"A","A"))
        assertEquals("not_observable", ActionFeedback.fieldStatus(true,"A",null))
    }

    @Test fun diagnosisUsesStructuredSignalsAcrossLanguages() {
        val parsed = Diagnosis.parse("""{"kind":"UNCERTAIN","nextObservation":"Inspect saved results"}""",Obstacle.VISION)
        assertEquals(Obstacle.UNCERTAIN,parsed.kind)
        assertEquals("Inspect saved results",parsed.check)
        assertEquals(Obstacle.TEXT,Diagnosis.parse("malformed",Obstacle.TEXT).kind)
        assertEquals(Obstacle.LOOP,Diagnosis.parse("""{"kind":"invented"}""",Obstacle.LOOP).kind)
    }

    @Test fun taskEffortTracksProgressAndComplexityIndependentlyOfLanguage() {
        val m = Mission.parse("Do it", """{"estimatedChanges":7,"effort":"SIMPLE"}""","now")
        assertEquals(Effort.HARD,m.effort)
        val run = Mission.parse("Do it", """{"effort":"SIMPLE"}""","now")
        repeat(20) { run.progress("same", true) }
        assertEquals(Effort.SIMPLE,run.effort)
        repeat(3) { run.progress(it.toString(), true) }
        assertEquals(Effort.MEDIUM,run.effort)
    }

    @Test fun sourcesComeFromLinksAndNotModelGeneratedAttributions() {
        assertEquals(listOf("https://example.org/app"),LocalWebLookup.resultLinks(
            """<a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fapp%3Fa%3Dsecret&amp;rut=x">App</a>"""))
        val json = """{"candidates":[{"content":{"parts":[{"text":"Notes"}]},"groundingMetadata":{"groundingChunks":[{"web":{"uri":"https://example.org"}}]}}]}"""
        assertTrue(RemotePlan.parseGeminiNativeText(json)!!.contains("https://example.org"))
    }

    @Test fun interruptedWriteRequiresReinspectionAndDoesNotPoisonLaterPhases() {
        val m = Mission.parse("task", "{}", "now")
        m.attempted("operation","initial")
        m.interrupted()
        assertFalse(m.canRepeat("operation","initial"))
        assertTrue(m.canRepeat("operation","different screen"))
        assertTrue(m.canRepeat("different operation","initial"))
        assertTrue(m.writePending)
        m.completePhase()
        assertTrue(m.canRepeat("operation","initial"))
        assertFalse(m.writePending)
    }

    @Test fun criticRejectsDuplicateOrAmbiguousFields() {
        assertNull(RemotePlan.parsePlanReview("""{"approved":false,"approved":true}"""))
        assertNull(RemotePlan.parsePlanReview("""{"approved":true,"choice":"0"}"""))
    }

    @Test fun criticChoiceRequiresAnApprovedResponse() {
        assertNull(RemotePlan.parsePlanReview("""{"approved":"true"}"""))
        assertEquals(2,RemotePlan.parsePlanReview("""{"approved":true,"choice":2}""")!!.choice)
    }

    @Test fun admissibilityErrorExplainsEachRejectionReason() {
        val m = Mission.parse("local only", """{"researchMode":"PROHIBITED"}""", "now")
        assertTrue(m.admissibilityError(emptyList())!!.contains("no steps"))
        assertTrue(m.admissibilityError(listOf(LightStep.Web("q")))!!.contains("prohibited"))
        assertTrue(m.admissibilityError(listOf(LightStep.Shell("ls")))!!.contains("prohibited"))
        assertTrue(m.admissibilityError(listOf(LightStep.Workflow("wf", "run")))!!.contains("prohibited"))
        assertTrue(m.admissibilityError(listOf(LightStep.Ai("open", inputFile = "missing.html")))!!.contains("file"))
        val write = LightStep.Document("note.txt", "draft")
        m.completedWrites.add(write)
        assertTrue(m.admissibilityError(listOf(write))!!.contains("completed write"))
        val seq = listOf(LightStep.Ai("one"), LightStep.Ai("two"))
        m.failed(seq, "loop", Obstacle.LOOP)
        assertTrue(m.admissibilityError(seq)!!.contains("rejected"))
        assertTrue(m.admissibilityError(seq.take(1))!!.contains("rejected"))
        assertNull(m.admissibilityError(listOf(LightStep.Ai("inspect"))))
        val webMission = Mission.parse("find mountains", """{"researchMode":"ON_DEMAND"}""", "now")
        webMission.attemptedLookups.add(Mission.normalizeLookup("Turkey highest mountains"))
        assertTrue(webMission.admissibilityError(listOf(LightStep.Web("  turkey   HIGHEST mountains ")))!!.contains("web lookup"))
        assertNull(webMission.admissibilityError(listOf(LightStep.Web("Mount Ararat elevation"))))
    }

    @Test fun generatedDocumentPreviewPreservesFullBodyAndElidesMiddleWhenLarge() {
        val medium = "<html>" + "a".repeat(5987) + "</html>"
        assertEquals(6000, medium.length)
        assertEquals(medium, GeneratedDocument.previewBody(medium))
        val large = "<html>" + "x".repeat(14987) + "</html>"
        assertEquals(15000, large.length)
        val preview = GeneratedDocument.previewBody(large)
        assertTrue(preview.contains("omitted"))
        assertTrue(preview.startsWith("<html>"))
        assertTrue(preview.endsWith("</html>"))
    }

    @Test fun webExcerptStripsNavAndFoldsTurkishDiacriticsForTables() {
        val html = "<nav>Anasayfa Hesap olustur Bagis yapin</nav>" +
            "<p>Türkiye'deki en yüksek dağlar listesi: 1 Ağrı Dağı 5.137 m, 2 Cilo Dağı 4.135 m, 3 Süphan Dağı 4.058 m.</p>"
        val excerpt = LocalWebLookup.excerpt(html, "turkiyenin en yuksek 3 dagi")
        assertFalse(excerpt.contains("Bagis yapin"))
        assertTrue(excerpt.contains("5.137") && excerpt.contains("4.135") && excerpt.contains("4.058"))
    }

    @Test fun stripEnterMarkerHandlesRealAndEscapedNewlinesAndEnterTag() {
        val expected = "https://example.org" to true
        assertEquals(expected, com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("https://example.org\n"))
        assertEquals(expected, com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("""https://example.org\n"""))
        assertEquals(expected, com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("https://example.org [enter]"))
        assertEquals("https://example.org" to false, com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("https://example.org"))
    }
}
