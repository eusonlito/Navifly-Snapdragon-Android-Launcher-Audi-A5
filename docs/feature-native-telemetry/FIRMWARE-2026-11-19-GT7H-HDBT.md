# Análisis del firmware OTA `update14_HdBT.zip` (19 de noviembre de 2026)

Este documento recoge el análisis completo del paquete OTA `update14_HdBT.zip`
para evaluar tres objetivos concretos:

1. **Reemplazabilidad de Android:** hasta qué punto puede sustituirse el sistema
   Android del fabricante (kernel, vendor, GSI o ROM limpia).
2. **Comunicación MMI / CAN / MCU ↔ Android:** protocolo completo, diferencias
   frente a la línea base de marzo de 2026, posibilidad de captura directa y
   eventos todavía no aprovechados por `a5-launcher`.
3. **Actualización segura conservando nuestro software:** cómo se aplica el OTA,
   qué particiones y datos se conservan y lista de verificación previa.

---

## 1. Fuente, metadatos y particiones

- **Fichero:** `update14_HdBT.zip` (2.173.115.909 bytes).
- **SHA-256:** `e66172b26a28c1fdffb74d4aef91cdc372f3d5119faf8d42511358f0cd5db9ad`.
- **Tipo de paquete:** OTA A/B estándar de Android (`ota-type=AB`, `payload.bin`
  con formato `CrAU` v2, `minor_version=0`, imagen completa sin parches delta).
- **Metadatos (`META-INF/com/android/metadata`):**
  - `pre-device=GT7H-CAR`
  - `post-build=GT7H-CAR/GT7H-CAR/GT7H-CAR:14/UKQ1.231108.001/20261119.103722:user/release-keys`
  - `post-sdk-level=34` (Android 14), `post-security-patch-level=2023-11-01`
  - Sin flag `ota-wipe`.
- **Particiones dinámicas (`qti_dynamic_partitions`, máx. 6.438.256.640 B):**
  `product`, `system`, `system_ext`, `vendor` (`snapshot_enabled=true`,
  `vabc_enabled=false`).
- **Particiones ausentes de `payload.bin`:** `userdata`, `metadata`, `cache`,
  `persist`, `misc`, `frp`, `super`, `privdata1`, `privdata2` y `privdata3`
  **no** están incluidas en el OTA.

| Partición | Tamaño (MiB) | Tipo | SHA-256 verificado |
|---|---:|---|---|
| `abl` | 0,14 | ELF 32-bit ARM | `112cc5a3e540390989cf8d7a4c0d6a8b825b1997b1bfb2bb2ff74ef56dbe22d4` |
| `boot` | 96,00 | Android bootimg v2 (`4.19.157-perf`) | `9ade58dc7828fc6e5d3ba7cf56ca85b99bcc2d57b2d07614d1855fcf02500354` |
| `dsp` | 32,00 | ext4 | `31b2997bc131c79458094cf32a31311ec9f515a5d45c2a7e66d8ea5f86828047` |
| `dtbo` | 8,00 | DTBO (`0xd7b7ab1e`, 2 entradas) | `c3ec91a3784f1bbc58ed3ab17d442445492c67979a22180d275f8fbdc7e09744` |
| `hyp` | 0,38 | ELF 64-bit aarch64 | `2c1f686597553e6ea494da4eaf4ad39b0cb989413ff57d30ab9193ebb48a5c55` |
| `product` | 2.532,42 | ext2/4 | `53eb2aa6ba894633968481f638dd8d524a29facd4830ef01c2be3e84570613fa` |
| `recovery` | 96,00 | Android bootimg v2 | `e3fea82100fb8ede61d75d890099a85640cc2bc26bc1fe1002cd58f4fadc4460` |
| `system` | 1.099,87 | ext2/4 | `587251ed1dbadde0bc7f35f9337b22f3bd73d5c865e2bd8d6e24371e49efbb74` |
| `system_ext` | 555,26 | ext2/4 | `c9507f17111890f6912d4001029404c92ba919d327414e9783705eb7db87a90c` |
| `tz` | 3,27 | ELF 64-bit aarch64 | `cab1ab32acae0c20301ae2f0814c1cba10895e45c8df976f6da379151279a1d5` |
| `vbmeta` | 0,01 | AVB0 v1.0 (`flags=0`) | `525ee7fc1203f272cf53a5a6b945709b8e3cd860028e8474923783a66f496a80` |
| `vbmeta_system` | 0,00 | AVB0 v1.0 (`flags=0`) | `bf4ab0e082c1059ab8e1b829a7671a6da97d6bf5177662b191c13efe01a4f807` |
| `vendor` | 567,14 | ext2/4 | `f45d586a3cd8f7cda850d1a20009937f4b770db3b343631920af9d9be4b32f54` |
| `xbl` | 3,08 | ELF 64-bit aarch64 | `830f26fba5d485d7da7407307ace7d28aecb7fcc0bac3b1c43be09e1c42f0bc8` |
| `xbl_config` | 0,04 | ELF 64-bit ARM | `dbc8b656edbe66d6b7c3c134de48db637ed6102335ba2059f8830b576adc2650` |

---

