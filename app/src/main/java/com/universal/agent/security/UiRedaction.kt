package com.universal.agent.security

object UiRedaction {
    fun hide(password: Boolean, editable: Boolean, pkg: String, viewId: String, text: String): Boolean {
        if(password) return true
        val numericCalculator = pkg == "com.google.android.calculator" &&
            viewId.substringAfter(":id/") in setOf("formula","result","result_final","result_preview") &&
            text.length <= 220 && text.all { it.isDigit() || it in " .,+-−×÷=*/()%^πeE∞√\n" }
        return editable && !numericCalculator
    }
}
