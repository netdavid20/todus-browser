package cu.todusbrowser;

import android.util.Log;
import android.webkit.*;

import java.io.ByteArrayInputStream;
import java.util.*;

public class TodusWebViewClient extends WebViewClient {
    private static final String TAG = "TodusWebViewClient";

    @Override
    public WebResourceResponse shouldInterceptRequest(WebView view,
                                                      WebResourceRequest request) {
        String url = request.getUrl().toString();

        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return null;
        }

        // === BLOQUEO DE RECURSOS PESADOS (coincide con el servidor) ===
        String urlLower = url.toLowerCase();
        if (urlLower.contains("/xjs/") ||
            urlLower.contains("/og/_/js") ||
            urlLower.contains("/og/_/ss") ||
            urlLower.contains("/gen_204") ||
            urlLower.contains("/log?format") ||
            urlLower.contains("favicon.ico") ||
            urlLower.contains("google-analytics") ||
            urlLower.contains("googletagmanager") ||
            urlLower.contains("doubleclick.net") ||
            urlLower.contains("googlesyndication") ||
            urlLower.contains("play.google.com/log") ||
            urlLower.contains("ogads-pa.clients6") ||
            urlLower.contains("youtube.com/yts") ||
            urlLower.contains("youtubei.googleapis") ||
            urlLower.contains("accounts.google.com/ServiceLogin") ||
            urlLower.contains("consent.google.com") ||
            urlLower.contains("/async/") ||
            urlLower.contains("searchbox_sprites") ||
            urlLower.contains("/images/nav_logo") ||
            urlLower.contains("fonts.gstatic.com")) {

            Log.d(TAG, "🚫 BLOQUEADO: " + url.substring(0, Math.min(60, url.length())));
            MainActivity.appendLog("🚫 Bloqueado: " + url.substring(0, Math.min(50, url.length())));
            return new WebResourceResponse("text/plain", "utf-8",
                new ByteArrayInputStream(new byte[0]));
        }

        String method = request.getMethod();

        Map<String, String> headers = new HashMap<>();
        for (Map.Entry<String, String> e : request.getRequestHeaders().entrySet()) {
            String k = e.getKey();
            String kl = k.toLowerCase();
            if (kl.equals("connection") || kl.equals("host") ||
                kl.equals("accept-encoding") || kl.equals("content-length") ||
                kl.equals("user-agent")) {
                continue;
            }
            headers.put(k, e.getValue());
        }

        String shortUrl = url.length() > 80 ? url.substring(0, 80) : url;
        Log.d(TAG, "→ " + method + " " + shortUrl);
        MainActivity.appendLog("→ " + method + " " + shortUrl);

        return TodusBridge.fetch(url, method, headers);
    }

    @Override
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        return false;
    }

    @Override
    public void onPageFinished(WebView view, String url) {
        super.onPageFinished(view, url);
        Log.d(TAG, "✔ página terminada: " + url);
        MainActivity.appendLog("✔ Página: " + url);
    }

    @Override
    public void onReceivedError(WebView view, WebResourceRequest req,
                                WebResourceError error) {
        Log.e(TAG, "onReceivedError: " + error.getDescription());
        MainActivity.appendLog("❌ Error: " + error.getDescription());
    }
}