## 2. Compatibilidad confirmada: `GT7H-CAR` (`HdBT`) en `GT7HPro-CAR`

**Estado (actualizado el 17 de diciembre de 2026):** `update14_HdBT.zip` se ha
instalado correctamente en la unidad `GT7HPro-CAR` de referencia mediante OTA
A/B, conservando aplicaciones, datos y configuración OEM. Tras el reinicio, el
sistema notifica dinámicamente:

- **Versión de OS:** `QCOM 685-GT7HPro-GL-user-20261119.103722`
- **Versión de Android:** `14-864712070703017-CY2400X900`
- **Versión de MCU:** `023090gGS-ADg-EHU-MP.b-260113`
- **Versión de APP:** `20261119GT_K_GL`
- **Versión de Bluetooth:** `BLINK_2161_RELEASE0/2026:11:03:09:33:50` (confirma
  hardware Dual Bluetooth `HdBT`)
- **Almacenamiento:** `205.03G/256.00G`

Aun así, como regla general antes de flashear futuras compilaciones sobre otras
unidades sigue recomendándose verificar las propiedades reales (`getprop`) antes
de iniciar el OTA, porque `SystemUpdaterSample` no bloquea discrepancias de
`pre-device` ni de sufijo `otasuffix`.

| Propiedad | Unidad documentada ([DEVICE.md](../architecture/DEVICE.md)) | `update14_HdBT.zip` |
|---|---|---|
| **Modelo / `pre-device`** | `GT7HPro-CAR` | `GT7H-CAR` (`ro.project.name=GT7H`, `ro.project.code=K01L00`, `ro.product.devicecode=NK1`) |
| **Build Display ID** | `QCOM 685-GT7HPro-GL-user-20260330.162110` | `GT7H-GL-user-20261119.103722` |
| **Plataforma / Placa** | `FIB-KSW-002` · Snapdragon 685 (`KHAJE`, 2,80 GHz) | `bengal` / `qcom,khaje` (`soc_id` 518/561 → SM6225, 444 → SM6115) |
| **Clasificación interna Choiceway** | `PLATFORM_GT7_PRO_FIBO` (`"5"`, CPU 2,8 GHz, GPU 1260M) | `PLATFORM_GT7_FIBO` (`"4"`, CPU 2,4 GHz, GPU 1,1G) |
| **Densidad UI** | `320 dpi` (`2400×896`) | `ro.sf.lcd_density=240` |
| **Sufijo OTA y Bluetooth** | Pendiente de comprobar en vivo | `ro.product.otasuffix=HdBT`, `ro.bluetooth.role=dual` |

### Qué significa `HdBT`

En el esquema de nombres de Choiceway (`update14_H.zip` vs `update14_HdBT.zip`):

- **`H`**: familia Fibocom `GT7H` (`SC228`).
- **`dBT`**: **Dual Bluetooth** (`ro.bluetooth.role=dual`):
  1. **Bluetooth UART secundario (`CQ8761` / Blink):** `/system/bin/blink`,
     `libblinkAEC.so`, licencia BitAnswer en `/metadata/third/.btlicense`,
     GPIO 1217 y puerto serie `/dev/ttyHS2` / `/dev/BT_serial` en `BTSuite.apk`.
  2. **Bluetooth Qualcomm QTI + códecs HD:** `android.hardware.bluetooth@1.0-service-qti`,
     `vendor.qti.hardware.bluetooth_audio@2.0`, A2DP offload `sbc-aptx-aptxtws-aptxhd-aac-ldac`
     y `TransmitBt.apk`.

### Riesgos de incompatibilidad

1. **Sin barrera de seguridad en el instalador:** `SystemUpdaterSample` configura
   `verify_payload_metadata=false` y `payload_properties.txt` no incluye
   `BSP_SELECT`, por lo que el actualizador **no comprueba `pre-device=GT7H-CAR`**
   y aplicará el paquete aunque el modelo no coincida.
2. **Particiones de bajo nivel:** el OTA reescribe `xbl`, `xbl_config`, `abl`,
   `tz`, `hyp`, `dsp`, `boot`, `dtbo` y `vendor`. Una discrepancia de SKU/placa
   (PMIC, DDR, `DisplayDxe` o chip Dual-BT) puede provocar fallos de arranque
   (`msboot.sh` reiniciando a recovery tras 300 s) o rotura de audio/llamadas BT.
3. **Regresión de densidad:** `ro.sf.lcd_density=240` frente a los `320 dpi`
   actuales.

### Comprobación obligatoria previa

Antes de actualizar, leer las propiedades reales por ADB y confirmar con el
proveedor que el paquete coincide con el hardware:

```bash
adb shell getprop ro.product.device
adb shell getprop ro.product.model
adb shell getprop ro.product.otasuffix
adb shell getprop ro.bluetooth.role
adb shell getprop ro.build.display.id
adb shell getprop ro.project.name
adb shell getprop ro.project.code
adb shell getprop ro.product.board
adb shell getprop ro.boot.slot_suffix
```

---

## 3. Reemplazabilidad del sistema Android

### Frontera Treble, kernel, firma y servicios propietarios

