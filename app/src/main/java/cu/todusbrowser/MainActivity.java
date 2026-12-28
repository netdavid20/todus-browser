package cu.todusbrowser;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    private static final String PREFS = "todus";
    private static final String TAG = "MainActivity";

    private static MainActivity instance;
    private static TextView logView;
    private static LinearLayout logPanel;
    private static boolean logVisible = false;

    private WebView webView;
    private EditText urlBar;

    public static void appendLog(String msg) {
        Log.d(TAG, msg);
        if (instance != null && logView != null) {
            instance.runOnUiThread(() -> {
                logView.append(msg + "\n");
                if (logView.getParent() instanceof ScrollView) {
                    ScrollView sv = (ScrollView) logView.getParent();
                    sv.post(() -> sv.fullScroll(ScrollView.FOCUS_DOWN));
                }
            });
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;

        String phone = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString("phone", "");

        if (phone.isEmpty()) {
            askPhone();
        } else {
            launch(phone);
        }
    }

    private void askPhone() {
        final EditText input = new EditText(this);
        input.setHint("ej: 53555xxxxx");

        new AlertDialog.Builder(this)
            .setTitle("Tu cuenta ToDus")
            .setMessage("Con esta cuenta la app se conectará a ToDus.")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("Conectar", (d, w) -> {
                String phone = input.getText().toString().trim();
                if (phone.isEmpty()) {
                    Toast.makeText(this, "Número requerido", Toast.LENGTH_SHORT).show();
                    askPhone();
                    return;
                }
                getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit().putString("phone", phone).apply();
                launch(phone);
            })
            .setNegativeButton("Salir", (d, w) -> finish())
            .show();
    }

    private void launch(String phone) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));

        // ===== BARRA DE URL =====
        LinearLayout urlBarLayout = new LinearLayout(this);
        urlBarLayout.setOrientation(LinearLayout.HORIZONTAL);
        urlBarLayout.setBackgroundColor(0xFF222222);
        urlBarLayout.setPadding(8, 8, 8, 8);

        urlBar = new EditText(this);
        urlBar.setHint("Escribe una URL o búsqueda");
        urlBar.setTextSize(14);
        urlBar.setSingleLine(true);
        urlBar.setBackgroundColor(0xFFFFFFFF);
        urlBar.setTextColor(0xFF000000);
        urlBar.setPadding(12, 8, 12, 8);
        LinearLayout.LayoutParams urlLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        urlBar.setLayoutParams(urlLp);

        Button goBtn = new Button(this);
        goBtn.setText("Ir");
        goBtn.setTextSize(12);
        goBtn.setAllCaps(false);
        goBtn.setOnClickListener(v -> goToUrl());

        Button reloadBtn = new Button(this);
        reloadBtn.setText("⟳");
        reloadBtn.setTextSize(16);
        reloadBtn.setAllCaps(false);
        reloadBtn.setOnClickListener(v -> {
            if (webView != null) webView.reload();
        });

        Button logBtn = new Button(this);
        logBtn.setText("Log");
        logBtn.setTextSize(12);
        logBtn.setAllCaps(false);
        logBtn.setOnClickListener(v -> toggleLog());

        urlBarLayout.addView(urlBar);
        urlBarLayout.addView(goBtn);
        urlBarLayout.addView(reloadBtn);
        urlBarLayout.addView(logBtn);

        // ===== WebView =====
        webView = new WebView(this);
        LinearLayout.LayoutParams wvLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        webView.setLayoutParams(wvLp);
        webView.setBackgroundColor(0xFFFFFFFF);

        // ===== Panel de log =====
        logPanel = new LinearLayout(this);
        logPanel.setOrientation(LinearLayout.VERTICAL);
        logPanel.setBackgroundColor(0xFF1E1E1E);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
        logPanel.setLayoutParams(lp);
        logPanel.setVisibility(View.GONE);

        ScrollView logScroll = new ScrollView(this);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
        logScroll.setLayoutParams(scLp);

        logView = new TextView(this);
        logView.setTextColor(0xFF00FF00);
        logView.setTextSize(11);
        logView.setPadding(16, 16, 16, 16);
        logView.setText("=== LOG ToDus ===\n");
        logScroll.addView(logView);

        logPanel.addView(logScroll);

        root.addView(urlBarLayout);
        root.addView(webView);
        root.addView(logPanel);
        setContentView(root);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUserAgentString("Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36");

        Intent svc = new Intent(this, TodusService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
        appendLog("🔌 Servicio ToDus iniciado");

        TodusBridge.init(this, phone);
        appendLog("📡 Conectando a ToDus como " + phone);

        new Thread(() -> {
            int waited = 0;
            while (!TodusBridge.isConnected() && waited < 120) {
                try { Thread.sleep(500); } catch (InterruptedException e) { break; }
                waited++;
            }
            runOnUiThread(() -> {
                if (TodusBridge.isConnected()) {
                    appendLog("✅ Conectado al servidor 5353014198");
                } else {
                    appendLog("⚠️ ToDus no conectó a tiempo");
                    Toast.makeText(this, "⚠️ ToDus no conectó a tiempo",
                                   Toast.LENGTH_LONG).show();
                }
                webView.setWebViewClient(new TodusWebViewClient());
                appendLog("🌐 Listo. Escribe una URL arriba.");
            });
        }, "todus-wait").start();
    }

    private void goToUrl() {
        String input = urlBar.getText().toString().trim();
        if (input.isEmpty()) return;
        String url;
        if (input.startsWith("http://") || input.startsWith("https://")) {
            url = input;
        } else if (input.contains(" ") || !input.contains(".")) {
            url = "https://www.google.com/search?q=" +
                  android.net.Uri.encode(input);
        } else {
            url = "https://" + input;
        }
        appendLog("🔎 " + url);
        webView.loadUrl(url);
    }

    private void toggleLog() {
        logVisible = !logVisible;
        if (logVisible) {
            webView.setVisibility(View.GONE);
            logPanel.setVisibility(View.VISIBLE);
        } else {
            logPanel.setVisibility(View.GONE);
            webView.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onBackPressed() {
        if (logVisible) {
            toggleLog();
            return;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
