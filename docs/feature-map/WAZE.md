# Waze en el tema Mapa del Navifly

**Estado a 18 de diciembre de 2026 · Integración bajo demanda en Freeform implementada.**
A5 Cockpit mantiene MapLibre por defecto y, en el tema **Mapa** (`HomeTheme.MAP`),
cuando el equipo tiene habilitado `enable_freeform_support = 1`, pulsar el icono
de navegación abre Waze directamente en el hueco central (`1884 × 896` px) mediante
`ActivityOptions.setLaunchBounds` + `android.activity.windowingMode = 5`, manteniendo
los mandos de la izquierda y los instrumentos de la derecha visibles y vivos.
Volver a pulsar el icono de navegación (o el botón Inicio del sistema) oculta Waze
y devuelve MapLibre sin cerrar la ruta activa.

## Resultado que buscamos

Mantener visibles y operativos los mandos de A5, la navegación táctil de Waze
y los instrumentos. Waze debe ocupar entre el 70 y el 80 % del ancho, sin
recortes, botones superpuestos ni pérdida de sus controles laterales.
El [tema Mapa actual](../screenshots/es/theme-map.png) ya tiene la geometría
adecuada a 2400 × 896 y 320 dpi.

| Zona de izquierda a derecha | Ancho | Porcentaje |
|---|---:|---:|
| Mandos de A5 | 120 px | 5 % |
| Mapa a toda altura | 1884 px | 78,5 % |
| Instrumentos de A5 | 396 px | 16,5 % |

En `MapHomeLayout.kt`, las constantes `RAIL_WIDTH` y `COLUMN_WIDTH`
fijan los laterales y `slots.map` recibe el
espacio restante. [DashboardScreen.kt](../../app/src/main/java/com/lito/a5launcher/ui/components/DashboardScreen.kt)
comparte `CockpitMap` entre temas. Una prueba debe limitarse a `HomeTheme.MAP`
y revisar también `slots.mapOverlay` para que las estadísticas no tapen Waze.
El botón de navegación llama a [LauncherViewModel.launchWaze()](../../app/src/main/java/com/lito/a5launcher/LauncherViewModel.kt),
que respeta la selección del equipo y usa `com.waze` por defecto.

## Retomar las pruebas en este equipo

Desde la raíz del repositorio, comprueba si el replay ya está activo. La
sesión de trabajo se inició con una unidad temporal de systemd de usuario.

```bash
systemctl --user is-active a5-navifly-replay
adb devices -l
```

Si está activo, reutiliza la ventana y evita iniciar otro emisor de GPS.
Si la unidad no existe o está inactiva y no hay un replay en otra terminal,
ejecuta lo siguiente y deja la terminal abierta.

```bash
./local/emulator.sh
```

El acceso local usa `local/venv-emulator`, reproduce
`local/debug/can_bus_log.jsonl` y sincroniza `local/emulator-files/` con
`Download/A5-Cockpit`. El registro probado contiene 7619 eventos AIDL y
237 posiciones GPS en unos 278 segundos. Si hace falta, selecciona **Mapa**
en los ajustes de tema de A5. El replay no fuerza el tema.

### Comprobar el dispositivo y la sesión

En otra terminal, toma el número de serie de la línea `[AVD]` del arranque
o de `adb devices -l`. El puerto puede cambiar. Sustituye el ejemplo y
comprueba el nombre del AVD antes de enviarle órdenes.

```bash
serial=emulator-5554
if [ "$(adb -s "$serial" shell getprop ro.boot.qemu.avd_name | tr -d '\r')" = A5_Navifly_API_34 ]; then
    adb -s "$serial" shell getprop ro.build.version.sdk
    adb -s "$serial" shell wm size
    adb -s "$serial" shell wm density
    adb -s "$serial" shell cmd package resolve-activity --brief \
        -a android.intent.action.MAIN -c android.intent.category.HOME
    adb -s "$serial" shell dumpsys package com.waze | grep versionName
    adb -s "$serial" shell cmd overlay lookup android android:integer/config_dockedStackDividerSnapMode
else
    echo "El dispositivo seleccionado no es el AVD del proyecto." >&2
fi
```

Los valores verificados en esta estación son, en orden, `34`, `2400x896`, `320`,
`com.lito.a5launcher/.MainActivity`, `5.22.90.123` y `2`. El último valor
corresponde a la división por mitades en horizontal. Instalar Waze no implica
haber aceptado sus condiciones ni haber validado una ruta.

### Preparar otra estación

