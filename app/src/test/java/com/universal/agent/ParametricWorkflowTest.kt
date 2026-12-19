package com.universal.agent

import com.universal.agent.core.ParametricWorkflow
import com.universal.agent.storage.LearnedWorkflow
import com.universal.agent.storage.LearnedWorkflowStore
import com.universal.agent.storage.RecordedAction
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ParametricWorkflowTest {
    @Test fun generalizesCalcSkillFromVerbalSplitWordingAndMatchesAnyPhrasing() {
        val actions = listOf(
            RecordedAction(
                tool = "tap_sequence",
                argsJson = """{"ids":["a","b","c","d","e","f","g"]}""",
                targetSequence = listOf(
                    "com.android.calculator2:id/clr|AC",
                    "com.android.calculator2:id/digit_4|4",
                    "com.android.calculator2:id/digit_7|7",
                    "com.android.calculator2:id/op_mul|×",
                    "com.android.calculator2:id/digit_2|2",
                    "com.android.calculator2:id/digit_3|3",
                    "com.android.calculator2:id/eq|="
                )
            )
        )
        // Even with split verbal phrasing, action-first creates @skill:calc_expr
        val template = ParametricWorkflow.generalize(
            "Type 150, press plus, type 275, and press equals",
            actions
        )
        assertNotNull(template)
        template!!
        assertEquals(ParametricWorkflow.SKILL_CALC_EXPR, template.templateGoal)
        assertEquals(ParametricWorkflow.SKILL_CALC_EXPR, template.templateGoalKey)
        assertEquals(listOf("expr_0:expr"), template.paramSpecs)
        assertEquals(
            listOf("com.android.calculator2:id/clr|AC", "{{expr_0}}", "com.android.calculator2:id/eq|="),
            template.actions.single().targetSequence
        )

        assertEquals("15*12", ParametricWorkflow.match(ParametricWorkflow.SKILL_CALC_EXPR, template.paramSpecs, "Compute 15*12")?.get("expr_0"))
        assertEquals("47 * 23", ParametricWorkflow.match(ParametricWorkflow.SKILL_CALC_EXPR, template.paramSpecs, "47 çarpı 23")?.get("expr_0"))
        assertEquals("25*16", ParametricWorkflow.match(ParametricWorkflow.SKILL_CALC_EXPR, template.paramSpecs, "multiply 25 by 16")?.get("expr_0"))
        assertEquals("20-5", ParametricWorkflow.match(ParametricWorkflow.SKILL_CALC_EXPR, template.paramSpecs, "subtract 5 from 20")?.get("expr_0"))
        assertEquals("99 - 11", ParametricWorkflow.match(ParametricWorkflow.SKILL_CALC_EXPR, template.paramSpecs, "Type 99, press minus, type 11, press equals")?.get("expr_0"))
        assertNull(ParametricWorkflow.match(ParametricWorkflow.SKILL_CALC_EXPR, template.paramSpecs, "square root of 144"))

        val wf = LearnedWorkflow(
            id = "wf1",
            name = "Calculator: ${ParametricWorkflow.SKILL_CALC_EXPR}",
            appPackage = "com.android.calculator2",
            appLabel = "Calculator",
            goalKey = template.templateGoalKey,
            screenWidth = 1080,
            screenHeight = 2400,
            actions = template.actions,
            templateGoal = template.templateGoal,
            paramSpecs = template.paramSpecs
        )
        val instantiated = ParametricWorkflow.instantiate(wf, mapOf("expr_0" to "150 + 275"))
        assertEquals(2, instantiated.actions.size)
        assertTrue(instantiated.actions.all { it.targetSequence.size <= 8 })
        assertEquals(
            listOf(
                "com.android.calculator2:id/clr|AC",
                ":id/digit_1|1", ":id/digit_5|5", ":id/digit_0|0",
                ":id/op_add|+",
                ":id/digit_2|2", ":id/digit_7|7", ":id/digit_5|5",
                "com.android.calculator2:id/eq|="
            ),
            instantiated.actions.flatMap { it.targetSequence }
        )
    }

    @Test fun generalizesAndMatchesUrlNavigateSkillAcrossPhrasings() {
        val actions = listOf(
            RecordedAction("tap", """{"id":"n1"}""", targetText = "Address bar", targetViewId = "org.lineageos.jelly:id/url_bar"),
            RecordedAction("type_text", """{"id":"n1","text":"example.com"}""", targetText = "Address bar", targetViewId = "org.lineageos.jelly:id/url_bar")
        )
        val template = ParametricWorkflow.generalize("Tap bar and load page", actions)
        assertNotNull(template)
        template!!
        assertEquals(ParametricWorkflow.SKILL_URL_NAVIGATE, template.templateGoal)
        assertEquals(listOf("url_0:url"), template.paramSpecs)
        assertEquals("{{url_0}}", JSONObject(template.actions[1].argsJson).getString("text"))

        assertEquals("wikipedia.org", ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Open wikipedia.org")?.get("url_0"))
        assertEquals("github.com", ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "github.com adresine git")?.get("url_0"))
        assertNull(ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Go to f-droid.org and download Termux APK"))

        val wf = LearnedWorkflow(
            id = "wf2",
            name = "Browser: ${ParametricWorkflow.SKILL_URL_NAVIGATE}",
            appPackage = "org.lineageos.jelly",
            appLabel = "Browser",
            goalKey = template.templateGoalKey,
            screenWidth = 1920,
            screenHeight = 1140,
            actions = template.actions,
            templateGoal = template.templateGoal,
            paramSpecs = template.paramSpecs
        )
        val bindings = ParametricWorkflow.match(wf.templateGoal, wf.paramSpecs, "Open wikipedia.org")!!
        val instantiated = ParametricWorkflow.instantiate(wf, bindings)
        assertEquals("wikipedia.org", JSONObject(instantiated.actions[1].argsJson).getString("text"))
    }

    @Test fun generalizesAndMatchesSearchQuerySkillInEnglishAndTurkish() {
        val actions = listOf(
            RecordedAction("type_text", """{"id":"n2","text":"cats"}""", targetText = "Search", targetViewId = "app:id/search_src_text")
        )
        val template = ParametricWorkflow.generalize("Look for something", actions)
        assertNotNull(template)
        template!!
        assertEquals(ParametricWorkflow.SKILL_SEARCH_QUERY, template.templateGoal)
        assertEquals(listOf("query_0:text"), template.paramSpecs)

        assertEquals("dogs", ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Find dogs")?.get("query_0"))
        assertEquals("kediler", ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "kediler ara")?.get("query_0"))
        assertEquals("weather", ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Type weather in search")?.get("query_0"))
        assertNull(ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Search for Termux and install it"))
    }

    @Test fun literalTemplateFallbackWorksForNonUrlNonSearchFields() {
        val actions = listOf(
            RecordedAction("type_text", """{"id":"n3","text":"buy milk"}""", targetText = "Note body", targetViewId = "app:id/note_body")
        )
        val template = ParametricWorkflow.generalize("Add buy milk to note", actions)
        assertNotNull(template)
        template!!
        assertEquals("add {{text_0}} to note", template.templateGoal)
        val bindings = ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Add buy coffee to note")
        assertEquals("buy coffee", bindings?.get("text_0"))
    }

    @Test fun learnedWorkflowJsonRoundTripsParametricFieldsAndDefaults() {
        val parametric = LearnedWorkflow(
            id = "p1",
            name = "Calc skill",
            appPackage = "com.android.calculator2",
            appLabel = "Calculator",
            goalKey = ParametricWorkflow.SKILL_CALC_EXPR,
            screenWidth = 1080,
            screenHeight = 2400,
            actions = listOf(RecordedAction("tap_sequence", "{}", targetSequence = listOf("{{expr_0}}"))),
            templateGoal = ParametricWorkflow.SKILL_CALC_EXPR,
            paramSpecs = listOf("expr_0:expr")
        )
        val restored = LearnedWorkflow.fromJson(parametric.toJson().toString())
        assertEquals(ParametricWorkflow.SKILL_CALC_EXPR, restored.templateGoal)
        assertEquals(listOf("expr_0:expr"), restored.paramSpecs)

        val legacyJson = """{"id":"l1","name":"Legacy","appPackage":"pkg","appLabel":"App","goalKey":"open app","screenWidth":0,"screenHeight":0,"actions":[]}"""
        val legacy = LearnedWorkflow.fromJson(legacyJson)
        assertEquals("", legacy.templateGoal)
        assertTrue(legacy.paramSpecs.isEmpty())
    }

    @Test fun rejectsOverlyGenericAndNonMatchingTemplates() {
        val bareType = listOf(RecordedAction("type_text", """{"text":"hello"}"""))
        assertNull(ParametricWorkflow.generalize("hello", bareType))

        val noParam = listOf(RecordedAction("tap", """{"id":"n1"}""", targetText = "Settings"))
        assertNull(ParametricWorkflow.generalize("Open Settings", noParam))

        assertNull(ParametricWorkflow.match(ParametricWorkflow.SKILL_CALC_EXPR, listOf("expr_0:expr"), "open settings"))
        assertNull(ParametricWorkflow.match(ParametricWorkflow.SKILL_CALC_EXPR, listOf("expr_0:expr"), "calculate cats"))
        assertNull(
            ParametricWorkflow.match(
                "go to {{text_0}}",
                listOf("text_0:text"),
                "go to " + "a".repeat(125)
            )
        )
    }

    @Test fun detectsConflictingNumbersOnNonParametricWorkflows() {
        val calcConcrete = LearnedWorkflow(
            id = "c1",
            name = "Calculator: Type 25, press multiply, type 16, press equals",
            appPackage = "com.android.calculator2",
            appLabel = "Calculator",
            goalKey = "type 25 press multiply type 16 press equals",
            screenWidth = 1080,
            screenHeight = 2400,
            actions = emptyList()
        )
        assertTrue(LearnedWorkflowStore.hasConflictingNumbers("Compute 15*12", calcConcrete))
        assertFalse(LearnedWorkflowStore.hasConflictingNumbers("Compute 25*16", calcConcrete))

        val calcParametric = calcConcrete.copy(
            templateGoal = ParametricWorkflow.SKILL_CALC_EXPR,
            paramSpecs = listOf("expr_0:expr")
        )
        assertFalse(LearnedWorkflowStore.hasConflictingNumbers("Compute 15*12", calcParametric))

        val openCalc = LearnedWorkflow(
            id = "o1",
            name = "Open Calculator",
            appPackage = "com.android.calculator2",
            appLabel = "Calculator",
            goalKey = "open app",
            screenWidth = 0,
            screenHeight = 0,
            actions = emptyList()
        )
        assertFalse(LearnedWorkflowStore.hasConflictingNumbers("Open Calculator", openCalc))
    }

    @Test fun detectsBlockerSummariesForAdaptiveReplanning() {
        assertTrue(com.universal.agent.core.LocalPlanRunner.looksLikeBlockerSummary("Play Store is not installed on this device."))
        assertTrue(com.universal.agent.core.LocalPlanRunner.looksLikeBlockerSummary("No calendars found on device."))
        assertTrue(com.universal.agent.core.LocalPlanRunner.looksLikeBlockerSummary("Could not find an app store."))
        assertTrue(com.universal.agent.core.LocalPlanRunner.looksLikeBlockerSummary("Unable to open Chrome."))
        assertFalse(com.universal.agent.core.LocalPlanRunner.looksLikeBlockerSummary("Alarm created for 7:30 AM and turned on."))
        assertFalse(com.universal.agent.core.LocalPlanRunner.looksLikeBlockerSummary("Opened Wikipedia and read the featured article."))
    }
}
