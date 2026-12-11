package it.vincenzo.claudetelefono

object Config {
    const val BASE = "https://telefono-ponte.vincenzociriello91.workers.dev"
    const val PORTA_TCP = 5555
    const val COMANDO_MAX_SECONDI = 120L
}

object Sicurezza {
    // Stesso elenco del ponte (worker.js): i comandi che non si annullano partono solo con la conferma di Vincenzo.
    private val IRREVERSIBILI = Regex(
        """\b(rm|rmdir|wipe|format|mkfs|dd|reboot|poweroff|shutdown|su|magisk|fastboot|recovery)\b""" +
            """|pm\s+(uninstall|clear|disable-user|disable|hide|suspend)|cmd\s+package\s+(uninstall|clear)""" +
            """|MASTER_CLEAR|factory|lockscreen|locksettings""" +
            """|settings\s+put\s+(secure|global)\s+(adb|development|user_setup|device_provisioned)""" +
            """|>\s*/(data|system|sdcard)/""",
        RegexOption.IGNORE_CASE
    )

    fun irreversibile(comando: String) = IRREVERSIBILI.containsMatchIn(comando)
}

// Riaccende il debug USB e Wi-Fi (dopo un riavvio Android li spegne). Serve WRITE_SECURE_SETTINGS, concesso una volta via ADB.
object DebugAdb {
    fun riattiva(ctx: android.content.Context) {
        try {
            val r = ctx.contentResolver
            android.provider.Settings.Global.putInt(r, android.provider.Settings.Global.ADB_ENABLED, 1)
            android.provider.Settings.Global.putInt(r, "adb_wifi_enabled", 1)
        } catch (_: Throwable) {}
    }
}