- **Arquitectura mixta (GRF):** Android 14 QSSI (`system`/`product`/`system_ext`,
  `ro.product.vndk.version=34`) sobre `vendor` Android 11 (`bengal`,
  `ro.vndk.version=30`, VINTF `target-level="5"`, `ro.treble.enabled=true`).
- **Kernel:** `Linux 4.19.157-perf` monolítico (no-GKI), compilado con clang
  10.0.7, con drivers propietarios en kernel/DTBO: `zxw_io` (`/dev/zxw_io`,
  GPIOs de LED/sleep/USB-hub, `/sys/touch_type/*`), puentes de vídeo MIPI/LVDS
  (`lt8918`, `lt9211c_csi`, `lt9211d_u2`), decodificadores de cámara AHD/CVBS
  (`pr2000`/`pr2000k`, `xs9922`) y controladores táctiles (`gt9xx`, `focaltech`,
  `gsl`, `novatek`).
- **HALs de `vendor` (`vendor/etc/vintf/manifest.xml`):** casi todos son AOSP/QTI
  estándar (`audio@6.0`, `bluetooth@1.0`, `camera.provider@2.4`, `gnss@2.1`,
  `graphics.composer@2.4`, `radio@1.4`, `wifi@1.0`). El **único HAL propietario
  OEM** es `vendor.fibo.multicamera@1.0::IFiboMultiCamera/default`.
- **Daemons propietarios de `vendor`:** `fibo_auto_frvc` (cámara trasera temprana
  leyendo `/dev/ttyHS1` + `privdata2`), `frvc_monitor`, `rvc_drm`, `fibo_wccd`,
  `fibo_license_server`, `mutualex` y `uknet.ko` (uCloudLink virtual SIM).
- **Daemons propietarios de `system`:** `msboot.sh` (watchdog de arranque de
  300 s que reinicia a recovery si falla `system_server`/`sys.boot_completed`),
  `blink` (BT secundario `CQ8761`), `z-link` + `zlink5.sh` + `find_mfi`
  (CarPlay/Android Auto USB `iap.gs0`+`ncm.gs1` e I2C MFi), `getserialservice`,
  `install_apk.sh`/`install_apk2.sh` (`u:r:su:s0`, ejecutados por `EventCenter`)
  y **`remote_adb.sh` + `/system/bin/frpc`**.
- **Firma de plataforma:** todas las APKs de sistema y Choiceway inspeccionadas
  (`framework-res`, `SystemUI`, `SysVarProvider`, `EventCenter`, `CustomerUI`,
  `BTSuite`, `TransmitBt`, `ZXW_Launcher3`, `zlink5-ksw`, `NaviSettings`,
  `FatSet`, `UpdateMCU`, etc.) están firmadas con la **`testkey` pública de AOSP**
  (`SHA256=C8:A2:E9:BC…19:2A:B8`) y corren en `UID 1000`
  (`sharedUserId="android.uid.system"`).
- **Hallazgos de seguridad en stock:** a pesar de declararse `user/release-keys`,
  el firmware fija `ro.adb.secure=0`, `ro.debuggable=1`,
  `persist.sys.usb.config=adb`, SELinux permisivo (`>>>>IsEnforcing FALSE` en
  `/system/bin/init`) e incluye `remote_adb.sh` + `frpc` (Go ELF64) capaz de
  abrir un túnel TCP inverso del puerto local ADB `5555` hacia `zxwgps.vip`.

### Evaluación de los 3 niveles de reemplazo

| Nivel | Enfoque | Viabilidad | Qué funciona / qué se rompe |
|---|---|---|---|
| **Nivel 1** | Reemplazo total (kernel + vendor + AOSP desde cero) | **Inviable** | Sin código fuente del kernel `4.19.157`, `zxw_io`, `lt9211c`/`lt8918`, `pr2000`/`xs9922`, `vendor.fibo.multicamera` ni blobs QTI/Blink. Se perderían pantalla, cámaras, DSP y gestión ACC/MCU. |
| **Nivel 2** | GSI AOSP 14 en `system`+`product` manteniendo `vendor`+`boot`+`dtbo` | **Arrancable, coste y riesgo altos** | Arranca por Treble VNDK 30 con GPU, Wi-Fi, GPS y audio QTI básicos, pero pierde `EventCenter`, MCU/CAN, conmutación MMI, cámara integrada, `blink` BT, `z-link` CarPlay y `install_apk.sh`. Al usarse AOSP `testkey`, en teoría podrían portarse `EventCenter`+`SysVarProvider`+daemons a una GSI `testkey`, pero con alto riesgo de regresiones en el coche. |
| **Nivel 3 (Recomendado)** | Stock Android 14 limpio/endurecido + `a5-launcher` como Home | **Óptimo** | Conserva el 100 % de compatibilidad hardware/MCU/MMI/cámara/CarPlay y permite retirar bloatware y el acceso remoto no deseado. |

- **Componentes eliminables o deshabilitables en Nivel 3 (si no se usan):**
  `remote_adb` (`remote_adb.sh` + `frpc` hacia `zxwgps.vip`), `GlocalMeCarUI`,
  `Uservice`, `uknet.ko`, `ecar`, `Esexplorer`, `TXZWeatherApp`, `Weather`,
  `AirPurifier`, `Ambient`, `CarKtv`, `Dsp`, `Equalizer`, `KSWAux`, `KSWCmmb`,
  `KSWDvd`, `KSWDvr`, `KSWFCamera`, `MS9120`, `LogCapture`, `ivicar` (sin 360) y
  `ZXW_Launcher3` (verificar dependencias de `CustomerUI` antes de deshabilitarla).
