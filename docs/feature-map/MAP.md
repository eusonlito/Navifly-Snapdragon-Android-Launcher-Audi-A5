# Especificación del mapa de conducción

## 1. Objetivo y alcance

El mapa debe comportarse como la vista de seguimiento de una aplicación de
mapas moderna: movimiento continuo, posición estable, orientación según la
marcha, zoom fluido, ausencia de huecos durante las transiciones y degradación
predecible cuando se pierde GPS o red.

Este documento fue la especificación previa a la implementación y se mantiene
como referencia de criterios; la sección «Estado de implementación» indica qué
está realizado y qué no. El mapa no incluye cálculo de rutas, instrucciones giro a giro, búsqueda de destinos,
tráfico ni integración con una ruta activa de Waze. Esas funciones requerirían
servicios y fuentes de datos adicionales.

## Estado de implementación

El renderer Compose construido inicialmente para esta especificación se retiró
el 26 de julio de 2026 después de la prueba real: mostraba costuras entre
bitmaps, podía desplazar la cámara al rotar y declaraba el mapa cargado con una
cobertura incompleta.

La implementación activa utiliza MapLibre Native 13.7.1 (`org.maplibre.gl:android-sdk`) dentro de
`AndroidView`, con estilos y teselas vectoriales de OpenFreeMap. El marcador y
el resto del cockpit continúan siendo Compose. El renderer se crea 250 ms
después de los primeros frames, configura la caché antes del estilo y dispone
de timeout explícito para `getMapAsync`; un fallo deja operativo el launcher.
El apartado de renderer (`textureMode`) está explicado en [MAPS.md](MAPS.md).

El núcleo de seguimiento activo incluye:

* anclaje fijo `(50 %, 80 %)` del área visible: en los temas Horizonte,
  Facetas, Telemetría, Submarino y Luna los paneles o instrumentos tapan
  parte del mapa y el anclaje se calcula sobre el resto (`MapViewportSpec`, `mapFocalPadding`);
* animación conjunta de posición y rumbo mediante la cámara de MapLibre;
* rotación `heading-up`, con rumbo GPS suavizado y congelado a baja velocidad;
* zoom fraccionario entre 0 y 18 (16 por defecto) persistido por estilo;
* renderizado GPU de teselas vectoriales sin costuras entre bitmaps;
* caché ambiental de MapLibre con el límite seleccionado en ajustes;
* preferencia por GPS y uso de ubicación de red sólo cuando el GPS lleva al
  menos 15 segundos sin entregar una muestra aceptada;
* validación de precisión (máximo 50 m en GPS y 100 m en red) y rechazo de
  saltos que impliquen más de 90 m/s;
* contenedor tolerante a fallos: un error al crear el mapa deja operativo el
  launcher y se publica como `ERROR MAPA`.
* exploración manual con arrastre, zoom y giro con dos dedos: pausa únicamente
  el seguimiento de cámara y presenta un botón de recentrado; el marcador
  conserva su posición GPS sobre el mapa y los POI, telemetría y teselas siguen
  activos. El recentrado restaura el rumbo del vehículo y la inclinación habitual
  (38°).

No están implementados, aunque la especificación los describe: la fusión con
sensores de orientación a velocidad muy baja, `Norte arriba`, el zoom automático
por velocidad, `Restablecer zoom`, el filtro alfa-beta/Kalman, el reintento con
espera exponencial propio, la reserva de espacio libre para la caché y las
métricas avanzadas de FPS/latencia. Los reintentos, la cancelación de peticiones
y la revalidación HTTP pertenecen a MapLibre. La validación de posición, sentido
de giro y rendimiento en el Navifly real no se puede comprobar desde este
repositorio.

Los paneles de estadísticas de viaje sustituyen al mapa en todos los temas
(véase [feature-home-themes](../feature-home-themes/README.md)); el mapa vuelve
al cerrarlos.

## 2. Composición visual

### 2.1 Punto de anclaje

* El marcador del vehículo permanece fijo.
* Su centro horizontal está en el 50 % del área visible del mapa.
* Su centro vertical está en el 80 % del área visible: deja un margen inferior
  equivalente al 20 % de la altura.
* El mapa se desplaza y rota por debajo del marcador. El marcador nunca salta,
  deriva ni se desplaza para representar el avance.
* El anclaje deja aproximadamente el 80 % del mapa por delante del vehículo,
  priorizando la carretera que se aproxima.
* En el tema Clásico los fondos de las esferas siguen en primer plano y
  delimitan los laterales; en los demás, los paneles definen el área visible.
  El mapa no puede dibujar sobre cabecera, cifras, testigos ni barra inferior.

### 2.2 Marcador y estados

