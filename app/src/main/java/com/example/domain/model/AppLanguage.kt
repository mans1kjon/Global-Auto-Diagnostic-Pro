package com.example.domain.model

enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
    val speechLocale: String,
    val aiLanguageName: String
) {
    RU("ru", "Русский", "ru-RU", "Russian"),
    EN("en", "English", "en-US", "English"),
    DE("de", "Deutsch", "de-DE", "German"),
    FR("fr", "Français", "fr-FR", "French"),
    ES("es", "Español", "es-ES", "Spanish"),
    ZH("zh", "中文", "zh-CN", "Simplified Chinese");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: RU
    }
}