- **Componentes que deben conservarse:** `EventCenter`, `SysVarProvider`,
  `BTSuite` + `blink` (en unidades Dual-BT), `zlink5-ksw` + `z-link` +
  `find_mfi`, `NaviSettings`, `FatSet`, `UpdateMCU`, `getserialservice`,
  `msboot.sh` y los servicios de `vendor`.

---

## 4. Comunicación MMI / CAN / MCU ↔ Android

### Comparativa de APKs clave frente a la línea base de marzo de 2026

| Paquete | Línea base (marzo 2026) | `update14_HdBT` (noviembre 2026) | Estado |
|---|---|---|---|
| `com.szchoiceway.eventcenter` | `1.0-2026-03-30:15-56` (`7a0bd57d…`) | `1.0-2026-11-18:17-47` (`ddd33baf…`) | Actualizada; **`IEventService`/`ICallbackfn` 100 % compatibles** |
| `com.szchoiceway.ksw_dashboard` | `1.02026-03-30:15-56` (`e2e89823…`) | `68f45343…` | Actualizada |
| `com.szchoiceway.providers.settings` | `14` (`7d0ad489…`) | `7d0ad489…` | **Idéntica byte a byte** |
| `com.szchoiceway.customerui` | `1.02026-03-30:15-53` (`07ae2c09…`) | `7bcee67d…` | Actualizada |
| `com.szchoiceway.fatset` | `1.02026-03-30:15-56` (`fb5a56a3…`) | `ed308552…` | Actualizada |
| `com.szchoiceway.settings` | `1.02026-03-30:15-57` (`7b2f4a25…`) | `c0cfcd5a…` | Actualizada |
| `com.szchoiceway.updatemcu` | `1.02025-11-27:16-17` (`2149cdb5…`) | `a641347f…` | Actualizada |

### Compatibilidad Binder y cambios en `EventCenter`

- **`IEventService.java`, `ICallbackfn.java` y `ZXWSerialPort.java` son idénticos
  byte a byte** a marzo de 2026:
  - `TRANSACTION_setDashBoardCallback = 120`
  - `TRANSACTION_getGearType = 154`
  - `setOriginalVehicleCallback = 150`, `setAirDataCallback = 153`,
    `setKnobCallback = 156` (sigue siendo un stub vacío; `msg 99` no se emite).
- **Cambios principales en `EventCenter` (noviembre 2026):**
  - Soporte para plataforma `GT9H` (`PLATFORM_GT9H = "7"`), sustituyendo
    `/dev/zxw_io` por `/sys/zxwio/ioctrl` + UEvents en ese modelo.
  - **`00/A1/10`:** incorpora decodificación de luces de cruce (`b[5] & 0x10`),
    largas (`b[5] & 0x20`) y largas automáticas (`b[5] & 0x40`).
  - **`00/A1/1E` (nuevo):** climatización trasera (`mRearAirData`), publicada
    en `ZXW_ACTION_SEND_MCU_DATA_FROM_EVENTCENTER` (`"data"`).
  - **`00/A1/17`:** añade guarda `MODE_REVERSE_ORIGINAL`, opción de inversión
    prev/next (`KSW_STEERING_WHEEL_CONTROL_PREV_NEXT_REVERSE`) y filtro
    `dualBtPreventMediaButton()`.
  - **`00/70`:** añade subcomandos `56` (`KSW_DATA_QUICK_START`), `57`
    (`KSW_DATA_MCU_SLEEP_CONTROL`) y `58` (`0x3A`, fragancia).
  - **Bluetooth Dual / `HdBT`:** `AT+STOP` / `AT+BTEN=1|0` por `/dev/BT_serial`,
    reconexión A2DP en `BluetoothManager`, `BlinkAiUtil` y nuevas claves en
    `SysProviderOpt`.

### Mapa completo de transporte y comandos MCU

- **UART:** `/dev/ttyHS1` (`0660 system:system` según `vendor/ueventd.rc`) a
  `115200` baudios vía `libserial_port.so` (`SerialReadThread` + `mSendThread`,
  ACK con espera de 500 ms y 3 reintentos).
- **Formato de trama KSW (`0xF2`):**
  `[0xF2, dataType, cmdId, payloadLen, payload..., checksum]`
  con `checksum = ((sum(bytes[1 .. 3+payloadLen])) & 0xFF) ^ 0xFF`.
- **Nodos de control hardware:** `/dev/zxw_io` (`0666`, táctil OEM en paquetes
  de 4 bytes `(down<<31)|(id<<29)|(x<<16)|y`), `/sys/touch_type/*`,
  `/sys/lt9211/*`, `/sys/lt8918/*`, `/sys/pr2000k/*`, `/sys/zxw/xs9922b_param`
  y `/dev/BT_serial`.
