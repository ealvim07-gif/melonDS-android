#!/usr/bin/env bash
# Build all candidates in one job. Never copy the Android signing key into artifacts.
set -euo pipefail
rc=()
speed=false
turbo=false
slot=false
preview=false
isolated=false
thin=false
o3=false
case "$MODE" in
  O2-ThinLTO) thin=true ;;
  O2-ThinLTO-pad) thin=true; isolated=true; preview=true ;;
  O2-ThinLTO-isolated) thin=true; isolated=true ;;
  O3-ThinLTO-speed) speed=true; isolated=true; thin=true; o3=true ;;
  O3-ThinLTO-turbo) turbo=true; isolated=true; thin=true; o3=true ;;
  O3-ThinLTO-rc) rc=("-PrcNumber=$GITHUB_RUN_NUMBER"); isolated=true; thin=true; o3=true ;;
  O3-ThinLTO-slot2) slot=true; isolated=true; thin=true; o3=true ;;
  O3-ThinLTO) thin=true; o3=true ;;
  O3-ThinLTO-isolated) thin=true; o3=true; isolated=true ;;
  O2-isolated) isolated=true ;;
  O2) ;;
  *) exit 2 ;;
esac
if [[ "$isolated" == true ]]; then
    label=app/src/debug/res/values/strings.xml
    cp "$label" "$RUNNER_TEMP/label.xml"
    trap 'cp "$RUNNER_TEMP/label.xml" "$label"' EXIT
    name="melonDS Perf"
    if (( ${#rc[@]} )); then name="melonDS WFC 2.5.1 Local"; fi
    if [[ "$speed" == true ]]; then name="melonDS Speed"; fi
    if [[ "$turbo" == true ]]; then name="melonDS Turbo"; fi
    if [[ "$slot" == true ]]; then name="melonDS Slot 2"; fi
    if [[ "$preview" == true ]]; then name="melonDS Pad"; fi
    sed -i "s/>melonDS Dev</>$name</" "$label"
fi
mkdir -p app/src/main/assets "verified/$MODE"
printf 'app=%s core=%s mode=arm64-%s run=%s\n' "$GITHUB_SHA" "$(git -C melonDS-android-lib rev-parse HEAD)" "$MODE" "$GITHUB_RUN_ID" >app/src/main/assets/build-revisions.txt
chmod +x ./gradlew
for delay in 30 90 0; do
    if ./gradlew "${rc[@]}" -PslotPreview="$slot" -PturboPreview="$turbo" -PspeedPreview="$speed" -PpadPreview="$preview" -PisolatedTest="$isolated" -Parm64Perf=true -Parm64Thin="$thin" -Parm64O3="$o3" --no-daemon :app:assembleGitHubProdDebug :app:testGitHubProdDebugUnitTest --tests me.magnum.melonds.PlayerSaveTest 2>&1 | tee "$RUNNER_TEMP/gradle.log"; then
        break
    fi
    if [[ "$delay" == 0 ]] || ! grep -Eq 'Received status code (429|502|503|504)|Read timed out|Connection reset' "$RUNNER_TEMP/gradle.log"; then
        exit 1
    fi
    sleep "$delay"
done
python3 tests/native-flags.py | tee "verified/$MODE/flags.txt"
python3 tests/check-apk.py
apk=$(find app/build/outputs/apk -name '*.apk' -print -quit)
aapt=$(find "$ANDROID_HOME/build-tools" -name aapt | sort -V | tail -1)
package=$("$aapt" dump badging "$apk" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
expected=me.magnum.melonds.dev
if [[ "$speed" == true ]]; then expected+=.speed; elif (( ${#rc[@]} )); then expected=me.magnum.melonds.wfc251; elif [[ "$turbo" == true ]]; then expected+=.turbo; elif [[ "$slot" == true ]]; then expected+=.slot2; elif [[ "$preview" == true ]]; then expected+=.pad; elif [[ "$isolated" == true ]]; then expected+=.perftest; fi
echo "$MODE package=$package"
[[ "$package" == "$expected" ]]
unzip -p "$apk" assets/build-revisions.txt | cmp - app/src/main/assets/build-revisions.txt
signer=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)
"$signer" verify --print-certs "$apk" | grep 'certificate SHA-256 digest:' >"verified/$MODE/certificate.txt"
if (( ${#rc[@]} )); then
    "$(dirname "$signer")/zipalign" -c 4 "$apk"
    echo "RC APK alignment OK"
    cat "verified/$MODE/certificate.txt"
    cat > "verified/$MODE/LEIA-ME.txt" <<EOF
melonDS WFC ARM64 · build $GITHUB_RUN_NUMBER · $GITHUB_SHA
Pacote $package · teste com assinatura de desenvolvimento.
Extraia o ZIP e abra melonDS-arm64-$MODE.apk.
Mantenha a instalação anterior e exporte seu progresso antes de atualizar.
Se a assinatura for incompatível, cancele. Não desinstale nem limpe os dados.
Use cópias das ROMs em pasta separada e importe cópias dos saves nos detalhes do jogo.
Para restaurar um ZIP de saves, selecione o jogador correto e confira a versão do jogo.
Este ZIP de instalação não contém saves. Não use o original para testar o Pal Park.
Para medir, abra a engrenagem em jogo e inicie uma medição de 30 segundos.
Compartilhe somente o diagnóstico TXT revisado, sem ROMs ou arquivos de progresso.
EOF
    "$aapt" dump badging "$apk" > "$RUNNER_TEMP/rc-badging"
    grep -F "versionCode='$((100000+GITHUB_RUN_NUMBER))'" "$RUNNER_TEMP/rc-badging"
    grep -Fx "native-code: 'arm64-v8a'" "$RUNNER_TEMP/rc-badging" || grep -Eq "^native-code: 'arm64-v8a' *$" "$RUNNER_TEMP/rc-badging"
    cp app/src/main/assets/build-revisions.txt "verified/$MODE/"
else
    cmp verified/O2-ThinLTO/certificate.txt "verified/$MODE/certificate.txt"
fi
cp "$apk" "verified/$MODE/melonDS-arm64-$MODE.apk"
(cd "verified/$MODE" && sha256sum "melonDS-arm64-$MODE.apk" | tee SHA256SUMS)
