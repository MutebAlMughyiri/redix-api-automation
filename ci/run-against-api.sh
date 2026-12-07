#!/bin/bash
# Every API test against a fresh Go server built from the redix-api checkout beside this one: Dev, an empty database, the admin named below, each
# email kept in a folder the tests read the codes from (redix.support.Emails). Both CIs run it: this repo's on every push, nightly and from Run
# workflow, and redix-api's on every push, so a change that breaks a test fails at its own push (redix-api findings row 488). Never qa (redix-api #117).
set -euo pipefail
automation="$(cd "$(dirname "$0")/.." && pwd)"
export REDIX_ADMIN_EMAIL=admin@redix.test REDIX_EMAIL_FOLDER="$RUNNER_TEMP/emails"
mkdir -p "$REDIX_EMAIL_FOLDER"
curl -sSfL https://github.com/typst/typst/releases/download/v0.15.1/typst-x86_64-unknown-linux-musl.tar.xz | tar -xJ -C "$RUNNER_TEMP"
(
  cd "$automation/../redix-api/go-backend"
  export REDIX_Typst__Path="$RUNNER_TEMP/typst-x86_64-unknown-linux-musl/typst"
  export REDIX_Environment=Dev REDIX_Admin__Email="$REDIX_ADMIN_EMAIL" REDIX_Email__Folder="$REDIX_EMAIL_FOLDER"
  export REDIX_Jwt__SigningKey="$(openssl rand -base64 64 | tr -d '\n')" REDIX_Database__Path="$RUNNER_TEMP/RedixDev.db"
  # A made-up Google client, so this instance offers Google sign-in as qa and prod do and the cases of redix-api #188 R1 and R7 run; no case goes on
  # to Google's own page, which would refuse it.
  export REDIX_Google__ClientId=ci-made-up.apps.googleusercontent.com REDIX_Google__ClientSecret=ci-made-up-secret
  go build -o "$RUNNER_TEMP/redix-server" ./cmd/server
  nohup "$RUNNER_TEMP/redix-server" > "$RUNNER_TEMP/api.log" 2>&1 &
)
cd "$automation"
mvn -B test || { echo "The API's log:"; cat "$RUNNER_TEMP/api.log"; exit 1; }
