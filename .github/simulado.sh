#!/usr/bin/env bash
# Roda dentro do simulador: testa o app de ponta a ponta, testa a atualização por cima e traz as fotos das telas.
P=com.tiago.nuvemtiaruth
chmod +x gradlew
./gradlew --no-daemon connectedDebugAndroidTest > log.txt 2>&1
rc=$?
tail -n 40 log.txt
adb pull "/sdcard/Download/Nuvem da Tia Ruth/telas" telas || mkdir -p telas
adb logcat -d -s TiaRuth:V FluxoTest:V AndroidRuntime:E TestRunner:V chromium:I > telas/log.txt
if [ $rc -ne 0 ]; then
  msg=$( { grep -hoP '(?<=<failure message=")[^"]{0,900}' -r app/build/outputs/androidTest-results || grep -E "error:|FAILED|What went wrong" -A3 log.txt; } | head -n 20 | sed 's/%/%25/g' | tr '\n' '|')
  echo "::error::Falhou no simulado: $msg"
  exit $rc
fi

# ----- atualização: versão N, depois N+1 (pede confirmação) e N+2 (sozinha), sem perder os ajustes -----
A=app/build/outputs/apk
N=$(grep -oP "versionCode\s+\K\d+" app/build.gradle)
cp $A/debug/app-debug.apk n0.apk
for i in 1 2; do
  sed -i -E "s/versionCode [0-9]+/versionCode $((N + i))/" app/build.gradle
  ./gradlew --no-daemon -q assembleDebug || exit 1
  cp $A/debug/app-debug.apk n$i.apk
done
adb install -r n0.apk
adb install -r $A/androidTest/debug/app-debug-androidTest.apk
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow
versao() { adb shell dumpsys package $P | grep -oP -m1 'versionCode=\K\d+'; }
for i in 1 2; do
  adb push n$i.apk /data/local/tmp/n.apk > /dev/null
  adb shell "cat /data/local/tmp/n.apk | run-as $P sh -c 'mkdir -p files; cat > files/n$i.apk'"
  adb shell am instrument -w -e class $P.AtualizaTest -e apk n$i.apk $P.test/androidx.test.runner.AndroidJUnitRunner > instala$i.txt 2>&1 &
  perguntou=nao
  for t in $(seq 1 40); do
    [ "$(versao)" = "$((N + i))" ] && break
    adb shell uiautomator dump /sdcard/t.xml > /dev/null 2>&1
    b=$(adb shell cat /sdcard/t.xml 2> /dev/null | grep -oP 'text="(Update|UPDATE|Install|INSTALL)"[^>]*bounds="\K[^"]+' | head -1)
    if [ -n "$b" ]; then
      perguntou=sim
      adb exec-out screencap -p > telas/90-confirma-atualizacao.png
      adb shell input tap $(echo "$b" | tr '][,' '   ' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}')
    fi
    sleep 1
  done
  echo "atualização $i: versão $(versao), perguntou: $perguntou" | tee -a telas/log.txt
  if [ "$(versao)" != "$((N + i))" ] || ! adb shell run-as $P cat shared_prefs/ajustes.xml | grep -q continua-aqui; then
    cat instala$i.txt
    echo "::error::A atualização $i não funcionou (versão $(versao)): $(tr '\n' '|' < instala$i.txt | cut -c1-600) $(adb logcat -d -s TiaRuth:V | tail -5 | tr '\n' '|')"
    exit 1
  fi
done
echo "::notice::Atualização por cima funcionou e manteve os ajustes. $(grep 'atualização' telas/log.txt | tr '\n' ' ')"
