package cu.todusbrowser;

import android.util.Log;
import android.webkit.*;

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
