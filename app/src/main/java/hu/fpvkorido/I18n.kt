package hu.fpvkorido

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The app's language; Compose redraws whatever read it when it changes. */
object I18n {
    var lang by mutableStateOf(Lang.EN)
}

/** pick the text for the current language */
fun t(hu: String, en: String): String = if (I18n.lang == Lang.HU) hu else en

/** "1 lap", "2 laps" (Hungarian needs no plural after a number) */
fun en(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