- **Comandos RX principales (`MCU → Android`):**
  - `00/A1/10`: luces, auto-park, tecla P, freno de mano, cinturón, marcha, intermitentes.
  - `00/A1/12`: puertas, capó y maletero → `DashBoardCallback(93)`.
  - `00/A1/13`: ángulo de volante (hasta 540°).
  - `00/A1/14`, `00/A1/15`, `00/A1/16`: PDC delantero/trasero y vista de marcha atrás.
  - `00/A1/17`: ruleta/joystick MMI (`1..7`) y botones de volante/consola (`8..33`).
  - `00/A1/18`: hora del coche (`AlarmManager.setTime`).
  - `00/A1/19`: telemetría de conducción (~10 Hz) → `DashBoardCallback(90, 95, 96)`.
  - `00/A1/1A`: conmutación pantalla Android / OEM (`KSW_ORIGINAL_START`/`END`).
  - `00/A1/1C` y `00/A1/1E`: climatización delantera y trasera.
  - `00/A1/1D`: captura CAN cruda (`CanGatherUtil2`).
  - `00/10`, `00/11/*`, `00/12`, `00/1B`, `00/1E`, `00/27`, `00/2A`, `00/2B`:
    ACC/sleep, cámara, brillo, versión MCU, táctil OEM, diagnósticos, avisos de
    voz, actitud/IMU de 6 bytes y señal MIPI OEM.
- **Comandos TX principales (`Android → MCU`):** `00/61` (handshake/heartbeat),
  `00/62` (volumen), `00/63` (llamada BT), `00/64` (hora), `00/65-66` (EQ/DSP),
  `00/67-68` (modo/canal audio), `00/69` (mux vídeo OEM/Android), `00/6B`
  (táctil hacia OEM), `00/6C` (brillo), `00/70` (ajustes de fábrica) y `0x40`/`0xA0`/`0xB0`
  (actualización CAN/MCU).

### Captura propia vs consumo de `EventCenter`

- **Lectura directa desde una app normal:** imposible por permisos DAC `0660
  system:system` en `/dev/ttyHS1`; además la UART es de **consumidor único** y
  un segundo lector corrompería las tramas de `EventCenter` (vídeo OEM, cámara,
  táctil y apagado ACC).
- **Sustitución completa de `EventCenter`:** desaconsejada (~13.900 líneas en
  `EventService.java` gestionando funciones críticas de alimentación y vídeo),
  sobre todo porque `EventService`, `SysVarProvider` y sus broadcasts **no
  exigen permisos** a las apps consumidoras.

### Eventos ya accesibles que `a5-launcher` aún no consume

1. **En el callback `txn 120` ya conectado (`setDashBoardCallback`):**
   - `msg 91` (`00/A1/10`): cruce (`b[5]&0x10`), largas (`b[5]&0x20`), largas
     automáticas (`b[5]&0x40`), posición (`b[5]&0x01`), auto-park (`b[5]&0x02`),
     tecla P (`b[5]&0x04`), cinturón (`b[6]&0x01`), marcha cruda (`(b[6]>>1)&3`),
     intermitente izquierdo (`b[6]&0x08`) y derecho (`b[6]&0x10`).
   - `msg 96`: `[gearType, smallLight, leftTurn, rightTurn, 6B IMU/actitud]`.
   - `msg 95`: cadena de temperatura de climatización (`str`).
2. **Ruleta MMI y botones de volante (`00/A1/17`):**
   - Cuando `com.lito.a5launcher` está en primer plano, `EventCenter` inyecta
     `KeyEvent` estándar de Android para la ruleta/joystick (`19..23` D-pad/Enter,
     `61` `TAB` para giro horario `6`, `19` `DPAD_UP` para giro antihorario `7`).
   - Los botones de volante/MMI emiten el broadcast `ZXW_CAN_KEY_EVT`
     (`extra: ZXW_CAN_KEY_EVT_EXTRA`).
3. **Otros broadcasts públicos (sin colisión de callbacks de slot único):**
   - `ZXW_ACTION_SEND_MCU_DATA_FROM_EVENTCENTER` (`"data"`): tramas `00/A1/1C`
     (clima delantero) y `00/A1/1E` (clima trasero).
   - `ZXW_ACTION_GEAR_TYPE_CHANGE`, `MCU_MSG_BACKCAR_START_EVT`/`END`,
     `KSW_ORIGINAL_START`/`END`, `BT_STATE`, `ZXW_ACTION_BT_PHONE_CALL_INTERFACE`,
     `ZXW_ACTION_UPDATE_AUTO_PARK_STATUS`, `ZXW_ACTION_TXZ_VOICE__BROADCAST`,
     `ZXW_ACTION_RECEIVE_DIAGNOSIS_MESSAGE` y `ZXW_CAN_VER_CHANGE`.
4. **No accesibles sin `KESAIWEI_SYS_CAMERA_SELECTION == 3`:** ángulo de volante
   (`00/A1/13`) y radar PDC (`00/A1/14`, `00/A1/15`), que en modo normal solo
   entran a `MipiModeUtil`/`CameraUtilLD`.

### Cámara de marcha atrás, modos `KESAIWEI_SYS_CAMERA_SELECTION` y sensores PDC

