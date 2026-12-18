package com.universal.agent.core

import java.util.Locale
import android.provider.Settings

/** Locally parsed capabilities. The model never supplies a duration, package or menu path. */
internal sealed interface EverydayTask {
    data class Panel(val target: SystemPanels.Target) : EverydayTask
    data class CalendarDay(val target: CalendarDayTask.DateTarget) : EverydayTask
    data class FilteredPick(val kind: FilteredFilePicker.Kind,val albums: Boolean=false) : EverydayTask
    data class Downloads(val name:String?=null,val recent:Boolean=false) : EverydayTask
    data class ClockView(val tab: ClockTabs.Tab, val cityPicker: Boolean = false, val city: String? = null) : EverydayTask
    data class Calculation(val expression: String, val result: java.math.BigDecimal) : EverydayTask
    data class Timer(val seconds: Int) : EverydayTask
    enum class Page(val label: String, val settingsAction: String? = null) : EverydayTask {
        LIVE_CAPTION("Live Caption"), COLOR_CORRECTION("Color correction"), ONE_HANDED("One-handed mode"),
        ACCESSIBILITY("Accessibility",Settings.ACTION_ACCESSIBILITY_SETTINGS),
        DISPLAY("Display",Settings.ACTION_DISPLAY_SETTINGS),
        ABOUT_DEVICE("About phone",Settings.ACTION_DEVICE_INFO_SETTINGS),
        DATE_TIME("Date and time",Settings.ACTION_DATE_SETTINGS),
        LANGUAGE("Language",Settings.ACTION_LOCALE_SETTINGS),
        LOCATION("Location",Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        BATTERY_SAVER("Battery Saver",Settings.ACTION_BATTERY_SAVER_SETTINGS)
    }
    data object ChromeMic : EverydayTask
    data object DefaultBrowser : EverydayTask

