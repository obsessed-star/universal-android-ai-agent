package com.universal.agent

import com.universal.agent.core.ParametricWorkflow
import com.universal.agent.storage.LearnedWorkflow
import com.universal.agent.storage.RecordedAction
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ParametricWorkflowTest {
    @Test fun generalizesMatchesAndInstantiatesCalculatorTapSequenceWithChunking() {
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
        val template = ParametricWorkflow.generalize("Calculate 47*23", actions)
        assertNotNull(template)
        template!!
        assertEquals("calculate {{expr_0}}", template.templateGoal)
        assertEquals(listOf("expr_0:expr"), template.paramSpecs)
        assertEquals(
            listOf("com.android.calculator2:id/clr|AC", "{{expr_0}}", "com.android.calculator2:id/eq|="),
            template.actions.single().targetSequence
        )

        val bindings = ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Calculate 150 + 275")
        assertNotNull(bindings)
        assertEquals("150 + 275", bindings!!["expr_0"])

        val wf = LearnedWorkflow(
            id = "wf1",
            name = "Calculator: calculate {{expr_0}}",
            appPackage = "com.android.calculator2",
            appLabel = "Calculator",
            goalKey = template.templateGoalKey,
            screenWidth = 1080,
            screenHeight = 2400,
            actions = template.actions,
            templateGoal = template.templateGoal,
            paramSpecs = template.paramSpecs
        )
        val instantiated = ParametricWorkflow.instantiate(wf, bindings)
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
        val longInst = ParametricWorkflow.instantiate(wf, mapOf("expr_0" to "12345 + 6789"))
        assertTrue(longInst.actions.size >= 2)
        assertTrue(longInst.actions.all { it.targetSequence.size <= 8 })
        val flattened = longInst.actions.flatMap { it.targetSequence }
        assertEquals("com.android.calculator2:id/clr|AC", flattened.first())
        assertEquals("com.android.calculator2:id/eq|=", flattened.last())
        assertTrue(flattened.contains(":id/op_add|+"))
    }

    @Test fun generalizesMatchesAndInstantiatesTypeTextAndUrl() {
        val actions = listOf(
            RecordedAction("tap", """{"id":"n1"}""", targetText = "Address bar", targetViewId = "org.lineageos.jelly:id/url_bar"),
            RecordedAction("type_text", """{"id":"n1","text":"example.com"}""", targetText = "Address bar", targetViewId = "org.lineageos.jelly:id/url_bar")
        )
        val template = ParametricWorkflow.generalize("Go to example.com in Browser", actions)
        assertNotNull(template)
        template!!
        assertEquals("go to {{text_0}} in browser", template.templateGoal)
        assertEquals(listOf("text_0:text"), template.paramSpecs)
        assertEquals("{{text_0}}", JSONObject(template.actions[1].argsJson).getString("text"))

        val bindings = ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Go to wikipedia.org in Browser")
        assertNotNull(bindings)
        assertEquals("wikipedia.org", bindings!!["text_0"])

        val wf = LearnedWorkflow(
            id = "wf2",
            name = "Browser: go to {{text_0}}",
            appPackage = "org.lineageos.jelly",
            appLabel = "Browser",
            goalKey = template.templateGoalKey,
            screenWidth = 1920,
            screenHeight = 1140,
            actions = template.actions,
            templateGoal = template.templateGoal,
            paramSpecs = template.paramSpecs
        )
        val instantiated = ParametricWorkflow.instantiate(wf, bindings)
        assertEquals("wikipedia.org", JSONObject(instantiated.actions[1].argsJson).getString("text"))
        assertEquals("tap", instantiated.actions[0].tool)
    }

    @Test fun supportsOptionalStopwordsWhenMatchingTextTemplates() {
        val actions = listOf(
            RecordedAction("type_text", """{"id":"n2","text":"cats"}""", targetText = "Search", targetViewId = "app:id/search")
        )
        val template = ParametricWorkflow.generalize("Search cats", actions)!!
        val bindings = ParametricWorkflow.match(template.templateGoal, template.paramSpecs, "Search for dogs")
        assertNotNull(bindings)
        assertEquals("dogs", bindings!!["text_0"])
    }

    @Test fun learnedWorkflowJsonRoundTripsParametricFieldsAndDefaults() {
        val parametric = LearnedWorkflow(
            id = "p1",
            name = "Calc template",
            appPackage = "com.android.calculator2",
            appLabel = "Calculator",
            goalKey = "calculate {{expr_0}}",
            screenWidth = 1080,
            screenHeight = 2400,
            actions = listOf(RecordedAction("tap_sequence", "{}", targetSequence = listOf("{{expr_0}}"))),
            templateGoal = "calculate {{expr_0}}",
            paramSpecs = listOf("expr_0:expr")
        )
        val restored = LearnedWorkflow.fromJson(parametric.toJson().toString())
        assertEquals("calculate {{expr_0}}", restored.templateGoal)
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

        assertNull(ParametricWorkflow.match("calculate {{expr_0}}", listOf("expr_0:expr"), "open settings"))
        assertNull(ParametricWorkflow.match("calculate {{expr_0}}", listOf("expr_0:expr"), "calculate cats"))
        assertNull(
            ParametricWorkflow.match(
                "go to {{text_0}}",
                listOf("text_0:text"),
                "go to " + "a".repeat(125)
            )
        )
    }
}
