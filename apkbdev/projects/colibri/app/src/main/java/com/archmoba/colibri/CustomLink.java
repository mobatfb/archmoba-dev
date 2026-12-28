package com.archmoba.colibri;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.Base64;
import org.json.JSONObject;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Accesos web definidos por el usuario; sin obtener datos de otras apps. */
final class CustomLink {
    private static final String PREFIX = "link:";
    private static final int FLAGS = Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING;
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>]+", Pattern.CASE_INSENSITIVE);
    final String label, url;
    final int icon;

    private CustomLink(String label, String url, int icon) {
        this.label = label;
        this.url = url;
        this.icon = icon;
    }

    static boolean isLink(String id) {
        return id != null && id.startsWith(PREFIX);
    }

    static String validateUrl(String value) {
        if (value == null) return null;
        value = value.trim();
        if (value.isEmpty() || value.getBytes(StandardCharsets.UTF_8).length > 2048) return null;
        try {
            URI parsed = new URI(value);
            String scheme = parsed.getScheme();
            if (!("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    || parsed.getHost() == null || parsed.getUserInfo() != null) return null;
            return scheme.toLowerCase(Locale.ROOT) + value.substring(scheme.length());
        } catch (Exception ignored) { return null; }
    }

    static String sharedUrl(CharSequence text) {
        if (text == null) return "";
        String value = text.toString();
        if (value.length() > 16384) return "";
        String direct = validateUrl(value);
        if (direct != null) return direct;
        Matcher match = URL.matcher(value);
        if (!match.find()) return "";
        String candidate = match.group();
        String valid = validateUrl(candidate);
        return valid != null ? valid : "";
    }

    static String defaultLabel(String url) {
        try {
            String host = Uri.parse(url).getHost();
            return host == null ? "" : host;
        } catch (Exception ignored) { return ""; }
    }

    static int suggestedIcon(String url) {
        if (url == null) return 0;
        Uri u = Uri.parse(url);
        String host = u.getHost();
        String path = u.getPath();
        if (("chatgpt.com".equalsIgnoreCase(host) || "chat.openai.com".equalsIgnoreCase(host)) && path != null) {
            if (path.endsWith("/project") || path.endsWith("/project/")) return 1;
            if (path.contains("/c/")) return 2;
        }
        return 0;
    }

    static String encode(String label, String url, int icon) {
        if (label == null) return null;
        label = label.trim();
        url = validateUrl(url);
        if (label.isEmpty() || label.length() > 80 || label.matches("(?s).*\\p{Cntrl}.*")
                || url == null || icon < 0 || icon > 2) return null;
        try {
            JSONObject json = new JSONObject();
            json.put("name", label).put("url", url).put("icon", icon);
            return PREFIX + Base64.encodeToString(json.toString().getBytes(StandardCharsets.UTF_8), FLAGS);
        } catch (Exception ignored) { return null; }
    }

    static CustomLink read(String id) {
        if (!isLink(id) || id.length() > 12000) return null;
        try {
            JSONObject json = new JSONObject(new String(Base64.decode(id.substring(PREFIX.length()), FLAGS),
                    StandardCharsets.UTF_8));
            String label = json.getString("name"), url = json.getString("url");
            int icon = json.getInt("icon");
            if (encode(label, url, icon) == null) return null;
            return new CustomLink(label.trim(), validateUrl(url), icon);
        } catch (Exception ignored) { return null; }
    }

    String typeLabel() {
        return icon == 1 ? "Proyecto" : icon == 2 ? "Conversación" : "Enlace web";
    }

    Drawable drawable(Context context) {
        return context.getDrawable(icon == 1 ? R.drawable.link_folder
                : icon == 2 ? R.drawable.link_chat : R.drawable.link_globe);
    }

    private CustomLink() { label = ""; url = ""; icon = 0; }
}
