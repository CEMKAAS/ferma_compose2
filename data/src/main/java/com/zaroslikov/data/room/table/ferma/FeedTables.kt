package com.zaroslikov.data.room.table.ferma

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix

@Entity(
    tableName = "feed_batch",
    foreignKeys = [ForeignKey(
        entity = ProjectTable::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("projectId"), Index(value = ["legacyId"], unique = true)]
)
data class FeedBatchTable(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val name: String,
    val quantity: Double,
    val suffix: Suffix,
    val cost: Double,
    val currency: Suffix,
    val created: String,
    val legacyId: Long? = null
)

@Entity(
    tableName = "feed_ingredient",
    foreignKeys = [ForeignKey(
        entity = FeedBatchTable::class,
        parentColumns = ["id"],
        childColumns = ["batchId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("batchId"), Index("writeOffId"), Index("origin", "sourceId")]
)
data class FeedIngredientTable(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val writeOffId: Long?,
    val sourceId: Long?,
    val title: String,
    val origin: ProductOrigin,
    val suffix: Suffix,
    val amount: Double,
    val quantity: Double,
    val cost: Double,
    val allocated: Double
)

@Entity(
    tableName = "feed_plan",
    foreignKeys = [ForeignKey(
        entity = FeedBatchTable::class,
        parentColumns = ["id"],
        childColumns = ["batchId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("next")]
)
data class FeedPlanTable(
    @PrimaryKey val batchId: Long,
    val payload: String,
    val next: String?,
    val warning: String?
)

@Entity(
    tableName = "feed_consumption",
    foreignKeys = [ForeignKey(
        entity = FeedBatchTable::class,
        parentColumns = ["id"],
        childColumns = ["batchId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["batchId", "token"], unique = true), Index("writeOffId")]
)
data class FeedConsumptionTable(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val token: String,
    val planned: String?,
    val actual: String,
    val quantity: Double,
    val cost: Double,
    val disposal: Boolean,
    val writeOffId: Long? = null
)

@Entity(
    tableName = "feed_share",
    primaryKeys = ["consumptionId", "animalId"],
    foreignKeys = [ForeignKey(
        entity = FeedConsumptionTable::class,
        parentColumns = ["id"],
        childColumns = ["consumptionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("animalId")]
)
data class FeedShareTable(
    val consumptionId: Long,
    val animalId: Long,
    val name: String,
    val heads: Int,
    val quantity: Double,
    val cost: Double,
    val charged: Double
)
