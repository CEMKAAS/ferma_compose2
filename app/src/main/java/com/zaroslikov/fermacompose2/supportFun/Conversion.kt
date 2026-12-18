package com.zaroslikov.fermacompose2.supportFun

import com.zaroslikov.domain.inProjectUnits as sharedInProjectUnits
import com.zaroslikov.domain.projectUnit as sharedProjectUnit
import com.zaroslikov.domain.convertSize as sharedConvertSize
import com.zaroslikov.domain.convertWeight as sharedConvertWeight
import com.zaroslikov.domain.convertVolume as sharedConvertVolume
import com.zaroslikov.domain.models.dto.shared.DomainCountSuffix
import com.zaroslikov.domain.models.dto.shared.DomainTitleCountSuffix
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainSettings
import kotlin.collections.component1
import kotlin.collections.component2

fun Double.conversation(suffix: Suffix, baseSuffix: Suffix): Double {
    return when (baseSuffix) {
        Suffix.GRAM, Suffix.KILOGRAM, Suffix.TONS -> this.convertWeight(suffix, baseSuffix)
        Suffix.MILLILITRES, Suffix.LITERS, Suffix.CUBIC_METERS -> this.convertVolume(
            suffix,
            baseSuffix
        )

        Suffix.MILLIMETERS, Suffix.CENTIMETERS, Suffix.METERS -> this.convertSize(
            suffix,
            baseSuffix
        )

        else -> 0.0
    }
}

fun Double.conversation2(suffix: Suffix, baseSuffix: Suffix, settingsSuffix: Suffix): Double {
    return when (baseSuffix) {
        Suffix.GRAM, Suffix.KILOGRAM, Suffix.TONS -> this.convertWeight(suffix, settingsSuffix)
        Suffix.MILLILITRES, Suffix.LITERS, Suffix.CUBIC_METERS -> this.convertVolume(
            suffix,
            settingsSuffix
        )

        Suffix.MILLIMETERS, Suffix.CENTIMETERS, Suffix.METERS -> this.convertSize(
            suffix,
            settingsSuffix
        )

        Suffix.PIECES, Suffix.UNITS, Suffix.HEADS -> this

        else -> 0.0
    }
}

fun Double.conversation22(suffix: Suffix, baseSuffix: Suffix, settings: DomainSettings): Double {
    return when (baseSuffix) {
        Suffix.GRAM, Suffix.KILOGRAM, Suffix.TONS ->
            this.convertWeight(suffix, settings.weightSuffix)

        Suffix.MILLILITRES, Suffix.LITERS, Suffix.CUBIC_METERS ->
            this.convertVolume(suffix, settings.volumeSuffix)

        Suffix.MILLIMETERS, Suffix.CENTIMETERS, Suffix.METERS ->
            this.convertSize(suffix, settings.linearSuffix)

        Suffix.PIECES, Suffix.UNITS, Suffix.HEADS -> this

        else -> 0.0
    }
}

fun Double.conversation3(suffix: Suffix, settings: DomainSettings): Double =
    sharedInProjectUnits(suffix, settings)

fun Suffix.conversation4(settings: DomainSettings): Suffix =
    sharedProjectUnit(settings)

fun resolveSuffix(
    items: List<DomainTitleCountSuffix>,
    settings: DomainSettings
): Suffix =
    when (items.first().suffix) {
        Suffix.GRAM, Suffix.KILOGRAM, Suffix.TONS -> settings.weightSuffix
        Suffix.MILLILITRES, Suffix.LITERS, Suffix.CUBIC_METERS -> settings.volumeSuffix
        Suffix.MILLIMETERS, Suffix.CENTIMETERS, Suffix.METERS -> settings.linearSuffix
        else -> items.first().suffix
    }

fun Double.convertSize(from: Suffix, to: Suffix): Double =
    sharedConvertSize(from, to)

fun Double.convertWeight(from: Suffix, to: Suffix): Double =
    sharedConvertWeight(from, to)

fun Double.convertWeightDay(from: Suffix, to: Suffix): Double {
    val result = when (from) {
        Suffix.GRAM_DAY -> when (to) {
            Suffix.GRAM_DAY -> this
            Suffix.KILOGRAM_DAY -> (this / 1000)
            Suffix.TONS_DAY -> (this / 1000000)
            else -> 0.0
        }

        Suffix.KILOGRAM_DAY -> when (to) {
            Suffix.GRAM_DAY -> this * 1000
            Suffix.KILOGRAM_DAY -> this
            Suffix.TONS_DAY -> (this / 1000)
            else -> 0.0
        }

        Suffix.TONS_DAY -> when (to) {
            Suffix.GRAM_DAY -> (this * 1000000)
            Suffix.KILOGRAM_DAY -> (this * 1000)
            Suffix.TONS_DAY -> this
            else -> 0.0
        }

        else -> 0.0
    }
    return result
}


fun Double.convertVolume(from: Suffix, to: Suffix): Double =
    sharedConvertVolume(from, to)


 fun List<DomainCountSuffix>.build(
    settings: DomainSettings
): List<DomainCountSuffix> {
    return this.groupBy { it.suffix.conversation4(settings) }
        .map { (suffix, items) ->
            val totalCount = items.sumOf {
                it.count.conversation3(it.suffix, settings)
            }
            DomainCountSuffix(
                count = totalCount,
                suffix = suffix
            )
        }
}
