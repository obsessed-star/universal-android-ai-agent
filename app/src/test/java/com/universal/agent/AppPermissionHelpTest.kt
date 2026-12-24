package com.universal.agent
import android.Manifest
import com.universal.agent.core.AppPermissionHelp
import com.universal.agent.core.AppPermissionHelp.Kind
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class AppPermissionHelpTest {
    @Test fun routesDailyProblemsToCorrectAppAndPermission(){
        val cases=listOf(
            Triple("WhatsApp'ta kamera açılmıyor","whatsapp",Kind.CAMERA),
            Triple("Zoom uygulamasında sesim karşıya gitmiyor","zoom",Kind.MICROPHONE),
            Triple("Google Maps konumu bulamıyor","google maps",Kind.LOCATION),
            Triple("Instagram kamera iznini göster","instagram",Kind.CAMERA),
            Triple("Telegram’da mikrofon çalışmıyor","telegram",Kind.MICROPHONE),
            Triple("Haritalar konum iznini kontrol et","haritalar",Kind.LOCATION),
            Triple("Lütfen Zerage kamera iznini kontrol et","zerage",Kind.CAMERA),
            Triple("WhatsApp goruntulu aramada kamera acilmiyor","whatsapp",Kind.CAMERA)
        )
        for((s,label,kind) in cases){
            assertEquals(s,AppPermissionHelp.Request(label,kind),AppPermissionHelp.parse(s))
            assertEquals(s,TaskRouting.Route.APP_PERMISSION_HELP,TaskRouting.choose(s,true,true,true,true))
        }
        assertNull(AppPermissionHelp.parse("WhatsApp ve Zoom kamera iznini göster"))
        assertNull(AppPermissionHelp.parse("WhatsApp kamera iznini ver"))
        assertNull(AppPermissionHelp.parse("WhatsApp kamera açılmıyor ve izni ver"))
    }
    @Test fun statusDoesNotTurnMissingPermissionIntoDenial(){
        val camera=Manifest.permission.CAMERA
        assertEquals("The app doesn't request this permission",AppPermissionHelp.state(Kind.CAMERA,emptySet(),emptySet()))
        assertEquals("Not granted",AppPermissionHelp.state(Kind.CAMERA,setOf(camera),emptySet()))
        assertEquals("Allowed",AppPermissionHelp.state(Kind.CAMERA,setOf(camera),setOf(camera)))
        assertEquals("Unavailable",AppPermissionHelp.state(Kind.CAMERA,null,null))
        val coarse=Manifest.permission.ACCESS_COARSE_LOCATION
        val fine=Manifest.permission.ACCESS_FINE_LOCATION
        assertEquals("Only approximate location allowed",AppPermissionHelp.state(Kind.LOCATION,setOf(coarse,fine),setOf(coarse)))
    }
}
