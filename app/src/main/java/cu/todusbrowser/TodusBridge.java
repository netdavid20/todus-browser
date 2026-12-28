package cu.todusbrowser;

import android.content.Context;
import android.util.Log;
import android.webkit.WebResourceResponse;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.*;
import java.util.concurrent.*;

public class TodusBridge {
    private static final String TAG = "TodusBridge";

    public static class Stream {
        public final PipedOutputStream out;
        public final PipedInputStream in;
        public volatile boolean closed = false;
        public volatile String mime = "text/html";
        public volatile String enc = "utf-8";
        public volatile int status = 200;
        public volatile Map<String, String> headers = new HashMap<>();

        public Stream() throws IOException {
            this.in = new PipedInputStream(256 * 1024);
            this.out = new PipedOutputStream(this.in);
        }

        public synchronized void write(byte[] data) {
            if (closed) return;
            try {
                out.write(data);
                out.flush();
            } catch (IOException e) {
                closed = true;
            }
        }

        public synchronized void close() {
            if (closed) return;
            closed = true;
            try { out.close(); } catch (IOException ignored) {}
        }
    }

    private static final Map<String, Stream> streams = new ConcurrentHashMap<>();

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

        try {
            Stream s = new Stream();
            streams.put(reqId, s);

            JSONObject hdrJson = new JSONObject();
            for (Map.Entry<String, String> e : headers.entrySet()) {
                hdrJson.put(e.getKey(), e.getValue());
            }

            Python.getInstance().getModule("todus_client")
                .callAttr("send_proxy", reqId, url, method, hdrJson.toString());

            // Bloquear hasta que llegue el primer chunk (definirá headers)
            // esperamos a que status != 200 inicial o headers lleguen
            long start = System.currentTimeMillis();
            while (s.headers.isEmpty() && !s.closed && System.currentTimeMillis() - start < 60000) {
                Thread.sleep(50);
            }
            if (s.headers.isEmpty() && s.closed) {
                streams.remove(reqId);
                return err(502, "Bad Gateway", "servidor no respondió");
            }

            return new WebResourceResponse(
                s.mime, s.enc, s.status, reason(s.status),
                s.headers, s.in);

        } catch (Exception e) {
            Log.e(TAG, "fetch error", e);
            return err(500, "Internal", e.toString());
        }
    }

    private static WebResourceResponse err(int status, String msg, String detail) {
        String html = "<html><body style='font-family:sans-serif;background:#111;color:#eee;padding:20px'>"
                    + "<h2>" + status + " " + msg + "</h2>"
                    + "<p>" + detail + "</p></body></html>";
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "text/html; charset=utf-8");
        return new WebResourceResponse("text/html", "utf-8", status, msg, h,
            new ByteArrayInputStream(html.getBytes()));
    }

    // Llamados desde Python
    public static void onStreamStart(String reqId, int status, String headersJson) {
        Stream s = streams.get(reqId);
        if (s == null) return;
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
                    String p = parts[i].trim();
                    if (p.toLowerCase().startsWith("charset=")) {
                        enc = p.substring(8).trim().replace("\"", "");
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
                    kl.equals("transfer-encoding")) continue;
                respHeaders.put(k, headers.getString(k));
            }
            s.status = status;
            s.mime = mime;
            s.enc = enc;
            s.headers = respHeaders;
        } catch (Exception e) {
            Log.e(TAG, "stream start error", e);
        }
    }

    public static void onStreamChunk(String reqId, byte[] data) {
        Stream s = streams.get(reqId);
        if (s == null) return;
        s.write(data);
    }

    public static void onStreamEnd(String reqId) {
        Stream s = streams.get(reqId);
        if (s == null) return;
        s.close();
        streams.remove(reqId);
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
