package com.vergil.wayofthedragon;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** Cổng CHỈ ĐỌC cho app Mộc: call("tasks"). Không hỗ trợ query/insert/update/delete. */
public class MocProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        if (!MocAccess.PACKAGE.equals(getCallingPackage())) { out.putString("status", "denied"); return out; }
        if (!MocAccess.allowed(getContext())) { out.putString("status", "need_approval"); return out; }
        if (!"tasks".equals(method)) { out.putString("status", "unknown"); return out; }
        try {
            out.putString("json", BgSync.forMoc(getContext().getApplicationContext()).toString());
            out.putString("status", "ok");
        } catch (Exception e) { out.putString("status", "error"); }
        return out;
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String s, String[] a) { return 0; }
}
