"""Отдельная проверка внешних операций на открытых примерах с данными в памяти."""
from pathlib import Path
import json
import shutil
import sys
from experiment import HERE, OLD, MODES, TESTS, rows, read_raw, sha


# Используется только для семи открытых реплик, которые затрагивают другие операции.
# Исходный измеритель и все его журналы остаются неизменными.
def probe():
    text = (HERE / 'FirstCardProbe.kt').read_text(encoding='utf8')
    text = text.replace('class FirstCardProbe', 'class ServiceProbe').replace('basic272-run', 'basic272-services')
    text = text.replace('import androidx.lifecycle.SavedStateHandle', '''import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.flowOf
import com.zaroslikov.assistant.engine.ScheduleService
import com.zaroslikov.domain.models.dto.shared.DomainTitleCountSuffix
import com.zaroslikov.todo.domain.model.DomainTodoList
import com.zaroslikov.todo.domain.model.DomainTodoListSummary''')
    text = text.replace('val sink = Spy()', 'calls.clear()\n        val sink = Spy()')
    text = text.replace('reader = reader, now =', '''reader = reader, schedule = ScheduleService(
            unused(), unused(), unused(), unused(), unused(), unused()), now =''')
    text = text.replace('put("commits", sink.commits)', '''put("commits", sink.commits)
                put("services", calls.joinToString(","))''')
    return text[:text.index('    private inline fun <reified T> unused()')] + '''    private val calls = mutableListOf<String>()

    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            check(args.first() == 271L)
            if (method.name != "unreported") calls += method.name
            when (method.name) {
                "getLists" -> flowOf(listOf(DomainTodoListSummary(
                    DomainTodoList(id = 2L, idPT = 271L, title = "Ферма"), 0, 0, 0)))
                "getIncomeMount" -> flowOf(0.0)
                "getCurrentBalanceWarehouse" -> flowOf(listOf(
                    DomainTitleCountSuffix("Яйца", 31.0, Suffix.PIECES)))
                "getCurrentExpensesWarehouse", "getProductListCategoryIncomeCurrentMonth",
                "getAllSaleItems", "getBrieflyDetailsItemSale", "observe", "observeEvents" -> flowOf(emptyList<Any>())
                "observeCategories" -> flowOf(emptySet<Any>())
                "snapshot" -> "a".repeat(64)
                "unreported" -> emptyList<Any>()
                else -> error("Неожиданный вызов: " + method.name)
            }
        } as T
}
'''


def evaluate(raw, mode):
    expected = dict(G01='getIncomeMount', G02='', G04='', G05='snapshot',
                    G06='observeEvents', G10='getBrieflyDetailsItemSale', M177='getCurrentBalanceWarehouse')
    for r in raw:
        key = r['id']
        print(mode, key, r['services'], r['text'][:92], (r['card'] or {}).get('title'))
        assert r['commits'] == 0 and not r['error'] and r['replies'] == 1
        assert 'commit' not in r['services']
        if mode == 'trial':
            assert not r['services'] and not r['prepared'] and not r['card'] and not r['pending']
            continue
        if expected[key]:
            assert expected[key] in r['services'].split(',')
        is_record = key in ('G02', 'G04', 'G05')
        assert r['pending'] == is_record and r['cards'] == int(is_record)
        if key in ('G02', 'G04'):
            assert len(r['prepared']) == 1 and r['prepared'][0]['op'] == 'other'
            assert ('Зорьк' if key == 'G02' else 'собрал 12 яиц') in r['prepared'][0]['value']
        else:
            assert not r['prepared']
        if key == 'M177':
            assert '31' in r['text'] and 'Яйца' in r['text']


def run(action, project, label):
    assert project in ('base', 'dev', 'next')
    assert project == 'dev' or (project, label) in (('base', 'before'), ('next', 'after'))
    work = Path('build/b272') / project
    folder = work / 'assistant/basic272-services'
    cases = [c for c in rows(OLD/'guards.tsv') if c['id'] in ('G01', 'G02', 'G04', 'G05', 'G06', 'G10')]
    cases += [c for c in rows(HERE/'variants.tsv') if c['id'] == 'M177']
    assert len(cases) == 7
    archive = (Path('build/b272/rounds') / label if project == 'dev' else HERE/'results/services')
    src = work / TESTS / 'ServiceProbe.kt'
    if action != 'verify':
        assert not (HERE/'seal.json').exists()
    if action == 'stage':
        assert not any((archive/f'{label}-{mode}.jsonl').exists() for mode in MODES)
        assert not any(folder.glob('raw-*.jsonl'))
        folder.mkdir(exist_ok=True)
        (folder/'input.tsv').write_text('id\ttext\n'+''.join(c['id']+'\t'+c['text']+'\n' for c in cases),
                                        encoding='utf8', newline='\n')
        shutil.copyfile(OLD/'dev-catalog.tsv', folder/'catalog.tsv')
        src.write_text(probe(), encoding='utf8', newline='\n')
        print(sha(src))
        return
    assert action in ('collect', 'verify')
    for mode in MODES:
        output = archive / f'{label}-{mode}.jsonl'
        if action == 'collect':
            raw = folder / f'raw-{mode}.jsonl'
            evaluate(read_raw(raw, cases, mode), mode)
            assert src.read_bytes() == probe().encode()
            archive.mkdir(exist_ok=True, parents=True)
            with output.open('xb') as f:
                f.write(raw.read_bytes())
            assert sha(raw) == sha(output)
            raw.rename(folder / f'{label}-{mode}.jsonl')
        else:
            evaluate(read_raw(output, cases, mode), mode)


if __name__ == '__main__':
    run(*sys.argv[1:4])
