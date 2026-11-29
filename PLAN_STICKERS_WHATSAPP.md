# Plan de desarrollo · Stickers nativos para WhatsApp

**Objetivo de aceptación:** La persona usuaria importa un video, elige un fragmento de hasta 10 segundos, ajusta forma, escala y borde, conserva el audio sincronizado y envía a WhatsApp un sticker sonoro nativo. Quien lo recibe puede tocarlo para escuchar el sonido, guardarlo en favoritos y reutilizarlo conservando el audio.

**Regla de aceptación:** WebP animado es solo la capa visual y MP4 es un video; ninguno cuenta como sticker sonoro final. No declarar compatibilidad sin verificar envío, reproducción y favoritos en dispositivos y cuentas autorizados.

### Revisión completada

- [x] Revisar la versión 1.0.1 en main. EditorActivity selecciona un intervalo y entrega un MP4 mediante el menú de compartir. La selección de video y la reproducción sirven como punto de partida.
- [x] Revisar la captura del editor y la grabación del chat. La captura orienta la distribución del lienzo, la reproducción, la tira de fotogramas y las herramientas inferiores. La grabación permite comparar cómo se presenta un video en el chat.
- [x] Verificar el contrato Android de WhatsApp. La app puede ofrecer «Añadir a WhatsApp» para un paquete. WhatsApp pide confirmación. La selección de favoritos corresponde al usuario dentro de WhatsApp.
- [x] Aplicar UI UX Pro Max a la especificación visual. Usar fondo oscuro, controles de alto contraste y alternativas de un toque para mover o redimensionar. Se mantiene Android nativo con Java y Views.

### 0. Viabilidad prioritaria de audio nativo (F0-S)

