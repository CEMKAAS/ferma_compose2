package com.zaroslikov.data.room.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.zaroslikov.data.room.converter.AnimalCountVersionConverter
import com.zaroslikov.data.room.converter.AnimalSpeciesConverter
import com.zaroslikov.data.room.converter.PregnancyInterruptReasonConverter
import com.zaroslikov.data.room.converter.PregnancyStatusConverter
import com.zaroslikov.data.room.converter.AppIconConverter
import com.zaroslikov.data.room.converter.ProductOriginConverter
import com.zaroslikov.data.room.converter.FinanceCategoryConverter
import com.zaroslikov.data.room.converter.SuffixConverter
import com.zaroslikov.data.room.converter.TemplateTypeConvert
import com.zaroslikov.data.room.converter.TypeEggConvert
import com.zaroslikov.data.room.dao.AddDao
import com.zaroslikov.data.room.dao.AnimalCountDao
import com.zaroslikov.data.room.dao.AnimalDao
import com.zaroslikov.data.room.dao.AnimalHerdDao
import com.zaroslikov.data.room.dao.AnimalPregnancyDao
import com.zaroslikov.data.room.dao.AnimalSizeDao
import com.zaroslikov.data.room.dao.AnimalVaccinationDao
import com.zaroslikov.data.room.dao.AnimalWeightDao
import com.zaroslikov.data.room.dao.AppSettingsDao
import com.zaroslikov.data.room.dao.BookmarkDao
import com.zaroslikov.data.room.dao.ExpensesAnimalDao
import com.zaroslikov.data.room.dao.ExpensesDao
import com.zaroslikov.data.room.dao.FinanceDao
import com.zaroslikov.data.room.dao.IncubatorParametersDao
import com.zaroslikov.data.room.dao.IncubatorTableDao
import com.zaroslikov.data.room.dao.NoteDao
import com.zaroslikov.data.room.dao.ProfileDao
import com.zaroslikov.data.room.dao.ProjectDao
import com.zaroslikov.data.room.dao.CrmSaleDao
import com.zaroslikov.data.room.dao.SaleDao
import com.zaroslikov.data.room.dao.SettingsDao
import com.zaroslikov.data.room.dao.TimeNotificationIncubatorDao
import com.zaroslikov.data.room.dao.TimeNotificationProjectDao
import com.zaroslikov.data.room.dao.WarehouseDao
import com.zaroslikov.data.room.dao.WriteOffDao
import com.zaroslikov.data.room.dao.RecyclingDao
import com.zaroslikov.data.room.dao.TemplateDao
import com.zaroslikov.data.room.table.animal.AnimalCountTable
import com.zaroslikov.data.room.table.animal.AnimalHerdTable
import com.zaroslikov.data.room.table.animal.AnimalPregnancyNoteTable
import com.zaroslikov.data.room.table.animal.AnimalPregnancyTable
import com.zaroslikov.data.room.table.animal.AnimalSizeTable
import com.zaroslikov.data.room.table.animal.AnimalTable
import com.zaroslikov.data.room.table.animal.AnimalVaccinationTable
import com.zaroslikov.data.room.table.animal.AnimalWeightTable
import com.zaroslikov.data.room.table.app.AppSettingsTable
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.ferma.ExpensesAnimalTable
import com.zaroslikov.data.room.table.ferma.ExpensesTable
import com.zaroslikov.data.room.table.incubator.IncubatorParameters
import com.zaroslikov.data.room.table.ferma.NoteTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.data.room.table.ferma.SaleTable
import com.zaroslikov.data.room.table.ferma.TemplateTable
import com.zaroslikov.data.room.table.ferma.WriteOffTable
import com.zaroslikov.data.room.table.ferma.RecyclingTable
import com.zaroslikov.data.room.table.ferma.RecyclingProductTable
import com.zaroslikov.data.room.table.ferma.RecyclingInterruptionTable
import com.zaroslikov.data.room.dao.FarmOperationDao
import com.zaroslikov.data.room.table.ferma.FarmOperationTable
import com.zaroslikov.data.room.dao.FeedDao
import com.zaroslikov.data.room.table.ferma.FeedBatchTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.data.room.table.ferma.FeedPlanTable
import com.zaroslikov.data.room.table.ferma.FeedConsumptionTable
import com.zaroslikov.data.room.table.ferma.FeedShareTable
import com.zaroslikov.data.room.table.incubator.BookmarkTable
import com.zaroslikov.data.room.table.incubator.IncubatorTable
import com.zaroslikov.data.room.table.incubator.TimeNotificationIncubatorTable
import com.zaroslikov.data.room.table.profile.ProfileTable
import com.zaroslikov.data.room.table.project.SettingsTable
import com.zaroslikov.data.room.table.project.TimeNotificationProjectTable

