"""Добавляет сценарии к незатронутому BasicTrialChatTest только в копии для тестового APK."""
from pathlib import Path
import hashlib
import json

HERE = Path(__file__).resolve().parent
WORK = Path('build/b272/ui')
TEST = Path('assistant/src/androidTest/java/com/zaroslikov/assistant/ui/chat/BasicTrialChatTest.kt')
assert WORK.resolve().parent == (Path.cwd() / 'build/b272').resolve() and __debug__
settings = json.loads((HERE / 'settings.json').read_bytes())
assert hashlib.sha256(TEST.read_bytes()).hexdigest() == settings['initial_tests'][TEST.as_posix()]
extra = '''
    @Test fun fullProductionExampleSendsImmediately() {
        open(basic = false)
        visible("Добавь 10 литров молока").performClick()
        val id = pending(previous = null)
        visible("Продукция: Молоко")
        visible("10 л")
        capture("full-production.png")
        cancel(id)
    }

    @Test fun fullSaleExampleSendsImmediately() {
        open(basic = false)
        visible("Продал 30 яиц по 10 рублей").performClick()
        val id = pending(previous = null)
        visible("Продажа: Яйца")
        visible("30 шт")
        visible("10 ₽")
        visible("300 ₽")
        capture("full-sale.png")
        cancel(id)
    }

    @Test fun fullFreeTextKeepsBatchTotal() {
        open(basic = false)
        val id = send("Продажа за вчера: 3 л молока. Всего получено 255 ₽")
        visible("Продажа: Молоко")
        visible("3 л")
        visible("85 ₽")
        visible("255 ₽")
        visible("вчера")
        capture("full-total.png")
        cancel(id)
    }

    @Test fun trialFreeTextKeepsProductionAmount() {
        open()
        val id = send("Продукция за смену — 20 штук яиц")
        visible("Продукция: Яйца")
        visible("20 шт")
        capture("trial-production.png")
        cancel(id)
    }

    @Test fun dateIsNotAPriceBasisInFullMode() = askAboutPrice(false)
    @Test fun dateIsNotAPriceBasisInTrialMode() = askAboutPrice(true)

    private fun askAboutPrice(basic: Boolean) {
        open(basic)
        val text = "Запиши продажу за вчера, 4 л молока, стоимость 320 рублей"
        val initial = vm.state.value.messages.size
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.onNodeWithContentDescription("Отправить").assertIsEnabled().performClick()
        compose.waitUntil(15_000) {
            val state = vm.state.value
            !state.isThinking && state.messages.size >= initial + 2
        }
        visible("Это цена за единицу или за всё?")
        compose.onNodeWithText("Записать").assertDoesNotExist()
        assertEquals(null, vm.state.value.pendingMessageId)
        assertTrue(farm.writes.isEmpty())
        capture(if (basic) "trial-clarify.png" else "full-clarify.png")
    }
'''
build = WORK / 'assistant/build.gradle.kts'
assert build.is_file()
original = Path('assistant/build.gradle.kts').read_text(encoding='utf8')
for item in ['data', 'assistant:llm']:
    ref = f'    androidTestImplementation(project(":{item}"))\n'
    assert original.count(ref) == 1
    original = original.replace(ref, '')
build.write_text(original, encoding='utf8', newline='\n')
target = WORK / TEST
target.parent.mkdir(parents=True, exist_ok=True)
text = TEST.read_text(encoding='utf8')
assert text.count('    private fun visible(') == 1
text = text.replace('    private fun visible(', extra + '\n    private fun visible(')
text = text.replace('KnownProduct("Зерно", Suffix.KILOGRAM)',
                    'KnownProduct("Зерно", Suffix.KILOGRAM), KnownProduct("Молоко", Suffix.LITERS)')
text = text.replace('basic271', 'basic272')
if (HERE / 'after.json').exists():
    # Финальные файлы не могут быть снимками предварительной проверки.
    assert text.count('cache.resolve(name)') == 1
    text = text.replace('cache.resolve(name)', 'cache.resolve("after-$name")')
target.write_text(text, encoding='utf8', newline='\n')
assert list((WORK/'assistant/src/androidTest').rglob('*.kt')) == [target]
print(target.name, hashlib.sha256(target.read_bytes()).hexdigest(), text.count('@Test fun'))

