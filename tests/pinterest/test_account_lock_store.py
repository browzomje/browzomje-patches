#!/usr/bin/env python3
"""Run the production AccountLockStore in the JVM: password-to-account mapping and lockout."""
from pathlib import Path
import shutil, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
EXT = ROOT / 'extensions/extension/src/main/java/app/template/extension/pinterest'

TEST = '''package app.browzomje.extension.pinterest;
import java.util.*;
public class AccountLockStoreTest {
 static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
 static class Mem implements AccountLockStore.Kv {
  final Map<String,String> map = new HashMap<>();
  public String get(String k) { return map.get(k); }
  public Map<String,String> all() { return new HashMap<>(map); }
  public void put(String k, String v) { map.put(k, v); }
  public void remove(String k) { map.remove(k); }
 }
 public static void main(String[] args) {
  Mem kv = new Mem();
  check(!AccountLockStore.isEnabled(kv), "disabled by default");
  check(AccountLockStore.setPassword(kv, "101", "482915".toCharArray()) == AccountLockStore.SetResult.OK, "set first");
  check(AccountLockStore.setPassword(kv, "202", "736104".toCharArray()) == AccountLockStore.SetResult.OK, "set second");
  check(AccountLockStore.configuredCount(kv) == 2, "two configured");
  check("101".equals(AccountLockStore.match(kv, "482915".toCharArray())), "first password opens first account");
  check("202".equals(AccountLockStore.match(kv, "736104".toCharArray())), "second password opens second account");
  check(AccountLockStore.match(kv, "482916".toCharArray()) == null, "wrong password matches nothing");
  check(AccountLockStore.match(kv, new char[0]) == null, "empty password matches nothing");
  check(AccountLockStore.setPassword(kv, "202", "482915".toCharArray()) == AccountLockStore.SetResult.DUPLICATE, "no shared password");
  check("202".equals(AccountLockStore.match(kv, "736104".toCharArray())), "rejected duplicate leaves old password");
  check(AccountLockStore.setPassword(kv, "101", "482915".toCharArray()) == AccountLockStore.SetResult.OK, "same account may re-set its own password");
  check(AccountLockStore.setPassword(kv, "101", "123".toCharArray()) == AccountLockStore.SetResult.TOO_SHORT, "short password rejected");
  check(AccountLockStore.setPassword(kv, "101", "12ab56".toCharArray()) == AccountLockStore.SetResult.NOT_NUMERIC, "letters rejected");
  check(AccountLockStore.setPassword(kv, "101", "1234567890123".toCharArray()) == AccountLockStore.SetResult.TOO_LONG, "13 digits rejected");
  check(AccountLockStore.setPassword(kv, "../x", "12345678".toCharArray()) == AccountLockStore.SetResult.INVALID_ID, "malformed id rejected");
  for (String value : kv.map.values()) check(!value.contains("482915") && !value.contains("736104"), "plaintext never stored");
  AccountLockStore.setPassword(kv, "101", "482915".toCharArray());
  AccountLockStore.setPassword(kv, "303", "482915".toCharArray()); // duplicate, rejected
  check(!AccountLockStore.hasPassword(kv, "303"), "duplicate never stored");
  String before = kv.map.get("acct_101");
  AccountLockStore.setPassword(kv, "101", "482915".toCharArray());
  check(!before.equals(kv.map.get("acct_101")), "fresh salt on every save");
  AccountLockStore.clear(kv, "101");
  check(AccountLockStore.match(kv, "482915".toCharArray()) == null, "cleared password no longer opens");
  check("202".equals(AccountLockStore.match(kv, "736104".toCharArray())), "other account unaffected");
  kv.map.put("acct_404", "garbage");
  kv.map.put("acct_505", "s256$1$zz$zz");
  check("202".equals(AccountLockStore.match(kv, "736104".toCharArray())), "malformed entries are ignored");
  long now = 1_000_000L;
  for (int i = 1; i < AccountLockStore.FREE_ATTEMPTS; i++) { AccountLockStore.recordFailure(kv, now); check(AccountLockStore.lockoutRemaining(kv, now) == 0, "free attempt " + i); }
  AccountLockStore.recordFailure(kv, now);
  check(AccountLockStore.lockoutRemaining(kv, now) == 30_000L, "fifth failure waits 30 s");
  check(AccountLockStore.lockoutRemaining(kv, now + 30_000L) == 0, "wait expires");
  AccountLockStore.recordFailure(kv, now);
  check(AccountLockStore.lockoutRemaining(kv, now) == 60_000L, "wait doubles");
  for (int i = 0; i < 40; i++) AccountLockStore.recordFailure(kv, now);
  check(AccountLockStore.lockoutRemaining(kv, now) == AccountLockStore.MAX_LOCKOUT_MS, "wait is capped");
  AccountLockStore.recordSuccess(kv);
  check(AccountLockStore.lockoutRemaining(kv, now) == 0, "success clears lockout");
  AccountLockStore.recordFailure(kv, now);
  check(AccountLockStore.lockoutRemaining(kv, now) == 0, "failure counter restarts after success");
  System.out.println("PASS password-to-account mapping, duplicate rejection, salted hashes, malformed entries and lockout escalation");
 }
}
'''

with tempfile.TemporaryDirectory() as tmp:
    tmp = Path(tmp)
    pkg = tmp / 'src/app/browzomje/extension/pinterest'
    pkg.mkdir(parents=True)
    (pkg / 'AccountLockStoreTest.java').write_text(TEST)
    (pkg / 'AccountLockStore.java').write_text((EXT / 'AccountLockStore.java').read_text())
    out = tmp / 'out'
    out.mkdir()
    javac = [shutil.which('javac')] if shutil.which('javac') else ['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main']
    subprocess.run([*javac, '-d', str(out), *map(str, pkg.glob('*.java'))], check=True)
    subprocess.run(['java', '-cp', str(out), 'app.browzomje.extension.pinterest.AccountLockStoreTest'], check=True)
