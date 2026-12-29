package com.zaroslikov.data.room.mapper.table

import com.zaroslikov.data.room.table.ferma.RecyclingInterruptionTable
import com.zaroslikov.data.room.table.ferma.RecyclingProductTable
import com.zaroslikov.data.room.table.ferma.RecyclingTable
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingInterruption
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.RecyclingInterruption
import kotlinx.serialization.json.Json

fun DomainRecycling.toRoomMap(): RecyclingTable = RecyclingTable(
    id = id,
    day = day,
    month = month,
    year = year,
    startHour = startHour,
    startMinute = startMinute,
    note = note,
    interruptedAt = interruptedAt,
    interruptionJson = interruption?.let { Json.encodeToString(RecyclingInterruption.serializer(), it) },
    idPT = idPT
)

fun RecyclingTable.toDomainMap(): DomainRecycling = DomainRecycling(
    id = id,
    day = day,
    month = month,
    year = year,
    startHour = startHour,
    startMinute = startMinute,
    note = note,
    interruptedAt = interruptedAt,
    interruption = interruptionJson?.let { Json.decodeFromString(RecyclingInterruption.serializer(), it) },
    idPT = idPT
)

fun DomainRecyclingProduct.toRoomMap(): RecyclingProductTable = RecyclingProductTable(
    id = id,
    recyclingId = recyclingId,
    title = title,
    count = count,
    countSuffix = countSuffix,
    category = category,
    readyDay = readyDay,
    readyMonth = readyMonth,
    readyYear = readyYear,
    readyHour = readyHour,
    readyMinute = readyMinute,
    isCompleted = isCompleted,
    addId = addId,
    manualReceipt = manualReceipt,
    unitPrice = unitPrice,
    useRelativeTime = useRelativeTime,
    idPT = idPT
)

fun RecyclingProductTable.toDomainMap(): DomainRecyclingProduct = DomainRecyclingProduct(
    id = id,
    recyclingId = recyclingId,
    title = title,
    count = count,
    countSuffix = countSuffix,
    category = category,
    readyDay = readyDay,
    readyMonth = readyMonth,
    readyYear = readyYear,
    readyHour = readyHour,
    readyMinute = readyMinute,
    isCompleted = isCompleted,
    addId = addId,
    manualReceipt = manualReceipt,
    unitPrice = unitPrice,
    useRelativeTime = useRelativeTime,
    idPT = idPT
)

fun DomainRecyclingInterruption.toRoomMap() = RecyclingInterruptionTable(
    id = id,
    idPT = idPT,
    recyclingId = recyclingId,
    endedCurrentCycle = endedCurrentCycle
)

fun RecyclingInterruptionTable.toDomainMap() = DomainRecyclingInterruption(
    id = id,
    idPT = idPT,
    recyclingId = recyclingId,
    endedCurrentCycle = endedCurrentCycle
)