Análisis exacto en `EventCenter` (`EventService.java`, `MipiModeUtil.java`,
`MipiViewReverse.java`, `MipiViewOriginal.java`, `CameraUtilXYQ.java`,
`CameraUtilLD.java`) y `NaviSettings` (`FragmentSystemSet_BackCar.java`):

#### Qué abre el panel de marcha atrás/PDC en modo `0` (por defecto)
- **Es un overlay Android `WindowManager` (`type = 2009`) dentro de `EventCenter`
  (`MipiViewReverse`),** no conmutación hardware `lt9211` ni `fibo_auto_frvc`
  (que solo actúa en arranque temprano antes de Android).
- Flujo exacto: MCU envía `00/11/01` (`b[5]=1`) → `EventService.onCmdKSW0x00_0x11_0x01Event()`
  → `backcarConnected_KeSaiWei(true)` → `MipiModeUtil.startMode(MODE_REVERSE)` →
  `MipiViewReverse.showView()`.
- En perfil Audi (`mUiIndex == 4 || mIsUgAudi`), infla `layout_audi_mipi_screen_reverse*.xml`:
  izquierda `TextureView` (cámara) + `CustomTrackView` (líneas de volante);
  derecha `layoutRadar` (`CustomFrontRadarView` + `CustomRearRadarView`).

#### Significado de todos los valores de `KESAIWEI_SYS_CAMERA_SELECTION`

| Valor | Opción en `NaviSettings` | Constante `MipiReverseParam` | Comportamiento en `EventCenter` |
|---:|---|---|---|
| `0` | Cámara aftermarket *(por defecto)* | `CAMERA_AFTER_INSTALL` | `00/11/01` abre `MipiViewReverse` (vídeo cámara + líneas + PDC). Sin broadcasts PDC/volante. |
| `1` | Cámara original | `CAMERA_ORIGINAL` | `00/11/03` abre `MipiViewOriginal` (vídeo LVDS OEM, sin overlay PDC Android). Sin broadcasts PDC/volante. |
| `2` | Cámara 360 externa | `CAMERA_EXTRA_360` | `00/11/02` abre `MipiViewReverse`. Sin broadcasts PDC/volante. |
| `3` | Android 360 (`com.ivicar.avm`) | `CAMERA_ANDROID_360` | Ignora `00/11/01..03`; la marcha atrás la dispara `00/A1/10` (`mGearType == 3`) hacia `com.ivicar.avm` (`ZXW_ACTION_ENTER_REVERSE_IMAGE`). **Único modo** que instancia `CameraUtilXYQ` (al arrancar `EventService`, requiere reinicio) y emite broadcasts PDC/volante. |

#### Ruta de `00/A1/13..16`, tecla `P` y claves `SysVar` relacionadas
- **`00/A1/13` (volante), `00/A1/14` (PDC delantero) y `00/A1/15` (PDC trasero):**
  en modos `0/1/2` van únicamente a `MipiViewReverse` (sin ningún método AIDL
  ni broadcast público). Solo en modo `3` (con `SDK_INT != 31`) `CameraUtilXYQ`
  emite `com.szchoiceway.eventcenter.EventUtils.MCU_CAR_CAN_RADAR_INFO` (hasta
  12 sensores) y `com.choiceway.eventcenter.EventUtils.ZXW_CAN_WHEEL_TRACK_EVT`.
- **`00/A1/16` (radar auxiliar):** únicamente llama a
  `CameraUtilXYQ.showSupportRadar(z)` → broadcast
  `com.szchoiceway.action.AUXILIARY_RADAR` (solo en modo `3`; ignorado en `0/1/2`).
- **Tecla `P` (`00/A1/10` bit `0x04`) y `00/A1/14-15` fuera de marcha atrás:**
  `EventCenter` no abre `MipiViewReverse` ni emite broadcasts por sí solo;
  `MipiViewReverse.setFrontRadarData`/`setRearRadarData` solo refrescan la UI si
  el overlay ya estaba abierto (`mAddView == true`). Cualquier cambio de pantalla
  al pulsar `P` lo decide el MCU enviando `00/11/01`/`03` o `00/A1/1A` (`b[5]=2`).
- **Claves de configuración comprobadas:**
  - `KESAIWEI_SYS_RADAR` (`0`/`1`): solo oculta/muestra `layoutRadar` dentro de
    `MipiViewReverse` (no suprime el overlay ni publica PDC).
  - `KESAIWEI_SYS_REVERSING_TRACK` (`0`/`1`): solo oculta/muestra las líneas de
    trayectoria dentro de `MipiViewReverse`.
  - `KSW_ORIGINAL_RADAR_REVERSE`: reenvía `00/70` subcomando `39` al MCU; no
    publica PDC hacia Android.
  - No existe ninguna clave `SysVar` ni método `IEventService` que publique PDC
    en modo `0/1/2` ni que suprima `MipiViewReverse` en modo `0`.

#### Implicaciones prácticas para integrar PDC en `a5-launcher`
- **Si el coche tiene cámara trasera aftermarket (modo `0`):** no se puede
  recibir PDC en `a5-launcher` ni evitar `MipiViewReverse` mediante ajustes
  stock sin perder la cámara trasera (cambiar a modo `3` desactiva `MipiViewReverse`
  y lanza `com.ivicar.avm`).
