#!/usr/bin/env python3
"""Exercise the git push retry wrapper against transient and permanent errors."""
import os
from pathlib import Path
import stat
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / '.github/scripts/git_push_retry.sh'


def make_mock_git(directory: Path, script_body: str) -> Path:
    mock = directory / 'git'
    mock.write_text('#!/usr/bin/env bash\nset -euo pipefail\n' + script_body)
    mock.chmod(mock.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
    return mock


def run_wrapper(args, mock_git: Path, state_file: Path, attempts: str = '4'):
    env = os.environ.copy()
    env['REAL_GIT'] = str(mock_git)
    env['MOCK_STATE'] = str(state_file)
    env['GIT_PUSH_RETRY_BASE_DELAY'] = '0'
    env['GIT_PUSH_RETRY_ATTEMPTS'] = attempts
    return subprocess.run(
        [str(SCRIPT), *args],
        capture_output=True,
        text=True,
        env=env,
        check=False,
    )


with tempfile.TemporaryDirectory() as temp:
    tmp = Path(temp)

    # 1. Transient `(failed)` on refs/notes/ push succeeds on retry (including after -C flag).
    state1 = tmp / 'state1'
    mock1 = make_mock_git(tmp, '''
count=0
[[ -f "$MOCK_STATE" ]] && count="$(cat "$MOCK_STATE")"
count=$((count + 1))
echo "$count" > "$MOCK_STATE"
if [[ $count -lt 3 ]]; then
  echo "To https://github.com/example/repo" >&2
  echo " ! [remote rejected] refs/notes/semantic-release-v1.22.0 -> refs/notes/semantic-release-v1.22.0 (failed)" >&2
  echo "error: failed to push some refs to 'https://github.com/example/repo'" >&2
  exit 1
fi
echo "pushed:$*"
''')
    res1 = run_wrapper(['-C', '/tmp', 'push', '--', 'https://github.com/example/repo', 'refs/notes/semantic-release-v1.22.0'], mock1, state1)
    assert res1.returncode == 0, res1.stderr
    assert state1.read_text().strip() == '3'
    assert 'pushed:-C /tmp push -- https://github.com/example/repo refs/notes/semantic-release-v1.22.0' in res1.stdout
    assert 'retrying in 0s' in res1.stderr

    # 2. Permanent non-fast-forward rejection does not retry.
    state2 = tmp / 'state2'
    mock2 = make_mock_git(tmp, '''
count=0
[[ -f "$MOCK_STATE" ]] && count="$(cat "$MOCK_STATE")"
count=$((count + 1))
echo "$count" > "$MOCK_STATE"
echo " ! [rejected] main -> main (non-fast-forward)" >&2
exit 1
''')
    res2 = run_wrapper(['push', 'origin', 'main'], mock2, state2)
    assert res2.returncode == 1
    assert state2.read_text().strip() == '1'
    assert 'non-fast-forward' in res2.stderr

    # 3. Permanent hook/ruleset rejection does not retry.
    state3 = tmp / 'state3'
    mock3 = make_mock_git(tmp, '''
count=0
[[ -f "$MOCK_STATE" ]] && count="$(cat "$MOCK_STATE")"
count=$((count + 1))
echo "$count" > "$MOCK_STATE"
echo " ! [remote rejected] main -> main (protected branch hook declined)" >&2
exit 1
''')
    res3 = run_wrapper(['push', 'origin', 'main'], mock3, state3)
    assert res3.returncode == 1
    assert state3.read_text().strip() == '1'

    # 4. Non-push subcommands pass through without interception even on error.
    state4 = tmp / 'state4'
    mock4 = make_mock_git(tmp, '''
count=0
[[ -f "$MOCK_STATE" ]] && count="$(cat "$MOCK_STATE")"
count=$((count + 1))
echo "$count" > "$MOCK_STATE"
echo "remote unpack failed" >&2
exit 1
''')
    res4 = run_wrapper(['fetch', 'origin'], mock4, state4)
    assert res4.returncode == 1
    assert state4.read_text().strip() == '1'

    # 5. Exhausted transient retries exit with the underlying status code.
    state5 = tmp / 'state5'
    mock5 = make_mock_git(tmp, '''
count=0
[[ -f "$MOCK_STATE" ]] && count="$(cat "$MOCK_STATE")"
count=$((count + 1))
echo "$count" > "$MOCK_STATE"
echo "fatal: unable to access 'https://github.com/example/repo/': Could not resolve host: github.com" >&2
exit 128
''')
    res5 = run_wrapper(['push', 'origin', 'main'], mock5, state5, attempts='3')
    assert res5.returncode == 128
    assert state5.read_text().strip() == '3'

print('PASS git push retry wrapper handles transient, permanent, and non-push commands')
