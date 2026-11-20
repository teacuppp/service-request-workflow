#!/bin/sh
set -eu

frontend=${DAY7_FRONTEND_DIR:?Set DAY7_FRONTEND_DIR to the original frontend directory.}
chrome=${CHROME_EXECUTABLE:?Set CHROME_EXECUTABLE to the approved Chrome executable.}
node=${DAY7_NODE:-node}
if [ ! -x "$chrome" ]; then
    printf 'Chrome executable is missing or inaccessible.\n' >&2
    exit 2
fi
cd "$frontend"
test -s dist/index.html
test -s tests/ticket-detail.test.mjs
export DEBUG=pw:browser CHROME_EXECUTABLE="$chrome"
exec "$node" --test --test-concurrency=1 tests/*.test.mjs
