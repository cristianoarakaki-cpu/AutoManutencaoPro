package br.com.garagememdia;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

public class GarageJobService extends JobService {
    static final String REPOSITORY = "cristianoarakaki-cpu/AutoManutencaoPro";
    private static final String MAINTENANCE = "manutencoes";
    private static final String OVERDUE = "manutencoes_vencidas";
    private static final String UPDATES = "atualizacoes";
    private static final int MAINTENANCE_JOB = 101;
    private static final int RELEASE_JOB = 102;
    private static final int OPEN_JOB = 103;
    private static final int MAINTENANCE_NOTICE = 201;
    private static final int UPDATE_NOTICE = 202;
    private static final int OVERDUE_NOTICE = 203;
    private static final long DAY = TimeUnit.DAYS.toMillis(1);
    private static final long MAINTENANCE_INTERVAL = TimeUnit.HOURS.toMillis(12);
    private static final long MAINTENANCE_FLEX = TimeUnit.HOURS.toMillis(2);
    private static final long REFRESH_INTERVAL = TimeUnit.HOURS.toMillis(12);
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.Map<JobParameters, Future<?>> tasks = new java.util.HashMap<>();

    static SharedPreferences state(Context context) {
        return context.getSharedPreferences("notices", MODE_PRIVATE);
    }

    static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        ComponentName service = new ComponentName(context, GarageJobService.class);
        JobInfo maintenance = scheduler.getPendingJob(MAINTENANCE_JOB);
        if (maintenance == null || maintenance.getIntervalMillis() != MAINTENANCE_INTERVAL) {
            scheduler.schedule(new JobInfo.Builder(MAINTENANCE_JOB, service)
                .setPeriodic(MAINTENANCE_INTERVAL, MAINTENANCE_FLEX).setPersisted(true).build());
        }
        if (scheduler.getPendingJob(RELEASE_JOB) == null) {
            scheduler.schedule(new JobInfo.Builder(RELEASE_JOB, service)
                .setPeriodic(DAY).setPersisted(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        }
        if (needsRefresh(state(context)) && scheduler.getPendingJob(OPEN_JOB) == null) {
            scheduler.schedule(new JobInfo.Builder(OPEN_JOB, service)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        }
    }

    private static boolean needsRefresh(SharedPreferences prefs) {
        long last = prefs.getLong("lastReleaseCheck", 0);
        long elapsed = System.currentTimeMillis() - last;
        return elapsed < 0 || elapsed >= REFRESH_INTERVAL;
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        if (params.getJobId() == MAINTENANCE_JOB) {
            String saved = getSharedPreferences("garage", MODE_PRIVATE).getString("vehicles", "[]");
            try {
                checkMaintenance(this, new JSONArray(saved));
            } catch (JSONException error) {
                Log.w("GaragemEmDia", "Falha ao ler a garagem para os avisos", error);
            }
            return false;
        }
        if (!needsRefresh(state(this))) {
            showUpdate(this);
            return false;
        }
        tasks.put(params, NETWORK.submit(() -> {
            String result = checkRelease();
            main.post(() -> {
                if (tasks.remove(params) == null) return;
                if (result != null) {
                    saveReleaseResult(this, result);
                }
                jobFinished(params, false);
            });
        }));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Future<?> task = tasks.remove(params);
        if (task != null) task.cancel(true);
        return true;
    }

    interface ReleaseCallback {
        void onResult(String version);
    }

    static void checkNow(Context context, ReleaseCallback callback) {
        Context application = context.getApplicationContext();
        NETWORK.execute(() -> {
            String result = checkRelease();
            new Handler(Looper.getMainLooper()).post(() -> {
                if (result != null) saveReleaseResult(application, result);
                callback.onResult(result);
            });
        });
    }

    private static String checkRelease() {
        try {
            return fetchVersion();
        } catch (IOException | JSONException error) {
            Log.w("GaragemEmDia", "Consulta de versão indisponível", error);
            return null;
        }
    }

    private static void saveReleaseResult(Context context, String version) {
        state(context).edit().putString("latestVersion", version)
            .putLong("lastReleaseCheck", System.currentTimeMillis()).apply();
        showUpdate(context);
    }

    private static String fetchVersion() throws IOException, JSONException {
        URL url = new URL("https://api.github.com/repos/" + REPOSITORY + "/releases/latest");
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(7000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "Garagem-em-Dia-Android");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("GitHub indisponível");
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buffer = new char[2048];
                int read;
                while ((read = reader.read(buffer)) != -1) {
                    if (body.length() + read > 262144) throw new IOException("Resposta muito grande");
                    body.append(buffer, 0, read);
                }
            }
            String version = new JSONObject(body.toString()).getString("tag_name");
            if (!validVersion(version)) throw new IOException("Tag de versão inválida");
            return version;
        } finally {
            connection.disconnect();
        }
    }

