<p align="center">
  <img src="docs/banner.png" alt="DarmixStudio" width="880">
</p>

<p align="center">
  <a href="https://github.com/OrlandoGalvanVargas/darmixstudio/releases/latest"><img src="https://img.shields.io/github/v/release/OrlandoGalvanVargas/darmixstudio?style=flat-square&label=versi%C3%B3n&labelColor=101519&color=30A976" alt="Versión"></a>
  <img src="https://img.shields.io/badge/Android-9%2B-30A976?style=flat-square&labelColor=101519" alt="Android 9 o superior">
  <img src="https://img.shields.io/badge/Kotlin%20%C2%B7%20C%2B%2B-Oboe-30A976?style=flat-square&labelColor=101519" alt="Kotlin y C++ con Oboe">
</p>

<p align="center">
  Graba una guitarra, encima otra, luego el bajo, la batería y la voz.<br>
  Todo sincronizado, limpio y mezclado desde el teléfono.
</p>

<p align="center">
  <a href="https://github.com/OrlandoGalvanVargas/darmixstudio/releases/latest"><b>Descargar el APK</b></a>
  &nbsp;&nbsp;|&nbsp;&nbsp;
  <a href="#instalación">Instalación</a>
  &nbsp;&nbsp;|&nbsp;&nbsp;
  <a href="#funciones">Funciones</a>
  &nbsp;&nbsp;|&nbsp;&nbsp;
  <a href="#arquitectura">Arquitectura</a>
</p>

<br>

## Acerca del proyecto

DarmixStudio nació de una necesidad concreta: grabar ideas en una guitarra de cuerdas de nylon, superponer acompañamientos y solos, y escucharlo todo junto sin depender de una computadora ni de una interfaz de audio.

La app trabaja como un estudio de pistas. Cada toma queda aislada en su propia pista, se reproduce alineada con las anteriores y pasa por una cadena de limpieza que corre en C++ en tiempo real. Con el micrófono del teléfono, unos audífonos con cable o unos Bluetooth, el resultado se mantiene en sincronía gracias a una calibración de latencia por cada salida de audio.

<br>

## Capturas

<table>
  <tr>
    <td align="center"><img src="docs/capturas/proyectos.png" width="200" alt="Proyectos"></td>
    <td align="center"><img src="docs/capturas/estudio.png" width="200" alt="Estudio"></td>
    <td align="center"><img src="docs/capturas/efectos.png" width="200" alt="Efectos"></td>
    <td align="center"><img src="docs/capturas/afinador.png" width="200" alt="Afinador"></td>
  </tr>
  <tr>
    <td align="center"><sub>Proyectos</sub></td>
    <td align="center"><sub>Estudio</sub></td>
    <td align="center"><sub>Efectos</sub></td>
    <td align="center"><sub>Afinador</sub></td>
  </tr>
</table>

<br>

## Funciones

### Grabación por pistas
- Cada toma en su propia pista, con su archivo y su propia cadena de procesamiento.
- Cuenta previa con metrónomo o con baquetas, y opción de que la toma incluya la entrada de la batería.
- Regrabación de una sección marcada con el bucle, sin tocar el resto de la pista.
- Recorte automático de silencios al inicio y al final, recorte manual y fundidos.
- Duplicado de pistas con su audio, efectos y mezcla; deshacer y rehacer.
- Importación de una canción como guía para tocar encima, con la opción de incluirla o no en la mezcla.

