#!/usr/bin/env bash
# Roda dentro do simulador: testa o app de ponta a ponta e traz as fotos das telas.
chmod +x gradlew
./gradlew --no-daemon connectedDebugAndroidTest > log.txt 2>&1
rc=$?
tail -n 40 log.txt
adb pull "/sdcard/Download/Nuvem da Tia Ruth/telas" telas || mkdir -p telas
adb logcat -d -s TiaRuth:V FluxoTest:V AndroidRuntime:E TestRunner:V > telas/log.txt
if [ $rc -ne 0 ]; then
  msg=$( { grep -hoP '(?<=<failure message=")[^"]{0,900}' -r app/build/outputs/androidTest-results || grep -E "error:|FAILED|What went wrong" -A3 log.txt; } | head -n 20 | sed 's/%/%25/g' | tr '\n' '|')
  echo "::error::Falhou no simulado: $msg"
fi
exit $rc
