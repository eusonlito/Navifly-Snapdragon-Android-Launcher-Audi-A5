# Telemetría OBD2 opcional (Vgate iCar Pro BLE 4.0)

`A5 Cockpit` soporta de forma **totalmente opcional** un adaptador OBD2
Bluetooth Low Energy (diseñado y validado para **Vgate iCar Pro BLE 4.0**, con
fallback a Bluetooth Clásico SPP).

La aplicación funciona de forma completa **con y sin adaptador**:
- **Sin adaptador** (o desactivado, desconectado, en reposo o con lecturas
  caducadas `> 3,5 s`): no se abre Bluetooth ni se piden permisos; el consumo
  usa automáticamente el modelo físico CAN calibrado (curva continua 20–212 km/h,
  corte en retención DFCO, carga de A/C y arranque en frío).
- **Con adaptador conectado:** el caudal real reportado por la ECU sustituye al
  estimador físico en cada muestra, manteniendo intactos el resto de contadores
  (viaje, parcial, total, autonomía y depósito virtual).

---

## 1. Hardware recomendado y perfiles Bluetooth

El soporte está optimizado para **Vgate iCar Pro BLE 4.0** por tres motivos:
1. **Auto-sleep y auto-wake reales** (~3 mA en reposo, seguro en un puerto OBD2
   con 12 V permanentes como el del Audi A5 B8.5; despierta al arrancar sin
   botón físico).
2. **Bluetooth Low Energy (BLE 4.0 GATT):** evita los bloqueos habituales del
   stack Bluetooth clásico (manos libres) en unidades Android ChoiceWay.
3. **Protocolo ISO 15765-4 CAN (11-bit, 500 kbps):** compatible con motores
   diésel VAG 2.0 TDI.

### Perfiles GATT BLE soportados (autodetección en orden de prioridad)

| Prioridad | Perfil | Servicio UUID | Notificación (RX) | Escritura (TX) |
|---|---|---|---|---|
| 1 | Vgate iCar Pro (estándar) | `000018f0-0000-1000-8000-00805f9b34fb` | `00002af0-...` | `00002af1-...` |
| 2 | Vgate / ELM BLE genérico | `0000fff0-0000-1000-8000-00805f9b34fb` | `0000fff1-...` | `0000fff2-...` |
| 3 | ELM327 Dual-Mode BLE | `e7810a71-73ae-499d-8c15-faa9aef0c3f2` | `bef8d6c9-...` | `bef8d6c9-...` |
| 4 | Fallback genérico | Primer servicio no estándar con Notify/Indicate + Write | Auto | Auto |

También incluye transporte **Bluetooth Clásico RFCOMM SPP** (`00001101-...`) si
se selecciona un adaptador emparejado en modo clásico (`Android-Vlink`).

---

## 2. Arquitectura y componentes

Todo el módulo reside en `com.lito.a5launcher.obd`:

- `ObdModels.kt`: estados de conexión, perfiles GATT, telemetría en vivo con
  control de frescura (`3,5 s` para caudal y `15 s` para refrigerante) y bitmap
  de PIDs soportados.
- `ObdProtocolDecoder.kt`: inicialización ELM327 (`ATZ`, `ATE0`, `ATL0`, `ATS0`,
  `ATH0`, `ATSP6` con fallback a `ATSP0`, `ATAT1`), decodificación de respuestas
  Mode 01 y UDS `0x22` (incluyendo tramas multi-frame ISO-TP) y detección de
  errores (`NO DATA`, `7F ...`).
- `ObdTransport.kt`: implementaciones `BleObdTransport` (`TRANSPORT_LE`, MTU
  dinámico + fragmentación segura de 20 bytes) y `ClassicSppObdTransport`.
- `ObdSettingsStore.kt`: persistencia en `SharedPreferences("obd_settings")`.
- `ObdTelemetryManager.kt`: escaneo BLE + emparejados, ciclo de reconexión con
  backoff exponencial (`3 s → 30 s`), polling en dos cadencias y sondeo
  diagnóstico completo de ECU.
- `ObdSettingsPanel.kt`: pestaña **Ajustes → OBD2** con gestión de permisos en
  tiempo de ejecución, escaneo, telemetría en vivo y consola de diagnóstico.

---

## 3. Estrategia de lectura de consumo en 2.0 TDI

