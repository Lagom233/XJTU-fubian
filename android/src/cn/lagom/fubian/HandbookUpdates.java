package cn.lagom.fubian;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.AtomicFile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.net.ssl.HttpsURLConnection;

final class HandbookUpdates {
    private static final String URL_STRING =
        "https://lagom233.github.io/XJTU-fubian/index.html";
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final Object CACHE_LOCK = new Object();
    private final Context context;
    private final AtomicFile cached;

    HandbookUpdates(Context context) {
        this.context = context.getApplicationContext();
        int appVersion;
        try {
            appVersion = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
        cached = new AtomicFile(new File(context.getFilesDir(), "handbook-" + appVersion + ".html"));
    }

    private InputStream openStored() throws IOException {
        synchronized (CACHE_LOCK) {
            try {
                return cached.openRead();
            } catch (IOException e) {
                return context.getAssets().open("index.html");
            }
        }
    }

    InputStream openCurrent() throws IOException {
        try (InputStream input = openStored()) {
            String html = new String(readLimited(input), StandardCharsets.UTF_8)
                .replace("if(location.protocol==='https:'&&'serviceWorker' in navigator){", "if(false){")
                .replace("target=\"_blank\"", "target=\"_self\"");
            return new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8));
        }
    }

    boolean downloadIfChanged() throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(URL_STRING).openConnection();
        byte[] bytes;
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Cache-Control", "no-cache");
            if (connection.getResponseCode() != 200) return false;
            try (InputStream response = connection.getInputStream()) {
                bytes = readLimited(response);
            }
        } finally {
            connection.disconnect();
        }

        String html = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n").trim();
        if (!html.contains("<title>复变研习室 · 复变函数与积分变换</title>")
            || !html.endsWith("</html>")) return false;
        bytes = (html + "\n").getBytes(StandardCharsets.UTF_8);
        synchronized (CACHE_LOCK) {
            try (InputStream current = openStored()) {
                if (Arrays.equals(readLimited(current), bytes)) return false;
            }
            FileOutputStream output = cached.startWrite();
            try {
                output.write(bytes);
                cached.finishWrite(output);
            } catch (IOException | RuntimeException e) {
                cached.failWrite(output);
                throw e;
            }
        }
        return true;
    }

    private static byte[] readLimited(InputStream input) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (data.size() + count > MAX_BYTES) throw new IOException("Handbook exceeds size limit");
            data.write(buffer, 0, count);
        }
        return data.toByteArray();
    }

}
