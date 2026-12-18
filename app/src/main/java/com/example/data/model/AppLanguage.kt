package com.example.data.model

enum class AppLanguage {
    FR, EN
}

object AppStrings {
    fun streamHeaderTitle(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Flux Direct TV & Radio FR" else "French Live TV & Radio"

    fun streamHeaderSubtitle(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Écoute & capture temps réel HLS .m3u8" else "Real-time HLS .m3u8 playback & capture"

    fun navRecorder(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Enregistreur" else "Recorder"

    fun navFiles(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Fichiers" else "Files"

    fun navStream(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Direct FR" else "Live FR"

    fun navSync(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Sync Drive" else "Drive Sync"

    fun navMacros(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Macros" else "Macros"

    fun navAi(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Studio IA" else "AI Studio"

    fun languageVersionBadge(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Version FR" else "Version EN"

    fun searchRecordingsHint(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Rechercher une capture vocale..." else "Search voice recordings..."

    fun noRecordingsFound(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Aucun enregistrement trouvé dans SQLite" else "No recordings found in SQLite"

    fun addCustomStreamTitle(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Ajouter un flux direct FR" else "Add custom French stream"

    fun channelNameLabel(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Nom de la chaîne" else "Channel name"

    fun channelUrlLabel(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "URL HLS / Direct (.m3u8)" else "HLS / Stream URL (.m3u8)"

    fun addAndPlayButton(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Ajouter & Lire" else "Add & Play"

    fun languagePreferenceTitle(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Langue de l'application (Version FR / EN)" else "Application Language (FR / EN Version)"

    fun frenchLanguageLabel(): String = "🇫🇷 Version FR"
    fun englishLanguageLabel(): String = "🇬🇧 Version EN"
}
