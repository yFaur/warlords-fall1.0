package ar.yoel.warlordsfall;

import android.app.Activity;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.AtomicFile;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.window.OnBackInvokedDispatcher;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

// Versión para Play Store. El juego viene adentro de la app y se actualiza solo por Play Store.
// Usa la misma dirección que el APK anterior (sin conectarse) para conservar el progreso guardado.
public class MainActivity extends Activity {
    static final String URL = "https://yfaur.github.io/warlords-fall1.0/";
    WebView web;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) w.getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest r) { return serve(r); }
        });
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setBackgroundColor(0xFF000000);
        web.addJavascriptInterface(new AppBridge(), "WFApp");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return serve(r); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith(URL)) return false;
                openOutside(u); return true;
            }
        });
        if (b != null) web.restoreState(b);
        if (web.getUrl() == null) web.loadUrl(URL);
        setContentView(web);
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        hideBars();
    }

    // Entrega los archivos guardados en la app. Lo que no exista da 404: nada sale a internet.
    WebResourceResponse serve(WebResourceRequest r) {
        String u = r.getUrl().toString();
        if (!u.startsWith("http")) return null;   // blob: y data: los resuelve la página
        String p = r.getUrl().getPath(), base = Uri.parse(URL).getPath();
        String f = u.startsWith(URL) && p != null ? p.substring(base.length()) : "?";
        if (f.isEmpty()) f = "index.html";
        String mime = f.endsWith(".html") ? "text/html" : f.endsWith(".js") ? "application/javascript" : f.endsWith(".png") ? "image/png" : "application/manifest+json";
        try {
            return new WebResourceResponse(mime, f.endsWith(".png") ? null : "utf-8", 200, "OK",
                Collections.singletonMap("Cache-Control", "no-store"), getAssets().open(f.equals("sw.js") ? f : "juego/" + f));
        } catch (IOException e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
        }
    }

    // El juego llama WFApp.exit() desde el botón Salir del menú principal
    class AppBridge {
        @JavascriptInterface public void exit() { runOnUiThread(() -> closeAll()); }
        @JavascriptInterface public int shell() { return 1000; }   // siempre al día: nunca ofrece bajar un APK
        @JavascriptInterface public void openUrl(String u) { runOnUiThread(() -> openOutside(u)); }
        // app-8: partida guardada en un archivo que elige la persona (en el teléfono, Drive, OneDrive...). Responde con window.onAppFile(operación, salió, texto)
        @JavascriptInterface public void fileNew(String name) { runOnUiThread(() -> pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").putExtra(Intent.EXTRA_TITLE, name), PICK_NEW)); }
        @JavascriptInterface public void fileOpen() { runOnUiThread(() -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), PICK_OPEN)); }
        @JavascriptInterface public void filePut(String text) { disk.execute(() -> { boolean ok = false; try { ok = write(live(), text); } catch (Exception e) {} answer("filePut", ok, ""); }); }
        @JavascriptInterface public void fileGet() { disk.execute(() -> { String t = null; try { t = read(live()); } catch (Exception e) {} answer("fileGet", t != null, t); }); }
        @JavascriptInterface public String filePlace() { return place().isEmpty() ? "" : detail(); }
        @JavascriptInterface public void fileForget() { forget(); }
        // app-9: copia del progreso en la carpeta privada de la app. Se escribe en el momento: el navegador tarda un rato y un cierre de golpe podía perder lo último
        @JavascriptInterface public void keep(String k, String t) { copies.execute(() -> { AtomicFile f = copy(k); FileOutputStream o = null; try { o = f.startWrite(); o.write(t.getBytes(StandardCharsets.UTF_8)); f.finishWrite(o); } catch (Exception e) { if (o != null) f.failWrite(o); } }); }
        @JavascriptInterface public String kept(String k) { try { return copies.submit(() -> new String(copy(k).readFully(), StandardCharsets.UTF_8)).get(3, TimeUnit.SECONDS); } catch (Exception e) { return ""; } }
        // app-9: crea sola la carpeta Documentos/<dir> y guarda ahí, sin selector ni permisos (Android 10 o más nuevo)
        @JavascriptInterface public boolean canAuto() { return Build.VERSION.SDK_INT >= 29; }
        @JavascriptInterface public void fileAuto(String dir, String name) { disk.execute(() -> { boolean ok = false; try { ok = canAuto() && own(dir, name) != null; } catch (Exception e) {} answer("fileAuto", ok, ""); }); }
    }

    static final int PICK_NEW = 41, PICK_OPEN = 42, MAX_FILE = 5000000;
    final ExecutorService disk = Executors.newSingleThreadExecutor();

    final ExecutorService copies = Executors.newSingleThreadExecutor();

    AtomicFile copy(String k) { return new AtomicFile(new File(getFilesDir(), "run".equals(k) ? "copia-run.json" : "copia-save.json")); }

    String place() { return getPreferences(0).getString("place", ""); }

    // Busca el archivo que ya creó la app en Documentos/<dir>; si no está, lo crea. Nunca toca un archivo ajeno.
    Uri own(String dir, String name) throws Exception {
        if (Build.VERSION.SDK_INT < 29) return null;
        Uri all = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), u = null;
        String path = Environment.DIRECTORY_DOCUMENTS + "/" + dir + "/";
        try (Cursor c = getContentResolver().query(all, new String[]{"_id"}, "relative_path=? AND owner_package_name=?", new String[]{path, getPackageName()}, "date_modified DESC")) {
            if (c != null && c.moveToFirst()) u = ContentUris.withAppendedId(all, c.getLong(0));
        }
        if (u == null) {
            ContentValues v = new ContentValues();
            v.put("_display_name", name); v.put("mime_type", "text/plain"); v.put("relative_path", path);
            u = getContentResolver().insert(all, v);
            // crea el archivo vacío en el disco: hasta que no se escribe, leerlo da error
            if (u != null) try (OutputStream o = getContentResolver().openOutputStream(u, "w")) { o.flush(); } catch (Exception e) { getContentResolver().delete(u, null, null); throw e; }
        }
        if (u == null) return null;
        String old = place(), info = new JSONObject().put("name", name(u)).put("auth", "media").put("dir", dir).put("file", name).toString();
        getPreferences(0).edit().putString("place", u.toString()).putString("info", info).commit();
        if (!old.isEmpty() && !old.equals(u.toString())) try { getContentResolver().releasePersistableUriPermission(Uri.parse(old), RW); } catch (Exception e) {}
        return u;
    }

    // Dónde está la partida ahora. Si la persona borró la carpeta automática, la vuelve a crear.
    Uri live() throws Exception {
        Uri u = Uri.parse(place());
        if (!"media".equals(u.getAuthority())) return u;
        try (Cursor c = getContentResolver().query(u, new String[]{"_id"}, null, null, null)) { if (c != null && c.moveToFirst()) return u; }
        JSONObject i = new JSONObject(getPreferences(0).getString("info", "{}"));
        return own(i.getString("dir"), i.getString("file"));
    }

    void forget() {
        try { getContentResolver().releasePersistableUriPermission(Uri.parse(place()), RW); } catch (Exception e) {}
        getPreferences(0).edit().clear().commit();
    }

    static final int RW = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    void pick(Intent i, int code) {
        try { startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE).addFlags(RW | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), code); }
        catch (Exception e) { answer(code == PICK_NEW ? "fileNew" : "fileOpen", false, ""); }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != PICK_NEW && code != PICK_OPEN) return;
        final Uri u = result == RESULT_OK && data != null ? data.getData() : null;
        if (u == null) { answer(code == PICK_NEW ? "fileNew" : "fileOpen", false, ""); return; }
        disk.execute(() -> {
            if (code == PICK_OPEN) { String t = null; try { t = read(u); } catch (Exception e) {} answer("fileOpen", true, t == null ? "" : t); return; }
            boolean ok = false;
            try {
                getContentResolver().takePersistableUriPermission(u, RW);   // el permiso sigue después de cerrar la app
                String old = place(), info = new JSONObject().put("name", name(u)).put("auth", u.getAuthority()).toString();
                getPreferences(0).edit().putString("place", u.toString()).putString("info", info).commit(); ok = true;
                if (!old.isEmpty() && !old.equals(u.toString())) getContentResolver().releasePersistableUriPermission(Uri.parse(old), RW);
            } catch (Exception e) {}
            answer("fileNew", ok, "");
        });
    }

    // Datos del sitio elegido para mostrarle a la persona dónde se guarda: app (Mega, Drive...) y, si es del teléfono, la carpeta
    String detail() {
        String info = getPreferences(0).getString("info", "");
        try {
            Uri u = Uri.parse(place()); JSONObject o = new JSONObject(info); String a = u.getAuthority();
            if (!"media".equals(a)) {
                ProviderInfo p = getPackageManager().resolveContentProvider(a, 0);
                if (p != null) o.put("app", p.applicationInfo.loadLabel(getPackageManager()).toString());
                o.put("doc", DocumentsContract.getDocumentId(u));
            }
            return o.toString();
        } catch (Exception e) { return info; }
    }

    String name(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst()) return c.getString(0); } catch (Exception e) {}
        return "";
    }

    String read(Uri u) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            if (in == null) return null;
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
            while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > MAX_FILE) return ""; }
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    boolean write(Uri u, String text) throws Exception {
        OutputStream o; try { o = getContentResolver().openOutputStream(u, "wt"); } catch (Exception e) { o = getContentResolver().openOutputStream(u, "w"); }   // no todas las nubes aceptan "wt"
        if (o == null) return false;
        try (OutputStream x = o) { x.write(text.getBytes(StandardCharsets.UTF_8)); x.flush(); }
        return true;
    }

    void answer(String op, boolean ok, String text) {
        final String js = "window.onAppFile && onAppFile('" + op + "'," + ok + "," + JSONObject.quote(text == null ? "" : text) + ")";
        runOnUiThread(() -> { try { web.evaluateJavascript(js, null); } catch (Exception e) {} });
    }

    void closeAll() {
        try { web.loadUrl("about:blank"); web.onPause(); web.removeAllViews(); web.destroy(); } catch (Exception e) {}
        finishAndRemoveTask();
        new Thread(() -> {   // si se estaba escribiendo la partida, espera a que termine
            try { disk.shutdown(); Thread.sleep(300); disk.awaitTermination(5, TimeUnit.SECONDS); copies.shutdown(); copies.awaitTermination(3, TimeUnit.SECONDS); } catch (Exception e) {}
            android.os.Process.killProcess(android.os.Process.myPid());
        }).start();
    }

    void openOutside(String u) { if (u.startsWith("https://")) try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) {} }

    void hideBars() {
        web.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    // Atrás: primero le pregunta al juego (pausa, cerrar una ventana, salir). Si no lo usa, la app pasa a segundo plano.
    void back() {
        try { web.evaluateJavascript("(window.onAppBack && window.onAppBack()) ? 1 : 0", v -> { if (!"1".equals(v)) moveTaskToBack(true); }); }
        catch (Exception e) { moveTaskToBack(true); }
    }

    @Override public void onBackPressed() { back(); }   // Android 12 y anteriores
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) hideBars(); }
    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); }
    @Override protected void onPause() { super.onPause(); web.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
}
