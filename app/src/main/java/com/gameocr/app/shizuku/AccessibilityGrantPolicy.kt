package com.gameocr.app.shizuku

/** Keep every other service untouched; recognize both flattened spellings of our component. */
internal fun withAccessibilityService(existing: String?, packageName: String, className: String): String {
    require(packageName.matches(Regex("[A-Za-z0-9_.]+")))
    require(className.matches(Regex("[A-Za-z0-9_.$]+")))
    val services = existing?.trim()?.takeUnless { it == "null" }.orEmpty()
        .split(':').filter(String::isNotBlank).toMutableList()
    val full = "$packageName/$className"
    val short = if (className.startsWith("$packageName."))
        "$packageName/${className.removePrefix(packageName)}" else full
    if (full !in services && short !in services) services += full
    return services.joinToString(":")
}

internal fun accessibilitySettingsCommand(userId: Int, value: String? = null): Array<String> {
    require(userId >= 0)
    val prefix = arrayOf("settings", "--user", userId.toString())
    return if (value == null) prefix + arrayOf("get", "secure", "enabled_accessibility_services")
    else prefix + arrayOf("put", "secure", "enabled_accessibility_services", value)
}

/** The settings list can already contain our service while Android is still binding it. */
internal suspend fun ensureAccessibilityServiceListed(
    userId: Int,
    packageName: String,
    className: String,
    execute: suspend (Array<String>) -> String?,
): Boolean {
    val previous = execute(accessibilitySettingsCommand(userId))?.trim() ?: return false
    // Some vendors print a diagnostic on stdout even when the command exits successfully.
    if (previous != "null" && previous.split(':').any { it.isNotEmpty() && '/' !in it }) return false
    val merged = withAccessibilityService(previous, packageName, className)
    return merged == previous || execute(accessibilitySettingsCommand(userId, merged)) != null
}
