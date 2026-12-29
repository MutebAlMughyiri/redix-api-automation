#!/bin/bash
# Every API test against a fresh Go server built from the redix-api checkout beside this one, as its ci/dev-server.sh starts it: Dev, an empty
# database, the admin named below, each email kept in a folder the tests read the codes from (redix.support.Emails). Each group of channel cases runs
# alone against a server started fresh with those channels on, then every other case without them, as the PC's api-tests.ps1 runs them (redix-api #215
# D11); the clock cases alone too, on a server whose clock they run ahead, so no other case meets a moved clock (redix-api #232 R6). Both CIs run it: this repo's on every push, nightly and from Run workflow, and redix-api's on every push, so a change that breaks a test fails
# at its own push (redix-api findings row 488). Never qa (redix-api #117).
set -euo pipefail
automation="$(cd "$(dirname "$0")/.." && pwd)"
export REDIX_ADMIN_EMAIL=admin@redix.test REDIX_EMAIL_FOLDER="$RUNNER_TEMP/emails"
start="$automation/../redix-api/ci/dev-server.sh"
failed() {
  echo "The API's log:"
  cat "$RUNNER_TEMP/api.log"
  exit 1
}
cd "$automation"
for channels in none telegram resend clock; do
  bash "$start" "$channels" mvn -B test -Dgroups="$channels" || failed
done
bash "$start" none mvn -B test -DexcludedGroups=telegram,none,resend,clock || failed
