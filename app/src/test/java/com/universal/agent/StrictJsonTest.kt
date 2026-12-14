package com.universal.agent

import com.universal.agent.routine.StrictJson
import org.junit.Assert.assertThrows
import org.junit.Test

class StrictJsonTest {
    private fun rejects(vararg cases: String) {
        for (input in cases) {
            assertThrows("Should reject " + input.take(80), IllegalArgumentException::class.java) {
                StrictJson.check(input)
            }
        }
    }

    @Test fun acceptsNestedObjectsNumbersUnicodeAndEscapes() {
        StrictJson.check("""{"steps":[{"id":"Ödül 🎁"},{"id":"\uD83C\uDF81"}],"quoted":"\"\\\/\b\f\n\r\t\u0000"}""")
        StrictJson.check(" \n\t[ null, true, false, -0, 1.25e+3, 2E-4, 0.00, {}, [] ]\r\n")
        StrictJson.check("""{"items":[{"a":0},{"a":1}],"A":1,"a":2}""")
    }

    @Test fun duplicateKeysAreComparedAfterDecodingAndOnlyWithinOneObject() {
        rejects(
            """{"action":1,"action":2}""",
            """{"steps":[{"action":"tap","\u0061ctio\u006E":"back"}]}""",
            """{"a/b":0,"a\/b":1}""",
            """{"🎁":0,"\uD83C\uDF81":1}""",
            """{"a":{"":true,"":false}}"""
        )
    }

    @Test fun rejectsLenientTokensAndTrailingContent() {
        rejects("", " ", "/* c */{}", "{#comment\n}", "// x\n[]", "{a:1}", "{'x':0}",
            """{"x"=>0}""", """{"x":0,}""", """{"x":0;"y":1}""", "[,1]", "[1,,2]", "[1,]", "[1 2]", "[}",
            """{"x":""", "false true", "[]{}", "TRUE", "nul", "null\u0000", "\uFEFF{}", "\u00a0[]")
    }

    @Test fun rejectsNonJsonNumbers() {
        rejects("00", "-01", "+1", "0x10", "-", "1.", ".1", "1e", "1e-", "1e+e1", "NaN",
            "Infinity", "-Infinity", "１", "[0_1]")
    }

    @Test fun rejectsBrokenEscapesControlsAndUnpairedSurrogates() {
        rejects("\"", "\"unfinished", "\"\\", "\"x\ny\"", "\"x\u001fy\"", "\"\\x00\"",
            "\"\\'\"", "\"\\u0x20\"", "\"\\u１２３４\"", "\"\\u123\"", "\"\\uD800\"", "\"\\uDE00\"",
            "\"\\uD800a\"", "\"\uD800\"", "\"\uD800\\uDE00\"", "\"\\uD800\uDE00\"")
    }

    @Test fun limitsDepthAndBytesBeforePlatformParsing() {
        StrictJson.check("[".repeat(32) + "]".repeat(32))
        StrictJson.check("\"" + "ü".repeat(32767) + "\"")
        rejects("[".repeat(33) + "]".repeat(33), "{\"x\":".repeat(10000),
            "[".repeat(64000), " ".repeat(65535) + "[]", "\"" + "ü".repeat(32768) + "\"")
    }
}
