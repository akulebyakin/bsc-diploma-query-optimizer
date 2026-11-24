#!/usr/bin/env bash
# Naming rule of the test suite (docs/testing/strategy.md): a Java class with test methods ends in "Test" (unit test,
# Surefire) or "IT" (integration test, Failsafe); helpers without test methods may have any name.
# Exit status 1 lists every file that breaks the rule.
set -euo pipefail
cd "$(dirname "$0")/../.."
bad=0
while IFS= read -r f; do
  case "$f" in
    *Test.java|*IT.java) ;;
    *) if grep -qE '^\s*@(Test|ParameterizedTest|RepeatedTest|TestFactory|Property|Example)\b' "$f"; then
         echo "test methods in a class not named *Test or *IT: $f"; bad=1
       fi ;;
  esac
done < <(find . -path ./qopt-web -prune -o -path '*/src/test/java/*' -name '*.java' -print)
# integration tests must not be picked up by Surefire and unit tests must not need Docker
while IFS= read -r f; do
  echo "Testcontainers used in a unit test (rename to *IT): $f"; bad=1
done < <(grep -lE 'org\.testcontainers' $(find . -path ./qopt-web -prune -o -path '*/src/test/java/*' -name '*Test.java' -print) 2>/dev/null || true)
[ "$bad" -eq 0 ] && echo "test naming: ok"
exit "$bad"
