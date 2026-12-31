package com.zaroslikov.fermacompose2.ui.elements

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.rememberAsyncImagePainter
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.fermacompose2.ui.elements.icon.drawableRes
import java.io.File

@Composable
fun ProjectIcon(
    modifier: Modifier = Modifier,
    sizeCard: Dp = 40.dp,
    imagePath: String?,
    currentIcon: AppIcon,
    color: Color,
    isArchive: Boolean = false
) {
    val painter = when {
        imagePath != null -> rememberAsyncImagePainter(File(imagePath))
        else -> painterResource(currentIcon.drawableRes)
    }

    val colorFilter = when {
        isArchive && imagePath != null -> ColorFilter.tint(Color.Gray, BlendMode.Saturation)
        isArchive && imagePath == null -> ColorFilter.tint(Color.Gray, BlendMode.SrcIn)
        imagePath == null && fermaColors.isDark -> ColorFilter.tint(fermaColors.text)
        else -> null
    }

    val background = if (isArchive) fermaColors.container(ghostly_white) else fermaColors.container(color)

    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(sizeCard)
            .clip(shape)
            .background(color = background, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = colorFilter,
            modifier = Modifier
                .then(
                    if (imagePath == null) Modifier.size(sizeCard * 0.75f) else Modifier
                )
        )
    }
}
