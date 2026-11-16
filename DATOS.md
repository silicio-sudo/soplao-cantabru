# Datos de la aplicación

## Tracks
Los GPX incluidos en `app/src/main/assets/tracks/` son los publicados por la
organización en diezmildelsoplao.com para la edición 2027:

- BTT 150 km → `btt150.gpx`
- BTT 110 km y Gravel 110 km → `btt110.gpx` (la organización publica el mismo track)
- BTT 70 km y E-Bike 70 km → `btt70.gpx` (la organización publica el mismo track)
- Maratón y Ruta a pie → `maraton.gpx` (la organización publica el mismo track)
- Ultramaratón 110 km → `ultra110.gpx`
- Ultramaratón 75 km → `ultra75.gpx`
- Speed Trail → `speedtrail.gpx`

## Puntos y cortes
Transcritos de los rutómetros oficiales 2027 (`docs/rutometros/`).
La app guarda los datos en `app/src/main/assets/races.json`.

Tipos:
- `control`: control de paso.
- `water`: punto de agua.
- `liquid`: avituallamiento líquido.
- `solid`: avituallamiento sólido.
- `medical`: asistencia sanitaria.
- `mechanic`: asistencia mecánica.
- `start` / `finish`: salida y meta.
- `cutoff`: hora de cierre (campo `cutoff`).

La Ultramaratón 2027 no tenía rutómetro intermedio publicado al crear esta
versión; se muestran los avituallamientos conocidos y el cierre de meta. Los
datos se marcan como orientativos en la app.

## Mapas
Teselas de OpenStreetMap descargadas bajo demanda desde
`https://tile.openstreetmap.org` y almacenadas en el teléfono. La app respeta
un User-Agent propio y limita las descargas.

## Meteorología
Open-Meteo (`api.open-meteo.com`), sin clave de API. Previsión actual, por horas
y a lo largo del track según la hora estimada de paso.
