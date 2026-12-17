# AuriaBus — app Android de los urbanos de Ourense (diseño)

Fecha: 2026-12-17 · Estado: aprobado por el usuario (17-12-2026) con nombre AuriaBus y logo propio

## Para qué

Una app Android nativa para consultar los autobuses urbanos de Ourense (Avanza):
líneas, paradas, dónde va cada bus y cuántos minutos faltan para el siguiente en
una parada. Para uso real en la ciudad.

## Objetivos

1. Ver todas las líneas y, dentro de cada una, su recorrido y paradas en orden.
2. Ver las paradas en un mapa y abrir cualquiera.
3. En una parada, ver las próximas llegadas por línea, en minutos.
4. Ver los buses en servicio colocados sobre el mapa y sobre el recorrido.
5. Guardar paradas favoritas.
6. Funcionar sin conexión para todo lo que sea horario (el mapa de fondo sí
   necesita red).

## Fuera de alcance

Planificador de rutas, compra o recarga de billetes, avisos de incidencias,
red interurbana RIO, widgets, notificaciones, publicación en Google Play.

## Lo que haría de esto un fracaso

- Mostrar una estimación como si fuera un dato en vivo. Todo minuto y toda
  posición lleva su etiqueta: **Horario** (calculado) o **En vivo** (del
  servidor).
- Que cambiar la fuente de tiempo real obligue a reescribir pantallas.

## Restricciones conocidas

- La web oficial de Avanza no publica tiempo real: solo salidas desde cabecera,
  lista de paradas y un mapa en imagen.
- El GTFS actual está en el Punto de Acceso Nacional (fichero 1586) y pide
  registro gratuito. La copia pública de Mobility Database llega solo hasta
  diciembre de 2024. Por eso la app **no lleva los datos dentro**: los importa.
- No se conoce todavía el servidor de tiempo real (la app oficial de Avanza es
  la candidata; hay que capturar su tráfico).
- Este entorno no tiene Android SDK: el proyecto se entrega sin haberse
  compilado aquí. La lógica pura (lectura de GTFS, calendario, estimaciones) sí
  se prueba con tests de JVM si las dependencias se pueden descargar.

## Enfoques considerados

| | Qué es | Coste |
|---|---|---|
| 1. Solo horario | Todo calculado desde el GTFS | No sabe de retrasos |
| 2. Solo tiempo real | Esperar a capturar el servidor oficial | Nada que entregar hasta entonces; quizá sin GPS |
| **3. Horario + tiempo real enchufable** | App completa sobre el GTFS, con la fuente de tiempo real tras una interfaz | Algo más de estructura |

**Elegido por el usuario: 3.**

## Qué ve el usuario

Barra inferior con tres pestañas:

- **Mapa** — OpenStreetMap centrado en Ourense. Marcadores de parada; al tocar
  uno, tarjeta con nombre y botón "Ver llegadas". Los buses en servicio aparecen
  como marcadores con el número de línea y se recolocan cada 20 s. Filtro por
  línea. Botón "mi ubicación" (permiso opcional).
- **Líneas** — lista con número, color y cabeceras. Al entrar: selector
  Ida/Vuelta y lista vertical de paradas en orden, con los buses en servicio
  dibujados entre las paradas donde están. Tocar una parada abre su pantalla.
- **Favoritas** — paradas guardadas, cada una con su próxima llegada.

**Pantalla de parada:**

```
←  Parque San Lázaro            ☆
   Parada 1234
──────────────────────────────────
 [ 1]  Berrocás            3 min   Horario
 [11]  Covadonga           7 min   Horario
 [ 1]  Berrocás           33 min   Horario
──────────────────────────────────
 Actualizado hace 5 s
```

Se refresca sola cada 20 s. "Llegando" por debajo de 1 min; hora (14:35) a
partir de 60 min.

**Primer arranque / Ajustes → Datos:** si no hay datos, pantalla "Importar
datos" con las instrucciones (registrarse en el NAP, descargar el zip) y un
botón para elegir el archivo. Tras importar muestra cuántas líneas y paradas
cargó y hasta qué fecha vale el calendario. Se puede reimportar cuando cambie
la red. Si existe `assets/gtfs.zip` en el proyecto, se importa solo.

## Cómo está hecho (decisiones mías, no acordadas)

