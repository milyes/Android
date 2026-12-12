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
        if (lang == AppLanguage.FR) "Live FR" else "Live FR"

    fun navSync(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Sync Drive" else "Drive Sync"

    fun navMacros(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "Macros" else "Macros"

    fun navAi(lang: AppLanguage): String =
        if (lang == AppLanguage.FR) "AI Studio" else "AI Studio"
}