    static boolean validVersion(String version) {
        return version != null && version.matches("v?[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}");
    }

    static boolean isNewer(String candidate, String installed) {
        if (!validVersion(candidate) || !validVersion(installed)) return false;
        String[] left = candidate.replaceFirst("^v", "").split("\\.");
        String[] right = installed.replaceFirst("^v", "").split("\\.");
        for (int i = 0; i < left.length; i++) {
            int comparison = Integer.compare(Integer.parseInt(left[i]), Integer.parseInt(right[i]));
            if (comparison != 0) return comparison > 0;
        }
        return false;
    }

    static Intent releaseIntent() {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/" + REPOSITORY + "/releases/latest"));
    }

    private static NotificationManager notifications(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel maintenance = new NotificationChannel(
            MAINTENANCE, "Lembretes de manutenção", NotificationManager.IMPORTANCE_DEFAULT);
        maintenance.setShowBadge(true);
        manager.createNotificationChannel(maintenance);
        NotificationChannel overdue = new NotificationChannel(
            OVERDUE, "Manutenções vencidas", NotificationManager.IMPORTANCE_HIGH);
        overdue.setDescription("Avisos de serviços que já atingiram o prazo ou o limite de quilometragem");
        overdue.enableVibration(true);
        overdue.setShowBadge(true);
        manager.createNotificationChannel(overdue);
        manager.createNotificationChannel(new NotificationChannel(
            UPDATES, "Novas versões", NotificationManager.IMPORTANCE_DEFAULT));
        return manager;
    }

