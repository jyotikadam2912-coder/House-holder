package com.sam.gharkahisaab;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.webkit.WebViewAssetLoader;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private static final String APP_ORIGIN = "https://appassets.androidplatform.net/";
    private static final String START_URL = APP_ORIGIN + "assets/index.html";
    private static final int SAVE_REQUEST = 1;

    // "Export JSON Backup" WebView mein apne aap download nahi hota, isliye yeh hook
    private static final String BACKUP_HOOK =
        "(function(){if(window.__dlHook)return;window.__dlHook=true;"
        + "var orig=HTMLAnchorElement.prototype.click;"
        + "HTMLAnchorElement.prototype.click=function(){"
        + "if(this.download&&this.href.indexOf('blob:')===0){var n=this.download;"
        + "fetch(this.href).then(function(r){return r.text();})"
        + ".then(function(t){AndroidBackup.save(n,t);});return;}"
        + "return orig.call(this);};})();";

    private WebView webView;
    private String pendingBackup;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true); // localStorage
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
            .build();

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                String scheme = url.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    return false; // app ke andar hi khulega, Chrome mein nahi
                }
                // tel:, mailto:, upi:, whatsapp: jaise links ko unke app chahiye
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, url));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(MainActivity.this, "No app found", Toast.LENGTH_SHORT).show();
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (url.startsWith(APP_ORIGIN)) view.evaluateJavascript(BACKUP_HOOK, null);
            }
        });
        webView.setWebChromeClient(new WebChromeClient());
        webView.addJavascriptInterface(new BackupBridge(), "AndroidBackup");

        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            webView.loadUrl(START_URL);
        }
    }

    private class BackupBridge {
        @JavascriptInterface
        public void save(final String name, final String content) {
            runOnUiThread(() -> {
                String current = webView.getUrl();
                if (current == null || !current.startsWith(APP_ORIGIN)) return;
                pendingBackup = content;
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, name);
                startActivityForResult(intent, SAVE_REQUEST);
            });
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != SAVE_REQUEST || resultCode != RESULT_OK
                || data == null || data.getData() == null || pendingBackup == null) return;
        try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
            out.write(pendingBackup.getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, "Backup saved", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Backup failed", Toast.LENGTH_SHORT).show();
        }
        pendingBackup = null;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }
}
