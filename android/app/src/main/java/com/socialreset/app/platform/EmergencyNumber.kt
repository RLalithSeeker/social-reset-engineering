package com.socialreset.app.platform

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/**
 * The number for an ambulance where the phone is now. Asks for no permission: the network says its country. 112 stays the
 * answer wherever it is the official number or mobile phones lead on from it, India and the EU among them.
 */
object EmergencyNumber {
    private const val ANYWHERE = "112"

    private val NUMBERS: Map<String, String> = buildMap {
        for (country in listOf("us", "ca", "mx", "ph", "pr", "gu", "pa", "cr", "sv", "do", "ec", "ar", "uy", "py")) put(country, "911")
        for (country in listOf("gb", "ie", "hk", "my", "bd", "ke", "bh", "qa")) put(country, "999")
        put("sg", "995")
        put("ae", "998")
        put("sa", "997")
        put("au", "000")
        put("nz", "111")
        put("jp", "119")
        put("kr", "119")
        put("tw", "119")
        put("cn", "120")
        put("br", "192")
        put("cl", "131")
        put("co", "123")
        put("th", "1669")
        put("vn", "115")
        put("pk", "1122")
        put("lk", "1990")
        put("np", "102")
        put("il", "101")
        put("eg", "123")
    }

    fun of(country: String?): String = NUMBERS[country.orEmpty().lowercase(Locale.ROOT)] ?: ANYWHERE

    /** The network before the SIM card: somebody on a journey needs the number of the place they are at. */
    fun here(context: Context): String {
        val phone = context.getSystemService(TelephonyManager::class.java) ?: return ANYWHERE
        return of(phone.networkCountryIso.orEmpty().ifBlank { phone.simCountryIso })
    }
}
