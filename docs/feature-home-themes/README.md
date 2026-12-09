# Temas de la home

La pantalla principal admite once temas. Todos muestran los mismos
datos, conservan el mapa y comparten comportamiento: estadísticas, avisos de
puntos de interés, Asistente IA y animación de arranque.

| Tema | Captura | Disposición |
|---|---|---|
| **Clásico** | [`dashboard.png`](../screenshots/es/dashboard.png) | Esferas circulares de velocidad y RPM pegadas a los bordes, sobre el mapa, con arco que se aviva hacia el valor y zona roja que se enciende; es el valor por defecto. |
| **Horizonte** | [`theme-horizon.png`](../screenshots/es/theme-horizon.png) | Mapa a pantalla completa con paneles de cristal en dos columnas alineadas abajo. Velocidad y RPM en barras horizontales a la izquierda, con relleno en degradado y punta clara; combustible horizontal y testigos a la derecha. |
| **Facetas** | [`theme-facets.png`](../screenshots/es/theme-facets.png) | Velocidad y RPM en tarjetas en forma de L (la de RPM invertida): banda vertical coral-magenta a toda altura y la lectura en el pie, sobre un fondo de facetas en tonos del mismo azul. Los ocho bloques van en una fila inferior. |
| **Telemetría** | [`theme-telemetry.png`](../screenshots/es/theme-telemetry.png) | Sin barra superior: mapa enmarcado de arriba a abajo a la izquierda y, a la derecha, una columna con la hora, la fecha y la temperatura exterior como cabecera y las fichas debajo: velocidad y RPM absolutas con barras segmentadas, marcha entre corchetes amarillos, cuadrícula abierta de 3×2 valores con pictograma junto a cada etiqueta, combustible y testigos. |
| **Mapa** | [`theme-map.png`](../screenshots/es/theme-map.png) | El mapa ocupa todo el alto entre el carril de comandos de la izquierda y una única columna a la derecha con todos los valores: reloj, fecha y temperatura, velocidad con la marcha al lado, RPM, y los ocho bloques como una lista de una línea cada uno. |
| **Sport RS** | [`theme-sport-rs.png`](../screenshots/es/theme-sport-rs.png) | Estética Audi Virtual Cockpit Performance sobre negro: carril de comandos vertical, dos esferas de aro luminoso con la escala por arriba (velocidad arriba, RPM abajo) y entre ambas la fila de marchas (N y 1 a 6) con un círculo rojo sobre la engranada, mapa de borde superior a inferior y, a la derecha, la hora, la fecha y la temperatura como cabecera de los valores, el combustible segmentado y los testigos. |
| **Nácar** | — | Tema claro con variante nocturna: carril de comandos a la izquierda, velocidad en una esfera con la marcha y las RPM debajo, mapa a la derecha y los bloques en una fila inferior. |
| **Submarino** | [`theme-submarine.png`](../screenshots/es/theme-submarine.png) | Ilustrado submarino: velocidad en una portilla de latón con base submarina, RPM en una portilla alargada con la marcha arriba, algas sobre roca, pez y burbujas. Barras superior e inferior transparentes, sólo con su contorno; combustible con barra segmentada. |
| **Luna** | [`theme-moon.png`](../screenshots/es/theme-moon.png) | Ilustrado lunar con bordes de neón: astronauta saludando en la esfera de velocidad, platillo con alienígena y marcha en insignia en la de RPM, cohete, robot y suelo lunar apoyado en el borde inferior (dos copias en espejo que se unen en el centro), que se intuye tras la barra de valores, ligeramente translúcida. Barra superior en tres píldoras y combustible con barra segmentada. |
| **Galaxia** | [`theme-galaxy.png`](../screenshots/es/theme-galaxy.png) | Paneles de cristal espaciales: velocidad (con cohete) y RPM con marcha (sobre una nebulosa) en barras a la izquierda, mapa en el centro, combustible sobre la Tierra y testigos sobre suelo lunar a la derecha, y los seis valores en una barra inferior. |
| **Aventura** | [`theme-adventure.png`](../screenshots/es/theme-adventure.png) | Dibujos infantiles con la estructura de Telemetría: comandos en un carril a la izquierda, mapa grande y fichas de colores para velocidad, RPM, marcha (estrella), los seis valores con iconos de colores (una ficha en aviso, como la autonomía baja, pasa a rojo con la cifra en blanco), combustible y testigos. |

## Uso

- El tema se elige en **Ajustes → Temas**, una cuadrícula de tarjetas con la
  miniatura de cada tema y su nombre centrado debajo; la activa queda
  resaltada. El cambio es inmediato,
  no recrea el mapa y cierra Ajustes para volver directamente a la home.
