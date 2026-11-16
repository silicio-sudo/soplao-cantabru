# Soplao Cántabru

Aplicación Android **no oficial** para seguir las pruebas de **Los 10.000 del Soplao**
(Cabezón de la Sal, Cantabria). Lleva los tracks oficiales, el rutómetro, los cortes,
la meteorología y los avisos por voz para no tener que mirar el móvil durante la carrera.

![Inicio](docs/capturas/home.png)

## Qué incluye

- **Bici:** BTT 150 / 110 / 70 km, Gravel 110 km y E-Bike 70 km.
- **A pie:** Maratón 40 km, Ultramaratón 110 / 75 km, Ruta a pie 40 km y Speed Trail 21 km.
- **Track oficial** de cada distancia, perfil de altura y mapa.
- **Rutómetro vivo:** controles, cortes, agua, avituallamiento líquido y sólido,
  asistencia sanitaria y mecánica.
- **Navegación en carrera:** km, tiempo, ritmo, restante, hora de llegada y margen real
  sobre cada corte.
- **Voz:** avisos de ritmo cada 1/2/5/10 km (o automático), aviso a 3 km y 700 m de cada
  punto, riesgo de corte, desvío del track, mitad de recorrido, meta y cambios de tiempo.
- **Mapa offline** descargable por prueba y modo online.
- **Meteo** por puntos del recorrido según la hora estimada de paso.
- **Fotos** con ubicación y hora durante la prueba.
- **Grabación GPS**, resumen, exportación **GPX**, compartir y subida a **Strava**.
- Historial, entreno libre, sensores BLE y copias de seguridad.

| Ficha de prueba | Carrera |
|---|---|
| ![Ficha](docs/capturas/ficha.png) | ![Carrera](docs/capturas/carrera.png) |

## Instalación

1. Descarga el APK desde **Releases**.
2. Ábrelo en el teléfono y permite instalar desde esa fuente.
3. Concede ubicación **precisa** y notificaciones.
4. Entra en tu modalidad y descarga el mapa offline con wifi.

Más detalle en [`docs/Manual-Instalacion-Soplao-Cantabru.pdf`](docs/Manual-Instalacion-Soplao-Cantabru.pdf)
y en el [manual de uso completo](docs/Manual-Uso-Soplao-Cantabru.pdf).

## Compilar

Requisitos: Android SDK (build-tools 36), JDK 17 y `tools/ecj.jar`.

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

El script usa `aapt2 + ecj + d8 + apksigner` y genera el APK firmado en la raíz.
Para firmar necesitas tu propia clave (`soplao-release.jks`); no se sube al repositorio.

## Estructura

```
app/src/main/
  assets/
    races.json          puntos, cortes y tipos de cada prueba
    tracks/*.gpx        tracks oficiales
  java/com/soplaocantabru/app/
    data/               modelo de prueba y rutómetro
    nav/                track, progreso, sesión y avisos
    tracking/           servicio GPS y grabación
    map/                mapa y teselas offline
    ui/                 perfil, componentes y vistas
  res/                  tema, iconos y recursos
docs/                   manuales, capturas y rutómetros
```

## Datos

- Tracks y rutómetros: [diezmildelsoplao.com](https://www.diezmildelsoplao.com) (edición 2027).
- Mapas: © colaboradores de [OpenStreetMap](https://www.openstreetmap.org).
- Meteorología: [Open-Meteo](https://open-meteo.com).

La **Ultramaratón 2027** no tenía rutómetro intermedio publicado al crear esta versión:
la app muestra los avituallamientos conocidos y el cierre de meta, marcados como orientativos.

## Aviso

Aplicación no oficial, sin relación con la organización de la prueba. No garantiza la
exactitud de tracks, horarios ni previsiones. En carrera manda siempre el rutómetro y el
criterio de la organización. No uses el móvil mientras circulas por carretera.

Hecho en Cantabria para el Infierno Cántabro.