Durante la inicialización, `ObdTelemetryManager` consulta los mapas de PIDs
soportados (`01 00`, `01 20`, `01 40`, `01 60`, `01 80`) y elige automáticamente
la mejor fuente disponible para el caudal de combustible (ciclo rápido ~2 Hz):

1. **SAE J1979 Mode 01 PID `0x5E`** (*Engine Fuel Rate*): `((A·256)+B)·0,05 L/h`.
2. **SAE J1979 Mode 01 PID `0x9D`** (*Multi-fuel rate*): `((A·256)+B)·0,02 g/s`
   convertido a `L/h` con densidad diésel EN 590 (`835 g/L`).
3. **VAG UDS `22 F4 5E`** sobre la ECU física `0x7E0`: espejo ISO 14229 del
   caudal `0x5E` en `L/h`.
4. **Cálculo diésel `MAF + Lambda` (`01 10` + `01 24`/`01 34`):** solo cuando
   la sonda banda ancha **no está saturada** (`0,75 ≤ λ ≤ 1,92`, usando
   `AFR_estequiométrico = 14,5` y `835 g/L`). En ralentí pobre o retención donde
   `λ` satura en `1,999`, se devuelve `null` para que el fallback físico/DFCO
   mantenga la precisión sin sobreestimar.
5. **Fallback automático al modelo CAN:** si la ECU no expone ninguna de las
   anteriores, se usa el modelo físico CAN mejorado **aprovechando además la
   temperatura real de refrigerante (`01 05`)** para el ajuste de motor frío
   (`multiplierFromCoolantTemp`, `1,0×` a partir de `80 °C`).

En paralelo, un ciclo lento (cada `5 s`) consulta:
- `01 05`: temperatura de refrigerante (`°C`)
- `01 04`: carga calculada del motor (`%`)
- `01 0B`: presión de admisión / sobrealimentación (`kPa`)
- `01 10`: caudal másico de aire MAF (`g/s`)
- `AT RV`: voltaje de batería (`V`)

### Reglas de integración con `TripSessionTracker`

Cuando llega una muestra fresca de caudal real de la ECU (`obdFuelFlowLitresPerHour`):
- Se integra directamente como `caudal_ECU · Δt` en `fuelUsedLitres`,
  `virtualFuelLitres`, ventana reciente de 20 km y autonomía.
- **No** se multiplica por `calibrationFactor` (evita sesgar un dato ya medido).
- **No** se añade el suplemento cinético de `PositiveAccelerationFuelEstimator`
  (el caudal real ya refleja la aceleración).
- **No** se acumula en `uncalibratedFuelSinceAnchorLitres` (no distorsiona la
  calibración del modelo estimado de respaldo).

---

## 4. Ciclo de energía y permisos en Android 14

- **Permisos:** `BLUETOOTH_SCAN` (con `neverForLocation`) y `BLUETOOTH_CONNECT`,
  con `<uses-feature android:name="android.hardware.bluetooth_le" android:required="false" />`.
  Nunca se solicitan al iniciar el launcher; solo al activar o escanear desde
  **Ajustes → OBD2**.
- **Respeto al auto-sleep del Vgate:** si **Autoconexión** está activa, el
  servicio se conecta al detectar motor en marcha (`rpm > 0`) y libera la
  conexión BLE a los **30 segundos** de apagar el motor para que el adaptador
  entre en reposo de ~3 mA.

---

## 5. Primera puesta en marcha y sondeo de ECU

Cuando conectes el **Vgate iCar Pro BLE 4.0** en el coche por primera vez:

1. Enchufa el adaptador al puerto OBD2 con el contacto dado o el motor arrancado.
2. Abre **Ajustes → OBD2**, concede permisos Bluetooth y activa **Telemetría OBD2 opcional**.
3. Pulsa **Buscar** y selecciona `IOS-Vlink` (BLE) o `Vgate iCar Pro`.
4. Una vez en estado **Conectado**, pulsa **Sondear ECU (PIDs y UDS)** en la
   tarjeta derecha.
5. La consola mostrará las respuestas exactas de `ATI`, `ATRV`, `ATDP`,
   `0100..0180`, `0104`, `0105`, `010B`, `0110`, `0124`, `0134`, `015E`, `019D`
   y `7E0 / 22F45E`. Si además tienes activa la captura RAW en **Ajustes → Logs**,
   todo el sondeo queda guardado en el fichero exportable para depuración.
