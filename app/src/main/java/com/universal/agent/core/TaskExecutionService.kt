package com.universal.agent.core

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Visible only while a user-started task is active; never silently restarts actions. */
class TaskExecutionService : Service() {
    companion object {
        @Volatile private var current: TaskExecutionService? = null
        fun stopWhenIdle() {
            val service=current ?: return
            // A pending foreground start must first satisfy Android's startForeground contract.
            if(!AgentState.running.value && service.foregroundStarted) service.stopSelfResult(service.lastStart)
        }
    }
    private var foregroundStarted=false
    private var lastStart=0
    override fun onCreate() { super.onCreate();current=this }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart=startId
        val notification=AgentController.taskNotification(this)
        if(Build.VERSION.SDK_INT>=34) startForeground(42,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(42,notification)
        foregroundStarted=true
        if(!AgentState.running.value) stopSelfResult(startId)
        return START_NOT_STICKY
    }
    override fun onTaskRemoved(rootIntent: Intent?) {
        AgentController.endAccessSession()
        super.onTaskRemoved(rootIntent)
    }
    override fun onDestroy() { if(current===this) current=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy() }
}
