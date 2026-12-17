#!/bin/bash
# Compila :core + tests con el compilador de Kotlin embebido en Gradle y ejecuta los tests con JUnit 4.
L=/opt/gradle/lib; P=/home/claude/ourense-bus/core; J=$L/junit-4.13.2.jar:$L/hamcrest-core-1.3.jar
CP=$L/kotlin-compiler-embeddable-2.0.21.jar:$L/kotlin-stdlib-2.0.21.jar:$L/kotlin-script-runtime-2.0.21.jar:$L/kotlin-reflect-2.0.21.jar:$L/kotlin-daemon-embeddable-2.0.21.jar:$L/trove4j-1.0.20200330.jar:$L/annotations-24.0.1.jar:$L/kotlinx-coroutines-core-jvm-1.6.4.jar
rm -rf /tmp/kt/out; mkdir -p /tmp/kt/out
java -Xmx1g -cp $CP org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -cp $L/kotlin-stdlib-2.0.21.jar:$J -d /tmp/kt/out -jvm-target 17 $P/src/main/kotlin $P/src/test/kotlin 2>&1 | grep -vE "^warning: |Picked up" | head -40
CLS=$(cd /tmp/kt/out && find . -name "*Test.class" | sed 's#^\./##; s#\.class$##; s#/#.#g')
java -cp /tmp/kt/out:$P/src/test/resources:$L/kotlin-stdlib-2.0.21.jar:$J org.junit.runner.JUnitCore $CLS 2>&1 | grep -vE "Picked up|^\s+at (org\.junit|java\.base|jdk\.)" | tail -40