* Cian: red y posición GPS válidas.
* Amarillo: no existe una posición GPS reciente; se conserva la última conocida.
* Rojo: no hay conexión de red. El rojo tiene prioridad si también falta GPS.
* El rumbo visual del marcador apunta siempre hacia la parte superior. Es el
  mapa el que gira, no el icono.
* El icono no usa halo, círculo ni sombra. Un contorno claro integrado mantiene
  el contraste sin ocultar nombres de carreteras relevantes.

### 2.3 Atribución

La atribución del proveedor y de OpenStreetMap debe permanecer visible, legible
y fuera de las zonas tapadas por las esferas.

## 3. Cámara y modos de seguimiento

### 3.1 Modo seguimiento

Es el modo normal:

* anclaje fijo en `(50 %, 80 %)`;
* orientación `heading-up`;
* cámara actualizada con cada posición aceptada;
* transiciones continuas y basadas en tiempo, no en el número de eventos GPS;
* retorno gradual, nunca mediante salto, después de recuperar una señal.

### 3.2 Modo exploración

Para ofrecer un comportamiento comparable al de otros mapas:

* un arrastre, pellizco de zoom o giro con dos dedos desacopla temporalmente la
  cámara del vehículo;
* el marcador sigue visible en su posición GPS y su orientación se adapta al
  ángulo del mapa;
* aparece un botón grande para volver a centrar y restaurar el rumbo del vehículo
  y la inclinación habitual, también con el vehículo parado;
* el seguimiento sólo se recupera mediante una acción explícita sobre ese
  botón, nunca por un temporizador mientras el usuario consulta otra zona;
* el pellizco continúa modificando el zoom y conserva el nivel seleccionado.

### 3.3 Orientación

> La cámara sigue el último rumbo GPS válido desde 2,5 m/s, después de separar
> los cambios de rumbo reales del ruido del receptor: en recta permanece quieta
> y en curva gira de forma continua por el camino angular más corto,
> repartiendo cada cambio en el intervalo entre dos posiciones GPS. A baja
> velocidad conserva el rumbo. Lo
> relativo a sensores de orientación y al ajuste `Norte arriba` es objetivo no
> implementado.

* Con el vehículo en movimiento se usa preferentemente el `bearing` del GPS.
* A baja velocidad, donde el rumbo GPS deja de ser fiable, se combina con el
  sensor de orientación/rotación de Android si el dispositivo proporciona datos
  válidos.
* Si no existe ninguna fuente fiable se congela el último rumbo válido; no se
  vuelve bruscamente al norte.
* Los ángulos se interpolan por el camino más corto: la transición entre 359° y
  1° debe recorrer 2°, no 358°.
* Deben rechazarse cambios incompatibles con la velocidad y precisión
  declaradas por el sensor.
* Se recomienda permitir en ajustes `Dirección arriba` y `Norte arriba`, usando
  `Dirección arriba` por defecto.

## 4. Posición y suavizado

> Implementado en `MapMotionSmoother`: validación, interpolación con búfer de
> 250 ms, predicción de hasta 1.000 ms y corrección de 750 ms. No hay filtro
> alfa-beta ni Kalman (punto 3).

La posición mostrada no debe copiar directamente cada muestra:

1. validar antigüedad, precisión horizontal y velocidad de la muestra;
2. descartar coordenadas imposibles o saltos que exigirían una aceleración
   incompatible con el vehículo;
3. filtrar la posición mediante un filtro alfa-beta o Kalman ligero;
4. predecir unos pocos cientos de milisegundos hacia delante para compensar la
   cadencia y latencia del GPS;
5. interpolar entre el estado visual actual y el nuevo estado usando el tiempo
   real de la muestra;
6. corregir gradualmente el error cuando vuelve el GPS.

No se debe inventar desplazamiento indefinidamente. Al superar el horizonte
corto de predicción, la cámara se detiene en la última posición y el marcador
pasa a amarillo.

## 5. Zoom

### 5.1 Zoom continuo

* El gesto de pellizco modifica un zoom fraccionario y continuo.
* El rango implementado es `0.0–18.0`, con 16,0 por defecto.
* El nivel no debe saltar únicamente entre enteros.
* Durante el gesto se escala inmediatamente el contenido ya renderizado.
* Al finalizar, se solicitan los tiles del nivel óptimo y se sustituyen mediante
  una transición corta cuando están listos.
* Nunca se muestra el fondo vacío mientras llegan tiles de mayor resolución.
* Si faltan tiles del nivel solicitado se mantiene ampliado el nivel anterior,
  aunque se vea temporalmente menos nítido.
* Los tiles antiguos sólo se liberan después de disponer de cobertura suficiente
  del nuevo viewport.

### 5.2 Persistencia

* El zoom elegido se guarda después de un breve `debounce`, no en cada frame.
* Se restaura al iniciar una sesión nueva.
* El valor se guarda por estilo si las escalas útiles de los proveedores
  difieren.