    private static boolean canNotify(NotificationManager manager, String channel) {
        return manager.areNotificationsEnabled()
            && manager.getNotificationChannel(channel).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private static Notification.Builder notice(Context context, String channel, int id, Intent destination) {
        PendingIntent action = PendingIntent.getActivity(context, id, destination,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(action).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE);
    }

    static void showUpdate(Context context) {
        SharedPreferences prefs = state(context);
        String candidate = prefs.getString("latestVersion", "");
        String installed = UpdateDownloads.installedVersion(context);
        NotificationManager manager = notifications(context);
        if (!isNewer(candidate, installed)) {
            manager.cancel(UPDATE_NOTICE);
            UpdateDownloads.removeIfObsolete(context);
            return;
        }
        if (UpdateDownloads.automatic(context)) UpdateDownloads.enqueue(context, candidate);
        if (candidate.equals(prefs.getString("notifiedVersion", ""))
            || !canNotify(manager, UPDATES)) return;
        manager.notify(UPDATE_NOTICE, notice(context, UPDATES, UPDATE_NOTICE, new Intent(context, MainActivity.class)
                .putExtra(MainActivity.SHOW_UPDATES, true))
            .setContentTitle("Nova versão do Garagem em Dia")
            .setContentText("Versão " + candidate.replaceFirst("^v", "") + " disponível. Toque para ver a atualização.")
            .build());
        prefs.edit().putString("notifiedVersion", candidate).apply();
    }

    static void checkMaintenance(Context context, JSONArray vehicles) {
        NotificationManager manager = notifications(context);
        if (!canNotify(manager, MAINTENANCE)) return;
        Set<String> upcoming = new HashSet<>();
        Set<String> overdue = new HashSet<>();
        List<String> upcomingLines = new ArrayList<>();
        List<String> overdueLines = new ArrayList<>();
        for (int i = 0; i < vehicles.length(); i++) {
            JSONObject vehicle = vehicles.optJSONObject(i);
            if (vehicle == null) continue;
            for (JSONObject service : MainActivity.currentSchedules(vehicle)) {
                int level = MainActivity.severity(vehicle, service);
                if (level == 0) continue;
                String key = new JSONArray().put(vehicle.optString("id", "existing:" + i))
                    .put(service.optString("name")).put(service.optString("date"))
                    .put(service.optString("nextDate")).put(service.optString("nextKm"))
                    .put(level).toString();
                String line = vehicle.optString("name") + " • " + service.optString("name");
                (level == 2 ? overdue : upcoming).add(key);
                (level == 2 ? overdueLines : upcomingLines).add(line);
            }
        }
        SharedPreferences prefs = state(context);
        Set<String> previous = prefs.getStringSet("activeMaintenance", java.util.Collections.emptySet());
        String today = LocalDate.now().toString();
        postMaintenance(context, manager, prefs, today, upcoming, previous, upcomingLines, false);
        if (canNotify(manager, OVERDUE)) {
            postMaintenance(context, manager, prefs, today, overdue, previous, overdueLines, true);
            upcoming.addAll(overdue);
        }
        if (!upcoming.equals(previous)) prefs.edit().putStringSet("activeMaintenance", upcoming).apply();
    }

    private static void postMaintenance(Context context, NotificationManager manager,
                                        SharedPreferences prefs, String today,
                                        Set<String> active, Set<String> previous,
                                        List<String> lines, boolean overdue) {
        int id = overdue ? OVERDUE_NOTICE : MAINTENANCE_NOTICE;
        if (active.isEmpty()) {
            manager.cancel(id);
            return;
        }
        String lastNotice = overdue ? "lastOverdueNoticeDate" : "lastUpcomingNoticeDate";
        boolean newAlert = shouldPostMaintenance(active, previous, today, prefs.getString(lastNotice, ""));
        CharSequence[] visibleLines = lines.subList(0, Math.min(lines.size(), 5)).toArray(new CharSequence[0]);
        String title = overdue
            ? (lines.size() == 1 ? "Manutenção vencida" : lines.size() + " manutenções vencidas")
            : (lines.size() == 1 ? "Manutenção vence em breve" : lines.size() + " manutenções vencem em breve");
        if (!newAlert && !needsNoticeRefresh(manager, id, title, visibleLines)) return;
        Notification.InboxStyle details = new Notification.InboxStyle();
        for (CharSequence line : visibleLines) details.addLine(line);
        Intent destination = new Intent(context, MainActivity.class).putExtra(MainActivity.SHOW_OVERDUE, overdue);
        Notification.Builder reminder = notice(context, overdue ? OVERDUE : MAINTENANCE, id, destination)
            .setAutoCancel(false).setOngoing(true).setOnlyAlertOnce(!newAlert)
            .setColor(overdue ? 0xff9c303a : 0xff834416)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setBadgeIconType(Notification.BADGE_ICON_SMALL).setNumber(lines.size())
            .setContentTitle(title).setContentText(lines.get(0)).setStyle(details);
        if (!newAlert) {
            reminder.setGroup("maintenance-" + id).setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        }
        manager.notify(id, reminder.build());
        if (newAlert) prefs.edit().putString(lastNotice, today).apply();
    }

    private static boolean needsNoticeRefresh(NotificationManager manager, int id, String title,
                                              CharSequence[] lines) {
        for (StatusBarNotification notice : manager.getActiveNotifications()) {
            if (notice.getId() != id) continue;
            Notification notification = notice.getNotification();
            Bundle extras = notification.extras;
            return (notification.flags & Notification.FLAG_ONGOING_EVENT) == 0
                || !title.contentEquals(extras.getCharSequence(Notification.EXTRA_TITLE, ""))
                || !Arrays.equals(lines, extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES));
        }
        return true;
    }

    static String badgeStatus(Context context) {
        NotificationManager manager = notifications(context);
        if (!canNotify(manager, MAINTENANCE)) {
            return "Os lembretes de manutenção estão desativados no Android.";
        }
        boolean active = false;
        for (StatusBarNotification item : manager.getActiveNotifications()) {
            if (item.getId() != MAINTENANCE_NOTICE && item.getId() != OVERDUE_NOTICE) continue;
            active = true;
            NotificationChannel channel = manager.getNotificationChannel(item.getNotification().getChannelId());
            if (channel != null && channel.canShowBadge()) {
                return "Há um lembrete ativo com indicador habilitado. A tela inicial do celular decide se mostra ponto ou número.";
            }
        }
        return active ? "Há lembrete ativo, mas os indicadores dos canais ativos estão desativados no Android."
            : "Nenhum lembrete de manutenção está ativo agora. Confira os canais de manutenção nos ajustes do Android.";
    }

    static boolean shouldPostMaintenance(Set<String> active, Set<String> previous, String today, String lastNotice) {
        return !active.isEmpty() && (!today.equals(lastNotice) || !previous.containsAll(active));
    }
}
