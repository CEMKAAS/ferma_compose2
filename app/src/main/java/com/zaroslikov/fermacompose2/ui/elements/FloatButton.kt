@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.zaroslikov.fermacompose2.ui.elements

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.FabMenuEntries
import com.zaroslikov.desing.components.FabMenuEntry
import com.zaroslikov.desing.components.NeonToggleFloatingActionButton
import com.zaroslikov.domain.models.enums.AnimalCountVersion
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toDrawRes
import com.zaroslikov.fermacompose2.supportFun.toResId

@OptIn(ExperimentalAnimationApi::class)
@SuppressLint("RememberInComposition")
@Composable
fun FabMenu2(
    isListEmpty: Boolean,
    items: List<AnimalCountVersion> = listOf(
        AnimalCountVersion.KILL,
        AnimalCountVersion.EXPENSES,
        AnimalCountVersion.WRITE_OFF,
        AnimalCountVersion.SALE,
        AnimalCountVersion.ADD
    ),
    onClick: (AnimalCountVersion) -> Unit
) {
    FabMenuEntries(
        items = items.map { item ->
            FabMenuEntry(
                title = stringResource(item.toResId()),
                iconRes = item.toDrawRes(),
                colors = item.toColorList(),
                onClick = { onClick(item) }
            )
        }
    )
}

@SuppressLint("RememberInComposition")
@Composable
fun FabMenu3(
    isListEmpty: Boolean,
    onClick: (Pair<AnimalCountVersion, Boolean>) -> Unit
) {
    val items =
        listOf(
            Triple(R.drawable.icons8__meat60, R.string.button_kill, AnimalCountVersion.KILL),
            Triple(
                R.drawable.baseline_add_shopping_cart_24, R.string.button_expenses,
                AnimalCountVersion.EXPENSES
            ),
            Triple(
                R.drawable.baseline_edit_note_24, R.string.button_write_off,
                AnimalCountVersion.WRITE_OFF
            ),
            Triple(R.drawable.baseline_add_card_24, R.string.button_sale, AnimalCountVersion.SALE),
            Triple(DesingR.drawable.icon_add, DesingR.string.button_add, AnimalCountVersion.ADD)
        )
    var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }
    val focusRequester = FocusRequester()
    FloatingActionButtonMenu(
        expanded = fabMenuExpanded,
        button = {
            NeonToggleFloatingActionButton(
                checked = fabMenuExpanded,
                onCheckedChange = { fabMenuExpanded = !fabMenuExpanded }
            )
            /* ToggleFloatingActionButton(
                 modifier =
                     Modifier
                         .semantics {
                             traversalIndex = -1f
                             stateDescription =
                                 if (fabMenuExpanded) "Expanded" else "Collapsed"
                             contentDescription = "Toggle menu"
                         }
                         .animateFloatingActionButton(
                             visible = isListEmpty || fabMenuExpanded,
                             alignment = Alignment.BottomEnd,
                         )
                         .focusRequester(focusRequester),
                 checked = fabMenuExpanded,
                 onCheckedChange = { fabMenuExpanded = !fabMenuExpanded },
             ) {
                 val imageVector by remember {
                     derivedStateOf {
                         if (checkedProgress > 0.5f) DesingR.drawable.baseline_clear_24 else DesingR.drawable.icon_add

                     }
                 }
                 Icon(
                     painter = painterResource(imageVector),
                     contentDescription = null,
                     modifier = Modifier.animateIcon({ checkedProgress }),
                 )
             }*/
        },
        content = {
            items.forEachIndexed { i, item ->
                FloatingActionButtonMenuItem(
                    modifier =
                        Modifier
                            .semantics {
                                isTraversalGroup = true
                                if (i == items.size - 1) {
                                    customActions =
                                        listOf(
                                            CustomAccessibilityAction(
                                                label = "Close menu",
                                                action = {
                                                    fabMenuExpanded = false
                                                    true
                                                }
                                            )
                                        )
                                }
                            }
                            .then(
                                if (i == 0) {
                                    Modifier.onKeyEvent {
                                        if (
                                            it.type == KeyEventType.KeyDown &&
                                            (it.key == Key.DirectionUp ||
                                                    (it.isShiftPressed && it.key == Key.Tab))
                                        ) {
                                            focusRequester.requestFocus()
                                            return@onKeyEvent true
                                        }
                                        return@onKeyEvent false
                                    }
                                } else Modifier
                            ),
                    onClick = {
                        onClick(item.third to (i == 0))
                        fabMenuExpanded = false
                    },
                    icon = { Icon(painterResource(item.first), contentDescription = null) },
                    text = { Text(stringResource(item.second)) },
                )
            }
        }
    )
}
