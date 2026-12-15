package com.universal.agent.ui

import com.universal.agent.core.LocalTaskPlanner
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LocalAction
import com.universal.agent.core.RemotePlan
import com.universal.agent.core.OrbitTaskHelp
import java.util.Locale

/** Select a capability, never grant permission to send data or perform an action. */
internal object TaskRouting {
    enum class Route { TEXT_QR, PHOTO_PAIR, SHIFT_LEDGER, PARCEL_TRACKING, LOCAL_REMINDER, PHOTO_PRIVACY, GROCERY_LIST, ZIP_PREVIEW, CALENDAR_INVITE, MAP_LOOKUP, PHOTO_TEXT, AUDIO_CLIP, SCREEN_DIMMING, BATTERY_TEMPERATURE_REPORT, CURRENT_KEYBOARD, SCREENSHOT_QR, FILE_COMPARE, INSTALLED_APP_VERSION, CONTACT_DRAFT, LINK_QR, LOCK_NOTICE_PRIVACY, PHOTO_TAKEN_TIME, BACKUP_CHECK, APP_PERMISSION_HELP, HEADPHONE_HELP, PHOTO_ROTATE, DOWNLOAD_FINDER, TRASH_GUIDE, DIAL_DRAFT, DAILY_ALARM, APP_NOTIFICATION_HELP, DAILY_TIMER, PDF_SLICE, MULTI_PHOTO_PDF, PHOTO_PDF, PHOTO_COPY, ATTACHMENT_LIMIT, IMAGE_FACTS, TEXT_READER, TEXT_EXPORT, RANDOM_CHOICE, REDACT, SMS_DRAFT, CALENDAR_DRAFT, CATALOG, NOTES, LARGE_PRINT, RINGER_HELP, CHARGE_HELP, INTERNET_HELP, DEVICE_STATUS, LOCAL_SPEECH, DIRECT_SETTINGS, LOCAL_TEXT, DEVICE, FONT_HELP, LOCAL_HELP, GROQ_FIRST, PRIVATE_STOP, TEXT_PLAN, SCOPED_APP, FORMAT_REJECTED, UNAVAILABLE }

    // Only the planner's small vocabulary can be useful without an app or screen.
    private val phoneTopic = Regex("""\b(?:ayar|ekran|erişilebilir|wi-?fi|kablosuz|bağlantı|internet|bluetooth|mavi diş|depo|disk|alan|hafıza|bellek|uygulama|ses|bildirim sesi|zil|ana (?:sayfa|menü)|başlangıç|chrome|tarayıcı|sekme|settings|display|accessibility|wireless|storage|space|memory|apps?|sound|home|browser|tab)\p{L}*\b""")
    private val needsApp = Regex("""\b(?:değiştir|yükselt|azalt|art[ıi]r|büyüt|küçült|kapat|etkinleştir|devre dışı|ayarla(?:yabil|yıver)?|ara|bul|oku|özetle|yaz|izle|oynat|indir|düzenle|change|increase|decrease|disable|enable|search|find|read|summarize|write|play|download)\b|\p{L}['’](?:da|de|ta|te)\b""")

    private val appContentRequest = Regex("""\b(?:youtube|spotify|whatsapp|instagram|tiktok|gmail|chrome|tarayıcı|oyun|mail|mesaj|search|find|read|summarize|play|download|ara|oku|özetle|yaz|izle|oynat|indir)\b|\p{L}['’](?:da|de|ta|te)\b""")

