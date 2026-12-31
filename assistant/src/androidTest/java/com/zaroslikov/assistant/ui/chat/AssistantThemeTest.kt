package com.zaroslikov.assistant.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.zaroslikov.assistant.speech.SpeechState
import com.zaroslikov.assistant.ui.components.ChatInputBar
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.desing.theme.green_6
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AssistantThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun themeSwitchRetainsFocusedDraftAndRecolorsSendButton() {
        var dark by mutableStateOf(false)
        compose.setContent {
            FermaCompose2Theme(darkTheme = dark) {
                var draft by remember { mutableStateOf("") }
                ChatInputBar(
                    value = draft,
                    onValueChange = { draft = it },
                    onSend = {},
                    onMic = {},
                    onCancelVoice = {},
                    onPacks = {},
                    onRequestMic = {},
                    micEnabled = false,
                    speech = SpeechState.Idle,
                    dialog = VoiceDialogState.OFF,
                    speechAvailable = false,
                    enabled = true
                )
            }
        }
        val input = compose.onNode(hasSetTextAction())
        val text = "Сколько корма осталось?"
        input.performClick().performTextInput(text)

        fun checkDraftAndButton(expected: Color) {
            input.assertIsFocused().assertTextContains(text)
            val pixels = compose.onNodeWithContentDescription("Отправить")
                .assertIsEnabled().captureToImage().toPixelMap()
            assertTrue((0 until pixels.height).any { y ->
                (0 until pixels.width).any { x -> pixels[x, y].toArgb() == expected.toArgb() }
            })
        }
        checkDraftAndButton(green_6)
        compose.runOnIdle { dark = true }
        checkDraftAndButton(Color(0xFF5EE9B5))
        compose.runOnIdle { dark = false }
        checkDraftAndButton(green_6)
    }
}
