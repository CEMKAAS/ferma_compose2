package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*

/** Те же действия для обычного экрана и прокручиваемых форм с крупным шрифтом. */
internal fun SemanticsNodeInteraction.reveal(): SemanticsNodeInteraction {
    val ancestors = generateSequence(fetchSemanticsNode().parent) { it.parent }
    return if (ancestors.any { it.config.contains(SemanticsActions.ScrollBy) }) performScrollTo() else this
}

internal fun SemanticsNodeInteractionsProvider.revealStockRow(text: String) {
    onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
}