- Cada tema tiene variante de día y de noche y sigue el modo Automático, Claro
  u Oscuro del mapa.
- El estilo del mapa es siempre el que elige el usuario; ningún tema lo
  personaliza.
- Los bloques de datos se reordenan con una pulsación larga. **Cada tema guarda
  su propio orden**, porque la composición cambia entre temas. El orden de los
  botones de la barra de comandos es común a todos.
- En Horizonte, combustible y testigos tienen panel propio y no entran en la
  reordenación. En Telemetría y Aventura, los seis valores se
  reordenan en las dos direcciones y las fichas de combustible y testigos se
  intercambian entre sí; en Galaxia lo hacen sus dos paneles de la derecha,
  fuera de la barra inferior. En Sport RS los seis valores se reordenan en
  vertical en la columna derecha y combustible y testigos se intercambian entre
  sí en la base. En Mapa los ocho bloques, incluidos combustible
  y testigos, forman una sola lista vertical y se reordenan entre sí.

## Reglas visuales comunes

- Escala de velocidad de 0 a 240 km/h y zona roja de RPM desde 4.500 en todos
  los temas.
- El indicador de combustible usa los colores del Clásico según el nivel: cian
  normal, ámbar con poco combustible y rojo en reserva.
- Los testigos son el mismo grupo en todos los temas: puertas, cinturón, freno
  de mano y luces.
- En los temas nuevos, cada caja usa un único margen interior en los cuatro
  lados. Los textos se miden por la altura de cifras y mayúsculas
  (`capHeightBounds`), no por el alto de la fuente, para que el margen visual
  sea el mismo arriba, abajo y a los lados.
- Las tarjetas en L de Facetas se dimensionan a partir de su contenido más
  ancho (tres cifras de velocidad; marcha y una cifra con decimal en RPM).
  Sus facetas sólo aclaran u oscurecen el fondo de la tarjeta y ninguna
  arista pasa por detrás de la lectura del pie; las barras superior e
  inferior se aclaran ligeramente hacia el mapa.
- Los paneles de Horizonte son de cristal: un borde fino de luz, un brillo
  tenue en su parte superior y, en la fila de valores, separadores que se
  desvanecen en los extremos y unidades más pequeñas que la cifra.
- En Telemetría, los seis valores no tienen caja: los separan líneas finas.
  Cada etiqueta va centrada sobre su cifra y lleva colgado a su izquierda un
  pictograma de línea (`BlockIcons.kt`) en el amarillo de acento, del doble
  de alto que sus mayúsculas; el pictograma no cuenta para centrar ni resta
  ancho a la cifra. El fondo es una trama de fibra de carbono (sarga 2/2)
  sobre negro puro, para fundirse con el marco del dispositivo: sólo la
  cresta de cada hilo recoge algo de luz, que se apaga hacia abajo. Las
  fichas son placas de grafito algo más claras con un contorno tenue.
- Sólo se usan fuentes del sistema; Telemetría y los temas ilustrados usan
  Roboto Black para las cifras.
- Los paneles de estadísticas de viaje, parcial y total sustituyen al mapa:
  ocupan toda su zona con el fondo, el acento y las cifras del tema, y
  reparten los valores en tres columnas (recorrido, velocidad y combustible).
  Cada tema indica qué parte de esa zona tapan sus cajas y el panel deja un
  margen fijo de 32 dp a los lados y 20 dp arriba y abajo.

## Mapa

`MapHomeLayout` deja al mapa todo lo que no son comandos ni valores:

- Carril de comandos a la izquierda (5 % del ancho), como en Telemetría, y
  columna de valores a la derecha (16,5 % del ancho). El mapa ocupa el resto,
  de borde superior a borde inferior, sin marco, sin esquinas redondeadas y
  sin línea de separación con el carril ni con la columna.
- La columna usa los colores del Clásico sobre negro: cifras blancas, acento
  cian y zona roja. De arriba abajo: hora y temperatura exterior en una línea,
  centradas en vertical entre sí, con la fecha debajo centrada en la columna;
  velocidad con la marcha en una placa de contorno cian tan alta como sus
  cifras, sobre una barra de 24 segmentos (uno cada 10 km/h); RPM sobre otra
  de 24 segmentos (uno cada 250 rpm) con la zona roja marcada desde 4.500; y
  los ocho bloques.
- Cada bloque es una línea: pictograma de `BlockIcons.kt` y etiqueta a la
  izquierda y cifra a la derecha, sin unidad, para que la columna sea lo más
  estrecha posible; sólo velocidad y RPM conservan la suya. El combustible
  lleva el surtidor, la barra segmentada, que empieza donde las etiquetas, y
  los litros; los
  testigos se reparten a lo ancho de la columna y su línea es algo más alta.
  Entre líneas hay una regla fina.
