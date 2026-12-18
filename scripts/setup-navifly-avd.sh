#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/navifly-avd.sh"

sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
image=system-images/android-34/google_apis/x86_64
avds=${ANDROID_AVD_HOME:-${ANDROID_USER_HOME:-$HOME/.android}/avd}
avd="$avds/$PROJECT_AVD.avd"

if [[ -e "$avds/$PROJECT_AVD.ini" || -e "$avd" ]]; then
    echo "$PROJECT_AVD ya existe. Se conserva sin cambios."
    exit 0
fi
if [[ ! -f "$sdk/$image/system.img" ]]; then
    echo "Instala la imagen con $sdk/cmdline-tools/latest/bin/sdkmanager 'system-images;android-34;google_apis;x86_64'" >&2
    exit 1
fi

mkdir -p "$avds"
mkdir "$avd"
cat > "$avd/config.ini" <<PROFILE
AvdId=$PROJECT_AVD
avd.ini.displayname=$PROJECT_AVD
image.sysdir.1=$image/
tag.id=google_apis
tag.display=Google APIs
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=6
hw.ramSize=8192
vm.heapSize=384
disk.dataPartition.size=10G
hw.gpu.enabled=yes
hw.gps=yes
hw.lcd.width=${DISPLAY_SIZE%x*}
hw.lcd.height=${DISPLAY_SIZE#*x}
hw.lcd.density=$DISPLAY_DENSITY
hw.initialOrientation=landscape
hw.dPad=no
hw.mainKeys=no
hw.camera.back=none
hw.camera.front=none
showDeviceFrame=no
PROFILE
cat > "$avds/$PROJECT_AVD.ini" <<PROFILE
avd.ini.encoding=UTF-8
path=$(cd "$avd" && pwd)
target=android-34
PROFILE
echo "Creado $PROJECT_AVD en $avd."
