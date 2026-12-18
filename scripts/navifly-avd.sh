#!/usr/bin/env bash
# Perfil común para el replay interactivo y las capturas.
PROJECT_AVD=A5_Navifly_API_34
PACKAGE=com.lito.a5launcher
DISPLAY_SIZE=2400x896
DISPLAY_DENSITY=320
NAVIFLY_ARGS=(-gpu "${A5_EMULATOR_GPU:-host}" -skin "$DISPLAY_SIZE" -timezone Europe/Madrid)
# La combinación de SwiftShader y GLAsyncSwap puede bloquear goldfish_sync.
if [[ ${A5_EMULATOR_GPU:-} == swiftshader* ]]; then
    NAVIFLY_ARGS+=(-feature -GLAsyncSwap)
fi

configure_navifly_display() {
    # Los dos scripts pasan el comando adb con el transporte o serial ya verificado.
    if [[ $("$@" shell getprop ro.build.version.sdk | tr -d '\r') != 34 ]]; then
        echo "Se requiere Android 14 (API 34) en $PROJECT_AVD." >&2
        return 1
    fi
    "$@" shell wm size "$DISPLAY_SIZE" || return 1
    "$@" shell wm density "$DISPLAY_DENSITY" || return 1
    "$@" shell settings put system accelerometer_rotation 0 || return 1
    "$@" shell settings put secure immersive_mode_confirmations confirmed || return 1
    "$@" shell settings put system user_rotation 0
}

start_navifly_home() {
    "$@" shell pm grant "$PACKAGE" android.permission.ACCESS_COARSE_LOCATION || return 1
    "$@" shell pm grant "$PACKAGE" android.permission.ACCESS_FINE_LOCATION || return 1
    "$@" shell cmd package set-home-activity "$PACKAGE/.MainActivity" || return 1
    "$@" shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
}
