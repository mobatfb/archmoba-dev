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

    private boolean trustedPage(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        String path = uri.getPath();
        return "https".equals(uri.getScheme()) && "isupol.edu.ec".equals(uri.getHost())
                && (uri.getPort() == -1 || uri.getPort() == 443)
                && ("/bpdevtest/watita/".equals(path) || "/bpdevtest/watita/index.php".equals(path));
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
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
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
        web.loadUrl(HOME);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_MEDIA || picker == null) return;
        ValueCallback<Uri[]> callback = picker;
        picker = null;
        Uri[] selected = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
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
                .setPositiveButton("Reintentar", (dialog, choice) -> web.loadUrl(HOME))
                .setNegativeButton("Salir", (dialog, choice) -> finish())
                .setCancelable(false).show();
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
        ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
