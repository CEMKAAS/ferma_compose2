package com.zaroslikov.crm.domain.repository

import com.zaroslikov.crm.domain.model.DomainCrmBackup

interface CrmBackupRepository {

    /** Четыре таблицы данных CRM. Локальный журнал операций в копию не входит. */
    suspend fun export(): DomainCrmBackup

    /**
     * Очищает CRM-таблицы и записывает [backup] в одной транзакции. Берутся только строки
     * проектов из [projectIds] (проекты того же бэкапа); дубликаты и висячие ссылки отбрасываются.
     */
    suspend fun import(backup: DomainCrmBackup, projectIds: Set<Long>)

    /** Удаляет журнал, клиентов и задачи проекта. Контакты и взаимодействия уходят каскадом. */
    suspend fun deleteForProject(idPT: Long)

    suspend fun clearAll()
}
