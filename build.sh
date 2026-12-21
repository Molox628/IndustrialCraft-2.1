#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -z "${JAVA_HOME:-}" ] && [ -x "$HOME/Library/Application Support/PrismLauncher/java/java-runtime-epsilon/bin/javac" ]; then
    export JAVA_HOME="$HOME/Library/Application Support/PrismLauncher/java/java-runtime-epsilon"
fi
if [ -z "${GRADLE_USER_HOME:-}" ] && [ -d .work/gradle-home ]; then
    export GRADLE_USER_HOME="$PWD/.work/gradle-home"
fi
if [ "$#" = 0 ]; then set -- build; fi
if [ "${IC2_INSTALLED_SDK:-0}" = 1 ]; then
    set -- -Pinstalled "$@"
fi
exec ./gradlew "$@"
