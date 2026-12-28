package com.aiagent

import com.aiagent.core.data.MicrosoftClientId
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal object AppConfigModule {
    @Provides
    @MicrosoftClientId
    fun microsoftClientId(): String = BuildConfig.MS_CLIENT_ID
}
