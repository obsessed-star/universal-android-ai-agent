package com.universal.agent.core

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.universal.agent.MainActivity
import java.text.Normalizer
import java.util.Locale

/** One local, non-exact reminder with a user-written label. No network or exact-alarm permission. */
internal object LocalReminder {
    data class Request(val text:String,val seconds:Int)
    enum class Result { SCHEDULED, NO_NOTIFICATION, FAILED }
    private const val CH="orbit_local_reminders"
    internal const val ID=1417
    private val tr=Locale.forLanguageTag("tr")
    private val a=Regex("""(.+?) diye ([0-9]{1,4}) (saniye|dakika|saat) sonra (?:bana )?hatirlat""")
    private val b=Regex("""(?:bana )?([0-9]{1,4}) (saniye|dakika|saat) sonra (?:bana )?hatirlat: ?(.+)""")
    private val c=Regex("""(?:bana )?([0-9]{1,4}) (saniye|dakika|saat) sonra (.+?) diye hatirlat""")
    private val mixed=Regex("""(?:bana )?([0-9]{1,2}) saat ([0-9]{1,2}) dakika sonra (?:bana )?hatirlat: ?(.+)""")
    private fun positions(s:String):Pair<String,MatchResult>?{
        if(s.length>210||s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return null
        var raw=Normalizer.normalize(s.trim(),Normalizer.Form.NFC).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd()
        if(LocalSpelling.fold(raw.lowercase(tr)).startsWith("lutfen "))raw=raw.drop(7)
        val line=LocalSpelling.fold(raw.lowercase(tr))
        if(line.length!=raw.length)return null
        val m=a.matchEntire(line)?:b.matchEntire(line)?:c.matchEntire(line)?:mixed.matchEntire(line)?:return null
        return raw to m
    }
    fun isRequest(s:String)=positions(s)!=null || isCancel(s) || isStatus(s)
    fun isStatus(s:String):Boolean{
        if(s.length>120||s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return false
        val q=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
        return q.replace(Regex("""\b(?:zerage|zeroagent)\b"""),"orbit") in setOf("bekleyen orbit hatirlatmam var mi","orbit hatirlatmam ne",
            "orbit hatirlatmami goster","do i have an orbit reminder pending","show my pending orbit reminder")
    }
    fun isCancel(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).trimEnd('?','!','.').replace(Regex("""\b(?:zerage|zeroagent)\b"""),"orbit")=="orbit hatirlatmasini iptal et"
    fun parse(s:String):Request?{
        val (raw,m)=positions(s)?:return null
        val colonForm = b.matches(m.value) || mixed.matches(m.value)
        val first=a.matches(m.value)
        // Text after the colon is literal; spaces and punctuation belong to the reminder.
        val text=if(colonForm) s.substringAfter(':').trim()
            else raw.substring(requireNotNull(m.groups[if(first)1 else 3]).range).trim()
        if(text.length !in 2..110 || !text.any(Char::isLetter))return null
        if (mixed.matches(m.value)) {
            val hours=m.groupValues[1].toInt()
            val minutes=m.groupValues[2].toInt()
            val seconds=hours*3600+minutes*60
            return Request(text,seconds).takeIf{minutes in 0..59 && seconds in 5..86400}
        }
        val n=m.groupValues[if(first)2 else 1].toIntOrNull()?:return null
        val unit=m.groupValues[if(first)3 else 2]
        val seconds=n*(when(unit){"saniye"->1;"dakika"->60;else->3600})
        return Request(text,seconds).takeIf{seconds in 5..86400}
    }
    fun duration(seconds:Int):String=when{
        seconds%3600==0 -> (seconds/3600).toString()+" hr"
        seconds%60==0 -> (seconds/60).toString()+" min"
        else->seconds.toString()+" sec"
    }
    private fun prefs(c:Context)=c.getSharedPreferences("orbit_reminder_v1",Context.MODE_PRIVATE)
    private fun nm(c:Context)=c.getSystemService(NotificationManager::class.java)
    private fun alarm(c:Context)=c.getSystemService(AlarmManager::class.java)
    private fun channel(c:Context) {
        nm(c).createNotificationChannel(NotificationChannel(CH,"Zerage reminders",NotificationManager.IMPORTANCE_DEFAULT)
            .apply{description="Local reminders you set"})
    }
    private fun noticeReady(c:Context):Boolean =
        !(Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) &&
            nm(c).areNotificationsEnabled() &&
            (nm(c).getNotificationChannel(CH)?.importance?.let{it!=NotificationManager.IMPORTANCE_NONE}==true)
    private fun intent(c:Context,token:Long)=Intent(c,LocalReminderReceiver::class.java).setAction("com.universal.agent.LOCAL_REMINDER").putExtra("token",token)
    @Synchronized fun pending(c:Context):String? {
        val saved=prefs(c)
        val begun=saved.getLong("started",-1)
        if(begun<0||begun>SystemClock.elapsedRealtime())return null
        return if(PendingIntent.getBroadcast(c,ID,intent(c,0),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)!=null)
            saved.getString("text",null) else null
    }
    @Synchronized fun schedule(c:Context,req:Request):Result=try{
        require(req.seconds in 5..86400 && req.text.length in 2..110)
        channel(c)
        if(!noticeReady(c))Result.NO_NOTIFICATION
        else{
            val current=SystemClock.elapsedRealtime()
            val releaseAt=current+req.seconds*1000L
            val token=System.nanoTime()
            val p=prefs(c)
            val op=PendingIntent.getBroadcast(c,ID,intent(c,token),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            if(!p.edit().putLong("token",token).putLong("started",current).putLong("when",releaseAt).putString("text",req.text).commit()){
                alarm(c).cancel(op);op.cancel();Result.FAILED
            }else{
                try {alarm(c).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,releaseAt,op);Result.SCHEDULED}
                catch(_:Exception){op.cancel();p.edit().clear().commit();Result.FAILED}
            }
        }
    }catch(_:Exception){Result.FAILED}
    @Synchronized fun cancel(c:Context):Boolean=try{
        val op=PendingIntent.getBroadcast(c,ID,intent(c,0),PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if(op!=null){alarm(c).cancel(op);op.cancel()}
        prefs(c).edit().clear().commit()
    }catch(_:Exception){false}
    @Synchronized fun display(c:Context,token:Long){
        val p=prefs(c)
        val whenDue=p.getLong("when",Long.MAX_VALUE)
        if(token==0L||p.getLong("token",0)!=token||SystemClock.elapsedRealtime()<whenDue)return
        val text=p.getString("text",null)?:return
        cancel(c)
        channel(c)
        if(!noticeReady(c))return
        val launch=PendingIntent.getActivity(c,ID,Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE)
        nm(c).notify(ID,Notification.Builder(c,CH).setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Zerage reminder").setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(launch).build())
    }
}
class LocalReminderReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action!="com.universal.agent.LOCAL_REMINDER")return
        runCatching{LocalReminder.display(context,intent.getLongExtra("token",0))}
    }
}