package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.QuickTask
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalRoutingRegressionTest {
    @Test fun allStudyCommandsStayLocalEvenWithCloudAndPlannerAvailable() {
        for (task in QuickTask.entries) {
            val route = TaskRouter.resolve(task.command,null,null,false,true,true,true,true)
            assertEquals(task.name,1,route.steps?.size)
            assertFalse(task.name,route.askPlanner || route.usesCloud)
        }
        val proposal = TaskRouter.resolve("Telefonumun görünümünü kolaylaştır",null,null,false,true,false,true,true)
        assertTrue(proposal.askPlanner && !proposal.usesCloud)
        val scoped = TaskRouter.resolve("Açık sayfayı özetle",ChromeTask.PACKAGE,null,false,true,true,true,true)
        assertTrue(!scoped.askPlanner && scoped.usesCloud)
    }

    @Test fun scrollIsConfinedToAnUnambiguousDisplayList() {
        val pkg = "com.android.settings"
        val header = JSONObject().put("viewId","$pkg:id/action_bar_title").put("text","Ekran")
        val list = JSONObject().put("id","0.3").put("enabled",true).put("scrollable",true)
        val nodes = JSONArray().put(header).put(list)
        val screen = JSONObject().put("package",pkg).put("nodes",nodes)
        assertEquals("0.3",DisplayRows.scrollId(screen,pkg))
        assertNull(DisplayRows.scrollId(screen,"other"))
        header.put("text","Hesaplar")
        assertNull(DisplayRows.scrollId(screen,pkg))
        header.put("text","Ekran")
        list.put("editable",true)
        assertNull(DisplayRows.scrollId(screen,pkg))
        list.remove("editable")
        nodes.put(JSONObject(list.toString()).put("id","0.4"))
        assertNull(DisplayRows.scrollId(screen,pkg))
    }
}