- **Si el coche NO tiene cámara trasera (solo sensores PDC):** cambiar a modo
  `3` (`Android360`, reiniciando para que `EventService` cree `CameraUtilXYQ`)
  y deshabilitar `com.ivicar.avm` (`pm disable-user --user 0 com.ivicar.avm`)
  evita que salte `MipiViewOriginal`/`MipiViewReverse` y habilita los broadcasts
  públicos de `CameraUtilXYQ`:
  - **`com.szchoiceway.eventcenter.EventUtils.MCU_CAR_CAN_RADAR_INFO`**
    (`EventUtils.CAR_CAN_DATA`, `byte[13]`): `[0]=0`, `[1..6]` delanteros
    (lat. izq, izq, centro-izq, centro-dch, dch, lat. dch), `[7..12]` traseros
    (mismo orden). Escala `radarData(i) = (i * 160) / 253` (`161` = libre,
    `1..159` ≈ distancia en cm; a `> 30 km/h` fuerza `255 → 161`).
  - **`com.choiceway.eventcenter.EventUtils.ZXW_CAN_WHEEL_TRACK_EVT`**
    (`ZXW_CAN_WHEEL_TRACK_EVT_EXTRA`, `int`): bit 7 (`0x80`) = izquierda (`0` =
    derecha), bits `0..6` = magnitud `0..38` proporcional a `0..540°`.
  - **`com.szchoiceway.action.AUXILIARY_RADAR`** (`state`: `1`/`0`, desde `00/A1/16`).
  - **`com.szchoiceway.action.ENTER_REVERSE_IMAGE`** / **`EXIT_REVERSE_IMAGE`**.
  - **Persistencia al deshabilitar `com.ivicar.avm`:** `EventService.startServices()`
    solo habilita `com.ivicar.avm` la primera vez mientras
    `KSW_HAS_ENABLE_360_APK` sea `false` y acto seguido lo guarda en `"1"`, por
    lo que deshabilitar `com.ivicar.avm` tras el primer reinicio en modo `3` se
    mantiene entre reinicios.

---

## 5. Actualización OTA conservando nuestro software y datos

### Mecanismo real de instalación (`SystemUpdaterSample`)

1. Al conectar un USB/SD (`MEDIA_MOUNTED`), `com.example.android.systemupdatersample`
   (`UpdateReceiver` → `UpdateService` → `BSPSelect`) lee `ro.product.otasuffix`
   (`HdBT`) y busca en la raíz `<usb>/update14_HdBT_force.zip` o
   `<usb>/update14_HdBT.zip`.
2. Lanza `MainActivity` con el paquete:
   - **Modo manual (`MANU`, por defecto sin `auto_upgrade.txt`):** espera
     confirmación del usuario en **Apply** y reinicia al finalizar.
   - **Modo automático (`AUTO`):** si existe `auto_upgrade.txt` junto al zip,
     cuenta atrás de 30 s, aplica y reinicia solo tras 10 s.
   - **Peligro a evitar:** `EvtModelFile` en `EventCenter` busca en el USB
     `OEM/zxw_restore_factory.txt`; si existe, lanza `FACTORY_RESET` tras 10 s.
3. Aplica `payload.bin` mediante **`UpdateEngine.applyPayload()`** sobre el slot
   A/B inactivo (`force_switch_slot=true`), sin reiniciar a recovery para flashear
   y sin borrar `/data`.

### Qué se conserva y qué se sobrescribe

| Elemento | Ubicación | Resultado tras OTA A/B |
|---|---|---|
| Apps instaladas (`com.lito.a5launcher`, Waze, etc.) | `/data/app` | **Conservado** |
| Datos privados de apps (`SharedPreferences`, ficheros) | `/data/data/<pkg>`, `/data/user_de/0/<pkg>` | **Conservado** |
| Almacenamiento interno | `/sdcard` (`/data/media/0`) | **Conservado** |
| `SysVar.db` y prefs de `EventCenter` | `/data/user_de/0/com.szchoiceway.*` | **Conservado** |
| `zxw_factory_config.xml`, LCD, táctil, licencias | `/mnt/privdata1`, `privdata2`, `privdata3` | **Conservado** *(la copia de fábrica en `/product/app/zxw_factory_config.xml` sí se sobrescribe, pero no afecta mientras existan `privdata1`/`SysVar`)* |
| `bootanimation.zip` y `bootlogo.zip` personalizados | `/mnt/privdata1/` y `privdata2` (vía `FatSet`) | **Conservado** (`libbootanimation.so` prioriza `/mnt/privdata1/bootanimation.zip`; solo se perdería si se copió manualmente a `/system/media`) |
| Launcher por defecto (`ROLE_HOME`) | `/data/system/users/0/` | **Conservado** *(verificar tras el primer arranque)* |

### Inventario de copia de seguridad de `a5-launcher`

`com.lito.a5launcher` declara `android:allowBackup="false"`, por lo que
`adb backup` **no** respalda sus datos. Todo su estado persistente está en:

