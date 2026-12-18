# Análisis local del APK de Waze 5.22.90.123

Este apunte conserva los resultados de inspeccionar el APK local para evitar
repetir la extracción. Los hallazgos de código salen del APK y del launcher;
la sección de prueba registra una petición directa mínima, sin credenciales.

## Artefacto y reproducción

- APK: `local/waze-5-22-90-123.apk`
- Paquete/versión según el manifiesto: `com.waze`, `5.22.90.123`
- SHA-256: `a45040acce4dbf79c1445a76415b8e3457dd8a720d373f81c8a98c5529f08c80`
- JADX: `1.5.5`
- Salida conservada (ignorada por Git): `local/waze-5-22-90-123-jadx/`
- Repetición: `scripts/decompile-waze-apk.sh [APK [DIRECTORIO_SALIDA]]`

La decompilación recorrió 34 505 unidades y dejó 39 423 fuentes Java y 6 997
recursos. JADX terminó con 122 errores de recuperación. La salida permite
buscar código y constantes, pero no debe tomarse como una reconstrucción exacta
del comportamiento: parte del código de red está en `libwaze.so` (aprox. 73 MB
para `arm64-v8a`) y la decompilación de DEX también reportó errores.

## Hallazgos de red relevantes

En `sources/com/waze/config/ConfigValues.java`, la constante
`CONFIG_VALUE_GEO_CONFIG_WEB_SERVICE_ADDRESS` referencia una lambda de
configuración que devuelve `https://rt.waze.com/rtserver/distrib`
(`lambda$static$63`). La misma clase contiene una dirección de staging,
`https://rt.gcp.wazestg.com:443/rtserver` (`lambda$static$64`). El APK declara
además permisos de Internet y ubicación.

Esto identifica el endpoint de distribución en tiempo real configurado por el
cliente Waze. La inspección estática no revela aquí un contrato HTTP público,
parámetros de consulta suficientes, un esquema de respuesta consumible por otras
apps ni que la llamada sea anónima. La ruta aparece como configuración del
cliente; el APK no basta para concluir que pueda consultarse directamente sin
sesión, identificadores del cliente u otros datos que construya el código
nativo.

El límite nativo también aparece en las alertas: `RtAlertsNativeManager` declara
`getRtAlertsOnRouteNTV()`, y `C18657z.getRtAlertsOnRoute()` procesa los bytes
devueltos con `RtAlertItemList.parser()`. El mensaje generado `RtAlertItem`
contiene identificador, tipo, título, icono, latitud, longitud, marca temporal
y descripción. Esto confirma que la app maneja elementos que podrían
representarse en el mapa, pero el puente JNI no identifica qué llamada de red
los alimenta ni establece que la respuesta HTTP de `rtserver/distrib` sea ese
protobuf.

El APK también define opciones de mapa para mostrar cámaras de velocidad,
cámaras de semáforo, accidentes y carriles bloqueados. Son preferencias/capas
del cliente; su presencia no demuestra que todos esos elementos se entreguen
por `rtserver/distrib` ni que ese servicio proporcione una respuesta integral
para una región.

## Prueba de acceso directo

El 5 de octubre de 2026 se envió una única petición HTTPS GET a
`https://rt.waze.com/rtserver/distrib`, sin cookies, parámetros ni otros datos
de sesión. El servidor respondió `HTTP 403`, `server: nginx`, sin tipo de
contenido y con 10 bytes; no se guardó ni examinó el cuerpo. La petición llegó
al host, pero no devolvió datos. Esto confirma que una consulta GET básica sin
credenciales no sirve para obtener alertas. No descarta que el cliente Waze
use otro método o protocolo nativo: el APK no permite construir esa petición
de forma independiente con evidencia suficiente.

También se instaló el APK en el emulador Android 16, se fijó una ubicación
simulada en Madrid y se concedieron permisos de ubicación al paquete. La app
se quedó en su pantalla propia de introducción al permiso y no llegó al mapa;
por ello no se pudo observar `getRtAlertsOnRouteNTV()` ni recibir un
`RtAlertItemList` durante la prueba. La instalación de prueba se retiró al
terminar.

## Encaje con el mapa del launcher

El launcher puede representar esos objetos si se obtienen en un formato que se
pueda convertir a GeoJSON: `PoiGeoJsonParser` valida `FeatureCollection` con
geometrías `Point`, y `CockpitMap.kt` las carga en una fuente `GeoJsonSource` de
MapLibre. Los campos de categoría y estilo ya pueden elegir icono y animación.

La tubería actual solo importa ficheros GeoJSON elegidos por el usuario y los
guarda en `filesDir/poi`; no tiene cliente remoto, refresco temporal ni modelo
de vigencia de eventos. Los límites locales son 5 MiB por fuente, 10 000 puntos
por fuente y 50 000 puntos en total. Para un feed autorizado en un formato
estable, el encaje visual es directo mediante un adaptador que convierta cada
evento a `Feature` Point y actualice una fuente dinámica. Mantener alertas
activas/expiradas y distinguir radares fijos de eventos temporales requiere
lógica adicional.

