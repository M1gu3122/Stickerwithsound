# Plan de desarrollo · Stickers nativos para WhatsApp

**Objetivo de aceptación:** Miguel importa un video, elige un fragmento, ajusta forma y borde, guarda el sticker, añade su paquete a WhatsApp y envía el sticker desde la bandeja del chat. Quien lo recibe puede tocarlo, añadirlo a favoritos y reutilizarlo. El archivo de salida es WebP animado, sin pista de audio.

### Revisión completada

- [x] Revisar la versión 1.0.1 en main. EditorActivity selecciona un intervalo y entrega un MP4 mediante el menú de compartir. La selección de video y la reproducción sirven como punto de partida.
- [x] Revisar la captura del editor y la grabación del chat. La captura orienta la distribución del lienzo, la reproducción, la tira de fotogramas y las herramientas inferiores. La grabación permite comparar cómo se presenta un video en el chat.
- [x] Verificar el contrato Android de WhatsApp. La app puede ofrecer «Añadir a WhatsApp» para un paquete. WhatsApp pide confirmación. La selección de favoritos corresponde al usuario dentro de WhatsApp.
- [x] Aplicar UI UX Pro Max a la especificación visual. Usar fondo oscuro, controles de alto contraste y alternativas de un toque para mover o redimensionar. Se mantiene Android nativo con Java y Views.

### 1. Probar primero la integración

- [x] Exponer un paquete de prueba de tres stickers animados válidos mediante un ContentProvider con el permiso de lectura de WhatsApp. Publicar metadatos, listado y archivos siguiendo el ejemplo oficial.
- [x] Invocar com.whatsapp.intent.action.ENABLE_STICKER_PACK con autoridad, identificador y nombre. Gestionar confirmación, cancelación, rechazo y ausencia de WhatsApp.
- [ ] Verificar esos cuatro resultados en Android con WhatsApp instalado y sin instalar.
- [ ] En un teléfono con WhatsApp, añadir el paquete, enviar un sticker desde la bandeja y guardarlo en favoritos desde el chat. Registrar versión y resultado antes de ampliar el editor.

### 2. Convertir el fragmento en un sticker

- [ ] Importar un video o un fragmento ya recortado. Elegir inicio y fin con un máximo de 10 segundos y reproducir la selección en bucle.
- [ ] Decodificar fotogramas respetando la orientación. Aplicar encuadre, escala, máscara y borde sobre un lienzo RGBA de 512 × 512. Compartir estas transformaciones entre vista previa y exportación.
- [ ] Integrar un codificador de WebP animado para Android, por ejemplo libwebp con WebPAnimEncoder. Conservar transparencia y tiempos de cuadro de al menos 8 ms. Evaluar tamaño y licencia de la dependencia antes de empaquetarla.
- [ ] Validar archivo, dimensiones, duración y peso máximo de 500 KB. Ajustar calidad y frecuencia de cuadros si excede el límite. Si aún pesa demasiado, permitir acortar la selección. Publicar solamente archivos completos.

### 3. Construir el panel de edición

| Zona | Comportamiento previsto |
| --- | --- |
| Cabecera | Volver, deshacer, rehacer y guardar el sticker. |
| Lienzo | Vista cuadrada grande con fondo de tablero para identificar la transparencia. Arrastrar para centrar y pellizcar para escalar. |
| Línea de tiempo | Miniaturas, cabezal, tiradores de inicio y fin y reproducción en bucle. Mostrar duración seleccionada. |
| Barra inferior | Forma, Tamaño y Borde. Cada herramienta abre sus ajustes debajo del lienzo y mantiene visible el resultado. |

- [ ] Implementar forma cuadrada, cuadrada con esquinas redondeadas y circular. Las esquinas exteriores de la máscara circular deben quedar transparentes en todos los fotogramas.
- [ ] Permitir ampliar, reducir, desplazar y restablecer el contenido dentro del lienzo fijo. Añadir botones de ajuste fino como alternativa a los gestos.
- [ ] Permitir activar el borde, escoger color y grosor y ver los cambios al instante. Dibujar el borde dentro del área exportable.
- [ ] Incorporar deshacer y rehacer. Probar controles de al menos 48 dp, etiquetas para TalkBack, contraste de texto de 4,5:1 y acceso a Guardar en pantallas pequeñas.

### 4. Guardar y añadir a WhatsApp

- [ ] Guardar cada WebP en almacenamiento persistente de la app, con miniatura, datos de edición e identificador estable. Ofrecer exportación individual como archivo .webp.
- [ ] Crear la colección «Mis stickers». Permitir elegir un paquete o crear uno y conservar un sticker individual mientras se completa el paquete.
- [ ] Mostrar el progreso del paquete, por ejemplo «2 de 3». Habilitar la importación con entre 3 y 30 stickers animados, nombre, autor, emojis e icono estático de 96 × 96 de hasta 50 KB.
- [ ] Conectar el proveedor de la prueba inicial a la colección real. Actualizar image_data_version cuando cambie el contenido y gestionar reintentos sin duplicar stickers.
- [ ] Mostrar «Añadir a WhatsApp» y reflejar el resultado de la confirmación. Explicar cómo guardar un sticker en favoritos desde el chat.

### 5. Verificar y entregar

- [ ] Probar video vertical y horizontal, fragmentos cortos y de 10 segundos, animación con mucho movimiento y esquinas transparentes sobre fondos claros y oscuros.
- [ ] Comparar la vista previa con el WebP decodificado. Cerrar y abrir la app y verificar que los stickers y paquetes siguen disponibles.
- [ ] Repetir la prueba completa en WhatsApp con tres stickers creados por el editor. Confirmar envío como sticker, favoritos y reenvío desde favoritos.
- [ ] Actualizar el README, compilar y firmar el APK y publicar el código probado. Marcar cada casilla al terminarla e incluir el commit o el resultado de la prueba correspondiente.

### Referencias

- [Integración oficial de stickers para Android](https://github.com/WhatsApp/stickers/blob/main/Android/README.md)
- [Especificación del contenedor WebP](https://developers.google.com/speed/webp/docs/riff_container)
- [UI UX Pro Max](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill)
