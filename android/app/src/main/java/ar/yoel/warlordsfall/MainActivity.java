package ar.yoel.warlordsfall;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

// La app abre la página del juego. La página se guarda sola en el celular (service worker),
// así que sin internet se juega la última versión bajada, y con internet se actualiza sola.
// El progreso queda guardado en el celular (localStorage de la página) y no se pierde al actualizar.
public class MainActivity extends Activity {
    static final String URL = "https://yfaur.github.io/warlords-fall1.0/";
    WebView web;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) w.getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setTextZoom(100);   // app-6: la letra del sistema agrandada no desarma el juego
        web.setBackgroundColor(0xFF000000);
        web.setDownloadListener((u, ua, cd, mime, len) -> openOutside(u));
        web.addJavascriptInterface(new AppBridge(), "WFApp");   // botón Salir del juego
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {   // los links que no son del juego (por ejemplo el APK) se abren en el navegador
                String u = r.getUrl().toString();
                if (u.startsWith(URL)) return false;
                openOutside(u); return true;
            }
            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) v.loadDataWithBaseURL(null,
                    "<html><body style='background:#0b0906;color:#fde68a;font-family:sans-serif;text-align:center;padding-top:40vh'>"
                    + "<h2>Warlord's Fall</h2><p>La primera vez necesitás internet para bajar el juego.</p>"
                    + "<p><button style='font-size:18px;padding:10px 20px' onclick=\"location.href='" + URL + "'\">Reintentar</button></p></body></html>",
                    "text/html", "utf-8", null);
            }
        });
        if (b != null) web.restoreState(b); else web.loadUrl(URL);
        setContentView(web);
        hideBars();
    }

    // El juego llama WFApp.exit() desde el botón Salir del menú principal
    class AppBridge {
        @JavascriptInterface public void exit() { runOnUiThread(() -> closeAll()); }
        // Versión de la "cáscara": el juego la compara para avisar si hay que bajar la app nueva. Subirla solo cuando cambie esta parte.
        @JavascriptInterface public int shell() { return 3; }
        @JavascriptInterface public void openUrl(String u) { runOnUiThread(() -> openOutside(u)); }
    }

    // Salir de verdad: apaga la página (y su sonido), cierra la app y termina el proceso
    void closeAll() {
        try { web.loadUrl("about:blank"); web.onPause(); web.removeAllViews(); web.destroy(); } catch (Exception e) {}
        finishAndRemoveTask();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 300);
    }

    void openOutside(String u) { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) {} }

    void hideBars() {
        web.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) hideBars(); }
    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); }
    @Override protected void onPause() { super.onPause(); web.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    // Atrás (app-6): primero le pregunta al juego (pausa, cierra una ventana o pregunta si querés salir). Si el juego no lo usa, la app pasa a segundo plano.
    @Override public void onBackPressed() {
        try { web.evaluateJavascript("(window.onAppBack && window.onAppBack()) ? 1 : 0", v -> { if (!"1".equals(v)) moveTaskToBack(true); }); }
        catch (Exception e) { moveTaskToBack(true); }
    }
}
