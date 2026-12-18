package com.universal.agent
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class CalculatorCommandTest {
    @Test fun supportedPhrasingsHaveExactResults() {
        val probes=listOf(
            "Hesap makinesinde 153,5 + 28,4 hesapla." to "181.9",
            "Hesap makinasında 1300 eksi 475 göster." to "825",
            "Hesap makinesinde 8,5 çarpı 4 kaç eder?" to "34",
            "120 sayısını 8 sayısına böl, hesap makinesinde sonucu göster." to "15",
            "250 liranın yüzde 20 indirimli fiyatını hesap makinesinde göster." to "200",
            "Hesap makinesinde 1275 ÷ 5 göster." to "255",
            "Hesap makinesinde 47 + 36 hesapla." to "83",
            "Hesap makinesinde 39 eksi 51 hesapla." to "-12"
        )
        for ((p,x) in probes) {
            val task=(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.Calculation
            assertEquals(p,x,task?.result?.toPlainString())
        }
    }
    @Test fun neverPlansDivisionByZeroOrAdditionalActions() {
        for(p in listOf("Hesap makinesinde 12 ÷ 0 göster.", "Hesap makinesinde 9 + 8 hesapla ve gönder",
            "Hesap makinesinde 9 + 8 hesaplama", "Hesap makinesinde 9 + 8; Telefon hakkında menüsünü aç.",
            "250 liranın yüzde 120 indirimli fiyatını hesap makinesinde göster.", "Hesap makinesinde 888888 × 888888")) {
            assertNull(p,LightPlan.parse(p))
        }
    }
    @Test fun localeAndNegativeResultsAreVerified() {
        assertTrue(CalculatorTaskRunner.resultMatches("1.005,25","1005.25".toBigDecimal(),','))
        assertTrue(CalculatorTaskRunner.resultMatches("−12","-12".toBigDecimal(),','))
        assertFalse(CalculatorTaskRunner.resultMatches("1.005,20","1005.25".toBigDecimal(),','))
        assertFalse(CalculatorTaskRunner.resultMatches("Infinity","0".toBigDecimal(),','))
    }
}