- Tocar viaje, tiempo, consumo, parcial u odómetro abre sus estadísticas, que
  sustituyen sólo al mapa. Una pulsación larga reordena las ocho líneas.
- El orden inicial es el de Telemetría, con combustible y testigos al final.

## Sport RS

`SportRsHomeLayout` adopta la dirección de Audi Virtual Cockpit Performance
sobre negro liso, con luz blanca fría y acentos en rojo RS (`#E21A2C`). No hay
marcos ni biseles: los paneles se separan con reglas verticales finas de
titanio con el tramo rojo en el centro, a la altura de la fila de marchas.
Las tres van de borde superior a borde inferior, y las dos que flanquean el
mapa se dibujan en los paneles, no sobre él. De izquierda a derecha:

- Carril de comandos vertical (5 % del ancho), como en Telemetría, separado de
  los instrumentos por una de esas reglas. No hay
  cabecera: el mapa ocupa de borde
  superior a borde inferior.
- Instrumentos (19,8 % del ancho), sobre un mismo eje: la esfera de velocidad
  arriba (0 a 240 km/h), la fila de marchas en el centro y la esfera de RPM
  abajo (0 a 6, zona roja desde 4.500).
- La fila de marchas muestra siempre N y las seis marchas, atenuadas. La
  engranada va en blanco y más grande sobre un círculo de filo rojo
  (`illustration_rs_gear.webp`), que se desliza de una a otra al cambiar. La
  primera casilla muestra también cualquier otra posición, como la marcha
  atrás (R).
- Cada esfera es un aro luminoso (`illustration_rs_ring.webp`) con la escala
  por fuera, a distancia constante. La cifra va centrada en el aro, en
  horizontal y en vertical, y su unidad cuelga debajo sin contar para ese
  centrado. Las dos
  escalas van por arriba: empiezan abajo a la izquierda, pasan sobre el aro y
  acaban abajo a la derecha, a lo largo de 240°.
- Cada escala es un contorno del que cuelgan 60 marcas finas hacia el aro y una
  luz que se desvanece en la misma dirección, sin borde interior; las cifras van
  por fuera. El contorno y la luz se encienden hasta la lectura, en blanco frío
  la velocidad y en rojo RS las RPM, y una aguja corta la señala (roja en la
  velocidad, blanca en las RPM). Pasada la línea roja, el contorno de las RPM
  se vuelve blanco dentro de su luz roja y la cifra pasa a rojo.
- Valores (19 % del ancho): la cabecera con la hora y la temperatura exterior
  en una línea, centradas en vertical entre sí, una regla y la fecha debajo,
  centrada;
  los seis valores reordenables; el combustible con barra segmentada inclinada
  en colores clásicos y los cuatro testigos. Entre líneas hay una regla que
  pasa de titanio a rojo RS.
- El mapa ocupa el resto, alrededor del 56 % del ancho.

## Temas ilustrados

Submarino, Luna, Galaxia y Aventura usan ilustraciones, y Sport RS el aro de
sus esferas y el círculo de la marcha. Los marcos y
dibujos son imágenes WebP con transparencia en
`res/drawable-nodpi/illustration_<tema>_*.webp`, generadas con IA a partir de
las maquetas de cada tema; las escalas, cifras, fondos de esfera, estrellas,
burbujas se dibujan en código. Ninguna ilustración tapa cifras ni
etiquetas, y **ninguna se dibuja sobre el mapa**: van en el fondo, en los
instrumentos o en los paneles.

### Portillas: Submarino y Luna

Comparten una única disposición (`IllustratedHomeLayout`) y sólo cambian sus
colores y dibujos:

- Barra superior enmarcada con reloj, fecha, comandos y temperatura, y barra
  inferior con los ocho bloques reordenables y el combustible con barra
  segmentada. El nombre del tema no aparece en la cabecera. En Submarino las
  dos barras son transparentes: el agua y las burbujas se ven detrás, más
  tenues para no restar legibilidad a las cifras.
- Ningún adorno del fondo asoma cortado por el mapa o las portillas: las
  burbujas que quedarían parcialmente tapadas no se dibujan, y las algas
  descansan sobre su roca encima de la barra inferior.
- Velocidad y RPM pegadas a los bordes de la pantalla, a un margen del 2 % del
  alto, y tan altas como la franja central.
- El mapa ocupa todo el espacio entre ambos instrumentos y llega hasta su
  aro, como en Clásico: se le recorta la silueta de cada instrumento sin hueco,
  porque una ventana separada mareaba al conducir. Lleva un marco fino a juego
  con los instrumentos: en Submarino, un ribete de latón que bordea también las
  dos portillas por igual y tapa la junta; en Luna, el neón de los aros, que
  pasa bajo los discos. Como el disco lunar es algo menor que su hueco, el mapa
  entra un poco bajo él y sus bordes superior e inferior se alinean con los
  discos; nunca asoma el fondo en la junta. Las estadísticas sustituyen sólo a esa zona.
