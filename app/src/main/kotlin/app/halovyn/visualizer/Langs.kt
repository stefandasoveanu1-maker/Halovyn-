package app.halovyn.visualizer

import java.text.Collator
import java.util.Arrays
import java.util.Locale

object Langs {

    class Tongue {
        constructor(code: String, speech: String, english: String, nativeName: String) {
            this.code = code
            this.speech = speech
            this.english = english
            this.nativeName = nativeName
        }
        val code: String
        val speech: String
        val english: String
        val nativeName: String
        fun row(): String {
            if (english.equals(nativeName)) {
                return english
            }
            return (english).toString() + " — " + (nativeName).toString()
        }
    }
    private val ALL = arrayOf(Tongue("af", "af-ZA", "Afrikaans", "Afrikaans"), Tongue("sq", "sq-AL", "Albanian", "Shqip"), Tongue("am", "am-ET", "Amharic", "አማርኛ"), Tongue("ar", "ar-SA", "Arabic", "العربية"), Tongue("hy", "hy-AM", "Armenian", "Հայերեն"), Tongue("az", "az-AZ", "Azerbaijani", "Azərbaycan"), Tongue("eu", "eu-ES", "Basque", "Euskara"), Tongue("be", "be-BY", "Belarusian", "Беларуская"), Tongue("bn", "bn-BD", "Bengali", "বাংলা"), Tongue("bs", "bs-BA", "Bosnian", "Bosanski"), Tongue("bg", "bg-BG", "Bulgarian", "Български"), Tongue("my", "my-MM", "Burmese", "မြန်မာ"), Tongue("ca", "ca-ES", "Catalan", "Català"), Tongue("zh-CN", "zh-CN", "Chinese", "中文"), Tongue("zh-TW", "zh-TW", "Chinese Traditional", "繁體中文"), Tongue("hr", "hr-HR", "Croatian", "Hrvatski"), Tongue("cs", "cs-CZ", "Czech", "Čeština"), Tongue("da", "da-DK", "Danish", "Dansk"), Tongue("nl", "nl-NL", "Dutch", "Nederlands"), Tongue("en", "en-US", "English", "English"), Tongue("et", "et-EE", "Estonian", "Eesti"), Tongue("fil", "fil-PH", "Filipino", "Filipino"), Tongue("fi", "fi-FI", "Finnish", "Suomi"), Tongue("fr", "fr-FR", "French", "Français"), Tongue("gl", "gl-ES", "Galician", "Galego"), Tongue("ka", "ka-GE", "Georgian", "ქართული"), Tongue("de", "de-DE", "German", "Deutsch"), Tongue("el", "el-GR", "Greek", "Ελληνικά"), Tongue("gu", "gu-IN", "Gujarati", "ગુજરાતી"), Tongue("he", "he-IL", "Hebrew", "עברית"), Tongue("hi", "hi-IN", "Hindi", "हिन्दी"), Tongue("hu", "hu-HU", "Hungarian", "Magyar"), Tongue("is", "is-IS", "Icelandic", "Íslenska"), Tongue("id", "id-ID", "Indonesian", "Bahasa Indonesia"), Tongue("ga", "ga-IE", "Irish", "Gaeilge"), Tongue("it", "it-IT", "Italian", "Italiano"), Tongue("ja", "ja-JP", "Japanese", "日本語"), Tongue("kn", "kn-IN", "Kannada", "ಕನ್ನಡ"), Tongue("kk", "kk-KZ", "Kazakh", "Қазақ"), Tongue("km", "km-KH", "Khmer", "ខ្មែរ"), Tongue("ko", "ko-KR", "Korean", "한국어"), Tongue("ky", "ky-KG", "Kyrgyz", "Кыргызча"), Tongue("lo", "lo-LA", "Lao", "ລາວ"), Tongue("lv", "lv-LV", "Latvian", "Latviešu"), Tongue("lt", "lt-LT", "Lithuanian", "Lietuvių"), Tongue("mk", "mk-MK", "Macedonian", "Македонски"), Tongue("ms", "ms-MY", "Malay", "Bahasa Melayu"), Tongue("ml", "ml-IN", "Malayalam", "മലയാളം"), Tongue("mr", "mr-IN", "Marathi", "मराठी"), Tongue("mn", "mn-MN", "Mongolian", "Монгол"), Tongue("ne", "ne-NP", "Nepali", "नेपाली"), Tongue("nb", "nb-NO", "Norwegian", "Norsk"), Tongue("fa", "fa-IR", "Persian", "فارسی"), Tongue("pl", "pl-PL", "Polish", "Polski"), Tongue("pt", "pt-PT", "Portuguese", "Português"), Tongue("pt-BR", "pt-BR", "Portuguese Brazil", "Português (Brasil)"), Tongue("pa", "pa-IN", "Punjabi", "ਪੰਜਾਬੀ"), Tongue("ro", "ro-RO", "Romanian", "Română"), Tongue("ru", "ru-RU", "Russian", "Русский"), Tongue("sr", "sr-RS", "Serbian", "Српски"), Tongue("si", "si-LK", "Sinhala", "සිංහල"), Tongue("sk", "sk-SK", "Slovak", "Slovenčina"), Tongue("sl", "sl-SI", "Slovenian", "Slovenščina"), Tongue("es", "es-ES", "Spanish", "Español"), Tongue("sw", "sw-KE", "Swahili", "Kiswahili"), Tongue("sv", "sv-SE", "Swedish", "Svenska"), Tongue("ta", "ta-IN", "Tamil", "தமிழ்"), Tongue("te", "te-IN", "Telugu", "తెలుగు"), Tongue("th", "th-TH", "Thai", "ไทย"), Tongue("tr", "tr-TR", "Turkish", "Türkçe"), Tongue("uk", "uk-UA", "Ukrainian", "Українська"), Tongue("ur", "ur-PK", "Urdu", "اردو"), Tongue("uz", "uz-UZ", "Uzbek", "Oʻzbek"), Tongue("vi", "vi-VN", "Vietnamese", "Tiếng Việt"), Tongue("cy", "cy-GB", "Welsh", "Cymraeg"), Tongue("zu", "zu-ZA", "Zulu", "isiZulu"))
    private var sorted: Array<Tongue>? = null
    @JvmStatic fun all(): Array<Tongue> {
        if (sorted == null) {
            sorted = ALL.clone()
            var collator: Collator = Collator.getInstance(Locale.ENGLISH)
            collator.setStrength(Collator.PRIMARY)
            Arrays.sort(sorted, { a, b -> collator.compare(a.english, b.english) })
        }
        return sorted!!
    }
    private var phoneCode: String? = null
    /**
     * Limba aplicației cea mai apropiată de limba telefonului. Se folosește până când omul alege o limbă,
     * ca primul ecran, mesajele (ex. cererea pentru microfon) și textele serviciului de redare să nu apară
     * în română pe un telefon în altă limbă. Pe unele ROM-uri lista de limbi poate fi goală (get(0) dă null)
     * sau eticheta poate avea scriere/extensii („zh-Hans-CN”, „pt-BR”): nu cădem, alegem cea mai apropiată.
     */
    @JvmStatic fun phone(): String {
        var known: String? = phoneCode
        if (known != null) {
            return known
        }
        var tag: String? = null
        try {
            var list: android.os.LocaleList? = android.content.res.Resources.getSystem().getConfiguration().getLocales()
            if (list == null || list.isEmpty()) {
                list = android.os.LocaleList.getDefault()
            }
            var first: Locale? = if (list != null && !list.isEmpty()) list.get(0) else null
            if (first == null) {
                first = Locale.getDefault()
            }
            if (first != null) {
                tag = first.toLanguageTag()
            }
        } catch (ignored: RuntimeException) {
        }
        var picked: String = TongueMatch.pick(tag, codes())
        phoneCode = picked
        return picked
    }
    /** Codurile tuturor limbilor din aplicație (ex. „ro”, „pt-BR”, „zh-TW”). */
    @JvmStatic fun codes(): Array<String> {
        return Array(ALL.size) { ALL[it].code }
    }
    /** Limba salvată sau, dacă omul n-a ales încă una, limba telefonului. */
    @JvmStatic fun current(saved: String?): String {
        return LangHold.keep(saved, null).ifEmpty { phone() }
    }
    @JvmStatic fun speech(code: String?): String {
        if (code == null) {
            return "ro-RO"
        }
        var best: Tongue? = null
        for (tongue in ALL) {
            if (tongue.code.equals(code)) {
                return tongue.speech
            }
            if (code.startsWith(tongue.code + "-") && (best == null || tongue.code.length > best.code.length)) {
                best = tongue
            }
        }
        return if (best == null) "ro-RO" else best.speech
    }
}
