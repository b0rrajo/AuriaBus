<p align="center">
  <img src="https://github.com/b0rrajo/AuriaBus/blob/master/brand/simbolo-transparente.png" alt="BookShelf" width="100">
</p>
<h1 align="center">AuriaBus</h1>
AuriaBus es la aplicacion destinada a los autobuses de "Avanza - Urbanos de Ourense" donde, en un mísmo lugar, consultar toda la informacion de: líneas, paradas, próximas llegadas, posición estimada de los buses y avisos

## Fuente de datos

La app **no usa GTFS ni pide archivos**. Al abrirse descarga sola la red y la renueva
cuando los datos tienen más de 12 horas (o al pulsar *Actualizar ahora* en **Datos**).

| Dato | Fuente | Etiqueta en la app |
|---|---|---|
| Líneas, colores, paradas en orden, salidas desde cabecera por tipo de día | Web oficial de Avanza Ourense (el mismo servicio que usa `servicios-especiales.avanzagrupo.com/ourense`) | **Horario** |
| Posición de las paradas | OpenStreetMap (Overpass), casando por nombre | — |
| Hora de paso por paradas intermedias y posición de los buses | Estimación de AuriaBus | **Estimado** |
| Avisos (cortes de calle, cambios de recorrido…) | Página `ourense.avanzagrupo.com/gl/avisos`, leída del HTML | — |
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
## Avisos

La pestaña **Avisos** muestra lo que Avanza publica en su página de avisos. No hay RSS ni API,
así que se lee el HTML: cada aviso es un `div.tab-pane` con `h4.warning-title` y
`p.warning-detail`. Bastantes avisos son solo un cartel incrustado en base64, que la app
decodifica y enseña al abrirlos.

Cada aviso se identifica por su título y se guarda un hash de su contenido. Al actualizar
(botón de la pantalla, o solo cada 6 horas al abrir la app) se comparan con los guardados:
los nuevos o reescritos salen marcados como **NUEVO** y se cuentan en la chapa de la pestaña.
Si la descarga falla se conservan los anteriores.

## Cambios de la fuente por parte de la corporación

Todo lo que depende de ella está en `core/.../avanza/AvanzaApi.kt` (dos direcciones y los
nombres de los campos) y, para los avisos, en `core/.../avanza/AvanzaAvisos.kt` (los
selectores del HTML). Si la descarga falla con «Avanza ha respondido algo que AuriaBus no
entiende», abre la web con F12 → Network → Fetch/XHR y compara con ese fichero.

## Enchufar tiempo real

1. Captura el tráfico de la app oficial de Avanza al consultar una parada de Ourense
   (HTTP Toolkit o mitmproxy). Hace falta la URL, las cabeceras y una respuesta de ejemplo.
2. Crea en `app` una clase que implemente `gal.auriabus.core.realtime.RealtimeSource`
   devolviendo `Arrival`/`Vehicle` con `source = DataSource.LIVE` (o `null` si no hay dato).
3. En `AuriaBusApp.kt`, sustituye `NoRealtimeSource` por tu clase en `AppContainer`.

Los identificadores de parada de la app son el nombre normalizado (`stopKey`); tu clase
tendrá que traducir los del servidor.

## Licencias y avisos

- Mapa y posición de paradas: © colaboradores de OpenStreetMap (ODbL).
- AuriaBus no es una app oficial de Avanza ni del Concello de Ourense, y usa un servicio de
  su web que no está documentado para terceros.
