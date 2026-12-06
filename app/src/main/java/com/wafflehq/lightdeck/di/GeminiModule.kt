package com.wafflehq.lightdeck.di

import android.content.Context
import com.wafflehq.lib.gemini.GeminiGateway
import com.wafflehq.lib.gemini.GeminiIntegration
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object GeminiModule {

    @Provides
    @Singleton
    fun provideGeminiIntegration(@ApplicationContext context: Context): GeminiIntegration =
        GeminiIntegration.get(context)

    @Provides
    fun provideGeminiGateway(gemini: GeminiIntegration): GeminiGateway = gemini.gateway
}
