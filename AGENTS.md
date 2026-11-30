# AGENTS.md · StickerWithSound

## 1. Misión y alcance
Continuar el proyecto existente de Android en https://github.com/M1gu3122/Stickerwithsound.git. No iniciar otro proyecto ni sustituir la arquitectura sin una necesidad demostrada. El objetivo es crear stickers nativos animados para WhatsApp a partir de videos, no compartir MP4 como si fueran stickers.

**Aceptación:** importar video, seleccionar fragmento, editar forma, escala y borde, conservar el audio sincronizado del fragmento, enviar a WhatsApp como sticker sonoro nativo, reproducir su sonido al tocarlo y comprobar que el receptor puede guardarlo en favoritos y reutilizarlo conservando el audio.

El objetivo prioritario es crear stickers animados CON SONIDO. El WebP silencioso es únicamente un componente visual y una prueba intermedia, nunca el resultado de aceptación final. No eliminar el audio original ni sustituir el objetivo por compartir MP4. Investigar mecanismos oficiales y alternativas experimentales compatibles con WhatsApp sin modificar su APK, acceder a datos privados ni eludir controles de seguridad. No afirmar compatibilidad hasta verificarla en dispositivos reales.

### Investigación prioritaria de viabilidad sonora (F0-S)
- [x] Consultar documentación y estado publicado del despliegue de stickers sonoros, versiones y disponibilidad por cuenta en https://github.com/WhatsApp/stickers/issues/1163; el mantenedor indica que la API pública de terceros no está disponible. Evidencia y alcance en `PLAN_STICKERS_WHATSAPP.md` (F0-S); no implica prueba de disponibilidad por cuenta.
- [x] Revisar como referencias experimentales https://github.com/raditted/whatsapp-sound-sticker, https://github.com/DavidRamirez206/whatsapp-sound-sticker-bot y https://github.com/SilverFeit/StikSound, incluyendo código, licencias/dependencias declaradas, privacidad y restricciones. Evidencia en el plan; no se ejecutaron ni clonaron los proyectos, y sus afirmaciones no se consideran reproducidas.
- [x] Contrastar la asociación de WebP y audio Ogg Opus con el ContentProvider Android oficial y las referencias experimentales; el contrato de paquetes inspeccionado expone assets visuales y no define asociación sonora. Duración, sincronización y límites de audio no quedan verificados para una integración de terceros. Evidencia en `PLAN_STICKERS_WHATSAPP.md` (F0-S); no inventar campos ni intents.
- [ ] Probar primero un sticker sonoro mínimo de extremo a extremo, utilizando cuentas y dispositivos autorizados. Comparar integración oficial, flujo asistido mediante el editor nativo y alternativas experimentales aisladas. Documentar riesgos, requisitos y resultados de cada opción; preferir procesamiento local. No solicitar credenciales ni enviar medios a terceros sin autorización.
- [ ] Elegir la vía comprobada que permita enviar, reproducir y guardar en favoritos conservando audio. Si la importación directa no es viable, registrar el bloqueo y probar el flujo asistido sin declararlo equivalente. Continuar con editor y motor multimedia sin descartar sonido.
- [x] Actualizar `PLAN_STICKERS_WHATSAPP.md` con el criterio de aceptación sonoro y preservar los avances visuales como pruebas parciales; integración y verificación real de WhatsApp permanecen pendientes.

## 1A. Responsabilidad de desarrollo

Un único agente mantiene la responsabilidad de auditoría, investigación, diseño, implementación, integración, pruebas, actualización del plan y Git. No usar orquestación multiagente ni delegar trabajo. Mantener cambios pequeños y verificables, respetar las licencias y documentar las limitaciones y pruebas que dependan de dispositivos o cuentas autorizadas.

## 2. Reglas de trabajo
- Inspeccionar primero README, plan de desarrollo existente, AGENTS.md previos, árbol de archivos, historial Git, cambios locales, Gradle, manifiesto, EditorActivity, ContentProvider y pruebas.
- Identificar la rama actual y la versión real. La referencia histórica es 1.0.1 en main; no asumir que sigue siendo la última.
- Mantener Java, Android Views/XML y la estructura existente. No migrar a Kotlin, Compose, Flutter ni React Native. Reutilizar la selección de video, reproducción e integración ya implementadas cuando sean correctas.
- No eliminar cambios del usuario, usar reset destructivo ni sobrescribir archivos sin revisar. No introducir secretos, videos personales, APK de terceros o credenciales en Git.
- Trabajar por etapas autónomamente. Hacer cambios pequeños, probarlos y registrar cada avance. No esperar aprobación entre tareas ordinarias; detener únicamente acciones destructivas, decisiones que cambien el alcance o bloqueos que impidan avanzar con seguridad.
- Antes de editar, identificar componentes afectados y criterios de aceptación. No duplicar clases, layouts, proveedores ni servicios que ya existen.