* `Restablecer zoom` y el ajuste automático por velocidad (opcional, sin
  sobrescribir la preferencia manual) son objetivos no implementados.

## 6. Renderizado vectorial

MapLibre Native gestiona la pirámide de teselas MVT, texturas, cámara,
cancelación de solicitudes y composición GPU. El launcher no descarga ni
ensambla bitmaps por su cuenta. Esto evita costuras, desplazamientos entre
teselas y estados de cobertura incorrectos observados en el prototipo raster.

### 6.1 Prioridades de carga

La cobertura y las prioridades internas pertenecen a MapLibre. Desde el
launcher sólo se exige:

1. configurar la caché antes de cargar el estilo;
2. no recrear el estilo ni la vista por recomposiciones Compose;
3. no reaplicar padding o cámara si su valor efectivo no ha cambiado;
4. pausar y reanudar el `MapView` con el ciclo de vida;
5. mantener el mapa fuera de la ruta crítica de arranque.

## 7. Precarga alrededor de la posición

Esta función forma parte del conjunto de trabajo normal del mapa. No descarga
una ruta, una ciudad ni un área para uso offline: conserva los tiles visibles y
solicita un margen pequeño alrededor de la posición actual para que el siguiente
movimiento de cámara no descubra huecos.

La cobertura próxima la calcula MapLibre a partir del viewport y de la cámara.
No existe un descargador de rutas ni un barrido propio de áreas. El launcher
evita cambios redundantes de cámara para que las precargas internas no se
cancelen continuamente y detiene el trabajo cuando el mapa deja de estar
visible.

## 8. Puntos de Interés

La capa informativa se define en [POI.md](../feature-poi/POI.md). Combina las
fuentes GeoJSON y los iconos PNG que el usuario importa desde Ajustes del
Launcher. Los datos se cargan de forma asíncrona desde el almacenamiento privado
y no condicionan la disponibilidad del mapa base, el seguimiento de cámara ni
la precarga de tiles.

### Apariencia clara y oscura

El launcher ofrece tres políticas persistentes en Ajustes:

* **Automático:** sigue las luces del coche mediante
  `KSW_DATA_SMALL_LIGHT_ON`. Si el coche ya arranca con las luces encendidas,
  activa el estilo oscuro inmediatamente. Durante la marcha exige que las luces
  permanezcan encendidas durante 60 segundos para evitar cambios breves en
  túneles; al apagarlas vuelve al estilo claro sin demora. Si el proveedor del
  fabricante no está disponible, usa como respaldo el modo nocturno comunicado
  por Android.
* **Claro:** conserva el estilo claro seleccionado (Positron, Liberty o Bright)
  aunque Android active el modo nocturno.
* **Oscuro:** parte del estilo Dark de OpenFreeMap y aplica una paleta nocturna
  propia de alto contraste. El fondo permanece antracita, mientras carreteras,
  edificios, agua y etiquetas mantienen niveles de luminosidad diferenciados
  para resultar legibles en la pantalla del vehículo sin deslumbrar.

El estilo claro se elige en Ajustes entre Positron, Liberty y Bright; Dark sólo
se aplica por el modo de color. Ningún tema de home cambia el estilo.

El cambio de apariencia recrea exclusivamente la sesión del renderer y conserva
el zoom asociado al estilo claro seleccionado. No bloquea el resto del cockpit.

La implementación observa el ciclo de vida de la actividad: al pasar a segundo
plano pausa `MapView`, cancela el heartbeat y retira listeners de GPS y red. Al
volver a primer plano reanuda la misma sesión y conserva zoom y posición.

La caché operativa no debe confundirse con una función offline ni utilizarse
para realizar descargas masivas o barridos automatizados. Las condiciones y la
atribución de OpenFreeMap, OpenMapTiles y OpenStreetMap siguen siendo
aplicables. Proveedor, URL, atribución, identificación y política HTTP deben
permanecer desacoplados del comportamiento de la cámara.

## 9. Caché

### 9.1 Política

* Límite configurable: 512 MB, 1 GB, 2 GB o 5 GB.
* La suma de todos los estilos cuenta contra un único límite.
* El almacenamiento, la revalidación HTTP y la eliminación pertenecen a
  MapLibre; el launcher configura el límite de su caché ambiental.
* El JSON de cada estilo se conserva separadamente en `filesDir/map-styles` y
  se carga desde ahí al arrancar sin red. Sin esta pieza, los tiles vectoriales
  cacheados no pueden reconstruirse después de reiniciar el proceso.
* Botón de borrado con resultado visible.
* Al reducir el límite se ejecuta una poda inmediata en segundo plano.
* Objetivo no implementado: reservar espacio libre para Android. El límite efectivo sería el menor
  entre la preferencia y el espacio disponible menos una reserva de seguridad.
  Elegir 5 GB no garantiza que Android pueda asignarlos.
