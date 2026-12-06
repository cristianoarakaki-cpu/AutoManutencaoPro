package br.com.garagememdia;

import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.util.Log;

final class UpdateDownloads {
    static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String AUTO_DOWNLOAD = "automaticDownload";
    private static final String DOWNLOAD_ID = "updateDownloadId";
    private static final String DOWNLOAD_VERSION = "updateDownloadVersion";

    private UpdateDownloads() {}

    static String installedVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException error) {
            return "";
        }
    }

    static boolean automatic(Context context) {
        return GarageJobService.state(context).getBoolean(AUTO_DOWNLOAD, false);
    }

    static void setAutomatic(Context context, boolean enabled) {
        SharedPreferences prefs = GarageJobService.state(context);
        prefs.edit().putBoolean(AUTO_DOWNLOAD, enabled).apply();
        if (enabled) {
            GarageJobService.showUpdate(context);
        } else {
            long id = prefs.getLong(DOWNLOAD_ID, -1);
            if (id >= 0 && status(manager(context), id) != DownloadManager.STATUS_SUCCESSFUL) {
                remove(context, id);
            }
        }
    }

    static Uri downloadUri(String tag) {
        if (!GarageJobService.validVersion(tag)) throw new IllegalArgumentException("Tag inválida");
        return Uri.parse("https://raw.githubusercontent.com/" + GarageJobService.REPOSITORY
            + "/refs/tags/" + tag + "/downloads/garagem-em-dia.apk");
    }

    static boolean enqueue(Context context, String tag) {
        if (!GarageJobService.isNewer(tag, installedVersion(context))) return false;
        DownloadManager manager = manager(context);
        SharedPreferences prefs = GarageJobService.state(context);
        long previous = prefs.getLong(DOWNLOAD_ID, -1);
        try {
            if (previous >= 0) {
                int status = status(manager, previous);
                if (tag.equals(prefs.getString(DOWNLOAD_VERSION, "")) && status != 0
                    && status != DownloadManager.STATUS_FAILED) return true;
                manager.remove(previous);
            }
            DownloadManager.Request request = new DownloadManager.Request(downloadUri(tag))
                .setTitle("Garagem em Dia " + tag.replaceFirst("^v", ""))
                .setDescription("Atualização do aplicativo")
                .setMimeType(APK_MIME)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS,
                    "garagem-em-dia-" + tag + ".apk");
            long id = manager.enqueue(request);
            prefs.edit().putLong(DOWNLOAD_ID, id).putString(DOWNLOAD_VERSION, tag).apply();
            return true;
        } catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
            Log.w("GaragemEmDia", "Falha ao iniciar o download da atualização", error);
            return false;
        }
    }

    static Uri completedApk(Context context) {
        SharedPreferences prefs = GarageJobService.state(context);
        String tag = prefs.getString(DOWNLOAD_VERSION, "");
        long id = prefs.getLong(DOWNLOAD_ID, -1);
        if (id < 0 || !GarageJobService.isNewer(tag, installedVersion(context))) return null;
        return manager(context).getUriForDownloadedFile(id);
    }

    static void removeIfObsolete(Context context) {
        SharedPreferences prefs = GarageJobService.state(context);
        long id = prefs.getLong(DOWNLOAD_ID, -1);
        if (id >= 0 && !GarageJobService.isNewer(prefs.getString(DOWNLOAD_VERSION, ""), installedVersion(context))) {
            remove(context, id);
        }
    }

    private static void remove(Context context, long id) {
        manager(context).remove(id);
        GarageJobService.state(context).edit().remove(DOWNLOAD_ID).remove(DOWNLOAD_VERSION).apply();
    }

    private static DownloadManager manager(Context context) {
        return context.getSystemService(DownloadManager.class);
    }

    private static int status(DownloadManager manager, long id) {
        try (Cursor result = manager.query(new DownloadManager.Query().setFilterById(id))) {
            if (result == null || !result.moveToFirst()) return 0;
            return result.getInt(result.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
        }
    }
}