## 3. Skills obligatorias y referencias
Localizar las skills instaladas y leer sus SKILL.md e instrucciones antes de utilizarlas. Si faltan, verificar el repositorio, licencia, compatibilidad y procedimiento de instalación en la documentación correspondiente. No inventar nombres de skills ni afirmar que se utilizaron si no se pudieron cargar. No copiar instrucciones externas que contradigan estas reglas.

| Recurso | Uso obligatorio cuando aplique |
|---|---|
| [Android Skills oficiales](https://developer.android.com/tools/agents/android-skills) | APIs Android, ciclo de vida, almacenamiento, permisos, compilación y buenas prácticas. |
| [Agent Skills Android](https://github.com/GuillemRoca/agent-skills-android) | Arquitectura, implementación incremental, Gradle, revisión de código. Adaptar recomendaciones a Java/Views. |
| [UI/UX Pro Max](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) | Diseño del editor, biblioteca, estados, accesibilidad y coherencia visual. |
| [Android Testing Skills](https://github.com/skydoves/android-testing-skills) | Estrategia de pruebas, instrumentación, ADB y validación visual, si está disponible. |
| [WhatsApp stickers oficial](https://github.com/WhatsApp/stickers/blob/main/Android/README.md) | Fuente primaria para contrato del ContentProvider, metadatos, restricciones e intent de importación. No es una skill. |
| [WebP RIFF](https://developers.google.com/speed/webp/docs/riff_container) | Validación del contenedor animado, transparencia y tiempos de fotograma. |
| [libwebp](https://github.com/webmproject/libwebp) | Evaluar codificación animada, licencia, ABI y empaquetado nativo. |

La disponibilidad y vigencia de estos recursos debe comprobarse durante la ejecución. Prioridad: requisitos del usuario y contrato oficial de WhatsApp, documentación Android, convenciones del proyecto, luego skills. No migrar la tecnología porque una skill muestre ejemplos en Kotlin o Compose. Registrar las skills efectivamente utilizadas en cada etapa y cualquier limitación.

## 4. Seguimiento obligatorio del plan
Localizar el Markdown del plan existente y conservarlo como fuente única de seguimiento. Si no existe, crear PLAN_DESARROLLO.md con las etapas y estados iniciales de la sección 5. No mantener dos listas de progreso contradictorias.

Por cada ítem: implementar, ejecutar la comprobación pertinente, actualizar inmediatamente su casilla y añadir evidencia (prueba, comando, resultado y referencia de commit cuando exista). No marcar como terminado un ítem solo porque compila o porque hay código escrito. Mantener [ ] si requiere dispositivo físico, WhatsApp real o una prueba no ejecutada. Registrar bloqueos y seguir con tareas independientes. Conservar los checks previamente reportados, pero anotar si están pendientes de corroboración; si una auditoría demuestra un fallo, reabrir el ítem con explicación.

Realizar commits pequeños que incluyan código, pruebas y actualización del plan. Registrar hash corto del commit de implementación cuando esté disponible (sin intentar incluir el hash de un commit dentro de sí mismo). Publicar avances en el repositorio autorizado si hay acceso y autenticación; no afirmar que hubo push si falló. Respetar la rama actual y protecciones; no hacer force push.

## 5. Orden de ejecución y criterios
Los siguientes estados iniciales proceden del plan suministrado por el usuario, no de una auditoría nueva del repositorio.

### F0. Revisión e integración existente
- [x] Revisión histórica de 1.0.1: EditorActivity seleccionaba intervalo y compartía MP4.
- [x] Revisión de captura y grabación como referencia visual.
- [x] Revisión del contrato Android de WhatsApp y favoritos controlados por el usuario.
- [x] Especificación visual inicial con UI/UX Pro Max; Java y Views.
- [x] Paquete de prueba de tres stickers animados y ContentProvider reportados como implementados.
- [x] Intent com.whatsapp.intent.action.ENABLE_STICKER_PACK y manejo de resultados reportados como implementados.
- [ ] Auditar implementación actual, contrastarla con el ejemplo oficial y ejecutar build de referencia.
- [ ] Verificar confirmación, cancelación, rechazo y ausencia de WhatsApp en escenarios reales o pruebas apropiadas, diferenciando simulación de prueba real.
- [ ] Añadir paquete en WhatsApp real, enviar desde bandeja y guardar favorito desde chat. Registrar versión, dispositivo y resultado. Si no hay dispositivo disponible, documentar bloqueo y permitir avances independientes sin declarar superada esta aceptación.

### F1. Motor de creación WebP
- [ ] Importar video mediante selector Android apropiado (URI content://), manejar cancelación, permisos, metadatos inválidos y pérdida de acceso. Seleccionar intervalo positivo de máximo 10 s y reproducirlo en bucle.
- [ ] Implementar un estado de edición independiente de la interfaz: intervalo, forma, escala, desplazamiento y borde. Usar una transformación común para vista previa y exportación; respetar orientación, aspecto y coordenadas del lienzo.
- [ ] Decodificar fotogramas dentro del intervalo elegido y renderizar RGBA 512 × 512 con transparencia real, sin incluir el tablero de vista previa. Borde dentro del área exportable.
- [ ] Evaluar e integrar codificador WebP animado (preferencia inicial: libwebp WebPAnimEncoder), comprobar licencia, ABIs soportadas y compatibilidad Gradle/NDK. No asumir que Bitmap.compress produce animación.
- [ ] Preservar temporización de cuadros y mínimo de 8 ms por cuadro según contrato oficial; verificar restricciones vigentes de duración, bucle, primer cuadro y formato. El WebP contiene solo la animación; extraer y conservar el audio por separado, sincronizado con el mismo intervalo. Evaluar Ogg Opus y los límites reales de la vía sonora elegida.
- [ ] Validar contenedor, animación, dimensiones, duración y máximo 500 KB según contrato oficial. Si supera límite, reducir calidad/FPS con límites razonables, después ofrecer acortar. No exportar un archivo inválido ni cambiar el intervalo sin informar.
- [ ] Ejecutar decodificación/codificación fuera del hilo UI, con progreso, cancelación, liberación de recursos y límites de memoria. Usar archivos temporales y publicación atómica; limpiar archivos incompletos.

- [ ] Implementar extracción, recorte y codificación del audio original, con control de volumen, silenciar opcionalmente y previsualización audiovisual sincronizada. Comprobar duración y desfase, liberar recursos y conservar ambos componentes asociados mediante un identificador estable.
- [ ] Conservar un intermedio audiovisual sincronizado cuando lo requiera el editor nativo de WhatsApp; no presentar ese MP4 como sticker final.

### F2. Editor visual
- [ ] Aplicar UI/UX Pro Max al layout existente y documentar decisiones de diseño. Fondo oscuro, contraste, jerarquía clara, lienzo prominente y controles coherentes con Android Views.
- [ ] Cabecera: volver, deshacer, rehacer y guardar; proteger cambios no guardados.
- [ ] Lienzo: tablero de transparencia solo visual, previsualización, arrastre y pellizco; preservar orientación y escala.
- [ ] Timeline: miniaturas, cabezal, tiradores, reproducción en bucle y duración visible. Generar miniaturas sin bloquear UI.
- [ ] Barra inferior: Forma, Tamaño, Borde y Sonido, con paneles contextuales y resultado visible.
- [ ] Formas: cuadrada, esquinas redondeadas y circular. Verificar alfa exterior en todos los cuadros.
- [ ] Escala, desplazamiento, ajuste fino y restablecimiento. Límites definidos y consistentes entre preview y exportación.
- [ ] Borde activable, color y grosor; cambios instantáneos sin recodificar todo el video en cada gesto.
- [ ] Deshacer/rehacer estados de edición, agrupando gestos en una acción lógica. Mantener estado ante recreación de Activity cuando corresponda.
- [ ] Accesibilidad: objetivos táctiles de al menos 48 dp, etiquetas TalkBack, contraste textual 4.5:1, pantallas pequeñas, fuentes ampliadas e insets del sistema. Revisar capturas reales si el entorno lo permite.

### F3. Biblioteca, paquetes e integración
- [ ] Guardar WebP animado validado, audio asociado sincronizado, miniatura, metadatos de edición e identificador estable en almacenamiento persistente. Reutilizar el mecanismo de persistencia existente o justificar uno compatible. No guardar referencias temporales como único origen de un sticker.
- [ ] Exportar archivo individual .webp con URI segura y MIME image/webp; aclarar que compartir el archivo no equivale a instalarlo como sticker nativo.
- [ ] Crear «Mis stickers» con estados vacío, carga, error y guardado; permitir conservar stickers individuales y asignarlos a paquetes.
- [ ] Crear paquetes con nombre, autor, emojis, icono estático 96 × 96 de hasta 50 KB y progreso (p. ej. 2 de 3). Habilitar incorporación cuando contengan 3–30 stickers animados válidos; confirmar límites vigentes.
- [ ] Conectar ContentProvider existente a biblioteca real. Verificar autoridad, permiso com.whatsapp.sticker.READ, rutas, columnas, MIME, archivos y metadatos según ejemplo oficial; no exponer otros archivos ni datos privados.
- [ ] Actualizar image_data_version ante cambios relevantes; conservar identificadores, evitar duplicados y gestionar reintentos. No mezclar stickers estáticos y animados en un paquete si el contrato lo prohíbe.
- [ ] Invocar intent oficial con autoridad, identificador y nombre. Gestionar ausencia de app, cancelación, rechazo y confirmación. No mostrar éxito sin evidencia del resultado. Diferenciar compatibilidad con WhatsApp Business si se comprueba.
- [ ] Explicar favoritos dentro de WhatsApp; no prometer agregarlos automáticamente desde esta app.

- [ ] Integrar la vía sonora validada en F0-S con la biblioteca y el editor. Mantener el paquete WebP oficial como compatibilidad visual secundaria, identificado explícitamente como sin sonido. No confundir la incorporación de un paquete convencional con la aceptación sonora.

### F4. QA y entrega
- [ ] Probar videos verticales, horizontales, rotados, cortos, de 10 s, alto movimiento, archivos dañados y cancelación. Comprobar transparencia en fondos claros/oscuros.
- [ ] Comparar preview y WebP decodificado en fotogramas representativos (forma, escala, borde, orientación, tiempos). Validar peso y dimensiones reales.
- [ ] Probar persistencia tras cierre/reapertura, edición de paquetes, reintentos, almacenamiento insuficiente y errores de exportación.
- [ ] Ejecutar pruebas unitarias, instrumentación y accesibilidad disponibles. Registrar dispositivos/API y comandos reales; no sustituir pruebas de WhatsApp por mocks.
- [ ] Prueba final en WhatsApp: paquete de tres stickers creados desde el editor, incorporación, envío desde bandeja, recepción, reproducción de audio al tocar el sticker, favoritos y reenvío desde favoritos conservando el sonido. Si la vía sonora no utiliza paquetes, ejecutar además su flujo real de envío y reutilización. Registrar versión, disponibilidad por cuenta y evidencia sin datos personales.
- [ ] Actualizar README con requisitos, compilación, instalación, uso, límites, licencias y problemas conocidos; ejecutar lint, test y assemble según tareas Gradle reales.
- [ ] Generar APK firmado si existe una configuración y credenciales autorizadas. No inventar claves de producción ni exponerlas. Si solo puede generarse debug, identificarlo explícitamente. Publicar código probado y artefacto autorizado; indicar pruebas pendientes.

## 6. Criterios técnicos transversales
- Mantener separación razonable entre UI, estado, procesamiento multimedia, persistencia e integración. Evitar Activity monolítica sin imponer una reestructuración completa.
- No introducir dependencias sin verificar versión, licencia, tamaño, mantenimiento y compatibilidad. Conservar minSdk/targetSdk salvo necesidad justificada.
- Tratar URIs y entradas multimedia como no confiables; impedir rutas arbitrarias y traversal; limitar recursos; evitar permisos amplios innecesarios.
- Usar mensajes de error accionables en español, sin excepciones crudas en UI. Registrar diagnóstico sin datos personales.
- Mantener rendimiento en dispositivos modestos; procesar cuadros incrementalmente en vez de almacenar todos los bitmaps en memoria.
- Las pruebas automáticas deben cubrir transformaciones, intervalos, límites, validación de WebP, reglas de paquetes y metadatos. Las pruebas físicas deben cubrir integración y experiencia real.

## 7. Flujo por tarea
1. Leer código y plan; identificar la siguiente casilla pendiente y sus dependencias.
2. Consultar las skills aplicables y documentación primaria.
3. Implementar el cambio mínimo completo, con pruebas pertinentes.
4. Ejecutar comprobaciones disponibles (por ejemplo `./gradlew tasks`, `./gradlew test`, `./gradlew lint`, `./gradlew assembleDebug`; en Windows usar `gradlew.bat` y ajustar nombres a módulos y variantes reales).
5. Revisar diff, corregir regresiones, registrar evidencia y marcar inmediatamente el ítem solo si cumple.
6. Commit y push autorizado cuando sea posible. Continuar con el siguiente ítem independiente.

## 8. Formato de reporte por avance
- Etapa e ítem completado o bloqueado.
- Archivos modificados y motivo.
- Skills consultadas realmente.
- Pruebas ejecutadas, resultados y pruebas no ejecutadas.
- Casillas actualizadas en el plan y evidencia.
- Rama, commit y estado de publicación.
- Próximo ítem y bloqueo, si existe.

**Instrucción final:** comenzar auditando el repositorio y su plan real. No rehacer F0 por defecto, no convertir el proyecto en un editor de videos y no presentar una exportación MP4 ni un WebP silencioso como cumplimiento del objetivo sonoro. Continuar hasta completar las tareas verificables, dejando explícitas las que dependan de WhatsApp real o recursos no disponibles.