### Sincronía y latencia
- Motor de audio nativo sobre [Oboe](https://github.com/google/oboe), en modo de baja latencia cuando el teléfono lo permite.
- Calibración con audífonos o golpeando las cuerdas apagadas. Cada salida (bocina, cable, Bluetooth) guarda su propia medición.
- Detección automática del cambio de salida y aviso cuando la medición disponible es solo una estimación.

### Limpieza del audio
- Filtro de graves, reducción de ruido constante o variable y supresión de reverberación de la habitación.
- Ecualizador con perfiles Natural, Cálido, Brillante y Plano, o ajuste personalizado.
- Compresión, normalización de volumen y silenciado de pausas.
- Igualación de tono: la pista toma el color de una grabación de referencia.

### Efectos y modelos
Cuatro modos por pista, cada uno con estilos listos para usar:

| Modo | Qué hace | Estilos |
|---|---|---|
| **Guitarra** | Modela cuerpos acústicos, amplificadores y efectos sobre tu propio toque. | Acústicas por tipo de caja, Beatles por álbum, Scorpions, Metallica, Pantera y géneros |
| **Bajo** | Convierte la guitarra en una línea de bajo, una octava abajo. | Höfner, Rickenbacker, Fender Jazz y Bass VI, Motown, contrabajo |
| **Instrumento** | Detecta las notas tocadas y las interpreta con otro instrumento. | Pianos, órganos, cuerdas, metales, maderas, coros y sintetizadores |
| **Voz** | Afinación, limpieza y ambiente para pistas cantadas. | Natural afinada, pop moderno, autotune, balada con eco, voz de los 60 |

<details>
<summary>Ver los 67 instrumentos disponibles en el modo Instrumento</summary>
<br>

| Familia | Instrumentos |
|---|---|
| Pianos | Piano de cola, piano brillante, piano y cuerdas, Rhodes, Rhodes con chorus, piano eléctrico FM, clavecín, clavinet, celesta, caja de música |
| Órganos y fuelles | Hammond, Hammond percusivo, órgano de rock, órgano de tubos, acordeón, armónica |
| Percusión afinada | Vibráfono, marimba, xilófono, campanas tubulares, kalimba, steel drum |
| Cuerdas | Violín, violonchelo, cuerdas de orquesta, cuerdas lentas, pizzicato, arpa, orquesta completa |
| Metales | Trompeta, trompeta con sordina, trombón, corno francés, sección de metales |
| Maderas | Saxofón alto, saxofón tenor, clarinete, flauta, flauta de pan |
| Voces y sintetizadores | Coro, voces en u, lead de sintetizador, pad cálido, sintetizador polifónico |
| Guitarras | Acústica de acero, doce cuerdas, jazz, eléctrica limpia, con chorus, apagada, funk, saturada, distorsionada, armónicos, ukulele, mandolina, banjo, sitar, hawaiana |
| Bajos | Contrabajo, bajo con dedos, con púa, fretless, slap, sintético, sintético brillante, acid |

</details>

### Batería
- Pistas de batería generadas con ritmos inspirados en canciones de Beatles, rock clásico, indie y estilos básicos como rock, balada, shuffle y bossa nova.
- Ocho kits (estándar, cuarto, power, jazz, escobillas, electrónica, 808/909), tempo, duración, remates cada cierto número de compases, platillo inicial y cierre.
- Variación humana en tiempo y fuerza de cada golpe, para que no suene a caja de ritmos.

### Herramientas
- **Afinador** de alta precisión con corrección de inarmonía de cuerdas y 22 afinaciones: estándar, bajas, Drop y abiertas como DADGAD u Open G.
- **Metrónomo** con tempo, compás y cuenta previa configurable.

### Mezcla y exportación
- Volumen, paneo, solo y silencio por pista, reverberación general y bucle de reproducción.
- Exportación de la mezcla en **WAV de 24 bits** o **AAC de 256 kbps**, o de cada pista en WAV por separado, todas alineadas.
- Vista previa antes de guardar, elección de carpeta y opción de compartir directamente.

### Proyectos
- Portada propia para cada proyecto, ordenamiento de la lista, duplicado y eliminación.
- Respaldo completo de un proyecto en un archivo `.darmix.zip` y restauración en cualquier teléfono.

<br>

## Instalación

DarmixStudio se distribuye como APK desde la sección de [releases](https://github.com/OrlandoGalvanVargas/darmixstudio/releases/latest).

1. Descarga `DarmixStudio_vX.X.apk` desde el teléfono.
2. Ábrelo desde la notificación de descarga o desde tu administrador de archivos.
3. Si Android lo solicita, permite que esa app instale aplicaciones y vuelve atrás.
4. Confirma la instalación.

Por venir de fuera de Google Play, Play Protect puede mostrar un aviso de app no analizada. El paquete `com.darmix.darmixstudio` está registrado en el programa de verificación de desarrolladores de Android, y todas las versiones se firman con el mismo certificado.

### Actualizaciones

La app consulta esta página de releases como máximo cada 30 minutos. Cuando hay una versión nueva, muestra sus novedades y la descarga e instala sin salir de la app. Antes de instalar comprueba que el archivo esté firmado con el mismo certificado, por lo que una versión alterada nunca reemplaza a la instalada. Los proyectos se conservan entre versiones.

### Requisitos

| | |
|---|---|
| Android | 9 o superior |
| Arquitecturas | arm64-v8a, armeabi-v7a, x86_64 |
| Descarga | APK de unos 40 MB, con el banco de sonidos incluido |
| Audio | Micrófono integrado, audífonos con cable o Bluetooth. Para grabar se recomiendan audífonos: así el micrófono no capta las pistas que suenan. |

### Permisos

| Permiso | Para qué se usa | Si se niega |
|---|---|---|
| Micrófono | Grabar y usar el afinador. | La app lo explica y lleva a los ajustes; los proyectos siguen disponibles. |
| Notificaciones | Mostrar que la sesión de audio está activa. | La grabación funciona igual. |
| Dispositivos cercanos | Identificar audífonos Bluetooth y su latencia. Solo se pide si hay uno conectado. | El audio Bluetooth funciona; el dispositivo aparece con un nombre genérico. |
| Instalar apps | Aplicar las actualizaciones descargadas. Se pide al actualizar. | La actualización puede instalarse a mano desde releases. |

Importar, exportar, respaldar y elegir portadas usa los selectores del sistema, por lo que no requiere acceso a tus archivos. DarmixStudio no tiene cuentas, anuncios ni analítica; lo único que consulta en internet es esta página de releases.

<br>

## Arquitectura

La interfaz está escrita en Kotlin con Jetpack Compose. Todo lo que toca muestras de audio vive en un motor C++ que se comunica con Kotlin por JNI, de modo que la grabación y la reproducción no dependen del recolector de basura ni del hilo de la interfaz.

```mermaid
flowchart LR
    UI["Jetpack Compose<br/>pantallas"] --> VM["ViewModels<br/>estado y proyectos"]
    VM --> REPO["ProjectRepository<br/>JSON + WAV"]
    VM --> JNI["NativeEngine<br/>JNI"]
    JNI --> ENG["AudioEngine<br/>Oboe, entrada y salida"]
    ENG --> DSP["Procesamiento por pista<br/>limpieza, EQ, efectos"]
    ENG --> SYN["FluidSynth<br/>batería e instrumentos"]
    DSP --> MIX["Mezcla, reverberación<br/>y limitador"]
    SYN --> MIX
    MIX --> OUT["Salida y exportación"]
```

| Componente | Responsabilidad |
|---|---|
| `AudioEngine` | Flujos de entrada y salida, compensación de latencia, cuenta previa y grabación por secciones. |
| `TrackProcessor` | Cadena por pista: filtro, ruido, dereverberación, ecualizador, compresión y normalización a −20 LUFS. |
| `Guitar`, `Amp`, `Bass`, `Vocal` | Modelos de cuerpo, amplificador, conversión a bajo y procesamiento de voz. |
| `NoteNet` | Detección polifónica de notas para el modo Instrumento, basada en Basic Pitch. |
| `Pitch` | Detector de afinación con regresión de inarmonía y bloqueo de nota. |
| `Backing`, `Instrument` | Generación de batería e instrumentos mediante FluidSynth. |
| `Reverb`, `Limiter`, `Loudness` | Etapa de mezcla y medición de volumen. |

<br>

## Compilar desde el código

**Requisitos:** Android Studio con JDK 17, Android SDK 37, NDK 28.2 y CMake 3.22.1.

```bash
git clone https://github.com/OrlandoGalvanVargas/darmixstudio.git
```

Abre la carpeta `DarmixStudio` en Android Studio y ejecuta la configuración `app`. Las compilaciones de depuración no consultan actualizaciones.

Para generar un APK de release firmado, crea `DarmixStudio/keystore.properties` con los datos de tu propia llave:

```properties
storeFile=mi-llave.jks
storePassword=...
keyAlias=...
keyPassword=...
```

```bash
./gradlew assembleRelease
```

El APK queda en `app/build/outputs/darmixstudio/DarmixStudio_v<versión>.apk`. Ni la llave ni `keystore.properties` forman parte del repositorio.

<details>
<summary>Estructura del proyecto</summary>
<br>

```
DarmixStudio/app/src/main/
├── java/com/darmix/darmixstudio/
│   ├── audio/        Motor en Kotlin, sesión, rutas, calibración, exportación, afinador
│   ├── data/         Modelos, proyectos, efectos, batería, actualizaciones
│   └── ui/           Pantallas en Compose y ViewModels
├── cpp/              Motor de audio y procesamiento en C++
│   └── third_party/  FluidSynth
├── assets/           Banco de sonidos y avisos de terceros
└── res/
```

</details>

<br>

## Créditos

DarmixStudio se apoya en estos proyectos de código abierto:

| Proyecto | Uso | Licencia |
|---|---|---|
| [Oboe](https://github.com/google/oboe) | Entrada y salida de audio de baja latencia | Apache 2.0 |
| [FluidSynth](https://github.com/FluidSynth/fluidsynth) | Síntesis de batería e instrumentos | LGPL 2.1 |
| [GeneralUser GS](https://schristiancollins.com/generaluser.php) | Banco de sonidos | Licencia de GeneralUser GS |
| [Basic Pitch](https://github.com/spotify/basic-pitch) | Modelo de detección de notas | Apache 2.0 |
| Jetpack Compose, AndroidX, Kotlin | Interfaz y plataforma | Apache 2.0 |

Los textos completos están en [`THIRD-PARTY-NOTICES.txt`](DarmixStudio/app/src/main/assets/THIRD-PARTY-NOTICES.txt). FluidSynth se distribuye como biblioteca dinámica independiente y su código fuente se incluye en el repositorio.

Los nombres de bandas, álbumes, canciones e instrumentos se usan solo para describir el estilo de sonido que inspira cada ajuste. DarmixStudio no tiene relación con sus titulares ni cuenta con su respaldo.

<br>

## Licencia

© 2026 Orlando Galvan Vargas. Todos los derechos reservados. El código está publicado para consulta; su reutilización requiere autorización del autor. Los componentes de terceros conservan sus propias licencias.

<br>

<p align="center">
  <sub>Desarrollado por <a href="https://github.com/OrlandoGalvanVargas"><b>Orlando Galvan Vargas</b></a> · <a href="https://darmixista.dev">darmixista.dev</a> · <a href="https://www.linkedin.com/in/orlandogalvan-dev">LinkedIn</a></sub>
</p>
