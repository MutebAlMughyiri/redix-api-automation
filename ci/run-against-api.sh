#!/bin/bash
# Every API test against a fresh Go server built from the redix-api checkout beside this one, as its ci/dev-server.sh starts it: Dev, an empty
# database, the admin named below, each email kept in a folder the tests read the codes from (redix.support.Emails). Each group of channel cases runs
# alone against a server started fresh with those channels on, then every other case without them, as the PC's api-tests.ps1 runs them (redix-api #215
# D11); the clock cases alone too, on a server whose clock they run ahead, so no other case meets a moved clock (redix-api #232 R6). Both CIs run it: this repo's on every push, nightly and from Run workflow, and redix-api's on every push, so a change that breaks a test fails
# at its own push (redix-api findings row 488). Never qa (redix-api #117).
# This repo's CI runs it as jobs side by side, each on a server of its own (the owner, 31 Dec 2026): "channels" runs the channel and clock groups, and
# k/n the k-th of n shares of every other case; with no share it runs them all, one after another, as redix-api's CI does. Threads against one server
# were measured slower than one class at a time, as the cases wait on the server, not on each other.
set -euo pipefail
automation="$(cd "$(dirname "$0")/.." && pwd)"
export REDIX_ADMIN_EMAIL=admin@redix.test REDIX_EMAIL_FOLDER="$RUNNER_TEMP/emails"
start="$automation/../redix-api/ci/dev-server.sh"
failed() {
  echo "The API's log:"
  cat "$RUNNER_TEMP/api.log"
  exit 1
}
# The classes of share k/n, as surefire takes them: the test classes in name order, cut where their count of cases passes each n-th of the whole.
classes() {
  find src/test/java -name '*Test.java' | LC_ALL=C sort | while read -r file; do echo "$(grep -c '@Test' "$file") $(basename "$file" .java)"; done |
    awk -v share="${1%/*}" -v shares="${1#*/}" '{ count[NR] = $1; name[NR] = $2; total += $1 } END {
      for (i = 1; i <= NR; i++) { if (int((sum + count[i] / 2) * shares / total) + 1 == share) list = list "," name[i]; sum += count[i] }
      printf "-Dtest=%s -Dsurefire.failIfNoSpecifiedTests=false", substr(list, 2) }'
}
share=${1:-}
cd "$automation"
if [[ $share != */* ]]; then
  for channels in none telegram resend clock; do
    bash "$start" "$channels" mvn -B test -Dgroups="$channels" || failed
  done
fi
if [[ $share != channels ]]; then
  bash "$start" none mvn -B test -DexcludedGroups=telegram,none,resend,clock $([[ -z $share ]] || classes "$share") || failed
fi
