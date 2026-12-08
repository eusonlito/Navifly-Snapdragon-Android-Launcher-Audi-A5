# Capturas reproducibles del launcher

Las capturas de presentación no deben depender del instante del replay real ni
introducir valores prefijados en la aplicación. El script
`scripts/capture-emulator.sh` crea una copia temporal del APK debug, sustituye
sólo el asset de replay dentro de esa copia, la vuelve a firmar e instala esa
variante exclusivamente en el emulador.

No modifica código, preferencias de producción, el JSONL original ni el APK
release. La variante release continúa sin incluir ningún replay.

## Escena canónica

| Parámetro | Valor |
|---|---|
| Resolución | `2400x896 @ 320 dpi` |
| Coordenadas | `43.348538, -8.407951` |
| Mapa | `LIGHT` y estilo `POSITRON` por defecto (el modo se cambia con `--color-mode`) |
| Tema de la home | `CLASSIC` por defecto (se cambia con `--theme`) |
| Velocidad | `80 km/h` |
| RPM | `1840` |
| Marcha esperada | `5` |
| Consumo calculado esperado | `6,3` |
| Combustible | `56` |
| Odómetro | `220.024` |
| Temperatura exterior | `24,5 °C` |

La velocidad nunca es cero, las RPM están por encima del umbral de cálculo y la
marcha no es `N`. Consumo, autonomía y odómetro se obtienen por los mismos
caminos que utiliza la aplicación; el script sólo inyecta la telemetría de la
escena temporal.

## Uso

### Flujo de validación visual interactiva

La sesión de desarrollo dispone de display local. Para cambios visuales se
debe lanzar el emulador en modo gráfico con `./scripts/emulator.sh --replay RUTA_JSONL` y mantenerlo
abierto para que el usuario revise directamente el resultado. El script usa siempre `A5_Local_AI_Probe`. Si ya está abierto,
reutiliza esa instancia. Para una revisión en el escritorio, inicia ese AVD
con ventana. La tarea no se
considera cerrada y no se genera el APK de producción hasta recibir su
validación visual explícita.

El script automatizado descrito a continuación sigue siendo útil para capturas
reproducibles y comprobaciones mecánicas, pero no sustituye esta revisión en el
emulador visible.

Primero debe existir el APK debug correspondiente al código que se desea
capturar:

```bash
./gradlew assembleDebug
```

Después:

```bash
./scripts/capture-emulator.sh \
  --output screenshots/mi-captura-2400x896.png
```

El script usa únicamente el emulador del proyecto, `A5_Local_AI_Probe`. Si no
está en marcha lo arranca en modo headless, espera la carga del mapa, realiza la
captura, comprueba sus dimensiones y detiene únicamente el emulador que él
mismo haya iniciado. Cada orden `adb` va dirigida a ese emulador por su número
de serie: ningún otro emulador ni dispositivo conectado al equipo recibe
órdenes, aunque sea el único en línea.

El emulador headless dibuja por software (`-gpu swiftshader_indirect`) y se
arranca con `-feature -GLAsyncSwap`. Con esa función activa, el kernel del
invitado (imagen Android 16, módulo `goldfish_sync`) sufre un kernel panic y
se reinicia tras cerrar y abrir la app unas diez veces, lo que dejaba el
dispositivo `offline` en mitad de una tanda de capturas. Sin ella aguanta 80
reinicios seguidos y las capturas no cambian. Con la GPU del equipo, la que
usa `scripts/emulator.sh`, el fallo no aparece.

Por defecto también desactiva el modo avión, habilita Wi-Fi y espera a que
Android confirme una red `VALIDATED`. Si no la consigue, falla en lugar de
generar accidentalmente una captura con el aviso «Sin conexión». El modo sin red
se solicita expresamente con `--offline` y queda reservado para comprobar la
recuperación de caché y los estados degradados.

## Escenas alternativas

```bash
./scripts/capture-emulator.sh \
  --speed 36 \
  --rpm 1390 \
  --fuel 42 \
  --odometer 220120 \
  --settle 15 \
  --output screenshots/escena-36kmh.png
```

Para los temas de la home y el modo de color del mapa:

```bash
./scripts/capture-emulator.sh --theme TELEMETRY --color-mode DARK \
  --output screenshots/telemetria-noche.png
```

`--theme` acepta `CLASSIC`, `HORIZON`, `FACETS`, `TELEMETRY`, `MAP`, `SPORT_RS`, `BLUE_LIGHT`, `SUBMARINE`, `MOON`, `GALAXY` o `ADVENTURE` (por defecto
`CLASSIC`) y `--color-mode` acepta `LIGHT`, `DARK` o `AUTOMATIC` (por defecto
`LIGHT`). Las capturas públicas de cada tema son
`docs/screenshots/{,es/}theme-*.png`; el idioma se cambia antes con
`adb shell cmd locale set-app-locales com.lito.a5launcher --locales en-US`.

Las combinaciones de velocidad y RPM deben corresponder a una relación válida
del estimador para evitar una marcha transitoria o `N`. El consumo mostrado se
calcula en ejecución a partir de ambas lecturas; no es un texto prefijado.

Opciones disponibles:

```bash
./scripts/capture-emulator.sh --help
```

## Garantías

- El APK base no se modifica.
- El asset JSONL original no se modifica.
- El APK temporal se elimina al terminar.
- El modo de color del mapa y el tema de la home se fijan sólo mediante
  preferencias de la instalación del emulador (claro y Clásico por defecto).
- La ubicación se suministra mediante el GPS emulado.
- La escena normal exige conectividad validada; `--offline` es una excepción
  explícita.
- La captura se rechaza si no mide exactamente `2400x896`.
- No existe ningún valor de demostración en la aplicación instalada en el coche.