- [x] Consultar el estado oficial de los stickers sonoros y del despliegue. El mantenedor de WhatsApp indicó en [issue 1163](https://github.com/WhatsApp/stickers/issues/1163), el 24 de noviembre de 2026, que la API de stickers sonoros de terceros aún no está disponible. El [contrato Android oficial](https://github.com/WhatsApp/stickers/blob/main/Android/README.md) expone metadatos y archivos de imagen, sin campo o mecanismo de audio.
- [x] Revisar las referencias experimentales [raditted/whatsapp-sound-sticker](https://github.com/raditted/whatsapp-sound-sticker), [DavidRamirez206/whatsapp-sound-sticker-bot](https://github.com/DavidRamirez206/whatsapp-sound-sticker-bot) y [SilverFeit/StikSound](https://github.com/SilverFeit/StikSound): los bots usan integración/protocolo no oficial y no implementan el contrato de paquetes; StikSound desactiva su perfil nativo por falta de API pública. No copiar ni adoptar estas vías.
- [x] Contrastar WebP animado, asociación separada con Ogg Opus y límites publicados. No se encontró una vía oficial para vincular audio reproducible a un elemento de paquete; los campos/protobuf observados en bots no son contrato de WhatsApp.
- [ ] Probar en una cuenta y dispositivo autorizados el editor asistido de WhatsApp Android Beta. Verificar disponibilidad por cuenta, forma del mensaje, sonido al tocar, guardado en favoritos y reutilización conservando audio. No presentar este flujo como equivalente hasta completar la prueba.
- [ ] Elegir y documentar una vía de entrega solo tras la prueba de extremo a extremo. Si el editor asistido no conserva sonido en favoritos, registrar el bloqueo de producto y continuar con editor, procesamiento y audio sincronizado sin sustituir el objetivo por MP4 ni WebP silencioso.
- [x] Actualizar este plan con el criterio de aceptación sonoro y conservar la integración WebP como prueba visual parcial.

**Evidencia de F0-S (2026-11-29):** Codex (gpt-6-luna, high) revisó la documentación oficial y los tres proyectos; OpenCode (DeepSeek V4.1 Flash Free, high) verificó licencias y mecanismos. Ninguna referencia acredita una API nativa de paquetes con sonido. La licencia ausente de raditted y el manejo de sesiones/protocolos no oficiales impiden adoptar los bots; StikSound es local y no afirma soporte nativo. Ambas revisiones fueron de solo lectura y no descargaron ni ejecutaron código de terceros.

### 1. Probar primero la integración visual oficial (prueba parcial, sin audio)

- [x] Exponer un paquete de prueba de tres stickers animados válidos mediante un ContentProvider con el permiso de lectura de WhatsApp. Publicar metadatos, listado y archivos siguiendo el ejemplo oficial.
- [x] Invocar com.whatsapp.intent.action.ENABLE_STICKER_PACK con autoridad, identificador y nombre. Gestionar confirmación, cancelación, rechazo y ausencia de WhatsApp.
- [x] Auditar la implementación actual, contrastarla con el ejemplo oficial y ejecutar el build de referencia. Los tres WebP están en 512 × 512 y pesan entre 31 y 35 KB; `gradlew.bat assembleDebug` terminó correctamente con el JDK y SDK instalados. Revisión: OpenCode (DeepSeek V4.1 Flash Free, high) y Codex (gpt-6-luna, high); build sobre `7ea6385`.
- [ ] Verificar esos cuatro resultados en Android con WhatsApp instalado y sin instalar.
- [ ] En un teléfono con WhatsApp, añadir el paquete, enviar un sticker desde la bandeja y guardarlo en favoritos desde el chat. Registrar versión y resultado antes de ampliar el editor.

**Bloqueo de prueba local:** el AVD `Pixel_4` (API 35) no completó el arranque con `orca emulator attach` (`emulator_helper_failed`); `adb devices` quedó sin dispositivos. No se probó WhatsApp real ni el editor Beta.

### 2. Convertir el fragmento en un sticker

- [x] Importar un video o un fragmento ya recortado y limitar la selección a 10 segundos. `ClipBounds` aplica los límites de inicio y duración; el editor conserva la previsualización y configura la repetición del clip.
- [ ] Verificar en un dispositivo que la selección se reproduce en bucle y que el audio sigue sincronizado. El AVD local no está disponible, así que la configuración de repetición aún no tiene validación de ejecución.
- [x] Implementar un renderizador reutilizable para un fotograma ya decodificado: normaliza rotaciones de 0/90/180/270 grados, aplica `StickerEditTransform` y dibuja en RGBA 512 × 512 con alfa, máscara y borde interior. Evidencia: Codex (GPT-6-Luna, medium), 5/5 pruebas geométricas y `:app:assembleDebug` exitosos el 2026-11-29.
- [x] Implementar extracción secuencial de fotogramas por URI, con límite de 10 s, frecuencia de 1-30 fps, resolución acotada, cancelación explícita, metadatos de rotación y memoria acotada a un fotograma. Evidencia: Codex (GPT-6-Luna, medium) implementó el componente; el coordinador corrigió el caso límite de la línea temporal, fijó la duración máxima y explicitó el resultado de cancelación. `:app:testDebugUnitTest` pasó 38/38 y `:app:assembleDebug` terminó correctamente el 2026-11-29. `MediaMetadataRetriever` no expone el PTS real: se conserva el tiempo objetivo solicitado, por lo que la sincronización audiovisual aún requiere implementación y validación.
- [x] Añadir un extractor local de audio como componente intermedio: copia paquetes codificados del intervalo semiabierto a un archivo MP4 solo-audio, rebasa sus PTS, expone el offset/span observado, permite cancelar y publica atómicamente con buffer dimensionado por muestra. Evidencia: Codex (GPT-6-Luna, medium) implementó; el coordinador revisó y corrigió nombres temporales únicos y crecimiento del buffer. `AudioClipIntervalTest` y `:app:assembleDebug` pasaron el 2026-11-29. No está conectado al editor/exportador; límites de paquete, soporte de códecs, sincronía y reproducción requieren verificación en dispositivo. El MP4 es un asset intermedio, no un sticker final ni sustituto de WebP con audio.
- [x] Integrar los controles de forma/encuadre/borde con `StickerEditTransform` y la vista previa estática 512 × 512 en `EditorActivity`; conservar la reproducción audiovisual en bucle del clip con ExoPlayer y etiquetar MP4 únicamente como intermedio. Evidencia: Antigravity (Gemini 3.8 Flash, medium) implementó la integración; el coordinador corrigió resultados de vista previa obsoletos al cambiar el video y retiró una afirmación de sincronía no verificada. `:app:testDebugUnitTest` y `:app:assembleDebug` pasaron con JDK 21 el 2026-11-29. No hay validación de ejecución en dispositivo; exportación WebP animada con audio sigue pendiente.
- [x] Implementar un encoder visual aislado de WebP animado para Android con API Java/JNI y libwebp v1.5.0 fijado al commit `a4d7a715337ded4451fec90ff8ce79728e04126c`; acepta RGBA 512 × 512 secuencial, conserva alfa y duraciones de cuadro de al menos 8 ms, limita el clip a 10 s/300 cuadros y el resultado a 500 KiB, y publica atómicamente con cancelación y limpieza explícitas. Evidencia: Codex (`gpt-6-luna`, high; dispatch `ctx_f8b1b35dd026`) implementó; revisión del coordinador y `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest --rerun-tasks` pasaron con 69/69 pruebas, tres ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`) y APKs debug/instrumentation compilados el 2026-11-29; commit integrado `1a7e22d`. Se incluyeron avisos BSD-3-Clause y patentes. El test JNI de ida y vuelta compila, pero no se ejecutó: `adb devices -l` no muestra dispositivos. Este encoder genera solo WebP visual y aún no está conectado al editor ni al audio.
- [x] Crear `AnimatedWebpExportCoordinator` para conectar `VideoFrameExtractor`, `StickerFrameRenderer` y `AnimatedWebpEncoder` en una canalización visual secuencial: rebasa timestamps al inicio del clip, convierte ARGB a RGBA explícitamente, recicla bitmaps, cierra el cursor antes de publicar y preserva la salida ante cancelación/fallo. El audio queda fuera de esta canalización y su sincronía no está verificada. Evidencia: Codex (`gpt-6-luna`, high; dispatch `ctx_f366b5e932aa`), commits integrados `2de13de` y `9ce6570`; 16 pruebas enfocadas, suite completa 95/95, `:app:assembleDebug` y `:app:assembleDebugAndroidTest` exitosos el 2026-11-29. No hay dispositivo conectado, así que la prueba JNI de ida y vuelta no se ejecutó. El coordinador aún no está conectado a `EditorActivity`.
- [ ] Conectar `AnimatedWebpExportCoordinator` con la acción de exportación de `EditorActivity` y coordinar el WebP con el asset de audio/persistencia del borrador; mantener separadas las responsabilidades visuales y de audio, sin afirmar soporte nativo de WhatsApp.
- [x] Añadir reintentos acotados del exportador WebP: reducir calidad primero y, si hace falta, probar una frecuencia de muestreo a la mitad; abrir un extractor nuevo por intento, limitar la transferencia JNI a 4 MiB y publicar atómicamente solo resultados completos de hasta 500 KiB. Si no cabe tras los reintentos, informar que se debe acortar el clip. Evidencia: Codex (modelo exacto no expuesto por Orca), commits de origen `a6c3e33` y `4511cdc`, integrados como `fdc22c6` y `18a713d`; suite completa 99/99 y `:app:assembleDebug` más `:app:assembleDebugAndroidTest` exitosos el 2026-11-29. Las pruebas JNI no se ejecutaron en dispositivo.
- [ ] Ejecutar el test JNI de ida y vuelta en un dispositivo autorizado y verificar archivo, dimensiones, duración, transparencia y límite de 500 KiB. Publicar solamente archivos completos.

**Evidencia de F1 (2026-11-29):** OpenCode (DeepSeek V4.1 Flash Free, high) implementó el helper y 11 pruebas JUnit4; la revisión del coordinador retiró una aserción que solo comprobaba una constante. La suite final `:app:testDebugUnitTest --tests com.stickersonoro.editor.ClipBoundsTest` dio 10/10 pruebas; `:app:assembleDebug` terminó correctamente con JDK 21. La previsualización en bucle y la sincronización de audio siguen pendientes de prueba en dispositivo.

### 3. Construir el panel de edición

| Zona | Comportamiento previsto |
| --- | --- |
| Cabecera | Volver, deshacer, rehacer y guardar el sticker. |
| Lienzo | Vista cuadrada grande con fondo de tablero para identificar la transparencia. Arrastrar para centrar y pellizcar para escalar. |
| Línea de tiempo | Miniaturas, cabezal, tiradores de inicio y fin y reproducción en bucle. Mostrar duración seleccionada. |
| Barra inferior | Forma, Tamaño y Borde. Cada herramienta abre sus ajustes debajo del lienzo y mantiene visible el resultado. |

- [x] Definir `StickerEditTransform`, un modelo Java inmutable y sin dependencias de Android para escala, desplazamiento, forma, radio y borde. Evidencia: OpenCode (DeepSeek V4.1 Flash Free, high), 14/14 pruebas JUnit4 y `:app:assembleDebug` exitosos el 2026-11-29; el modelo está conectado al editor y al renderizador según los ítems siguientes.
- [x] Crear `StickerEditorControlsView` como componente nativo reutilizable para Forma, Encuadre y Borde, con objetivos de 48 dp, etiquetas TalkBack, estados visibles de foco y validación estricta de su API. Evidencia: Antigravity (Gemini 3.8 Flash, medium), revisión del coordinador, 29/29 pruebas del proyecto y `:app:assembleDebug` exitosos el 2026-11-29. Falta la comprobación de accesibilidad en un dispositivo real.
- [x] Integrar los controles en `EditorActivity` y conectarlos a `StickerEditTransform` y `StickerFrameRenderer` para actualizar la vista previa al editar. Evidencia: Antigravity (Gemini 3.8 Flash, medium) creó los controles; GitHub Copilot CLI (Auto) los integró y añadió pellizco. `:app:testDebugUnitTest :app:assembleDebug --rerun-tasks`: 57/57 pruebas, 0 fallos; commit `3ffba4c` publicado a origin. La conexión al exportador sigue pendiente en F1.
- [x] Implementar máscaras cuadrada, redondeada y circular en el renderizador RGBA 512 × 512; el lienzo se limpia a transparente y el recorte se aplica a cada fotograma renderizado. La verificación de alfa en archivos animados y fondos reales queda pendiente en F4.
- [x] Permitir zoom de 1× a 3×, desplazamiento y restablecimiento mediante controles; el lienzo también admite arrastre y pellizco para ampliar/reducir. `EditorTransformBridgeTest` cubre proporción, límites y distancias inválidas del pellizco. Falta validar los gestos en un dispositivo real.
- [x] Activar/desactivar el borde y ajustar grosor/color con actualización inmediata de la vista previa; `StickerFrameRenderer` dibuja el trazo dentro del lienzo de salida. Verificación visual de píxeles en F4; reutilización por el exportador pendiente en F1.
- [ ] Implementar una línea de tiempo visual con miniaturas, cabezal y tiradores de inicio/fin. Los deslizadores actuales seleccionan el intervalo, pero no sustituyen esa interacción.
- [x] Incorporar acciones accesibles de deshacer/rehacer con historial acotado a 30 estados, agrupación de arrastres, pellizcos y sliders, invalidación de rehacer tras una edición nueva y restauración en recreación de `Activity`. Evidencia: Antigravity (Gemini 3.8 Flash, medium) implementó 22 pruebas enfocadas; 79/79 del branch y `:app:assembleDebug` pasaron. Tras integrar el encoder, el coordinador verificó 91/91 pruebas y `:app:assembleDebug`; añadió contorno de foco visible y consolidación de un gesto activo antes de guardar estado. Commits `991feeb` y `c008aad`.
- [ ] Validar TalkBack, foco, contraste, fuentes ampliadas, gestos y disposición en pantallas pequeñas en un dispositivo real; mostrar una acción de guardar sticker cuando exista exportación WebP, no confundirla con «Guardar MP4».

### 4. Guardar y añadir a WhatsApp

- [x] Implementar persistencia local de borradores con identificador estable, metadatos de edición y copias de video/audio; validar rutas, limitar las copias y publicar fuentes y metadatos por generaciones, con los metadatos como último paso atómico.
- [ ] Persistir miniaturas y WebP animado y ofrecer exportación individual como archivo .webp.
- [ ] Crear la colección «Mis stickers». Permitir elegir un paquete o crear uno y conservar un sticker individual mientras se completa el paquete.
- [ ] Mostrar el progreso del paquete, por ejemplo «2 de 3». Habilitar la importación con entre 3 y 30 stickers animados, nombre, autor, emojis e icono estático de 96 × 96 de hasta 50 KB.
- [ ] Conectar el proveedor de la prueba inicial a la colección real. Actualizar image_data_version cuando cambie el contenido y gestionar reintentos sin duplicar stickers.
- [ ] Mostrar «Añadir a WhatsApp» y reflejar el resultado de la confirmación. Explicar cómo guardar un sticker en favoritos desde el chat.

**Evidencia de persistencia (2026-11-29):** Codex (gpt-6-luna) implementó el repositorio y siete pruebas focalizadas. La revisión del coordinador ejecutó de nuevo `:app:testDebugUnitTest :app:assembleDebug --rerun-tasks`: 45/45 pruebas y build correctos. La capa de persistencia no integra todavía miniaturas ni WebP.

### 5. Verificar y entregar

- [ ] Probar video vertical y horizontal, fragmentos cortos y de 10 segundos, animación con mucho movimiento y esquinas transparentes sobre fondos claros y oscuros.
- [ ] Comparar la vista previa con el WebP decodificado. Cerrar y abrir la app y verificar que los stickers y paquetes siguen disponibles.
- [ ] Repetir la prueba completa en WhatsApp con tres stickers creados por el editor. Confirmar envío como sticker, favoritos y reenvío desde favoritos.
- [ ] Actualizar el README, compilar y firmar el APK y publicar el código probado. Marcar cada casilla al terminarla e incluir el commit o el resultado de la prueba correspondiente.

### Referencias

- [Integración oficial de stickers para Android](https://github.com/WhatsApp/stickers/blob/main/Android/README.md)
- [Especificación del contenedor WebP](https://developers.google.com/speed/webp/docs/riff_container)
- [UI UX Pro Max](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill)
