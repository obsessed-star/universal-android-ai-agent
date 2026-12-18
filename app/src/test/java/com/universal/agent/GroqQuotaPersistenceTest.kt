package com.universal.agent

import com.universal.agent.grok.GroqRateBudget
import okhttp3.Headers
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroqQuotaPersistenceTest {
    @Test fun restartRetainsCooldownAndTokenDeficitInsteadOfRetryingImmediately() {
        val id="restart-quota-test";val now=1000000L
        try {
            GroqRateBudget.record(id,Headers.Builder().add("retry-after","473")
                .add("x-ratelimit-limit-tokens","8000").add("x-ratelimit-remaining-tokens","0")
                .add("x-ratelimit-reset-tokens","60s").build(),429,now)
            val saved=GroqRateBudget.snapshot(now)
            GroqRateBudget.clear(id)
            assertEquals(0L,GroqRateBudget.waitMillis(id,4000,now))
            GroqRateBudget.restore(saved,now+1000)
            assertEquals(472000L,GroqRateBudget.waitMillis(id,4000,now+1000))
            assertEquals(0L,GroqRateBudget.waitMillis(id,4000,now+474000))
        } finally {GroqRateBudget.clear(id)}
    }
    @Test fun restoringAnOlderSnapshotCannotOverwriteNewerServerState() {
        val id="newer-quota-test";val now=1000000L
        try {
            GroqRateBudget.record(id,Headers.Builder().add("retry-after","10").build(),429,now)
            val saved=GroqRateBudget.snapshot(now)
            GroqRateBudget.record(id,Headers.Builder().add("retry-after","60").build(),429,now+1000)
            GroqRateBudget.restore(saved,now+2000)
            assertEquals(59000L,GroqRateBudget.waitMillis(id,100,now+2000))
        } finally {GroqRateBudget.clear(id)}
    }
    @Test fun corruptExpiredAndUnboundedStateIsIgnored() {
        val id="invalid-quota-test";val now=1000000L
        val rows=JSONArray().put(JSONArray(listOf(id,now,now+86_400_001,0,8000,now+60000,0)))
        GroqRateBudget.restore("not json",now)
        GroqRateBudget.restore(JSONObject().put("version",1).put("budgets",rows).toString(),now)
        assertEquals(0L,GroqRateBudget.waitMillis(id,100,now))
        rows.getJSONArray(0).put(2,now-1).put(5,now-1)
        GroqRateBudget.restore(JSONObject().put("version",1).put("budgets",rows).toString(),now)
        assertEquals(0L,GroqRateBudget.waitMillis(id,100,now))
    }
}
