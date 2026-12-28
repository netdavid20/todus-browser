package cu.todusbrowser;

import android.content.Context;
import android.util.Log;
import android.webkit.WebResourceResponse;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.util.*;
import java.util.concurrent.*;

public class TodusBridge {
    private static final String TAG = "TodusBridge";

    private static class Pending {
        final CountDownLatch latch = new CountDownLatch(1);
        volatile WebResourceResponse response;
        volatile String error;
    }

    private static final Map<String, Pending> pending = new ConcurrentHashMap<>();

    public static void init(Context ctx, String phone) {
        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(ctx));
        }
        new Thread(() -> {
            try {
                Python.getInstance().getModule("todus_client")
                    .callAttr("connect", phone);
            } catch (Exception e) {
                Log.e(TAG, "connect error", e);
                MainActivity.appendLog("❌ Error conectando: " + e.getMessage());
            }
        }, "todus-connect").start();
    }

    public static boolean isConnected() {
        try {
            return Python.getInstance().getModule("todus_client")
                .callAttr("is_connected").toBoolean();
        } catch (Exception e) {
            return false;
        }
    }

    public static WebResourceResponse fetch(String url, String method,
                                            Map<String, String> headers) {
        if (!isConnected()) {
            return err(503, "Service Unavailable", "ToDus no conectado aún");
        }

        String reqId = Long.toHexString(System.currentTimeMillis())
                     + Integer.toHexString(new Random().nextInt(0xFFFF));
        Pending p = new Pending();
        pending.put(reqId, p);

        try {
            JSONObject hdrJson = new JSONObject();
            for (Map.Entry<String, String> e : headers.entrySet()) {
                hdrJson.put(e.getKey(), e.getValue());
            }

            Python.getInstance().getModule("todus_client")
                .callAttr("send_proxy", reqId, url, method, hdrJson.toString());

            boolean ok = p.latch.await(120, TimeUnit.SECONDS);
            if (!ok) {
                Log.w(TAG, "timeout: " + url);
                return err(504, "Gateway Timeout", "ToDus tardó demasiado");
            }
            if (p.error != null) {
                return err(502, "Bad Gateway", p.error);
            }
            return p.response != null ? p.response
                                      : err(500, "Internal", "sin respuesta");
        } catch (Exception e) {
            Log.e(TAG, "fetch error", e);
            return err(500, "Internal", e.toString());
        } finally {
            pending.remove(reqId);
        }
    }

    private static WebResourceResponse err(int status, String msg, String detail) {
        String html = "<html><body style='font-family:sans-serif'>"
                    + "<h2>" + status + " " + msg + "</h2>"
                    + "<p>" + detail + "</p></body></html>";
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "text/html; charset=utf-8");
        return new WebResourceResponse("text/html", "utf-8", status, msg, h,
            new ByteArrayInputStream(html.getBytes()));
    }

    public static void onResponse(String reqId, int status,
                                  String headersJson, byte[] body) {
        Pending p = pending.get(reqId);
        if (p == null) return;

        try {
            JSONObject headers = new JSONObject(headersJson);
            String mime = "application/octet-stream";
            String enc = "utf-8";

            String ct = headers.optString("Content-Type",
                            headers.optString("content-type", ""));
            if (!ct.isEmpty()) {
                String[] parts = ct.split(";");
                mime = parts[0].trim();
                for (int i = 1; i < parts.length; i++) {
                    String s = parts[i].trim();
                    if (s.toLowerCase().startsWith("charset=")) {
                        enc = s.substring(8).trim().replace("\"", "");
                    }
                }
            }

            Map<String, String> respHeaders = new HashMap<>();
            Iterator<String> keys = headers.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                String kl = k.toLowerCase();
                if (kl.equals("content-encoding") ||
                    kl.equals("content-length") ||
                    kl.equals("transfer-encoding")) {
                    continue;
                }
                respHeaders.put(k, headers.getString(k));
            }

            if (body == null) body = new byte[0];

            p.response = new WebResourceResponse(
                mime, enc, status, reason(status), respHeaders,
                new ByteArrayInputStream(body));
        } catch (Exception e) {
            Log.e(TAG, "onResponse error", e);
            p.error = e.toString();
        } finally {
            p.latch.countDown();
        }
    }

    public static void onError(String reqId, String error) {
        Pending p = pending.get(reqId);
        if (p == null) return;
        p.error = error;
        p.latch.countDown();
    }

    private static String reason(int code) {
        switch (code) {
            case 200: return "OK";
            case 201: return "Created";
            case 204: return "No Content";
            case 301: return "Moved Permanently";
            case 302: return "Found";
            case 304: return "Not Modified";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 500: return "Internal Server Error";
            case 502: return "Bad Gateway";
            case 503: return "Service Unavailable";
            case 504: return "Gateway Timeout";
            default:  return "OK";
        }
    }
}