@Database(
    entities = [
        ProjectTable::class,
        SettingsTable::class,
        AddTable::class,
        TemplateTable::class,
        SaleTable::class,
        ExpensesTable::class,
        WriteOffTable::class,
        RecyclingTable::class,
        RecyclingProductTable::class,
        RecyclingInterruptionTable::class,
        FarmOperationTable::class,
        FeedBatchTable::class,
        FeedIngredientTable::class,
        FeedPlanTable::class,
        FeedConsumptionTable::class,
        FeedShareTable::class,
        AnimalHerdTable::class,
        AnimalTable::class,
        AnimalCountTable::class,
        AnimalSizeTable::class,
        AnimalVaccinationTable::class,
        AnimalWeightTable::class,
        AnimalPregnancyTable::class,
        AnimalPregnancyNoteTable::class,
        NoteTable::class,
        ExpensesAnimalTable::class,
        IncubatorTable::class,
        BookmarkTable::class,
        TimeNotificationProjectTable::class,
        TimeNotificationIncubatorTable::class,
        IncubatorParameters::class,
        AppSettingsTable::class,
        ProfileTable::class,
    ],
    version = 22,
    exportSchema = false,
)
@TypeConverters(
    ProductOriginConverter::class,
    FinanceCategoryConverter::class,
    SuffixConverter::class,
    AnimalCountVersionConverter::class,
    TypeEggConvert::class,
    TemplateTypeConvert::class,
    AppIconConverter::class,
    AnimalSpeciesConverter::class,
    PregnancyStatusConverter::class,
    PregnancyInterruptReasonConverter::class
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun addDao(): AddDao
    abstract fun addTemplateDao(): TemplateDao
    abstract fun animalCountDao(): AnimalCountDao
    abstract fun animalDao(): AnimalDao
    abstract fun animalHerdDao(): AnimalHerdDao
    abstract fun animalPregnancyDao(): AnimalPregnancyDao
    abstract fun animalSizeDao(): AnimalSizeDao
    abstract fun animalVaccinationDao(): AnimalVaccinationDao
    abstract fun animalWeightDao(): AnimalWeightDao
    abstract fun expensesAnimalDao(): ExpensesAnimalDao
    abstract fun expensesDao(): ExpensesDao
    abstract fun financeDao(): FinanceDao
    abstract fun noteDao(): NoteDao
    abstract fun projectDao(): ProjectDao
    abstract fun timeNotificationProjectDao(): TimeNotificationProjectDao
    abstract fun saleDao(): SaleDao
    abstract fun crmSaleDao(): CrmSaleDao
    abstract fun warehouseDao(): WarehouseDao
    abstract fun writeOffDao(): WriteOffDao
    abstract fun recyclingDao(): RecyclingDao
    abstract fun farmOperationDao(): FarmOperationDao
    abstract fun feedDao(): FeedDao
    abstract fun settingsDao(): SettingsDao
    abstract fun incubatorTableDao(): IncubatorTableDao
    abstract fun bookmarkTableDao(): BookmarkDao
    abstract fun timeNotificationIncubatorDao(): TimeNotificationIncubatorDao
    abstract fun incubatorParametersDao(): IncubatorParametersDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun profileTableDao(): ProfileDao

    companion object {
        @Volatile
        var Instance: AppDatabase? = null
    }
}