- **`shared_prefs/*.xml` (11 ficheros):** `launcher_settings`, `launcher_language`,
  `cockpit_map_location`, `current_boot_trip`, `distance_since_refuel`,
  `total_statistics`, `range_consumption_model`, `consumption_calibration`,
  `journey_history`, `functional_event_settings` y `assistant_settings` (API keys
  cifradas con Android Keystore; sobreviven a un OTA A/B sin wipe, pero no son
  restaurables tras un borrado de fábrica).
- **`files/`:** `poi/` (`sources/*.geojson`, `icons/*.png`, `categories.json`,
  `alert-distances.json`), `journey-history/` (`record-*.json`),
  `functional-event-journal/`, `assistant-errors/` y `map-debug-logs/` (los
  cachés `map-styles`, `mbgl-offline.db` y `cache/*` son reconstruibles).
- **Exportable desde la UI:** viajes/parciales (`a5-journeys-*.json`, solo
  exportación), logs funcionales (`a5-functional-logs.zip`), logs de mapa y
  errores del asistente. Los POIs y `SharedPreferences` no tienen exportación
  directa desde UI.

### Procedimiento seguro paso a paso

1. **Verificación de compatibilidad:** ejecutar los `getprop` de la sección 2 y
   detenerse si `GT7HPro-CAR` / `otasuffix` no coinciden con el firmware.
2. **Copia de seguridad previa:**
   - Exportar viajes y logs desde la UI de `a5-launcher`; conservar aparte los
     ficheros fuente de POIs y las API keys del asistente.
   - Con `adb` (en este firmware `20261119GT_K_GL`, `adbd` ya corre de serie como `uid=0(root)` con `context=u:r:su:s0`, `ro.secure=0`, `ro.debuggable=1` y sin binario `su`/`sudo`, por lo que los comandos `adb shell` se ejecutan directamente como root):
     ```bash
     adb shell "tar -czf /sdcard/backup_a5launcher.tar.gz /data/data/com.lito.a5launcher/shared_prefs /data/data/com.lito.a5launcher/files"
     adb shell "tar -czf /sdcard/backup_oem_sysvar.tar.gz /mnt/privdata1 /data/user_de/0/com.szchoiceway.providers.settings /data/user_de/0/com.szchoiceway.eventcenter/shared_prefs"
     adb shell "dd if=/dev/block/by-name/privdata2 of=/sdcard/privdata2.img && dd if=/dev/block/by-name/privdata3 of=/sdcard/privdata3.img"
     adb pull /sdcard/backup_a5launcher.tar.gz ./
     adb pull /sdcard/backup_oem_sysvar.tar.gz ./
     adb pull /sdcard/privdata2.img ./
     adb pull /sdcard/privdata3.img ./
     ```
3. **Preparar el USB (FAT32):** copiar únicamente `update14_HdBT.zip` en la raíz,
   comprobar su SHA-256 en el propio USB y asegurarse de que **no** existen
   `auto_upgrade.txt` ni `OEM/zxw_restore_factory.txt`.
4. **Aplicar con alimentación estable / motor en marcha:** conectar el USB,
   confirmar en `SystemUpdaterSample` (**Apply**), esperar a que termine la
   escritura y verificación de los ~2,17 GB y dejar reiniciar al nuevo slot
   (hasta 3–5 min en el primer arranque).
5. **Verificación post-actualización:** confirmar el cambio de
   `ro.boot.slot_suffix` y `ro.build.display.id`, comprobar que `a5-launcher`
   conserva datos/POIs/viajes/telemetría y sigue como Home, validar cámara
   trasera, MMI y `bootanimation`, y retirar `update14_HdBT.zip` del USB.

---

## 6. Acceso root nativo vía ADB (verificado en dispositivo real)

Comprobado directamente sobre el equipo físico con el firmware `20261119GT_K_GL`:

- `ro.build.type=user`
- `ro.secure=0`
- `ro.debuggable=1`
- `service.adb.root` vacío (`adb root` devuelve `adbd is already running as root`)
- `which su` / `which sudo`: no instalados (por eso herramientas como CPU-Z muestran `Root Access: No`)
- `adb shell id`: `uid=0(root) gid=0(root) ... context=u:r:su:s0`

### Implicaciones técnicas
- Toda sesión `adb shell` dispone de privilegios `root` (`u:r:su:s0`) de forma nativa sin necesidad de `su -c` ni Magisk, mientras que las aplicaciones de usuario no pueden elevar privilegios por su cuenta.
- Permite acceso directo de lectura/escritura a `/data`, `/mnt/privdata1` (`bootanimation.zip`, `zxw_factory_config.xml`), `SysVar.db`, backups completos (`tar`/`dd`), `pm disable` a nivel sistema, concesión de permisos especiales (`WRITE_SECURE_SETTINGS`, `SYSTEM_ALERT_WINDOW`, accesibilidad) y diagnóstico en vivo de `EventCenter`, `SystemUI` y `WindowManager`.
- Las particiones del sistema (`/system`, `/product`) siguen pudiendo estar montadas en solo lectura (`EROFS`/`dm-verity`), por lo que cualquier personalización debe priorizar `/data`, `/mnt/privdata1`, overlays RRO o permisos concedidos por ADB antes que modificar particiones de sistema.
