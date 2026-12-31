package com.zaroslikov.desing.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import kotlinx.coroutines.launch

@Composable
fun TitleAndText(
    modifier: Modifier = Modifier,
    @StringRes intString: Int,
    valueString: String
) {
    Row(
        modifier = modifier
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            modifier = modifier.padding(end = 3.dp),
            text = stringResource(intString),
        )
        Text(
            text = valueString,
        )
    }

}

@Composable
fun IconAndText(
    modifier: Modifier = Modifier,
    iconRes: Int,
    valueString: String,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    textStyle: TextStyle = text_14
) {
    Row(
        modifier = modifier
            .padding(bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = horizontalArrangement
    ) {
        Icon(
            painter = painterResource(iconRes), contentDescription = null,
            modifier = Modifier.padding(end = 5.dp)
        )
        Text(
            text = valueString,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle
        )
    }
}

@Composable
fun IconAndTextNew(
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int,
    valueString: String,
    iconColor: Color,
    iconSize: Dp = 16.dp,
    textColor: Color = fermaColors.foreground(marengo),
    textStyle: TextStyle = text_14
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(iconRes), contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = iconColor
        )
        Text(
            text = valueString,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle,
            color = textColor
        )
    }
}


@Composable
fun IconAndTextMore(
    modifier: Modifier = Modifier,
    iconRes: Int,
    valueString: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconAndText(
            iconRes = iconRes,
            valueString = valueString
        )
        IconButton(
            onClick = onClick
        ) {
            Icon(
                painter = painterResource(R.drawable.baseline_read_more_24),
                contentDescription = null,
            )
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextAndIconRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.SpaceBetween,
    title: String = "",
    titleStyle: TextStyle = text_16,
    @StringRes intTooltip: Int? = null,
    @StringRes intRes: Int? = null,
    value: String = "",
    color: Color = Color.Unspecified,
    iconRes: Int = R.drawable.icon_info,
    isShowIcon: Boolean = false,
    isShowValue: Boolean = true,
    onClick: () -> Unit = {},
    iconResEnd: Int? = null,
    onClickIconEnd: () -> Unit = {},
    isTooltipShow: Boolean = false
) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                modifier = Modifier.wrapContentWidth(Alignment.Start),
                text = if (intRes != null) stringResource(intRes) else title,
                style = titleStyle,
            )
            if (isShowIcon) {
                Icon(
                    painterResource(iconRes), contentDescription = null,
                    modifier =
                        Modifier
                            .size(18.dp)
                            .padding(start = 3.dp)
                            .clickable { onClick() }
                )
            }
            if (isTooltipShow && intTooltip != null)
                TooltipBox(
                    modifier = Modifier
                        .size(18.dp)
                        .padding(start = 3.dp),
                    positionProvider = TooltipDefaults.rememberRichTooltipPositionProvider(),
                    tooltip = {
                        RichTooltip {
                            Text(
                                text = stringResource(intTooltip),
                                style = text_14
                            )
                        }
                    },
                    state = tooltipState
                ) {
                    IconButton(onClick = { scope.launch { tooltipState.show() } }) {
                        Icon(
                            painterResource(iconRes), contentDescription = null
                        )
                    }
                }
        }
        if (isShowValue) {
            Box(
                modifier = Modifier.weight(0.5f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = value,
                    style = textBold_16,
                    textAlign = TextAlign.Center,
                    color = color
                )
            }
        }
        if (iconResEnd != null) {
            Icon(
                painterResource(iconResEnd), contentDescription = null,
                modifier =
                    Modifier
                        .size(18.dp)
                        .clickable { onClickIconEnd() }
            )
        }

    }
}

@Composable
fun TextAndIcon(
    modifier: Modifier = Modifier,
    iconRes: Int,
    title: String = "",
    @StringRes intRes: Int? = null
) {
    Text(
        text = if (intRes != null) stringResource(intRes) else title,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = textBold_16
    )
    Icon(
        painterResource(iconRes), contentDescription = null,
        modifier = Modifier.padding(end = 5.dp)
    )
}


@Composable
fun TextLine(
    modifier: Modifier = Modifier,
    textStyle: TextStyle = textBold_20,
    valueString: String,
    maxLines: Int = 1
) {
    Text(
        modifier = modifier,
        text = valueString,
        style = textStyle,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Start
    )
}
