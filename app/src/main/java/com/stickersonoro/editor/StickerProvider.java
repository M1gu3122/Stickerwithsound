package com.stickersonoro.editor;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import java.io.FileNotFoundException;
import java.io.IOException;

public final class StickerProvider extends ContentProvider {
    static final String PACK = "reacciones";
    static final String TITLE = "Reacciones";
    private final UriMatcher routes = new UriMatcher(UriMatcher.NO_MATCH);
    private final String[][] stickers = {
        {"alegria.webp", "😄", "Cara alegre"},
        {"sorpresa.webp", "😮", "Cara sorprendida"},
        {"guino.webp", "😉", "Cara guiñando el ojo"}
    };
    private String authority;

    @Override public boolean onCreate() {
        authority = getContext().getPackageName() + ".stickers";
        routes.addURI(authority, "metadata", 1);
        routes.addURI(authority, "metadata/" + PACK, 2);
        routes.addURI(authority, "stickers/" + PACK, 3);
        routes.addURI(authority, "stickers_asset/" + PACK + "/bandeja.png", 4);
        for (String[] sticker : stickers)
            routes.addURI(authority, "stickers_asset/" + PACK + "/" + sticker[0], 5);
        return true;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        MatrixCursor cursor;
        switch (routes.match(uri)) {
            case 1:
            case 2:
                cursor = new MatrixCursor(new String[]{"sticker_pack_identifier","sticker_pack_name",
                    "sticker_pack_publisher","sticker_pack_icon","android_play_store_link","ios_app_download_link",
                    "sticker_pack_publisher_email","sticker_pack_publisher_website","sticker_pack_privacy_policy_website",
                    "sticker_pack_license_agreement_website","image_data_version","whatsapp_will_not_cache_stickers",
                    "animated_sticker_pack"});
                cursor.addRow(new Object[]{PACK,TITLE,"Sticker Sonoro","bandeja.png","","","","","","","1",0,1});
                break;
            case 3:
                cursor = new MatrixCursor(new String[]{"sticker_file_name","sticker_emoji","sticker_accessibility_text"});
                for (String[] row : stickers) cursor.addRow(row);
                break;
            default: throw new IllegalArgumentException("Ruta desconocida");
        }
        cursor.setNotificationUri(getContext().getContentResolver(), uri);
        return cursor;
    }

    @Override public AssetFileDescriptor openAssetFile(Uri uri, String mode) throws FileNotFoundException {
        int route = routes.match(uri);
        if (!"r".equals(mode) || (route != 4 && route != 5)) throw new FileNotFoundException();
        try {
            return getContext().getAssets().openFd(PACK + "/" + uri.getLastPathSegment());
        } catch (IOException error) {
            throw new FileNotFoundException(error.getMessage());
        }
    }

    @Override public String getType(Uri uri) {
        switch (routes.match(uri)) {
            case 1: return "vnd.android.cursor.dir/vnd." + authority + ".metadata";
            case 2: return "vnd.android.cursor.item/vnd." + authority + ".metadata";
            case 3: return "vnd.android.cursor.dir/vnd." + authority + ".stickers";
            case 4: return "image/png";
            case 5: return "image/webp";
            default: throw new IllegalArgumentException("Ruta desconocida");
        }
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
}
