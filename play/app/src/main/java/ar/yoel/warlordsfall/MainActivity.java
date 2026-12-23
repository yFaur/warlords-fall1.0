package ar.yoel.warlordsfall;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import java.io.IOException;
import java.util.Collections;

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
    }

    void closeAll() {
        try { web.loadUrl("about:blank"); web.onPause(); web.removeAllViews(); web.destroy(); } catch (Exception e) {}
        finishAndRemoveTask();
        new Handler(Looper.getMainLooper()).postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 300);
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