## Conclusión de viabilidad

- **Pintar eventos en el mapa:** sí, técnicamente, si hay un origen de datos
  utilizable y coordenadas convertibles a GeoJSON.
- **Usar `rtserver/distrib` como API externa:** la petición sin credenciales
  recibió 403 y el APK no aporta evidencia suficiente para construir la
  petición nativa correcta. No queda validado el consumo anónimo ni estable
  desde el launcher.
- **Sustituir la gestión interna de POIs usando solo este APK:** no queda
  validado. Extraer la URL no aporta un contrato de datos externo. El sistema
  actual puede seguir siendo la capa de dibujo mientras una fuente remota
  autorizada se resuelve; retirar la importación y administración existente
  requeriría un cambio separado en la app.

## Prueba de Waze junto al tema Mapa (18 de diciembre de 2026)

Se probó el APK anterior en un emulador Android 14 (API 34, 2400×896,
320 dpi) con una copia experimental de A5 Cockpit basada en `13895b9`.
El firmware del coche se examinó por separado. La aplicación distribuida
conserva MapLibre y su botón de navegación habitual.

| Prueba | Resultado |
|---|---|
| Superficie virtual de 1884×896 en la zona del mapa | Una `Presentation` propia se dibujó correctamente. |
| Abrir `com.waze.FreeMapAppActivity` en esa superficie | `isActivityStartAllowedOnDisplay` devolvió `false` y el inicio con `setLaunchDisplayId` produjo `SecurityException`. |
| Lanzamiento adyacente desde la actividad de inicio predeterminada | La tarea `HOME` no se mantuvo junto a Waze. |
| Lanzamiento desde una actividad auxiliar redimensionable con tarea propia | Android mantuvo visibles los instrumentos a la izquierda y Waze a la derecha, con 1190 píxeles por ventana y 20 de separación. |

Para repetir la última prueba hay que elegir A5 Cockpit como inicio y abrir
la actividad auxiliar desde el botón de navegación. Una vez visible, esta
actividad solicita Waze con `FLAG_ACTIVITY_NEW_TASK`, `FLAG_ACTIVITY_MULTIPLE_TASK`
y `FLAG_ACTIVITY_LAUNCH_ADJACENT`. En el prototipo se oculta el mapa de
MapLibre en la ventana estrecha y se conservan los mandos e instrumentos.
Se comprobó la respuesta táctil del menú de aplicaciones y de la petición
de ubicación de Waze. La prueba terminó antes de aceptar las condiciones
de Waze, sin iniciar una ruta.

### Contraste con `../firmware/update14_HdBT`

La extracción analizada corresponde a `GT7H-GL-user-20261119.103722`.

- `CustomerUI.apk` (SHA-256 `7bcee67d…`) declara `android.uid.system` e
  `INJECT_EVENTS`. Su `DisplayManage` abre la navegación en una pantalla
  virtual y reenvía los toques. El servicio `VirtualDisplayService` examinado
  abre la actividad de vídeo del fabricante.
- En `services.jar`, `ActivityTaskSupervisor.isCallerAllowedToLaunchOnDisplay`
  restringe el inicio de actividades en pantallas virtuales no confiables.
  La aplicación normal carece de los privilegios de CustomerUI.
- `framework-res.apk` habilita multiventana y pantalla dividida. El valor
  horizontal (`land`) de `config_dockedStackDividerSnapMode` es **2**.
  En `framework.jar`, `DividerSnapAlgorithm` lo interpreta como `SNAP_ONLY_1_1`.
  El reparto por tercios observado en una prueba adicional del emulador
  a 220 dpi no es el previsto para el coche.
- `SystemUI.apk` protege sus acciones de división de pantalla con
  `com.android.systemui.permission.SELF`, de nivel firma.

El reparto por mitades queda descartado para el tema Mapa. La
[guía de integración de Waze](../feature-map/WAZE.md) recoge el emulador
actual, las vías pendientes y las comprobaciones en el Navifly al volver
del MMI o de la cámara trasera.

## Pistas para repetir la inspección

```sh
aapt dump badging local/waze-5-22-90-123.apk
scripts/decompile-waze-apk.sh
rg -n 'GEO_CONFIG_WEB_SERVICE_ADDRESS|rtserver/distrib|MAP_SHOW_.*CAMERA|MAP_SHOW_ACCIDENTS|MAP_SHOW_BLOCKED_LANES' \
  local/waze-5-22-90-123-jadx/sources/com/waze/config/ConfigValues.java
```

Referencias locales de la integración:

- `app/src/main/java/com/lito/a5launcher/ui/components/PoiRepository.kt`
- `app/src/main/java/com/lito/a5launcher/ui/components/CockpitMap.kt`
