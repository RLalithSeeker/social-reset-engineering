package com.socialreset.app.platform

import android.os.Build

/** Makers whose phones end apps in the background with a switch of their own, which no app can read or ask for. */
enum class PhoneMaker(private vararg val names: String) {
    XIAOMI("xiaomi", "redmi", "poco"),
    OPPO("oppo", "realme", "oneplus"),
    VIVO("vivo", "iqoo"),
    SAMSUNG("samsung"),
    HUAWEI("huawei", "honor"),
    ;

    companion object {
        fun of(manufacturer: String = Build.MANUFACTURER.orEmpty()): PhoneMaker? =
            entries.firstOrNull { maker -> maker.names.any { it.equals(manufacturer.trim(), ignoreCase = true) } }
    }
}
