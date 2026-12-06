#!/usr/bin/env bash
# Retry transient git push failures without masking permanent rejections.
set -uo pipefail

resolve_real_git() {
  if [[ -n "${REAL_GIT:-}" ]]; then
    printf '%s\n' "$REAL_GIT"
    return 0
  fi

  local self_dir candidate IFS=:
  self_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  for dir in $PATH; do
    [[ -z "$dir" ]] && dir="."
    local abs_dir
    abs_dir="$(cd "$dir" 2>/dev/null && pwd)" || continue
    [[ "$abs_dir" == "$self_dir" ]] && continue
    candidate="$abs_dir/git"
    if [[ -x "$candidate" ]]; then
      printf '%s\n' "$candidate"
      return 0
    fi
  done

  echo "[git-push-retry] Unable to locate underlying git binary" >&2
  return 127
}

find_subcommand() {
  local expect_value=0
  local arg
  for arg in "$@"; do
    if [[ $expect_value -eq 1 ]]; then
      expect_value=0
      continue
    fi
    case "$arg" in
      --)
        return 1
        ;;
      -C|-c|--git-dir|--work-tree|--namespace|--super-prefix|--exec-path|--config-env|--list-cmds)
        expect_value=1
        ;;
      -C*|-c*|--git-dir=*|--work-tree=*|--namespace=*|--super-prefix=*|--exec-path=*|--config-env=*|--list-cmds=*)
        ;;
      -*)
        ;;
      *)
        printf '%s\n' "$arg"
        return 0
        ;;
    esac
  done
  return 1
}

real_git="$(resolve_real_git)" || exit $?
subcommand="$(find_subcommand "$@" || true)"

if [[ "$subcommand" != "push" ]]; then
  exec "$real_git" "$@"
fi

max_attempts="${GIT_PUSH_RETRY_ATTEMPTS:-4}"
base_delay="${GIT_PUSH_RETRY_BASE_DELAY:-5}"
permanent_re='non-fast-forward|fetch first|protected branch|hook declined|gh013|repository rule|permission.*denied|authentication failed|could not read username|invalid username or token|does not appear to be a git repository|does not match any|repository not found|returned error: 40[0-9]|http 40[0-9]|pre-receive hook'
transient_re='\(failed\)|cannot lock ref|remote unpack failed|internal server error|service unavailable|bad gateway|gateway timeout|returned error: 5[0-9]{2}|http 5[0-9]{2}|connection reset|connection refused|connection timed out|operation timed out|timed out|could not resolve host|recv failure|ssl|tls|early eof|rpc failed|unexpected disconnect|broken pipe'

tmp_dir="$(mktemp -d)"
trap 'rm -rf "$tmp_dir"' EXIT
out_file="$tmp_dir/stdout"
err_file="$tmp_dir/stderr"

attempt=1
while true; do
  "$real_git" "$@" >"$out_file" 2>"$err_file"
  rc=$?
  if [[ $rc -eq 0 ]]; then
    cat "$out_file"
    cat "$err_file" >&2
    exit 0
  fi

  if grep -Eiq "$permanent_re" "$err_file" || ! grep -Eiq "$transient_re" "$err_file" || [[ $attempt -ge $max_attempts ]]; then
    cat "$out_file"
    cat "$err_file" >&2
    exit "$rc"
  fi

  delay=$(( base_delay * (1 << (attempt - 1)) ))
  echo "[git-push-retry] Transient git push failure (attempt ${attempt}/${max_attempts}), retrying in ${delay}s..." >&2
  cat "$err_file" >&2
  sleep "$delay"
  attempt=$(( attempt + 1 ))
done
