package com.universal.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalWebLookupTest {
    @Test
    fun stripHtml_removesScriptsStylesAndEntities() {
        val html = "<html><head><style>body{color:red}</style><script>alert(1)</script></head><body><p>Ankara &amp; <b>5.8M</b>&nbsp;people</p></body></html>"
        assertEquals("Ankara & 5.8M people", LocalWebLookup.stripHtml(html))
    }

    @Test
    fun parseDuckDuckGoSnippets_extractsTitlesAndSnippets() {
        val html = """
            <div>
              <a class="result__a" href="https://example.com">Capital of Turkey</a>
              <a class="result__snippet">Ankara is the capital of Turkey with ~5.8 million residents.</a>
            </div>
        """.trimIndent()
        val list = LocalWebLookup.parseDuckDuckGoSnippets(html)
        assertEquals(1, list.size)
        assertTrue(list[0].contains("Capital of Turkey"))
        assertTrue(list[0].contains("Ankara"))
    }

    @Test
    fun parseWikipediaResponses_extractsTitleAndSummary() {
        val searchJson = """{"query":{"search":[{"title":"Türkiye"}]}}"""
        assertEquals("Türkiye", LocalWebLookup.parseWikipediaSearchTitle(searchJson))

        val extractJson = """{"query":{"pages":{"123":{"title":"Türkiye","extract":"Başkenti Ankara'dır.\nNüfusu 85 milyon civarındadır."}}}}"""
        assertEquals("Başkenti Ankara'dır. Nüfusu 85 milyon civarındadır.", LocalWebLookup.parseWikipediaExtract(extractJson))
    }

    @Test
    fun shellSingleQuote_escapesSingleQuotesSafely() {
        assertEquals("'Ankara'\\''s population: 85M'", LocalWebLookup.shellSingleQuote("Ankara's population: 85M"))
    }

    @Test
    fun extractRequestedInstallApp_ignoresTurkishGenericNouns() {
        assertNull(WorkflowVerifier.extractRequestedInstallApp("telefona not tutma uygulamasi yukle bitane acilsin"))
        assertNull(WorkflowVerifier.extractRequestedInstallApp("bi program yukle"))
        assertEquals("termux", WorkflowVerifier.extractRequestedInstallApp("Download and install Termux"))
    }

    @Test
    fun isPlausibleHybridPlan_acceptsSingleWebStep() {
        assertTrue(
            RemotePlan.isPlausibleHybridPlan(
                "turkiyenin baskenti neresi internette bak",
                listOf(LightStep.Web("Turkey capital population"))
            )
        )
    }

    @Test
    fun buildReplanResearchQuery_includesAndroidLauncherAndStaysBounded() {
        val q = LocalPlanRunner.buildReplanResearchQuery(
            originalCommand = "ana ekrana saati gosteren bi widget ekle",
            failedPreview = "AI (Launcher): add clock widget",
            reason = "drag_control failed to drop widget",
            androidVersion = "13",
            launcherLabel = "Trebuchet",
            localeTag = "en-US"
        )
        assertTrue(q.contains("Android 13"))
        assertTrue(q.contains("Trebuchet"))
        assertTrue(q.length <= 140)
    }

    @Test
    fun looksLikeBlockerSummary_matchesEnglishAndTurkishPhrases() {
        assertTrue(LocalPlanRunner.looksLikeBlockerSummary("App not installed on device"))
        assertTrue(LocalPlanRunner.looksLikeBlockerSummary("Bu işlemi yapamadım, uygulama bulunamadı"))
        assertTrue(LocalPlanRunner.looksLikeBlockerSummary("Widget eklenemedi"))
        assertTrue(LocalPlanRunner.looksLikeBlockerSummary("Kurulum basarisiz oldu"))
        assertTrue(LocalPlanRunner.looksLikeBlockerSummary("Step finished with PARTIAL_SUCCESS"))
        assertTrue(LocalPlanRunner.looksLikeBlockerSummary("Loop guard stopped repeated cycle (tap|OK). Recent actions: tap|OK"))
        assertTrue(LocalPlanRunner.looksLikeBlockerSummary("Task ended without a verified result after 8 actions."))
    }

    @Test
    fun supportsNativeWebSearch_matchesFiveProviders() {
        assertTrue(RemotePlan.supportsNativeWebSearch("gemini"))
        assertTrue(RemotePlan.supportsNativeWebSearch("claude"))
        assertTrue(RemotePlan.supportsNativeWebSearch("openrouter"))
        assertTrue(RemotePlan.supportsNativeWebSearch("xai"))
        assertTrue(RemotePlan.supportsNativeWebSearch("zai"))
        assertEquals(false, RemotePlan.supportsNativeWebSearch("typhoon"))
        assertEquals(false, RemotePlan.supportsNativeWebSearch("groq"))
    }

    @Test
    fun parseGeminiNativeText_extractsCandidateParts() {
        val raw = """{"candidates":[{"content":{"parts":[{"text":"Ankara is the capital."},{"text":"Population is ~85M."}]}}]}"""
        assertEquals("Ankara is the capital.\nPopulation is ~85M.", RemotePlan.parseGeminiNativeText(raw))
        assertNull(RemotePlan.parseGeminiNativeText("""{"candidates":[]}"""))
        assertNull(RemotePlan.parseGeminiNativeText("invalid"))
    }

    @Test
    fun buildNativeReplanResearchPrompt_includesFullDeviceEnvironmentAndDiagnostics() {
        val prompt = LocalPlanRunner.buildNativeReplanResearchPrompt(
            deviceSummary = "Android 13 (API 33) | Device: Samsung SM-S918B | ABI: arm64-v8a | Locale: tr-TR | Launcher: One UI Home (com.sec.android.app.launcher)\nInstalled apps: Browser, Clock, Files",
            originalCommand = "ana ekrana saati gosteren bi widget ekle",
            failedPreview = "AI (Launcher): add clock widget",
            reason = "drag_control failed",
            diagnostics = "Foreground package: com.sec.android.app.launcher\nVisible UI labels: Widgets, Analog clock"
        )
        assertTrue(prompt.contains("Search Google"))
        assertTrue(prompt.contains("Samsung SM-S918B"))
        assertTrue(prompt.contains("Android 13 (API 33)"))
        assertTrue(prompt.contains("tr-TR"))
        assertTrue(prompt.contains("One UI Home"))
        assertTrue(prompt.contains("Installed apps: Browser, Clock, Files"))
        assertTrue(prompt.contains("Visible UI labels: Widgets, Analog clock"))
    }
}