- Velocidad en esfera de 240° con aguja (Submarino) o arco iluminado y
  etiquetas encendidas (Luna). RPM en arco con zona roja desde 4.500.
- Las escalas se centran en el hueco transparente de cada portilla. Sus
  medidas, como fracción del ancho y alto de la imagen, están en
  `IllustratedInstruments.kt` (`PORTHOLE_OPENING_RADIUS`,
  `TallPortholeOpening`); si se sustituye una imagen hay que volver a medirlas.

### Galaxia

`GalaxyHomeLayout`: tres píldoras arriba (reloj y fecha, comandos,
temperatura), paneles de cristal con borde fino de cian a violeta, velocidad y
RPM en barras horizontales a la izquierda (0-80-160-240 km/h; RPM de 0 a 6 con
zona roja), el mapa en el centro, combustible y testigos en dos paneles a la
derecha y los seis valores en una barra inferior baja (12,5 % del alto). Las
columnas laterales ocupan el 20 % del ancho para dejar el mapa tan grande como
permiten las cifras.

### Aventura

`AdventureHomeLayout` sigue la estructura de Telemetría con fichas de colores
con relieve. Cada valor conserva su color aunque se reordene. Las fichas de
valor se montan como en Telemetría: etiqueta y cifra centradas, con el mismo
espacio entre ambas, y el icono de colores colgado a la izquierda de la
etiqueta sin desplazarla, para que la cifra use todo el ancho de la ficha; los
valores largos se reducen. La marcha va sobre una estrella grande.

### Imágenes

Las imágenes se recortan a su contenido y se guardan a unas dos veces su tamaño
máximo en pantalla (640 px las portillas, 300-520 px personajes y adornos,
96-120 px los iconos):

```bash
magick origen.png -trim +repage -resize 640x640! -quality 88 \
  -define webp:alpha-quality=100 \
  app/src/main/res/drawable-nodpi/illustration_sub_porthole.webp
```

No se usan capas intermedias (`saveLayer`, modos de fusión) para fundir
imágenes: el renderizador del emulador se cae con ellas. Si hace falta una
composición, se prepara antes como una imagen.

## Miniaturas del selector

`res/drawable-nodpi/theme_preview_<tema>.webp` son capturas en español de cada
tema reducidas a 560 px de ancho. Cuando cambie la disposición de un tema, se
regeneran con:

```bash
magick docs/screenshots/es/theme-moon.png -resize 560x -quality 82 \
  app/src/main/res/drawable-nodpi/theme_preview_moon.webp
```

`theme_preview_random.webp`, la miniatura de Aleatorio, es un mosaico con la
franja izquierda de cada miniatura, en el orden del selector, y un icono de
mezcla encima. Hay que rehacerlo cuando se añade un tema o cambia una
miniatura.

## Código

Ficheros del paquete `com.lito.a5launcher.ui.home`, salvo `ThemeSettingsPanel.kt`
y `MapTheming.kt`, que están en `com.lito.a5launcher.ui.components`:

| Fichero | Responsabilidad |
|---|---|
| `HomeTheme.kt` | Enumeración, tokens de cada tema, clave de preferencias y orden por tema |
| `HomeState.kt` | Estado observable compartido por todos los temas |
| `HomeReorder.kt` | Reordenación lineal y en cuadrícula con pulsación larga |
| `HomeCommands.kt`, `HomeBlocks.kt`, `HomePanels.kt` | Botones, bloques, testigos, paneles y textos comunes |
| `LinearGauge.kt` | Barras horizontales, bandas verticales y luces de cambio |
| `*HomeLayout.kt` | Una disposición por tema; `IllustratedHomeLayout.kt` sirve a Submarino y Luna |
| `IllustratedTheme.kt` | Paletas y tokens de los temas ilustrados |
| `IllustratedInstruments.kt`, `IllustratedGauge.kt` | Esferas, portillas, huecos medidos de cada marco y escala circular |
| `IllustratedImages.kt` | Dibujo de las imágenes ilustradas conservando sus proporciones |
| `IllustratedArt.kt` | Estrellas y burbujas dibujadas en código |
| `ThemeSettingsPanel.kt` | Panel Ajustes → Temas y miniaturas de cada tema |
| `MapTheming.kt` | Paleta oscura del mapa y área visible para centrar el vehículo |

Preferencias en `launcher_settings`: `home_theme`, `footer_block_order`
(Clásico), `footer_block_order_<tema>` (resto) y `top_command_order`.
