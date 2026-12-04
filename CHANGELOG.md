# Changelog

Todas las versiones notables de Página.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y
el proyecto usa [Versionado Semántico](https://semver.org/lang/es/).

## [1.0.1] — 2026-12-03

### Corregido

- La página se mostraba en negro al abrir: el WebView ya no usa el fondo oscuro
  de la app y el modo oscuro de página viene desactivado por defecto.
- Las hojas de menú podían congelar la pantalla: se evita apilar diálogos y se
  mantiene la compatibilidad con el modo inmersivo.
- El botón «Listo» de Ajustes ahora cierra la hoja correctamente.

### Cambiado

- Modo visor puro: solo el HTML a pantalla completa, sin barra superior,
  indicador de carga ni buscador permanente.
- Las opciones se abren con **Volumen arriba + Volumen abajo**.
- Nueva opción **Contenido bajo la cámara** para extender el HTML por debajo
  del notch.
- Nueva opción **Salir de Página** al final de Ajustes.

## [1.0.0] — 2026-12-03

### Añadido

- Apertura de `.html`, `.htm` y `.xhtml` desde **Abrir con**, gestores de
  archivos y enlaces `content://`.
- Apertura de carpetas completas mediante el selector del sistema (SAF) y de
  proyectos `.zip` con extracción segura en caché.
- Servidor HTTP local automático en `127.0.0.1` con token por sesión, soporte de
  `Range`, `HEAD`, listados de carpeta y tipos MIME.
- Decisión automática entre `file://` y servidor según módulos ES, `fetch`,
  workers, rutas absolutas o raíz SAF.
- Inspector de página: título, charset, número de archivos, recursos externos,
  rutas absolutas y recursos no encontrados.
- Interfaz en español e inglés: inicio con recientes, barra superior, hoja de
  acciones y ajustes.
- Modo lector, modo oscuro de página con detección de luminancia, búsqueda con
  contador y consola de errores.
- Vista de código fuente, hoja de detalles y copia del enlace del servidor.
- Compartir HTML suelto o proyecto en ZIP con FileProvider propio.
- Zoom de texto, JavaScript opcional, enlaces externos en el navegador y
  pantalla encendida.
- APK de ~0.8 MB sin dependencias externas (solo Kotlin y framework de Android).
- Build reproducible con Gradle, GitHub Actions y toolchain manual
  (`tools/build.sh`).
- 34 pruebas del núcleo en JVM (`tools/selftest.sh`).

[1.0.1]: https://github.com/BJZR/pagina/releases/tag/v1.0.1
[1.0.0]: https://github.com/BJZR/pagina/releases/tag/v1.0.0
