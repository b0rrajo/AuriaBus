# AuriaBus

App Android (Kotlin + Jetpack Compose) de los autobuses urbanos de Ourense: líneas,
paradas, próximas llegadas y posición estimada de los buses.

## De dónde salen los datos

La app **no usa GTFS ni pide archivos**. Al abrirse descarga sola la red y la renueva
cuando los datos tienen más de 12 horas (o al pulsar *Actualizar ahora* en **Datos**).

| Dato | Fuente | Etiqueta en la app |
|---|---|---|
| Líneas, colores, paradas en orden, salidas desde cabecera por tipo de día | Web oficial de Avanza Ourense (el mismo servicio que usa `servicios-especiales.avanzagrupo.com/ourense`) | **Horario** |
| Posición de las paradas | OpenStreetMap (Overpass), casando por nombre | — |
| Hora de paso por paradas intermedias y posición de los buses | Estimación de AuriaBus | **Estimado** |
| Tiempo real | Todavía ninguna fuente | **En vivo** (cuando exista) |

Avanza solo publica **a qué hora sale cada bus de la cabecera** y por qué paradas pasa,
no cuándo pasa por cada una ni dónde están. Por eso:

- La hora en paradas intermedias se calcula sumando a la salida un tiempo de recorrido
  estimado por distancia (15 km/h de media; 75 s por parada si no hay posiciones).
  **Puede desviarse varios minutos.**
- Dos paradas con el mismo nombre (las dos aceras de una calle) se tratan como una sola,
  porque la web no las distingue; el letrero de destino indica el sentido.
- Las paradas que OpenStreetMap no tiene con un nombre parecido no salen en el mapa
  (sí en las listas). Si quedan entre dos paradas situadas, se colocan entre ellas.
- Festivos: lista fija de nacionales, gallegos y los dos locales (Entroido y San Martiño);
  no recoge traslados ni cambios anuales.

No se han usado datos de Moovit ni de Google Maps: son propietarios y sus condiciones no
permiten extraerlos.

## Abrir y compilar

1. Abre la carpeta del proyecto en Android Studio (Ladybug 2024.2 o posterior).
2. Deja que sincronice Gradle (descarga Gradle 8.11.1 y las dependencias).
3. Ejecuta el módulo `app` en un móvil o emulador con Android 8.0 (API 26) o superior,
   con internet la primera vez.

Este proyecto se escribió en un entorno sin Android SDK y sin acceso a la web de Avanza
desde la línea de comandos: el módulo `app` **no se ha compilado ni ejecutado todavía**.
La lectura de las respuestas de Avanza sí está probada con una respuesta real (línea 1).

## Estructura

```
core/   Kotlin puro, sin Android. Tiene tests.
  avanza/     cliente de la web de Avanza, festivos y generación de la red
  osm/        paradas de OpenStreetMap y casado por nombre
  json/       lector de JSON mínimo
  schedule/   calendario de servicios y motor de horario (llegadas, posición de buses)
  realtime/   RealtimeSource: el contrato de la fuente en vivo
  TransitRepository.kt   pregunta al tiempo real y, si no hay, al horario
app/    Android
  data/       Room, sincronización (NetworkSync), favoritas
  ui/         pantallas (mapa, líneas, parada, favoritas, datos) y tema de marca
brand/  logo original, símbolo, icono y hoja de marca (AuriaBus-marca.html)
tools/  make_brand.py regenera los iconos a partir de brand/logo-original.png
```

Tests de la lógica: `./gradlew :core:test`.

## Si Avanza cambia su web

Todo lo que depende de ella está en `core/.../avanza/AvanzaApi.kt` (dos direcciones y los
nombres de los campos). Si la descarga falla con «Avanza ha respondido algo que AuriaBus no
entiende», abre la web con F12 → Network → Fetch/XHR y compara con ese fichero.

## Enchufar tiempo real

1. Captura el tráfico de la app oficial de Avanza al consultar una parada de Ourense
   (HTTP Toolkit o mitmproxy). Hace falta la URL, las cabeceras y una respuesta de ejemplo.
2. Crea en `app` una clase que implemente `gal.auriabus.core.realtime.RealtimeSource`
   devolviendo `Arrival`/`Vehicle` con `source = DataSource.LIVE` (o `null` si no hay dato).
3. En `AuriaBusApp.kt`, sustituye `NoRealtimeSource` por tu clase en `AppContainer`.

Los identificadores de parada de la app son el nombre normalizado (`stopKey`); tu clase
tendrá que traducir los del servidor.

## Marca

Colores medidos del logo: verde `#035F72`, ámbar `#EB9B02`, agua `#7CA8B2`.
Detalles de uso en `brand/AuriaBus-marca.html`.

## Licencias y avisos

- Mapa y posición de paradas: © colaboradores de OpenStreetMap (ODbL).
- AuriaBus no es una app oficial de Avanza ni del Concello de Ourense, y usa un servicio de
  su web que no está documentado para terceros.
