package com.example.data.model

data class StreamChannel(
    val id: String,
    val name: String,
    val description: String,
    val url: String,
    val category: String,
    val resolution: String,
    val badge: String,
    val epgProgram: String
)

object FrenchChannelsCatalog {
    val defaultChannels = listOf(
        StreamChannel(
            id = "franceinfo",
            name = "Franceinfo TV",
            description = "Information continue en direct (France Télévisions)",
            url = "https://www.franceinfo.fr/en-direct/",
            category = "Info FR",
            resolution = "HLS 1080p",
            badge = "LIVE FR",
            epgProgram = "Édition Permanente"
        ),
        StreamChannel(
            id = "france24",
            name = "France 24 Français",
            description = "Actualité internationale en continu",
            url = "https://www.france24.com/fr/direct",
            category = "Info Monde",
            resolution = "HLS 1080p",
            badge = "DIRECT",
            epgProgram = "Le Journal de France 24"
        ),
        StreamChannel(
            id = "arte",
            name = "ARTE Direct FR",
            description = "Chaîne culturelle européenne franco-allemande",
            url = "https://www.arte.tv/fr/direct/",
            category = "Culture",
            resolution = "HD 1080p",
            badge = "ARTE",
            epgProgram = "Programmation Directe"
        ),
        StreamChannel(
            id = "rfi",
            name = "RFI Monde Audio",
            description = "Radio France Internationale en direct",
            url = "https://www.rfi.fr/fr/direct-monde",
            category = "Radio FR",
            resolution = "AAC 192k",
            badge = "AUDIO",
            epgProgram = "Journal Monde"
        )
    )
}