- Kotlin 2.0, Jetpack Compose con Material 3 (tema claro/oscuro), Navigation
  Compose, minSdk 26, un solo módulo `app`, paquete `gal.auriabus.app`.
- **Room** para los datos importados; **DataStore** para favoritas.
- **osmdroid** para el mapa (sin clave de API), dentro de un `AndroidView`.
- Sin Hilt: un contenedor de dependencias manual en la `Application`.
- ViewModels con `StateFlow`; un "reloj" compartido que emite cada 20 s.

### Piezas

1. **Importador GTFS** (`data/gtfs`): lee el zip en streaming, parsea CSV
   (comillas, BOM) e inserta por lotes: `routes`, `trips`, `stops`,
   `stop_times`, `shapes`, `calendar`, `calendar_dates`. Las horas se guardan
   como segundos desde medianoche (admite 25:10:00).
2. **Líneas** (`domain`): el feed trae cientos de "rutas" para unas 17 líneas;
   se agrupan por número de línea (`route_short_name`) y sentido.
3. **Motor de horario** (`domain/ScheduleEngine`), Kotlin puro y con tests:
   - servicios activos en una fecha (calendario + excepciones, incluido el día
     de servicio anterior para viajes de madrugada);
   - próximas llegadas a una parada;
   - viajes en curso ahora y su posición: interpolando por tiempo entre las dos
     paradas contiguas, proyectado sobre el trazado (`shapes`) si existe, o en
     línea recta entre paradas si no.
4. **Fuente de tiempo real** (`realtime/RealtimeSource`):
   ```kotlin
   interface RealtimeSource {
       suspend fun arrivals(stopId: String): List<Arrival>?   // null = no disponible
       suspend fun vehicles(lineId: String?): List<Vehicle>?
   }
   ```
   `Arrival` y `Vehicle` llevan `source: LIVE | SCHEDULE`. El repositorio
   pregunta primero a la fuente en vivo; si devuelve `null` o falla, usa el
   motor de horario. Hoy la fuente en vivo es un `NoRealtimeSource`; el cliente
   de Avanza se añadirá como una clase más cuando se capture el endpoint.
5. **Pantallas** (`ui`): mapa, líneas, detalle de línea, parada, favoritas,
   datos.

### Errores

- Zip inválido o sin los ficheros obligatorios: mensaje claro, los datos
  anteriores no se tocan (importación en transacción).
- Calendario caducado: aviso visible "Los horarios importados terminaron el …".
- Sin red: todo funciona salvo las teselas del mapa.

### Pruebas

Tests de JVM para: parser CSV, conversión de horas, calendario de servicios,
próximas llegadas, interpolación de posición. Con un GTFS mínimo inventado.

## Lo que queda para quien lo construya

Detalles visuales (iconos, espaciados), tamaño de lote de inserción, índices
concretos de Room, textos exactos.

## Pendiente del usuario (no bloquea)

- Descargar el GTFS del NAP para probar con datos reales.
- Capturar una petición de tiempo real de la app oficial (URL + respuesta).

## Marca (añadido tras la aprobación)

- Nombre: **AuriaBus**. Logo: la imagen aportada por el usuario (bus blanco
  sobre el puente, arcos ámbar, fondo verde azulado).
- El logo se usa como icono de la app (icono adaptativo: fondo del color de
  marca + símbolo bus/puente en primer plano), en la pantalla de arranque y en
  la pantalla de importación/acerca de.
- Paleta sacada del logo: verde azulado como color primario, ámbar como
  acento (favoritas, "En vivo", bus seleccionado), blanco/tonos claros de agua
  para superficies. Tema claro y oscuro derivados de ella; sin color dinámico
  de Android para que la marca sea estable.
- Marcadores del mapa y chips de línea siguen la paleta; el color propio de
  cada línea (del GTFS) se mantiene en su número.

## Cambio de fuente de datos (17-12-2026, a petición del usuario)

El GTFS del NAP está desactualizado: **se elimina del todo** (lector, importación y pantalla).
La app descarga la red de la web oficial de Avanza (`publicSite.explotacion` y
`publicSite.linea`) y la renueva sola. Avanza no publica coordenadas ni horas por parada:
las coordenadas salen de OpenStreetMap casando por nombre y las horas intermedias se
estiman. Nueva etiqueta **Estimado**, además de Horario y En vivo. Moovit y Google Maps no
se usan como fuente (datos propietarios).
