"""Сверка с отдельным справочником QwenChatTest без доступа к контрольной выборке."""
import argparse
import subprocess

from run_expanded import BUILD, HERE, SEAL, b, compile_jar, f, generate, m, trial


def main(record):
    b.verify(b.ROOT, b.read(SEAL)['files'])
    output = HERE / 'chat-host.json'
    if record:
        assert not output.exists()
    jar = compile_jar(True)
    work = BUILD / 'chat'
    work.mkdir(parents=True, exist_ok=True)
    # В demo два варианта единиц. В тесте чата только яйца, учитываемые поштучно.
    fixtures = b.read(b.RUNTIME)
    fixtures['products'] = [p for p in fixtures['products'] if p['id'] == 'eggs-own']
    assert len(fixtures['products']) == 1
    for key in ('animals', 'buyers', 'categories'):
        fixtures[key] = []
    b.dump(work / 'runtime.json', fixtures)
    command = [*f.command(jar), HERE / 'demo/input.jsonl', work / 'runtime.json', work / 'raw.jsonl']
    with subprocess.Popen(command, stdout=subprocess.PIPE, stdin=subprocess.PIPE, encoding='utf8') as proc:
        try:
            request = m.run.strict_json(proc.stdout.readline())
            assert request['route'] == 'VERB' and list(request['options']) == ['A', 'B']
            if record:
                exe, _ = trial.profile()
                with trial.local_server(exe) as server:
                    call = generate(request, server)
                b.dump(output, dict(request=request, call=call))
            observed = b.read(output)
            assert observed['request'] == request
            call = observed['call']
            assert call['prompt'] == m.render(request['prompt'], m.TEMPLATE)
            answer = trial.choice(request, call)
            assert answer == 'B' and call['response']['input_tokens'] == 106
            proc.stdin.write(answer + '\n')
            proc.stdin.close()
            assert proc.wait(timeout=15) == 0
        finally:
            if proc.poll() is None:
                proc.kill()
    row, = b.rows(work / 'raw.jsonl')
    assert row['raw_command']['missing_slot'] == 'COUNT' and not row['write_executed']
    print('PASS: B, 106, COUNT')


if __name__ == '__main__':
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--record', action='store_true')
    if not __debug__:
        raise RuntimeError('Запускать без оптимизации Python')
    main(args.parse_args().record)
