# Política de privacidad — Página

**Última actualización:** 3 de diciembre de 2026

Página es un visor de documentos HTML local para Android. Esta política describe
qué ocurre con tus datos. En resumen: **no se recopila nada y nada sale de tu
dispositivo**, salvo la dirección web que tú decidas abrir.

## Qué datos recoge la app

Ninguno. Página no tiene cuentas, analítica, publicidad, informes de fallos ni
servidores propios.

## Qué datos se guardan en el dispositivo

- **Ajustes**: tema, modo del servidor, JavaScript, zoom y preferencias similares.
- **Recientes**: título, ruta o URL y fecha de las páginas abiertas.
- **Caché temporal**: proyectos ZIP descomprimidos y archivos importados.

Todo se guarda en el almacenamiento privado de la app y se puede borrar desde
**Ajustes → Borrar recientes** o desinstalando la aplicación.

## Servidor local

Para que funcionen páginas con módulos ES, `fetch`, workers o rutas absolutas,
Página puede iniciar un servidor HTTP que escucha **solo en `127.0.0.1`**. El
servidor:

- exige un token aleatorio distinto en cada sesión;
- no acepta conexiones externas;
- se destruye al cerrar la página o la app;
- nunca escribe ni modifica archivos.

## Acceso a archivos

Página usa el selector de documentos de Android (SAF) y permisos temporales de
URI. No solicita acceso general al almacenamiento y no copia tus archivos salvo
cuando tú pides compartir un proyecto como ZIP.

## Red

La app solo accede a Internet para cargar una URL `http(s)` que tú introduzcas
o que llegue mediante un intent de «Abrir con». No contacta con servidores del
desarrollador.

## Menores

La app no está dirigida específicamente a menores y no recopila datos de nadie.

## Cambios

Cualquier cambio en esta política se publicará en este archivo y en el historial
del repositorio.

## Contacto

Abre un issue en <https://github.com/BJZR/pagina/issues>.
