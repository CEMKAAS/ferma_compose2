@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.start.aboutApp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zaroslikov.fermacompose2.BuildConfig
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.TopAppBarNew
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.blue_19
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.desing.theme.red_16
import com.zaroslikov.desing.theme.red_17
import com.zaroslikov.desing.theme.red_18
import com.zaroslikov.desing.theme.red_3
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.CardNewWithTitle
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.desing.components.TextMiniCard
import com.zaroslikov.desing.components.modifierScreen
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.desing.theme.white
import java.sql.Date
import java.text.SimpleDateFormat
import java.util.Locale
import androidx.core.net.toUri
import com.zaroslikov.desing.theme.red_7
import com.zaroslikov.desing.theme.vkColor
import io.appmetrica.analytics.AppMetrica

object AboutAppDestination : NavigationDestination {
    override val route = "About_App"
    override val titleRes = R.string.app_name
}

@Composable
fun AboutAppScreen(
    onNavigateBack: () -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBarNew(
                title = stringResource(R.string.about_app_screen_title),
                navigateBack = onNavigateBack,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        AboutAppContainer(modifier = Modifier.modifierScreen(innerPadding))
    }
}

@Composable
private fun AboutAppContainer(
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        MainCard()
        HelpUsCard()
        ContactCard()
        LoveCard()
    }
}

@Composable
private fun MainCard() {
    val buildDate = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        .format(Date(BuildConfig.BUILD_TIME))

    CardFieldNew {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_log),
                contentDescription = null,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .size(80.dp)
                    .border(1.dp, color = fermaColors.container(ghostly_white), shape = RoundedCornerShape(10.dp))
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = stringResource(R.string.app_name), style = text_16, color = fermaColors.text)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextMiniCard(
                        BuildConfig.VERSION_NAME,
                        textColor = fermaColors.foreground(green_9),
                        backgroundColor = fermaColors.container(price_green_2)
                    )
                    Text("•", style = text_12, color = fermaColors.secondaryText)
                    Text(buildDate, style = text_12, color = fermaColors.secondaryText)
                }
                Text(
                    stringResource(R.string.about_app_screen_developer_zaroslikov),
                    style = text_12,
                    color = fermaColors.secondaryText
                )
            }
        }
    }
}

@Composable
private fun HelpUsCard() {
    CardNewWithTitle(
        titleRes = R.string.about_app_screen_help_us_title
    ) {
        Text(
            stringResource(R.string.about_app_screen_help_us_text),
            style = text_14,
            color = fermaColors.foreground(marengo),
            textAlign = TextAlign.Justify
        )
    }
}

@Composable
private fun ContactCard() {
    val context = LocalContext.current
    CardNewWithTitle(
        titleRes = R.string.about_app_screen_contacts
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val email = stringResource(R.string.about_app_screen_email_website)
            val emailError = stringResource(R.string.about_app_screen_email_error_s).format(email)
            Contact(
                titleRes = R.string.about_app_screen_email,
                supportText = email,
                icon = R.drawable.baseline_email_24,
                color = red_7,
                colorIcon = white
            ) {
                AppMetrica.reportEvent("Переход в почту")
                val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:")
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
                }

                if (emailIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(emailIntent)
                } else {
                    val clipboard =
                        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = ClipData.newPlainText("Email", email)
                    clipboard.setPrimaryClip(clip)

                    Toast.makeText(
                        context,
                        emailError,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            /*Contact(
                titleRes = R.string.about_app_screen_telegram,
                supportText = "@myfarmingapp",
                icon = R.drawable.ic_telegram,
                color = fermaColors.foreground(blue_19),
                colorIcon = white
            ) {
                AppMetrica.reportEvent("Переход в телеграмм")
            }*/
            val vkWebsite = stringResource(R.string.about_app_screen_vk_website_url)
            val vkVideoWebsite = stringResource(R.string.about_app_screen_vk_video_website_url)
            Contact(
                titleRes = R.string.about_app_screen_vk,
                supportText = stringResource(R.string.about_app_screen_vk_website),
                icon = R.drawable.vk_logo_white,
                color = vkColor,
                colorIcon = white
            ) {
                val intent = Intent(Intent.ACTION_VIEW, vkWebsite.toUri())
                context.startActivity(intent)
                AppMetrica.reportEvent("Переход в группу ВК")
            }
            Contact(
                titleRes = R.string.about_app_screen_vk_video,
                supportText = stringResource(R.string.about_app_screen_vk_video_website),
                icon = R.drawable.icon_vk_video,
                color = vkColor,
                colorIcon = white
            ) {
                val intent = Intent(Intent.ACTION_VIEW, vkVideoWebsite.toUri())
                context.startActivity(intent)
                AppMetrica.reportEvent("Переход на видеоуроки")
            }
        }
    }
}

@Composable
private fun Contact(
    @StringRes titleRes: Int,
    supportText: String,
    @DrawableRes icon: Int,
    color: Color,
    colorIcon: Color,
    /*borderColor: Color,
    containerColor: Color,*/
    onClick: () -> Unit
) {
    BorderCard(
        borderColor = fermaColors.border,
        containerColor = fermaColors.container(ghostly_white),
        padding = PaddingValues(12.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconTransaction2(
                    sizeCard = 36.dp,
                    icon = icon,
                    iconColor = colorIcon,
                    boxColor = color
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(stringResource(titleRes), style = text_16, color = fermaColors.text)
                    Text(supportText, style = text_12, color = fermaColors.secondaryText)
                }
            }
            Icon(
                painterResource(R.drawable.baseline_chevron_right_24),
                contentDescription = null,
                tint = fermaColors.inactive
            )
        }
    }
}

@Composable
private fun LoveCard() {
    BorderCard(
        borderColor = fermaColors.container(red_16),
        containerColor = fermaColors.container(red_3),
        padding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                stringResource(R.string.about_app_screen_love_part_1),
                style = text_14,
                color = fermaColors.foreground(red_17)
            )
            Icon(
                painterResource(R.drawable.baseline_favorite_24), contentDescription = null,
                tint = fermaColors.foreground(red_18),
                modifier = Modifier
                    .padding(horizontal = 8.dp)
            )
            Text(
                stringResource(R.string.about_app_screen_love_part_2),
                style = text_14,
                color = fermaColors.foreground(red_17)
            )
        }
    }
}