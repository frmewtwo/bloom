package com.frmewtwo.bloom

import android.app.Application
import com.frmewtwo.bloom.artwork.ArtworkPipeline
import com.frmewtwo.bloom.data.api.BloomApiClient
import com.frmewtwo.bloom.data.db.BloomDatabase
import com.frmewtwo.bloom.data.prefs.BloomPreferences
import com.frmewtwo.bloom.discord.DiscordIpcTransport
import com.frmewtwo.bloom.discord.RoutingPresenceTransport
import com.frmewtwo.bloom.discord.SocialSdkFallbackTransport

class BloomApp : Application() {
    lateinit var preferences: BloomPreferences
        private set
    lateinit var database: BloomDatabase
        private set
    lateinit var apiClient: BloomApiClient
        private set
    lateinit var artworkPipeline: ArtworkPipeline
        private set
    lateinit var discordTransport: RoutingPresenceTransport
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = BloomPreferences(this)
        database = BloomDatabase.getInstance(this)
        apiClient = BloomApiClient()
        artworkPipeline = ArtworkPipeline(this, database.artworkCacheDao(), apiClient)
        discordTransport = RoutingPresenceTransport(
            aidl = DiscordIpcTransport(this),
            fallback = SocialSdkFallbackTransport(this),
        )
    }
}
