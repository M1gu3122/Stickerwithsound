package com.stickersonoro.editor.persistence;

import java.util.Objects;
import java.util.UUID;

/**
 * Identificador estable de un borrador de sticker.
 *
 * <p>Modelo puro de Java, sin dependencias de Android. El valor se usa como nombre de directorio
 * dentro del almacenamiento persistente, por lo que se limita a letras ASCII, dígitos, guion y
 * guion bajo. Esa lista blanca impide rutas absolutas, separadores y secuencias de navegación
 * como {@code ..} antes de que el valor llegue al sistema de archivos.</p>
 *
 * <p>Un identificador generado con {@link #generate()} es un UUID estable: se puede guardar en
 * metadatos, recuperar tras cerrar la aplicación y volver a construir con {@link #of(String)}
 * sin que cambie.</p>
 */
public final class StickerDraftId {

    /** Longitud máxima admitida para un identificador. */
    public static final int MAX_LENGTH = 64;

    private final String value;

    private StickerDraftId(String value) {
        this.value = value;
    }

    /**
     * Crea un identificador nuevo y estable basado en UUID.
     *
     * @return identificador listo para usarse como nombre de directorio
     */
    public static StickerDraftId generate() {
        return new StickerDraftId(UUID.randomUUID().toString());
    }

    /**
     * Valida y envuelve un identificador existente.
     *
     * @param value valor ya almacenado o recibido de otra capa
     * @return identificador validado
     * @throws IllegalArgumentException si el valor es nulo, vacío, demasiado largo o contiene
     *                                  caracteres fuera de la lista blanca
     */
    public static StickerDraftId of(String value) {
        if (value == null) {
            throw new IllegalArgumentException("El identificador del borrador no puede ser null.");
        }
        if (value.isEmpty()) {
            throw new IllegalArgumentException("El identificador del borrador no puede estar vacío.");
        }
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "El identificador del borrador no puede superar " + MAX_LENGTH
                            + " caracteres; valor recibido: " + value);
        }
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            boolean allowed = (character >= 'a' && character <= 'z')
                    || (character >= 'A' && character <= 'Z')
                    || (character >= '0' && character <= '9')
                    || character == '-'
                    || character == '_';
            if (!allowed) {
                throw new IllegalArgumentException(
                        "El identificador del borrador solo admite letras, dígitos, '-' y '_': "
                                + value);
            }
        }
        return new StickerDraftId(value);
    }

    /** Valor textual validado; nunca contiene separadores de ruta. */
    public String value() {
        return value;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof StickerDraftId)) {
            return false;
        }
        StickerDraftId that = (StickerDraftId) other;
        return value.equals(that.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
