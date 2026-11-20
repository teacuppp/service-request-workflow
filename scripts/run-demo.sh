#!/bin/sh
set -eu
umask 077

if [ "$#" -lt 1 ] || [ "$#" -gt 2 ]; then
    printf 'Usage: sh %s <verified-bundle-directory> [port]\n' "$0" >&2
    exit 2
fi
bundle=$(cd "$1" && pwd)
port=${2:-18086}
case "$port" in
    *[!0-9]*|'') printf 'Use a numeric port or 0.\n' >&2; exit 2 ;;
esac
runtime="$bundle/demo-runtime"
entry="$runtime/classes/com/lowell/servicerequest/demo/LocalDemo.class"
agent="$runtime/lib/mockito-core-5.17.0.jar"
if [ ! -f "$entry" ] || [ ! -f "$agent" ]; then
    printf 'The directory must contain the verified isolated demo runtime.\n' >&2
    exit 2
fi
for jar in "$runtime"/lib/mysql-connector-j-*.jar "$runtime"/lib/HikariCP-*.jar; do
    if [ -e "$jar" ] || [ -L "$jar" ]; then
        printf 'Unexpected JDBC driver or pool in the demo runtime.\n' >&2
        exit 2
    fi
done
if [ -n "${JAVA_HOME:-}" ]; then
    java="$JAVA_HOME/bin/java"
else
    java=$(command -v java)
fi
if [ ! -x "$java" ]; then
    printf 'Set JAVA_HOME to a JDK 21 installation.\n' >&2
    exit 2
fi
state=$(mktemp -d "${TMPDIR:-/tmp}/service-desk-demo.XXXXXXXX")
trap 'rm -rf -- "$state"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
env -i PATH=/usr/bin:/bin LANG=en_US.UTF-8 TZ=UTC "$java" \
    "-Djava.io.tmpdir=$state" "-Duser.home=$state" -Djava.net.preferIPv4Stack=true "-javaagent:$agent" \
    -cp "$runtime/classes:$runtime/lib/*" com.lowell.servicerequest.demo.LocalDemo "$port"
