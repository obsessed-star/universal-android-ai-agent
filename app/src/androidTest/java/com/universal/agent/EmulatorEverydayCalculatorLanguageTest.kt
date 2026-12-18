package com.universal.agent

import com.universal.agent.core.LocalTextTools
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class EmulatorEverydayCalculatorLanguageTest {

    @Test fun dateAfterLeapDay() {
        val goal = "What date is 2 days after 2028-02-28?"
        assertEquals(TaskRouting.Route.LOCAL_TEXT, TaskRouting.choose(goal,false,false,false,false))
        assertEquals("Wednesday, 1 March 2028", LocalTextTools.transform(goal))
        assertNull(LocalTextTools.transform("What date is 2 days after 2027-02-29?"))
    }

    @Test fun overnightShiftWithBreak() {
        val goal = "How long is my shift from 22:00 to 06:00 with a 30-minute break?"
        assertEquals(TaskRouting.Route.LOCAL_TEXT, TaskRouting.choose(goal,false,false,false,false))
        val result = LocalTextTools.transform(goal).orEmpty()
        assertTrue(result, result.startsWith("Net time: 7 hr 30 min"))
        assertTrue(result, result.contains("Ends the next day"))
        assertNull(LocalTextTools.transform("How long is my shift from 09:00 to 10:00 with a 90-minute break?"))
    }

    @Test fun recipeFromFourToSix() {
        val goal = "Scale this recipe from 4 to 6 servings: 200 g flour; half cup milk; 2 eggs"
        assertEquals(TaskRouting.Route.LOCAL_TEXT, TaskRouting.choose(goal,false,false,false,false))
        assertEquals("Serves 6:\n300 g flour\n0.75 cup milk\n3 eggs", LocalTextTools.transform(goal))
        assertNull(LocalTextTools.transform("Scale this recipe from 0 to 6 servings: 200 g flour"))
    }
}
