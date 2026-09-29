package com.zaroslikov.fermacompose2.utils

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Птенцы из «Инкубатора», ждущие своей формы, — тот же приём, что у [QrNavigationManager]
 * для шаблонов: ссылка разбирается при запуске, а форма открывается несколькими экранами
 * позже, когда выбрана ферма и открыт её раздел «Животные».
 *
 * Кладёт `InventoryAppViewModel`, выбор фермы смотрит `FirstViewModel`, страницу
 * «Животные» выбирает `SectionWorkspaceViewModel`, а забирает — `AnimalListViewModel`,
 * открывая форму. Отказ от выбора фермы очищает.
 */
@Singleton
class IncubatorChicksManager @Inject constructor() {
    private var chicks: IncubatorChicks? = null

    fun put(chicks: IncubatorChicks) {
        this.chicks = chicks
    }

    fun peek(): IncubatorChicks? = chicks

    fun consume(): IncubatorChicks? {
        val value = chicks
        chicks = null
        return value
    }

    fun clear() {
        chicks = null
    }
}