1. Sigue la [configuración del emulador y del replay](../../README.es.md#emulador-y-replay).
   [setup-navifly-avd.sh](../../scripts/setup-navifly-avd.sh) crea el perfil
   dedicado y conserva los AVD existentes, incluido `A5_Local_AI_Probe`.
   Si el perfil ya existe, el script conserva su configuración.
2. Usa un registro CAN/GPS local compatible y las dependencias de
   [requirements-emulator.txt](../../requirements-emulator.txt). El comando
   versionado es `./scripts/emulator.sh --replay /ruta/al/registro.jsonl`.
   El argumento `--files /ruta/al/directorio` es opcional.
3. Configura el idioma español si procede e instala Waze en el AVD verificado.
   Aquí se usó `local/waze-5-22-90-123.apk`. Comprueba la versión y la
   [huella del APK](../feature-poi/WAZE-APK-ANALYSIS.md#artefacto-y-reproducción)
   antes de comparar resultados. El instalador del AVD no incluye Waze,
   el registro, el acceso local ni las preferencias de idioma.

El [perfil compartido](../../scripts/navifly-avd.sh) usa la GPU del equipo,
hora de Madrid y orientación horizontal. El replay instala un APK debug de A5,
le concede ubicación y lo establece como inicio. Si el mapa queda negro,
comprueba Vulkan y los errores de MapLibre en Logcat. Desactivar Vulkan
provocó `No Vulkan compatible GPU found` en la prueba local.

Para obtener una [captura de referencia](../design/CAPTURES.md) con MapLibre,
detén antes el replay con Ctrl+C en su terminal o, si está activa la unidad
temporal, con `systemctl --user stop a5-navifly-replay`. Este último comando
también cierra el emulador si lo inició la unidad.
El script de capturas reinstala A5 con datos de prueba,
reescribe sus preferencias y reinicia el viaje actual del emulador. Para
volver al registro real, arranca de nuevo el replay.

```bash
./gradlew assembleDebug -PtargetAbi=x86_64
./scripts/capture-emulator.sh --theme MAP --output out/navifly/map.png
```

## Qué está comprobado

El [perfil del dispositivo](../architecture/DEVICE.md) distingue el emulador
Google APIs x86_64 de Android 14 del Navifly GT7HPro-CAR con Snapdragon 685
ARM64. El AVD tiene 8 GB de RAM y seis núcleos virtuales. Reproduce la
resolución, densidad y versión de Android del coche. El firmware
`../firmware/update14_HdBT` se analizó por separado. Sus servicios OEM,
SystemUI y la MCU no se ejecutan en el AVD.

| Vía | Evidencia y decisión |
|---|---|
| Pantalla virtual creada por A5 | Una `Presentation` propia ocupó 1884 × 896. Para `com.waze.FreeMapAppActivity`, `isActivityStartAllowedOnDisplay` devolvió `false` y el lanzamiento produjo `SecurityException`. |
| Pantalla dividida | La tarea `HOME` desapareció al abrir Waze. Una actividad auxiliar sí mantuvo ambas apps visibles, con 1190 + 20 + 1190 px. El reparto 50/50 se descarta. La prueba a 220 dpi no representa el coche. |
| [Activity embedding de Android](https://developer.android.com/develop/ui/views/layout/activity-embedding) | Waze permite redimensionar su actividad. En el manifiesto inspeccionado no encontramos autorización para que A5 la aloje mediante `allowUntrustedActivityEmbedding` o `knownActivityEmbeddingCerts`. |
| [Waze Live Map](https://developers.google.com/waze/iframe/) | El mapa web permite consultar tráfico y buscar lugares. El objetivo requiere la interfaz de conducción de Waze. |
| [Navigation Connect](https://developers.google.com/maps/documentation/navigation/connect/overview) y [enlaces de Waze](https://developers.google.com/waze/deeplinks) | Usan la aplicación externa. No proporcionan una vista de navegación para colocar en `slots.map`. |
| Ventana libre (*Freeform*) en el hueco central | **Adoptada bajo demanda en `HomeTheme.MAP`.** En `services.jar` del firmware (`SafeActivityOptions`), `launchBounds` y `windowingMode = 5` no exigen permisos privilegiados. Con `settings put global enable_freeform_support 1` (ajuste único persistente por ADB), A5 lanza Waze en `Rect(120, 0, 2004, 896)` sin barra de título en el Navifly, lo suspende mediante intent `HOME` interno cuando se abren Aplicaciones, Ajustes, Estadísticas, Asistente, Clima o Sensores PDC, y lo restaura al cerrarlos. |

El [informe de pruebas y firmware](../feature-poi/WAZE-APK-ANALYSIS.md#prueba-de-waze-junto-al-tema-mapa-18-de-diciembre-de-2026)
recoge los ensayos con una copia experimental anterior al AVD actual.
El prototipo de actividad auxiliar no forma parte del launcher actual.
El mismo informe trata por separado la obtención de datos para POI.

## Configuración en el coche y validación

### Activación única por ADB en el Navifly

```bash
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
```

### Comportamiento implementado (`FreeformNavigation`)

- **Tema Mapa (`HomeTheme.MAP`) + `enable_freeform_support = 1`:**
  - Primer toque en el icono de navegación: abre el navegador configurado (Waze por defecto) en modo Freeform con los bounds exactos del hueco central (`120..2004 × 0..896` en `2400 × 896`), ajusta el margen superior de la columna derecha para no solaparse con la barra de estado del Navifly y coloca fondo negro detrás de la barra superior.
  - Segundo toque en el icono de navegación (o botón Inicio del sistema): oculta Waze y vuelve a mostrar MapLibre.
  - Al abrir **Aplicaciones, Ajustes, Estadísticas, Asistente, Climatización o Sensores de aparcamiento (PDC)**: A5 suspende temporalmente Waze en segundo plano (sin matar la ruta) mediante un intent `HOME` interno y lo vuelve a mostrar automáticamente en el mismo hueco al cerrar el panel.
- **Resto de temas o equipos sin `enable_freeform_support = 1`:** conserva el lanzamiento externo a pantalla completa habitual.

### Pendiente de validar en carretera en el Navifly

- Recuperación de foco y posición tras volver del MMI original y tras la cámara trasera / sensores PDC.
- Comportamiento del teclado en pantalla de Waze y tacto cerca del borde izquierdo del hueco (`x = 120`) tras un reinicio completo con Freeform habilitado.