* `cacheDir` puede ser eliminado por Android. Si se requiere disponibilidad
  offline garantizada habrá que usar almacenamiento persistente y una fuente
  que autorice mapas offline.

## 10. Red y recuperación de errores

Requisitos del comportamiento de red. Los tiles, reintentos y revalidaciones los
gestiona MapLibre; el launcher sólo aporta los timeouts de la descarga del
estilo (10 s de conexión y 15 s de lectura) y el registro de diagnóstico.

* Timeout separado de conexión y lectura.
* Reintentos limitados con espera exponencial y jitter.
* No reintentar inmediatamente errores HTTP permanentes.
* Mantener tiles de caché aunque estén caducados cuando no existe red,
  marcándolos internamente como obsoletos.
* No borrar un frame válido por el fallo de un tile.
* Cambiar de red móvil a Wi-Fi sin reiniciar el mapa.
* Registrar proveedor, URL anonimizada, código HTTP, latencia, bytes, aciertos de
  memoria/disco/red y motivo de cancelación cuando el debug está activo.
* No registrar un evento por frame ni un historial continuo de coordenadas salvo
  que el usuario lo solicite expresamente.

## 11. Ciclo de vida y seguridad

* Pausar animaciones y peticiones no esenciales cuando la aplicación deja de
  estar visible.
* Liberar bitmaps fuera del viewport sin bloquear el hilo principal.
* Recuperar el estado de cámara tras recreación de actividad.
* El fallo del mapa nunca debe reiniciar el launcher `HOME`.
* Evitar `SurfaceView`, WebView o renderizadores nativos no validados que puedan
  cubrir la interfaz o derribar el proceso.
* Si el motor falla, mostrar el último frame o el fondo del cockpit y mantener
  operativas velocidad, RPM, testigos y botones.

## 12. Ajustes

Implementados en Ajustes > Mapa: color (Automático, Claro, Oscuro), estilo claro
(Positron, Liberty, Bright), límite de caché (512 MB, 1 GB, 2 GB, 5 GB), estado
de mapa, red y GPS, borrar caché, descargar y limpiar logs, diagnóstico
activado/desactivado y la tarjeta de puntos de interés. No existen los ajustes
de orientación, zoom automático ni restablecer zoom.

La pantalla debe conservar la cabecera fija, paneles desplazables, estado
seleccionado inequívoco y áreas táctiles adecuadas para el dispositivo.

## 13. Métricas y diagnóstico

Objetivo de diagnóstico; el registro implementado es el descrito en
[MAPS.md](MAPS.md) (red, GPS, estilo, caché, ciclo de vida y errores de
MapLibre) y no incluye todas las métricas siguientes:

* posición recibida, posición filtrada y precisión;
* fuente y antigüedad del rumbo;
* zoom solicitado, zoom visual y nivel de tiles activo;
* tiles visibles: listos, en caché, descargando y fallidos;
* cola y descargas simultáneas;
* aciertos de memoria, disco y red;
* tamaño real y límite de caché;
* proveedor y estado de la caché anticipada;
* latencia media y último error;
* FPS y tiempo máximo de frame.

Cada activación crea un fichero nuevo y muestra inmediatamente su nombre.

## 14. Criterios de aceptación

* El marcador permanece exactamente en `(50 %, 80 %)` durante seguimiento.
* No existe salto visible con muestras GPS normales de 1 Hz.
* La cámara rota por el camino angular más corto y no oscila con el coche
  detenido.
* El pellizco responde en el mismo frame y conserva el mapa anterior hasta tener
  tiles nítidos.
* No aparece fondo vacío durante cambio de zoom, giro o pérdida de red.
* El zoom se recupera después de cerrar y abrir la aplicación.
* La caché anticipada no retrasa tiles visibles ni excede sus presupuestos.
* El mapa continúa siendo útil con tiles cacheados al perder la conexión.
* Cabecera, esferas y barra inferior nunca quedan cubiertas.
* Reducir o borrar la caché no bloquea la interfaz.
* Un error del proveedor no afecta a la telemetría ni reinicia el launcher.
* La atribución es visible en todos los estilos.

## 15. Decisiones pendientes

Decisiones de producto que el repositorio no resuelve:

1. Confirmar las condiciones generales de uso y atribución del proveedor
   seleccionado.
2. Confirmar si la aplicación es estrictamente personal/no comercial y si
   cumple las condiciones del proveedor.
3. Decidir si se implementa el zoom automático por velocidad.
4. Verificar qué sensores de orientación expone realmente el Navifly y su
   calibración respecto al eje del vehículo.
5. Medir espacio libre real y fijar la reserva mínima de almacenamiento.
6. Definir objetivos de rendimiento realistas: ideal 60 FPS, mínimo aceptable
   30 FPS sin pausas perceptibles.
