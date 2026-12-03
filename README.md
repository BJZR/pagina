# Página

**Un visor de HTML local para Android.** Ligero, completo e inteligente: abre una página como si fuera nativa, con sus CSS, imágenes, módulos ES, `fetch`, workers y rutas absolutas funcionando.

[![Release](https://img.shields.io/github/v/release/BJZR/pagina?label=release&color=8FA8FF)](https://github.com/BJZR/pagina/releases/latest)
[![License](https://img.shields.io/github/license/BJZR/pagina?color=8FA8FF)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84)](https://developer.android.com)
[![Tamaño](https://img.shields.io/badge/APK-~0.8%20MB-8FA8FF)](https://github.com/BJZR/pagina/releases/latest)

> Sin cuentas. Sin nube. Sin librerías externas. Solo Kotlin y el framework de Android.

---

## Qué hace

Página no es un navegador. Es un **visor de documentos HTML** que entiende proyectos completos:

| Origen | Cómo se abre |
| --- | --- |
| Archivo `.html`, `.htm`, `.xhtml` | Desde cualquier gestor de archivos con **Abrir con → Página** |
| `content://` de otra app | Directamente, sin copiar nada |
| Carpeta del sistema (SAF) | Seleccionas la carpeta del proyecto y Página resuelve la entrada |
| Proyecto `.zip` | Se descomprime en caché y se sirve con su estructura intacta |
| URL `http(s)` | Se carga en el visor |
| HTML pegado/compartido | Mediante `ACTION_SEND` |

### Servidor local inteligente

Muchas páginas modernas no funcionan con `file://`: los módulos ES, `fetch`, `XMLHttpRequest`, los workers y las rutas absolutas (`/assets/...`) necesitan un origen HTTP real.

Página inspecciona el HTML y **decide sola**:

- Si la página es estática → la abre directamente con `file://` (rápido y sin servidor).
- Si detecta módulos ES, `fetch`, workers, rutas absolutas o una carpeta SAF → levanta un servidor HTTP en `127.0.0.1` con un **token aleatorio por sesión**.
- El servidor soporta `Range`, `HEAD`, listados de carpeta, MIME correctos y cierre automático.

También puedes forzarlo en **Ajustes → Servidor local** (`Auto`, `Siempre`, `Nunca`).

### Interfaz

- **Modo lector**: extrae solo el texto, sin distracciones.
- **Modo oscuro de página**: invierte páginas claras respetando imágenes y vídeo (`Auto`, `Siempre`, `Nunca`).
- **Buscar en la página** con contador de coincidencias.
- **Consola**: errores de JavaScript, recursos que fallan y avisos capturados.
- **Ver código fuente** tal y como está en disco.
- **Detalles**: título, ruta, codificación, tamaño, número de archivos, recursos que faltan y URL del servidor.
- **Compartir**: el HTML suelto o el proyecto completo en ZIP.
- **Recientes**, zoom de texto, JavaScript on/off, mantener pantalla encendida.

### Privacidad por diseño

- El servidor escucha **solo en `127.0.0.1`** y exige un token en la ruta.
- No hay analítica, ni cuentas, ni peticiones a servidores propios.
- No se modifica ningún archivo: Página solo lee.
- Los datos (ajustes y recientes) viven en el almacenamiento privado de la app.

---

## Instalar

1. Descarga `pagina-1.0.0.apk` desde **[Releases](https://github.com/BJZR/pagina/releases/latest)** o desde la **[web](https://bjzr.github.io/pagina/)**.
2. Abre el APK y permite la instalación desde esta fuente si Android lo pide.
3. Elige un `.html` en tu gestor de archivos → **Abrir con → Página**.

Requisitos: **Android 8.0 (API 26)** o superior. Funciona sin conexión.

---

## Compilar

### Gradle (recomendado)

```bash
git clone https://github.com/BJZR/pagina.git
cd pagina
./gradlew assembleDebug
# APK en app/build/outputs/apk/debug/
```

Para una release firmada, define las variables de entorno antes de compilar:

```bash
export PAGINA_KEYSTORE=/ruta/a/release.jks
export PAGINA_STORE_PASSWORD=...
export PAGINA_KEY_ALIAS=...
export PAGINA_KEY_PASSWORD=...
./gradlew assembleRelease
```

### Toolchain manual (sin Gradle)

`tools/build.sh` compila con `aapt2`, `kotlinc`, `d8` y `apksigner` usando el SDK de Android y un JDK 17. Útil en dispositivos ARM64 o entornos mínimos.

```bash
JAVA_HOME=/ruta/jdk17 ANDROID_HOME=/ruta/sdk ./tools/build.sh
```

### Pruebas del núcleo

El servidor, el inspector, los MIME y los ZIP se prueban en la JVM, sin emulador:

```bash
./tools/selftest.sh
```

Cubre 34 comprobaciones: token, rangos HTTP, 403/404/416, traversal, listados, detección de charset y extracción de ZIP.

---

## Arquitectura

```
app/src/main/java/dev/pagina/html/
├── MainActivity.kt        Ciclo de vida, intents, WebView, servidor
├── MainSheets.kt          Hojas: acciones, ajustes, detalles, consola, fuente
├── core/
│   ├── WebRoot.kt         Abstracción FileRoot / SafRoot
│   ├── LocalServer.kt     HTTP loopback con token, rangos y listados
│   ├── SourceResolver.kt  file, content, tree, zip, data y URLs
│   ├── Inspector.kt       Título, charset, recursos y decisión de servidor
│   ├── Archives.kt        ZIP seguro (límites y traversal)
│   ├── Mime.kt            Tabla de tipos
│   ├── Prefs.kt           Ajustes
│   └── Recents.kt         Historial local
├── ui/                    UI programática, sin XML ni dependencias
├── web/                   Bridge JS, modo oscuro y lector
└── share/                 FileProvider propio para compartir
```

Decisiones clave:

- **Cero dependencias externas**: solo Kotlin stdlib y APIs del framework. APK ~0.8 MB.
- **Sin AndroidX**: la UI se construye a mano con `View`, `LinearLayout` y `RippleDrawable`.
- **WebView del sistema**: recibe las actualizaciones de seguridad de Android.
- **Servidor efímero**: se crea al abrir la página y se destruye al cerrarla.

---

## Privacidad

Página no recopila datos. No usa Internet salvo para cargar la URL que tú pidas. El servidor local es privado, aleatorio y de un solo uso. Consulta [PRIVACY.md](PRIVACY.md).

## Contribuir

Las contribuciones son bienvenidas. Abre un issue con el caso concreto (archivo o proyecto que falla) y, si puedes, un ZIP mínimo reproducible. No adjuntes contenido privado.

## Licencia

[MIT](LICENSE) © BJZR
