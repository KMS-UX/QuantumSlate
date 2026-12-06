package com.quantumslate.dashboard.di

import com.quantumslate.dashboard.data.insight.ChainedInsightProvider
import com.quantumslate.dashboard.data.insight.GeminiInsightProvider
import com.quantumslate.dashboard.data.insight.InsightPolicy
import com.quantumslate.dashboard.data.insight.InsightProvider
import com.quantumslate.dashboard.data.insight.LocalLlmInsightProvider
import com.quantumslate.dashboard.data.insight.TemplateInsightProvider
import com.quantumslate.dashboard.data.local.PreferencesManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The insight tiers, and the chain that walks them.
 *
 * Adding a tier — on-device inference, say — is a new [InsightProvider] implementation and one
 * more entry in this list. Nothing in the chain, the view models or the UI changes, the same
 * way a new flight provider is one binding in [RepositoryModule].
 */
@Module
@InstallIn(SingletonComponent::class)
object InsightModule {

    @Provides
    @Singleton
    fun provideInsightProviders(
        cloud: GeminiInsightProvider,
        local: LocalLlmInsightProvider,
        deterministic: TemplateInsightProvider
        // Kotlin compiles List<T> to List<? extends T>, which Dagger will not match against
        // the requested type. @JvmSuppressWildcards keeps the erased signature exact.
    ): List<@JvmSuppressWildcards InsightProvider> = listOf(cloud, local, deterministic)

    @Provides
    @Singleton
    fun provideChainedInsightProvider(
        providers: List<@JvmSuppressWildcards InsightProvider>,
        preferences: PreferencesManager
    ): ChainedInsightProvider = ChainedInsightProvider(
        providers = providers,
        // Read per request rather than captured, so changing the setting takes effect at once
        // instead of at the next process start.
        policySource = { preferences.getInsightPolicy() }
    )

    @Provides
    @Singleton
    fun provideDefaultInsightPolicy(): InsightPolicy = InsightPolicy.AUTO
}
