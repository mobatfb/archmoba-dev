package com.archmoba.watita;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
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
    private WebView web;
    private PermissionRequest pending;
    private boolean asking;
    private AlertDialog error;

    private boolean trustedPage(String url) {
        return HOME.equals(url) || (HOME + "index.php").equals(url);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.fondo));
        web.setVisibility(View.INVISIBLE);
        addContentView(web, new ViewGroup.LayoutParams(-1, -1));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !trustedPage(request.getUrl().toString());
            }
            @Override public void onPageCommitVisible(WebView view, String url) {
                if (trustedPage(url)) view.setVisibility(View.VISIBLE);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError e) {
                if (request.isForMainFrame()) showError();
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame()) showError();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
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
        if (pending != null) pending.deny();
        pending = null;
        ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
