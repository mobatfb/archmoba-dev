package com.archmoba.watita;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.graphics.Bitmap;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.Toast;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import java.util.Arrays;

public final class MainActivity extends Activity {
    private static final String HOME = "https://isupol.edu.ec/bpdevtest/watita/";
    private static final int CAMERA = 10;
    private static final int PICK_MEDIA = 11;
    private WebView web;
    private PermissionRequest pending;
    private boolean asking;
    private AlertDialog error;
    private ValueCallback<Uri[]> picker;
    private String requestedUrl = HOME;
    private long lastShareAt = -10000;
    private boolean backPending;

    private boolean trustedPage(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        String path = uri.getPath();
        return "https".equals(uri.getScheme()) && "isupol.edu.ec".equals(uri.getHost())
                && (uri.getPort() == -1 || uri.getPort() == 443)
                && ("/bpdevtest/watita/".equals(path) || "/bpdevtest/watita/index.php".equals(path));
    }

    // Solo se comparten enlaces individuales de la web oficial, nunca archivos locales ni URLs externas.
    private String canonicalVideoLink(String url) {
        if (!trustedPage(url)) return null;
        Uri uri = Uri.parse(url);
        String clip = uri.getQueryParameter("clip");
        if (clip == null || !clip.matches("(?:uploads/[a-f0-9]{64}|assets/[A-Za-z0-9_-]+)\\.(?:mp4|webm)"))
            return null;
        return Uri.parse(HOME).buildUpon().appendQueryParameter("clip", clip).build().toString();
    }

    public final class ShareBridge {
        @JavascriptInterface public boolean shareVideo(String url) {
            String link = canonicalVideoLink(url);
            if (link == null) return false;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || web == null || !trustedPage(web.getUrl())) return;
                long now = SystemClock.elapsedRealtime();
                if (now - lastShareAt < 800) return;
                lastShareAt = now;
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, link);
                try {
                    startActivity(Intent.createChooser(send, "Compartir video de WATITA"));
                } catch (ActivityNotFoundException | SecurityException e) {
                    Toast.makeText(MainActivity.this, "No se pudo abrir el menú de compartir.", Toast.LENGTH_SHORT).show();
                }
            });
            return true;
        }
    }

    private String linkFromIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return null;
        return canonicalVideoLink(intent.getDataString());
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.fondo));
        web.setVisibility(View.VISIBLE);
        addContentView(web, new ViewGroup.LayoutParams(-1, -1));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        // El selector del sistema concede acceso únicamente a los archivos elegidos.
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSafeBrowsingEnabled(true);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new ShareBridge(), "WatitaAndroid");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !trustedPage(request.getUrl().toString());
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError e) {
                if (request.isForMainFrame()) showError();
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame()) showError();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public Bitmap getDefaultVideoPoster() {
                // El WebView no debe dibujar su botón de reproducción entre videos.
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                    FileChooserParams parameters) {
                if (!trustedPage(view.getUrl())) {
                    callback.onReceiveValue(null);
                    return true;
                }
                if (picker != null) picker.onReceiveValue(null);
                picker = callback;
                try {
                    startActivityForResult(parameters.createIntent(), PICK_MEDIA);
                } catch (ActivityNotFoundException | SecurityException e) {
                    picker.onReceiveValue(null);
                    picker = null;
                }
                return true;
            }
            @Override public void onPermissionRequest(PermissionRequest request) {
                if (asking || !canRequestCamera(request)) {
                    request.deny();
                } else if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    request.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                } else {
                    pending = request;
                    asking = true;
                    requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA);
                }
            }
            @Override public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pending == request) pending = null;
            }
        });
        String incoming = linkFromIntent(getIntent());
        if (incoming != null) requestedUrl = incoming;
        web.loadUrl(requestedUrl);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String incoming = linkFromIntent(intent);
        if (incoming != null && web != null) {
            requestedUrl = incoming;
            if (error != null) error.dismiss();
            web.loadUrl(requestedUrl);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_MEDIA || picker == null) return;
        ValueCallback<Uri[]> callback = picker;
        picker = null;
        Uri[] selected;
        try {
            selected = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
        } catch (RuntimeException e) {
            selected = null;
        }
        if (selected != null) {
            selected = Arrays.stream(selected)
                    .filter(uri -> uri != null && "content".equals(uri.getScheme()))
                    .toArray(Uri[]::new);
        }
        callback.onReceiveValue(trustedPage(web.getUrl()) && selected != null && selected.length > 0
                ? selected : null);
    }

    private boolean canRequestCamera(PermissionRequest request) {
        Uri origin = request.getOrigin();
        return trustedPage(web.getUrl()) && "https".equals(origin.getScheme())
                && "isupol.edu.ec".equals(origin.getHost())
                && (origin.getPort() == -1 || origin.getPort() == 443)
                && Arrays.asList(request.getResources()).contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != CAMERA) return;
        asking = false;
        PermissionRequest request = pending;
        pending = null;
        if (request == null) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED && canRequestCamera(request)) {
            request.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
        } else request.deny();
    }

    private void showError() {
        if (isFinishing() || isDestroyed() || (error != null && error.isShowing())) return;
        error = new AlertDialog.Builder(this)
                .setMessage("No se pudo abrir WATITA. Revisa tu conexión.")
                .setPositiveButton("Reintentar", (dialog, choice) -> web.loadUrl(requestedUrl))
                .setNegativeButton("Salir", (dialog, choice) -> finish())
                .setCancelable(false).show();
    }

    @Override public void onBackPressed() {
        if (backPending) return;
        if (web == null || !trustedPage(web.getUrl())) {
            super.onBackPressed();
            return;
        }
        backPending = true;
        web.evaluateJavascript("(function(){return typeof window.watitaBack==='function' && window.watitaBack();})()", result -> {
            backPending = false;
            if (isFinishing() || isDestroyed() || web == null || "true".equals(result)) return;
            if (web.canGoBack()) web.goBack();
            else super.onBackPressed();
        });
    }

    @Override protected void onPause() {
        web.onPause();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        web.onResume();
    }
    @Override protected void onDestroy() {
        if (error != null) error.dismiss();
        if (picker != null) picker.onReceiveValue(null);
        picker = null;
        if (pending != null) pending.deny();
        pending = null;
        web.removeJavascriptInterface("WatitaAndroid");
        if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        web = null;
        super.onDestroy();
    }
}
