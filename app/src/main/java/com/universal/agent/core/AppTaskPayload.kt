package com.universal.agent.core

import com.universal.agent.security.CloudPrivacy
import org.json.JSONArray
import org.json.JSONObject

/** Package-bound tasks use app evidence; unrelated device outcomes stay on device. */
internal object AppTaskPayload {
    private val localState = setOf("readOnlyState","changedSinceStart","observedStateTransitions",
        "nextAlarmAt","alarmTone","ringTone","notificationTone")
    fun goal(command:String, initialState:JSONObject, appScoped:Boolean):String =
        if (appScoped) "USER GOAL: $command" else "USER GOAL: $command\nINITIAL READ-ONLY DEVICE STATE: $initialState"

    fun forProvider(value:JSONObject,appScoped:Boolean):JSONObject =
        CloudPrivacy.forProvider(if (appScoped) withoutDeviceState(value) else value)

    private fun withoutDeviceState(value:JSONObject):JSONObject=JSONObject().also { clean ->
        value.keys().forEach { key -> if (key !in localState) clean.put(key, copy(value.opt(key))) }
    }
    private fun copy(value:Any?):Any?=when(value) {
        is JSONObject -> withoutDeviceState(value)
        is JSONArray -> JSONArray().also { result -> (0 until value.length()).forEach { result.put(copy(value.opt(it))) } }
        else -> value
    }
}
