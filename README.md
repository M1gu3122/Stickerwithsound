# Sticker Sonoro

Editor Android para importar un video, seleccionar el inicio y la duración de un fragmento y compartirlo con el audio original. El procesamiento se realiza en el dispositivo.

## Uso

1. Pulsa **Importar video** y escoge un archivo.
2. Ajusta **Inicio** y **Duración**. El fragmento admite hasta 15 segundos.
3. Pulsa **Reproducir** para previsualizar y **Crear clip con sonido** para exportar.
4. Usa **Compartir** para enviar el clip, por ejemplo a WhatsApp, o **Guardar MP4** para conservar una copia.

El resultado es un MP4 de 512 × 512 píxeles con video H.264 y audio AAC cuando el original contiene una pista de sonido. Se conserva el encuadre completo y se añaden bandas negras cuando la proporción lo requiere. WhatsApp recibe el archivo como video. Su bandeja de stickers usa WebP, un formato sin pista de audio.

El APK de prueba requiere Android 9 o posterior. La importación permite seleccionar videos mediante el selector del sistema, incluidos los que ofrecen proveedores compatibles. Los formatos de entrada dependen de los códecs del dispositivo.

## Compilación

Abre el proyecto en Android Studio. Requiere JDK 17 o posterior y el SDK de Android 35. Para el APK de depuración:

```sh
./gradlew assembleDebug
```

En Windows usa `gradlew.bat assembleDebug`. El resultado queda en `app/build/outputs/apk/debug/app-debug.apk`.