    fun choose(command: String, plannerReady: Boolean, agentReady: Boolean, directGroq: Boolean = false,
               groqFirst: Boolean = false): Route {
        val normalized=com.universal.agent.core.EverydayWording.rewrite(command)
        if(normalized!=command)return choose(normalized,plannerReady,agentReady,directGroq,groqFirst)
        if (com.universal.agent.core.TextQr.isRequest(command)) return Route.TEXT_QR
        if (com.universal.agent.core.PhotoPair.parse(command)!=null) return Route.PHOTO_PAIR
        if (com.universal.agent.core.ShiftLedger.isRequest(command)) return Route.SHIFT_LEDGER
        if (com.universal.agent.core.ParcelTracking.isRequest(command)) return Route.PARCEL_TRACKING
        if (com.universal.agent.core.LocalReminder.isRequest(command)) return Route.LOCAL_REMINDER
        if (com.universal.agent.core.PhotoPrivacy.parse(command)!=null) return Route.PHOTO_PRIVACY
        if (com.universal.agent.core.GroceryList.isRequest(command)) return Route.GROCERY_LIST
        if (com.universal.agent.core.ZipPreview.matches(command)) return Route.ZIP_PREVIEW
        if (com.universal.agent.core.CalendarInvite.matches(command)) return Route.CALENDAR_INVITE
        if (com.universal.agent.core.MapLookup.isRequest(command)) return Route.MAP_LOOKUP
        if (com.universal.agent.core.PhotoText.matches(command)) return Route.PHOTO_TEXT
        if (com.universal.agent.core.AudioClip.isRequest(command)) return Route.AUDIO_CLIP
        if (com.universal.agent.core.ScreenDimming.matches(command)) return Route.SCREEN_DIMMING
        if (com.universal.agent.core.BatteryTemperatureRequest.matches(command)) return Route.BATTERY_TEMPERATURE_REPORT
        if (com.universal.agent.core.CurrentKeyboard.matches(command)) return Route.CURRENT_KEYBOARD
        if (com.universal.agent.core.ScreenshotQr.matches(command)) return Route.SCREENSHOT_QR
        if (com.universal.agent.core.FileCompare.matches(command)) return Route.FILE_COMPARE
        if (com.universal.agent.core.InstalledAppVersion.parse(command)!=null) return Route.INSTALLED_APP_VERSION
        if (com.universal.agent.core.ContactDraft.isRequest(command)) return Route.CONTACT_DRAFT
        if (com.universal.agent.core.LinkQr.isRequest(command)) return Route.LINK_QR
        if (com.universal.agent.core.PhotoRotation.parse(command)!=null) return Route.PHOTO_ROTATE
        if (com.universal.agent.core.DownloadFinder.parse(command)!=null) return Route.DOWNLOAD_FINDER
        if (com.universal.agent.core.TrashGuide.parse(command)!=null) return Route.TRASH_GUIDE
        if (com.universal.agent.core.DialDraft.isRequest(command)) return Route.DIAL_DRAFT
        if (com.universal.agent.core.DailyAlarm.isRequest(command)) return Route.DAILY_ALARM
        if (com.universal.agent.core.LockNoticePrivacy.parse(command)!=null) return Route.LOCK_NOTICE_PRIVACY
        if (com.universal.agent.core.AppNotificationHelp.parse(command)!=null) return Route.APP_NOTIFICATION_HELP
        if (com.universal.agent.core.DailyTimer.isRequest(command)) return Route.DAILY_TIMER
        if (com.universal.agent.core.PdfSlice.isRequest(command)) return Route.PDF_SLICE
        if (com.universal.agent.core.PhotoPdf.matchesMultiple(command)) return Route.MULTI_PHOTO_PDF
        if (com.universal.agent.core.PhotoPdf.matches(command)) return Route.PHOTO_PDF
        if (com.universal.agent.core.PhotoCopy.isRequest(command)) return Route.PHOTO_COPY
        if (com.universal.agent.core.AttachmentLimit.isRequest(command)) return Route.ATTACHMENT_LIMIT
        if (com.universal.agent.core.ImageFacts.isRequest(command)) return Route.IMAGE_FACTS
        if (com.universal.agent.core.TextFileReader.isRequest(command)) return Route.TEXT_READER
        if (com.universal.agent.core.TextFileExport.isRequest(command)) return Route.TEXT_EXPORT
        if (com.universal.agent.core.RandomChoice.isRequest(command)) return Route.RANDOM_CHOICE
        if (com.universal.agent.core.TextRedaction.isRequest(command)) return Route.REDACT
        if (com.universal.agent.core.SmsDraftCommand.isRequest(command)) return Route.SMS_DRAFT
        if (com.universal.agent.core.CalendarDraftCommand.isRequest(command)) return Route.CALENDAR_DRAFT
        if (com.universal.agent.core.CommandCatalog.isRequest(command)) return Route.CATALOG
        if (com.universal.agent.core.NoteCommand.isRequest(command)) return Route.NOTES
        if (com.universal.agent.core.LargePrintCommand.isRequest(command)) return Route.LARGE_PRINT
        if (com.universal.agent.core.SpeechCommand.isRequest(command)) return Route.LOCAL_SPEECH
        if (com.universal.agent.core.LocalTextTools.isRequest(command)) return Route.LOCAL_TEXT
        if (com.universal.agent.core.DirectSettingsPages.parse(command) != null) return Route.DIRECT_SETTINGS
        if (com.universal.agent.core.PhotoTakenTime.matches(command)) return Route.PHOTO_TAKEN_TIME
        if (com.universal.agent.core.BackupCheck.parse(command)!=null) return Route.BACKUP_CHECK
        if (com.universal.agent.core.AppPermissionHelp.parse(command)!=null) return Route.APP_PERMISSION_HELP
        if (com.universal.agent.core.HeadphoneHelp.matches(command)) return Route.HEADPHONE_HELP
        if (com.universal.agent.core.RingerHelp.matches(command)) return Route.RINGER_HELP
        if (com.universal.agent.core.ChargeHelp.matches(command)) return Route.CHARGE_HELP
        if (com.universal.agent.core.InternetHelp.matches(command)) return Route.INTERNET_HELP
        if (com.universal.agent.core.DeviceStatusSummary.matches(command)) return Route.DEVICE_STATUS
        val plan = LightPlan.parse(command)
        if (plan != null && LightPlan.readThenVerifiedPage(plan)) return Route.DEVICE
        val utility = plan?.singleOrNull() as? com.universal.agent.core.LightStep.Utility
        if (utility != null) {
            val directPage = (utility.task as? com.universal.agent.core.EverydayTask.Page)?.settingsAction != null
            return if (directPage && groqFirst && RemotePlan.eligible(command)) Route.GROQ_FIRST else Route.DEVICE
        }
        val help = OrbitTaskHelp.forCommand(command)
        if (help != null && (!groqFirst || !RemotePlan.eligible(command))) return Route.LOCAL_HELP
        if (groqFirst) {
            // Privacy and invalid list checks precede any disclosure; a local match alone
            // does not bypass Groq for a regular submitted task.
            if (LocalTaskPlanner.supports(command) || !LightPlan.expectsCompleteLocalPlan(command)) {
                if (RemotePlan.eligible(command)) return Route.GROQ_FIRST
                if (LocalAction.asksFontHelp(command)) return Route.FONT_HELP
                if (LocalTaskPlanner.supports(command)) return Route.DEVICE
                return Route.PRIVATE_STOP
            }
            return Route.FORMAT_REJECTED
        }
        if (LocalAction.asksFontHelp(command)) return Route.FONT_HELP
        if (LocalTaskPlanner.supports(command)) return Route.DEVICE
        if (LightPlan.expectsCompleteLocalPlan(command)) return Route.FORMAT_REJECTED
        val goal = command.lowercase(Locale.forLanguageTag("tr"))
        if (plannerReady && RemotePlan.eligible(command)) {
            // The direct planner recognizes intent from the whole sentence, including requests
            // without a settings keyword. It can only return supported suggestions for review.
            val legacySettingsRequest = phoneTopic.containsMatchIn(goal) && !needsApp.containsMatchIn(goal)
            if (legacySettingsRequest || (directGroq && !appContentRequest.containsMatchIn(goal))) {
                return Route.TEXT_PLAN
            }
        }
        return if (agentReady) Route.SCOPED_APP else Route.UNAVAILABLE
    }
}