    companion object {
        private val tr = Locale.forLanguageTag("tr")
        private val words = Regex("""\s+""")
        private val blocked = Regex("""\b(?:kapat\w*|degistir\w*|etkinlestir\w*|devre disi\w*|sil\w*|acma\w*|baslatma\w*|kurma\w*|istemiyorum|gonder\w*|ve|ardindan|ayrica|sonrasinda)\b""")
        private val keywords = setOf("zamanlayici", "mikrofon", "varsayilan", "goster", "ayarini", "ayarlarini", "tasarrufu", "misin", "erisilebilirlik", "hakkinda")
        private val timer = Regex("""(?:(?:bana|lutfen) )?(\d{1,4}|bir bucuk|doksan|bir|iki|uc|dort|bes|on|otuz|altmis|yuz) (saniye|dakika)(?:lik|luk)? (?:(?:(?:bir )?(?:zamanlayici|geri sayim)(?:yi)? (?:baslat|kur|ayarla))|sonra (?:bana )?haber ver)(?: lutfen)?""")
        private val nav = """(?:ayar(?:i|ini|larini| sayfasini)|menu(?:su|sunu|sune)|bolum(?:u|unu|une)) (?:ac(?:ar misin)?|goster|bul|gotur|git)"""
        private val options = listOf(
            Page.ACCESSIBILITY to Regex("""erisilebilirlik $nav|telefonu kullanmayi kolaylastiran erisilebilirlik bolumune gotur"""),
            Page.DISPLAY to Regex("""(?:telefonun )?ekran $nav|telefon ekranini ayarladigim sayfayi goster"""),
            Page.ABOUT_DEVICE to Regex("""(?:telefon|cihaz) hakkinda (?:sayfasini (?:ac|goster)|$nav)|telefonumun modelini gordugum ayar sayfasini goster"""),
            Page.DATE_TIME to Regex("""(?:tarih ve saat|saat ve tarih) $nav|(?:saatin ve tarihin|tarihin ve saatin) ayarlandigi sayfayi goster"""),
            Page.LANGUAGE to Regex("""(?:telefonun |telefonumun )?dil $nav|telefonun dilini sectigim sayfaya gotur"""),
            Page.LOCATION to Regex("""konum $nav|telefonun konumunu ayarladigim sayfayi goster"""),
            Page.BATTERY_SAVER to Regex("""(?:pil|guc|enerji) tasarrufu $nav|pili koruyan tasarruf modunun ayar sayfasina gotur"""),
            Page.LIVE_CAPTION to Regex("""(?:canli altyazi|telefonun anlik altyazi) $nav|videodaki konusmalari yaziya doken ayari goster"""),
            Page.ONE_HANDED to Regex("""tek el modu $nav|ust tarafa parmagim yetismiyor, ekrani asagi ceken ayari bul|telefonu tek elle kullanmayi kolaylastiran menuyu goster"""),
            Page.COLOR_CORRECTION to Regex("""renk duzeltme $nav|ekrandaki renkleri ayirmakta zorlaniyorum, ilgili ayari bul|ekran renklerini ayirt etmemi kolaylastiran ayar sayfasini ac"""),
            ChromeMic to Regex("""chrome'un mikrofon iznini goster|chrome'un mikrofona erisim izni var mi|tarayicim chrome, mikrofonu kullanmasina izin verilmis mi|chrome'un mikrofon izni acik mi"""),
            DefaultBrowser to Regex("""varsayilan tarayicim? hangisi|bir linke basinca hangi uygulama aciliyor|web baglantilarim hangi tarayicida aciliyor, adini soyle""")
        )

        fun parse(input: String): EverydayTask? {
            SystemPanels.parse(input)?.let { return it }
            CalendarDayTask.parse(input)?.let { return it }
            FilteredFilePicker.parse(input)?.let { return it }
            DownloadsTask.parse(input)?.let { return it }
            ClockTabs.parse(input)?.let { return it }
            CalculatorCommand.parse(input)?.let { return it }
            var s = LocalSpelling.fold(input.lowercase(tr)).trim().trimEnd('.', '!', '?').replace(words, " ")
            if (s.length > 160 || s.any { it !in "abcdefghijklmnopqrstuvwxyz0123456789 ',.-" } || blocked.containsMatchIn(s.replace("tarih ve saat","tarih saat").replace("saat ve tarih","saat tarih").replace("saatin ve tarihin","saatin tarihin").replace("tarihin ve saatin","tarihin saatin"))) return null
            direct(s)?.let { return it }
            val alternatives = Regex("[a-z]+").findAll(s).flatMap { part ->
                keywords.asSequence().filter { oneEdit(part.value, it) }
                    .mapNotNull { term -> direct(s.replaceRange(part.range, term)) }
            }.distinct().take(2).toList()
            return alternatives.singleOrNull()
        }

        private fun direct(s: String): EverydayTask? {
            if (s == "beni erisebilirlik menusune gotur") return Page.ACCESSIBILITY
            timer.matchEntire(s)?.let {
                val (amount, unit) = it.destructured
                val units = amount.toIntOrNull() ?: when (amount) {
                    "bir" -> 1; "iki" -> 2; "uc" -> 3; "dort" -> 4; "bes" -> 5; "on" -> 10
                    "otuz" -> 30; "altmis" -> 60; "doksan" -> 90; "yuz" -> 100
                    else -> if (amount == "bir bucuk" && unit == "dakika") return Timer(90) else return null
                }
                return (units * if (unit == "dakika") 60 else 1).takeIf { it in 1..3600 }?.let(::Timer)
            }
            return options.singleOrNull { (_, pattern) -> pattern.matches(s) }?.first
        }

        // A single insertion, deletion, substitution or adjacent transposition.
        private fun oneEdit(a: String, b: String): Boolean {
            if (a == b || a.length < 4 || kotlin.math.abs(a.length - b.length) > 1) return false
            if (a.length != b.length) {
                val (longer, shorter) = if (a.length > b.length) a to b else b to a
                val i = (0 until shorter.length).firstOrNull { longer[it] != shorter[it] } ?: shorter.length
                return longer.removeRange(i, i + 1) == shorter
            }
            val diff = a.indices.filter { a[it] != b[it] }
            return diff.size == 1 || (diff.size == 2 && diff[1] == diff[0] + 1 &&
                a[diff[0]] == b[diff[1]] && a[diff[1]] == b[diff[0]])
        }
    }
}
