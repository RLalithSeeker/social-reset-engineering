package com.socialreset.app.ui.shell

import com.socialreset.app.rules.AppRef

/** Apps as saved state, which only takes simple types. */
fun encodeApps(apps: List<AppRef>): Array<String> = apps.flatMap { listOf(it.packageName, it.label) }.toTypedArray()

fun decodeApps(raw: Array<String>?): List<AppRef>? = raw?.toList()?.chunked(2)?.filter { it.size == 2 }?.map { AppRef(it[0], it[1]) }
