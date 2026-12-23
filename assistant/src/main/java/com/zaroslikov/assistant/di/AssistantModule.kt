package com.zaroslikov.assistant.di

import android.content.Context
import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.engine.AssistantContextLoader
import com.zaroslikov.assistant.engine.ProjectContextSource
import com.zaroslikov.assistant.engine.AssistantEngine
import com.zaroslikov.assistant.engine.RuleBasedAssistantEngine
import com.zaroslikov.assistant.speech.AndroidSpeechInput
import com.zaroslikov.assistant.speech.AndroidSpeechOutput
import com.zaroslikov.assistant.speech.SpeechOutput
import com.zaroslikov.assistant.speech.SpeechInput
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ViewModelScoped
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AssistantEngineModule {

    @Binds
    abstract fun bindContextSource(impl: AssistantContextLoader): ProjectContextSource

    /** Для чата зарегистрирован самостоятельный NLU без альтернативного профиля. */
    @Binds
    @Singleton
    abstract fun bindAssistantEngine(impl: RuleBasedAssistantEngine): AssistantEngine
}

@Module
@InstallIn(ViewModelComponent::class)
object AssistantSpeechModule {

    /** Свой распознаватель на каждый экран чата: освобождается вместе с ViewModel. */
    @Provides
    @ViewModelScoped
    fun provideSpeechInput(@ApplicationContext context: Context, packs: PackAccess): SpeechInput =
        AndroidSpeechInput(context, packs)

    @Provides
    @ViewModelScoped
    fun provideSpeechOutput(@ApplicationContext context: Context, packs: PackAccess): SpeechOutput =
        AndroidSpeechOutput(context, packs)
}
