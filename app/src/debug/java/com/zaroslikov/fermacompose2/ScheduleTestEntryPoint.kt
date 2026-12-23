package com.zaroslikov.fermacompose2

import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.engine.AssistantEngine
import com.zaroslikov.assistant.data.history.ChatMemory
import com.zaroslikov.assistant.engine.CommandExecutor
import com.zaroslikov.assistant.engine.ProjectContextSource
import com.zaroslikov.calendar.domain.CalendarBackupRepository
import com.zaroslikov.calendar.domain.CalendarRepository
import com.zaroslikov.domain.repository.ProjectRepository
import com.zaroslikov.domain.repository.SettingsRepository
import com.zaroslikov.todo.domain.repository.TodoBackupRepository
import com.zaroslikov.todo.domain.repository.TodoListRepository
import com.zaroslikov.todo.domain.repository.TodoTaskRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Только debug. Тест чата использует те же привязки и базы, что и приложение. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ScheduleTestEntryPoint {
    fun projects(): ProjectRepository
    fun settings(): SettingsRepository
    fun lists(): TodoListRepository
    fun tasks(): TodoTaskRepository
    fun events(): CalendarRepository
    fun todoBackup(): TodoBackupRepository
    fun calendarBackup(): CalendarBackupRepository
    fun engine(): AssistantEngine
    fun packs(): PackAccess
    fun chatMemory(): ChatMemory
    fun executor(): CommandExecutor
    fun contextSource(): ProjectContextSource
}
