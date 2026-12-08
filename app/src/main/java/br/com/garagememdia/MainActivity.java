package br.com.garagememdia;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    static final String SHOW_UPDATES = "showUpdates";
    static final String SHOW_OVERDUE = "showOverdue";
    private static final int DARK = 0xff152b30;
    private static final int GREEN = 0xff12644f;
    private static final int INK = 0xff142b30;
    private static final int MUTED = 0xff4d6267;
    private static final int PAPER = 0xfff2f6f5;
    private static final int BORDER = 0xffd9e5e2;
    private static final int MINT = 0xffb9ead8;
    private static final int AMBER = 0xff834416;
    private static final int RED = 0xff9c303a;
    private static final int PICK_PHOTO = 30;
    private static final int EXPORT_BACKUP = 31;
    private static final int IMPORT_BACKUP = 32;
    private static final Locale BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", BR);
    private static final String[] TYPES = {"Carro", "Caminhão", "Moto", "Van", "Ônibus", "Outro"};
    private static final String[] SERVICES = {
        "Troca de óleo", "Correia dentada", "Filtros", "Freios", "Pneus",
        "Revisão geral", "Bateria", "Outro serviço"
    };

    private SharedPreferences storage;
    private JSONArray vehicles;
    private JSONObject selected;
    private LinearLayout content;
    private boolean historyVisible;
    private boolean overdueVisible;
    private LocalDate renderedDate;
    private String photoVehicle;

    @Override
    public void onCreate(Bundle saved) {
        super.onCreate(saved);
        storage = getSharedPreferences("garage", MODE_PRIVATE);
        try {
            vehicles = new JSONArray(storage.getString("vehicles", "[]"));
            boolean changed = false;
            for (int i = 0; i < vehicles.length(); i++) {
                JSONObject item = vehicles.getJSONObject(i);
                if (!item.has("id")) {
                    item.put("id", java.util.UUID.randomUUID().toString());
                    changed = true;
                }
            }
            if (changed) storage.edit().putString("vehicles", vehicles.toString()).apply();
        } catch (JSONException error) {
            throw new IllegalStateException("Dados da garagem inválidos", error);
        }
        int index = saved == null ? -1 : saved.getInt("vehicle", -1);
        selected = vehicles.optJSONObject(index);
        if (saved != null) {
            historyVisible = saved.getBoolean("history");
            overdueVisible = saved.getBoolean("overdue");
            photoVehicle = saved.getString("photoVehicle");
        }
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            GarageJobService.schedule(this);
        } catch (SecurityException error) {
            android.util.Log.w("GaragemEmDia", "O Android bloqueou o agendamento em segundo plano", error);
        }
        GarageJobService.checkMaintenance(this, vehicles);
        GarageJobService.showUpdate(this);
        if (getIntent().getBooleanExtra(SHOW_OVERDUE, false)) {
            getIntent().removeExtra(SHOW_OVERDUE);
            selected = null;
            overdueVisible = true;
            render();
        } else if (!LocalDate.now().equals(renderedDate)) {
            render();
        }
        if (getIntent().getBooleanExtra(SHOW_UPDATES, false)) {
            getIntent().removeExtra(SHOW_UPDATES);
            showUpdateSettings();
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == 1) {
            GarageJobService.checkMaintenance(this, vehicles);
            GarageJobService.showUpdate(this);
        }
    }

    private void showNotificationSettings() {
        GarageJobService.checkMaintenance(this, vehicles);
        new AlertDialog.Builder(this).setTitle("Notificações e indicador no ícone")
            .setMessage(GarageJobService.badgeStatus(this)
                + "\n\nPara ver o sinal no ícone, ative também os indicadores de notificações na tela inicial, se essa opção existir no seu aparelho.")
            .setNegativeButton("Fechar", null)
            .setPositiveButton("Abrir ajustes do Android", (dialog, which) -> configureNotifications())
            .show();
    }

    private void configureNotifications() {
        if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            && (!storage.getBoolean("askedNotifications", false)
                || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            storage.edit().putBoolean("askedNotifications", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            return;
        }
        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void showUpdateSettings() {
        LinearLayout form = fields();
        label(form, "Versão instalada " + UpdateDownloads.installedVersion(this), 15, MUTED, false);
        Switch automatic = new Switch(this);
        automatic.setText("Atualização automática");
        automatic.setTextColor(INK);
        automatic.setTextSize(17);
        automatic.setMinHeight(dp(48));
        automatic.setChecked(UpdateDownloads.automatic(this));
        automatic.setOnCheckedChangeListener((view, enabled) -> UpdateDownloads.setAutomatic(this, enabled));
        form.addView(automatic, new LinearLayout.LayoutParams(-1, -2));
        label(form, "Baixa novas versões automaticamente. Você confirma a instalação no Android.", 14, MUTED, false);
        TextView status = label(form, "", 14, MUTED, false);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Atualizações do app")
            .setView(form).setNegativeButton("Fechar", null).create();
        button(form, "Verificar agora", true, () -> {
            status.setText("Verificando no GitHub…");
            GarageJobService.checkNow(this, version -> {
                if (!dialog.isShowing() || isFinishing() || isDestroyed()) return;
                if (version == null) {
                    status.setText("Não foi possível verificar agora. Confira a internet e tente novamente.");
                } else if (!GarageJobService.isNewer(version, UpdateDownloads.installedVersion(this))) {
                    status.setText("Você está com a versão mais recente.");
                } else {
                    status.setText("Versão " + version.replaceFirst("^v", "") + " disponível.");
                    if (!UpdateDownloads.automatic(this)) {
                        new AlertDialog.Builder(this).setMessage("Baixar a nova versão do Garagem em Dia?")
                            .setNegativeButton("Agora não", null)
                            .setPositiveButton("Baixar", (prompt, which) -> status.setText(
                                UpdateDownloads.enqueue(this, version) ? "Download solicitado. Aguarde e toque em Instalar APK baixado."
                                    : "Não foi possível iniciar o download. Tente pelo GitHub."))
                            .show();
                    }
                }
            });
        });
        button(form, "Instalar APK baixado", false, () -> installDownloadedUpdate(status));
        button(form, "Ver versões no GitHub", false, () -> startActivity(GarageJobService.releaseIntent()));
        dialog.show();
    }

    private void installDownloadedUpdate(TextView status) {
        Uri apk = UpdateDownloads.completedApk(this);
        if (apk == null) {
            status.setText("Nenhum APK novo pronto para instalar. Verifique se o download terminou.");
            return;
        }
        try {
            if (!getPackageManager().canRequestPackageInstalls()) {
                status.setText("Permita a instalação por esta fonte, volte e toque em Instalar APK baixado.");
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
                return;
            }
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(apk, UpdateDownloads.APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | SecurityException error) {
            status.setText("O Android não conseguiu abrir o instalador. Baixe o APK pela página do GitHub.");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("vehicle", indexOf(vehicles, selected));
        state.putBoolean("history", historyVisible);
        state.putBoolean("overdue", overdueVisible);
        state.putString("photoVehicle", photoVehicle);
    }

    @Override
    public void onBackPressed() {
        if (selected != null) {
            selected = null;
            historyVisible = false;
            render();
        } else if (overdueVisible) {
            overdueVisible = false;
            render();
        } else {
            super.onBackPressed();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView label(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(7);
        parent.addView(text, params);
        return text;
    }

    private Button action(String title, boolean primary, Runnable listener) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(primary ? Color.WHITE : GREEN);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(12), dp(6), dp(12), dp(6));
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2274978c),
            background(primary ? GREEN : 0xffe6f1ed, 12), null));
        button.setOnClickListener(view -> listener.run());
        return button;
    }

    private void button(LinearLayout parent, String title, boolean primary, Runnable listener) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(5);
        params.bottomMargin = dp(8);
        parent.addView(action(title, primary, listener), params);
    }

    private LinearLayout panel(LinearLayout parent, int color) {
        LinearLayout card = column();
        card.setPadding(dp(18), dp(17), dp(18), dp(12));
        GradientDrawable shape = background(color, 18);
        if (color == Color.WHITE) shape.setStroke(dp(1), BORDER);
        card.setBackground(shape);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        parent.addView(card, params);
        return card;
    }

    private void heading(LinearLayout parent, String title, int size) {
        TextView view = label(parent, title, size, INK, true);
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    private void render() {
        renderedDate = LocalDate.now();
        LinearLayout root = column();
        root.setBackgroundColor(PAPER);
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(16), dp(5), dp(16), dp(5));
        toolbar.setBackgroundColor(Color.WHITE);
        if (selected != null || overdueVisible) {
            Button back = action("Voltar", false, this::onBackPressed);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.rightMargin = dp(12);
            toolbar.addView(back, params);
        }
        TextView name = new TextView(this);
        name.setText("Garagem em Dia");
        name.setTextSize(19);
        name.setTextColor(INK);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        toolbar.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (selected == null) {
            Button settings = action("Ajustes", false, () -> {});
            settings.setOnClickListener(anchor -> {
                PopupMenu menu = new PopupMenu(this, anchor);
                menu.getMenu().add(0, 1, 0, "Configurar notificações");
                menu.getMenu().add(0, 2, 1, "Atualizações do app");
                menu.getMenu().add(0, 3, 2, "Backup e restauração");
                menu.setOnMenuItemClickListener(option -> {
                    if (option.getItemId() == 1) showNotificationSettings();
                    else if (option.getItemId() == 2) showUpdateSettings();
                    else showBackup();
                    return true;
                });
                menu.show();
            });
            toolbar.addView(settings, new LinearLayout.LayoutParams(-2, -2));
        } else {
            JSONObject vehicle = selected;
            Button options = action("Opções", false, () -> {});
            options.setOnClickListener(anchor -> {
                PopupMenu menu = new PopupMenu(this, anchor);
                menu.getMenu().add("Excluir veículo").setOnMenuItemClickListener(option -> {
                    confirmVehicleDeletion(vehicle);
                    return true;
                });
                menu.show();
            });
            toolbar.addView(options, new LinearLayout.LayoutParams(-2, -2));
        }
        root.addView(toolbar);
        View separator = new View(this);
        separator.setBackgroundColor(BORDER);
        root.addView(separator, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        FrameLayout frame = new FrameLayout(this);
        content = column();
        content.setPadding(dp(16), dp(16), dp(16), dp(24));
        int width = Math.min(640, getResources().getConfiguration().screenWidthDp);
        frame.addView(content, new FrameLayout.LayoutParams(dp(width), -2, Gravity.CENTER_HORIZONTAL));
        scroll.addView(frame);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        if (selected != null) vehicle();
        else if (overdueVisible) overdue();
        else garage();
    }

    private void garage() {
        int overdue = 0;
        int upcoming = 0;
        JSONObject priorityVehicle = null;
        JSONObject priorityService = null;
        int highest = 0;
        for (int i = 0; i < vehicles.length(); i++) {
            JSONObject item = vehicles.optJSONObject(i);
            for (JSONObject service : currentSchedules(item)) {
                int level = severity(item, service);
                if (level == 2) overdue++;
                if (level == 1) upcoming++;
                if (level > highest) {
                    highest = level;
                    priorityVehicle = item;
                    priorityService = service;
                }
            }
        }

        LinearLayout hero = panel(content, DARK);
        label(hero, "Minha garagem", 29, Color.WHITE, true);
        label(hero, "Vencimentos da frota", 15, MINT, false);
        LinearLayout summary = new LinearLayout(this);
        summary.setBaselineAligned(false);
        hero.addView(summary);
        metric(summary, overdue, "Vencidas", 0xffffc4c9);
        metric(summary, upcoming, "Vencem em breve", 0xffffdcaf);
        if (priorityVehicle != null) {
            JSONObject destination = priorityVehicle;
            LinearLayout alert = panel(content, alertFill(highest));
            String title = highest == 2
                ? (overdue == 1 ? "1 manutenção vencida" : overdue + " manutenções vencidas")
                : (upcoming == 1 ? "1 manutenção vence em breve" : upcoming + " manutenções vencem em breve");
            label(alert, title, 19, highest == 2 ? RED : AMBER, true);
            label(alert, destination.optString("name") + " • " + priorityService.optString("name"), 15, INK, false);
            if (highest == 2) {
                button(alert, "Ver pendências vencidas", false, () -> {
                    overdueVisible = true;
                    render();
                });
            } else {
                button(alert, "Ver manutenção", false, () -> {
                    selected = destination;
                    historyVisible = false;
                    render();
                });
            }
        }
        button(content, "Cadastrar veículo", true, () -> vehicleForm(null));
        heading(content, "Veículos (" + vehicles.length() + ")", 22);

        if (vehicles.length() == 0) {
            LinearLayout empty = panel(content, Color.WHITE);
            heading(empty, "Sua garagem está vazia", 18);
            label(empty, "Cadastre um veículo para registrar as manutenções.", 15, MUTED, false);
        }

        for (int i = 0; i < vehicles.length(); i++) {
            JSONObject item = vehicles.optJSONObject(i);
            LinearLayout card = panel(content, Color.WHITE);
            showPhoto(card, item, 126, true);
            label(card, item.optString("type"), 13, GREEN, true);
            heading(card, item.optString("name"), 22);
            label(card, km(item.optLong("odometer")) + plateSuffix(item), 15, MUTED, false);
            List<JSONObject> services = currentSchedules(item);
            int alerts = 0;
            int worst = 0;
            for (JSONObject service : services) {
                int level = severity(item, service);
                if (level > 0) alerts++;
                worst = Math.max(worst, level);
            }
            if (alerts > 0) {
                badge(card, alerts == 1 ? "1 serviço exige atenção" : alerts + " serviços exigem atenção", worst);
            } else if (!services.isEmpty()) {
                badge(card, "Em dia", 0);
            }
            button(card, "Ver manutenções", false, () -> {
                selected = item;
                historyVisible = false;
                render();
            });
        }
    }

    private void overdue() {
        heading(content, "Pendências vencidas", 25);
        LocalDate today = LocalDate.now();
        boolean found = false;
        for (int i = 0; i < vehicles.length(); i++) {
            JSONObject item = vehicles.optJSONObject(i);
            boolean named = false;
            for (JSONObject service : currentSchedules(item)) {
                if (severity(item, service, today) != 2) continue;
                if (!named) {
                    heading(content, item.optString("name"), 18);
                    named = true;
                    found = true;
                }
                LinearLayout card = panel(content, alertFill(2));
                heading(card, service.optString("name"), 18);
                overdueDetails(card, item, service, today);
                button(card, "Registrar serviço realizado", true, () -> serviceForm(item, null, service));
                button(card, "Ver veículo", false, () -> {
                    selected = item;
                    historyVisible = false;
                    render();
                });
            }
        }
        if (!found) {
            label(panel(content, Color.WHITE), "Nenhuma manutenção vencida.", 15, MUTED, false);
        }
    }

    private void overdueDetails(LinearLayout card, JSONObject item, JSONObject service, LocalDate today) {
        String date = service.optString("nextDate");
        if (!date.isEmpty()) {
            LocalDate deadline = LocalDate.parse(date);
            long days = ChronoUnit.DAYS.between(deadline, today);
            if (days > 0) {
                String age = days == 1 ? "1 dia de atraso" : days + " dias de atraso";
                label(card, "Venceu em " + deadline.format(DATE) + " • " + age, 15, RED, true);
            }
        }
        if (service.has("nextKm")) {
            long exceeded = item.optLong("odometer") - service.optLong("nextKm");
            if (exceeded >= 0) {
                label(card, exceeded == 0 ? "Limite do hodômetro atingido" : km(exceeded) + " acima do limite", 15, RED, true);
            }
        }
    }

    private void metric(LinearLayout row, int value, String title, int color) {
        LinearLayout tile = column();
        tile.setPadding(dp(11), dp(9), dp(8), dp(3));
        tile.setBackground(background(0xff254047, 12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.topMargin = dp(4);
        params.rightMargin = dp(7);
        row.addView(tile, params);
        label(tile, Integer.toString(value), 24, Color.WHITE, true);
        label(tile, title, 13, color, true);
    }

    private int alertFill(int level) {
        return level == 2 ? 0xffffe9eb : level == 1 ? 0xfffff1de : Color.WHITE;
    }

    private void badge(LinearLayout target, String value, int level) {
        int fill = level == 2 ? 0xfffae8ea : level == 1 ? 0xffffeed9 : 0xffe1f1e9;
        int ink = level == 2 ? RED : level == 1 ? AMBER : GREEN;
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(ink);
        text.setTextSize(13);
        text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        text.setPadding(dp(9), dp(5), dp(9), dp(5));
        text.setBackground(background(fill, 8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.bottomMargin = dp(7);
        target.addView(text, params);
    }

    private void vehicle() {
        JSONObject item = selected;
        LinearLayout hero = panel(content, DARK);
        boolean hasPhoto = showPhoto(hero, item, 192, false);
        label(hero, item.optString("type"), 14, MINT, true);
        label(hero, item.optString("name"), 28, Color.WHITE, true);
        label(hero, km(item.optLong("odometer")) + plateSuffix(item), 17, 0xffdbeeea, false);
        button(content, "Registrar manutenção", true, () -> serviceForm(item, null));
        button(content, "Atualizar hodômetro", false, () -> updateOdometer(item));
        button(content, "Orçamentos", false, () -> showQuotes(item, ""));
        LinearLayout tools = new LinearLayout(this);
        tools.setBaselineAligned(false);
        content.addView(tools);
        pairButton(tools, "Editar veículo", false, () -> vehicleForm(item));
        Button photo = pairButton(tools, hasPhoto ? "Gerenciar foto" : "Adicionar foto", false, () -> choosePhoto(item));
        if (hasPhoto) {
            photo.setOnClickListener(anchor -> {
                PopupMenu menu = new PopupMenu(this, anchor);
                menu.getMenu().add(0, 1, 0, "Trocar foto");
                menu.getMenu().add(0, 2, 1, "Remover foto");
                menu.setOnMenuItemClickListener(option -> {
                    if (option.getItemId() == 1) choosePhoto(item);
                    else confirmDelete("Remover foto?", "O veículo e o histórico continuarão na garagem.",
                        () -> VehiclePhotos.remove(this, item.optString("id"), this::refreshPhoto));
                    return true;
                });
                menu.show();
            });
        }

        LinearLayout tabs = new LinearLayout(this);
        content.addView(tabs);
        pairButton(tabs, "Vencimentos", !historyVisible, () -> selectHistory(false))
            .setSelected(!historyVisible);
        pairButton(tabs, "Histórico", historyVisible, () -> selectHistory(true))
            .setSelected(historyVisible);

        if (historyVisible) showHistory(item); else showSchedules(item);
    }

    private Button pairButton(LinearLayout row, String text, boolean primary, Runnable listener) {
        Button control = action(text, primary, listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginEnd(dp(5));
        params.bottomMargin = dp(10);
        row.addView(control, params);
        return control;
    }

    private void selectHistory(boolean visible) {
        if (historyVisible == visible) return;
        historyVisible = visible;
        render();
    }

    private void showSchedules(JSONObject item) {
        heading(content, "Próximas manutenções", 21);
        List<JSONObject> schedules = currentSchedules(item);
        schedules.sort(Comparator.comparingInt((JSONObject service) -> severity(item, service)).reversed()
            .thenComparing(service -> service.optString("nextDate").isEmpty()
                ? LocalDate.MAX : LocalDate.parse(service.optString("nextDate")))
            .thenComparingLong(service -> service.optLong("nextKm", Long.MAX_VALUE)));
        if (schedules.isEmpty()) {
            label(panel(content, Color.WHITE), "Ao registrar um serviço, informe a próxima data ou quilometragem.", 15, MUTED, false);
        }
        LocalDate today = LocalDate.now();
        boolean missingForecast = false;
        for (JSONObject service : schedules) {
            int level = severity(item, service);
            LinearLayout card = panel(content, alertFill(level));
            String date = service.optString("nextDate");
            String status = level == 2 ? "Vencida" : date.equals(today.toString()) ? "Vence hoje"
                : level == 1 ? "Vence em breve" : "Em dia";
            badge(card, status, level);
            heading(card, service.optString("name"), 18);
            if (level == 2) overdueDetails(card, item, service, today);
            if (!date.isEmpty()) label(card, "Data limite  " + LocalDate.parse(date).format(DATE), 15, MUTED, false);
            if (service.has("nextKm")) {
                long limit = service.optLong("nextKm");
                label(card, "Limite de uso  " + km(limit), 15, MUTED, false);
                LocalDate estimate = DrivingForecast.estimate(item, limit, LocalDate.now());
                if (estimate != null) {
                    LocalDate calendarDue = date.isEmpty() ? null : LocalDate.parse(date);
                    if (calendarDue == null || estimate.isBefore(calendarDue)) {
                        String forecast = estimate.equals(LocalDate.now())
                            ? "Pelo ritmo de uso, o limite pode já ter sido atingido."
                            : "Pelo ritmo de uso, pode atingir o limite em " + estimate.format(DATE) + ".";
                        label(card, forecast, 14, GREEN, true);
                    }
                } else if (limit > item.optLong("odometer") && level != 2) {
                    missingForecast = true;
                }
            }
            if (level == 2) {
                button(card, "Registrar serviço realizado", true, () -> serviceForm(item, null, service));
            }
            button(card, "Cotar serviço", false, () -> showQuotes(item, service.optString("name")));
            deleteRecordButton(card, item, service);
        }
        if (missingForecast) {
            label(content, "Para estimar vencimentos por uso, registre leituras do hodômetro com pelo menos 7 dias de intervalo.", 14, MUTED, false);
        }
    }

    private void showQuotes(JSONObject vehicle, String initialService) {
        LinearLayout form = fields();
        EditText service = input(form, "Serviço", initialService, InputType.TYPE_CLASS_TEXT);
        EditText region = input(form, "Cidade, bairro ou CEP", storage.getString("quoteRegion", ""), InputType.TYPE_CLASS_TEXT);
        String[] orders = {"Mais em conta", "Mais bem avaliadas", "Melhor custo-benefício"};
        Spinner order = choice(form, "Ordenar e filtrar", orders, orders[0]);
        button(form, "Pergunte ao Maps", true, () -> {
            String place = quoteRegion(region);
            if (place != null) showMapsQuestion(vehicle.optString("type"), value(service), place);
        });
        button(form, "Buscar oficinas no Maps", false, () -> {
            String place = quoteRegion(region);
            if (place != null) openQuoteLink(mapsSearch(vehicle.optString("type"), value(service), place));
        });
        button(form, "Pedir orçamento no WhatsApp", false, () -> requestQuote(vehicle, value(service)));
        LinearLayout results = column();
        Runnable refresh = () -> renderQuotes(results, vehicle, value(service), value(region), order.getSelectedItemPosition());
        button(form, "Registrar proposta recebida", false,
            () -> quoteForm(vehicle, null, value(service), value(region), refresh));
        heading(form, "Orçamentos registrados", 19);
        form.addView(results);
        TextWatcher filter = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { refresh.run(); }
            @Override public void afterTextChanged(Editable text) {}
        };
        service.addTextChangedListener(filter);
        region.addTextChangedListener(filter);
        order.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { refresh.run(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        refresh.run();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this).setTitle("Orçamentos • " + vehicle.optString("name"))
            .setView(scroll).setNegativeButton("Fechar", null).show();
    }

    private String quoteRegion(EditText region) {
        String place = value(region);
        if (place.isEmpty()) {
            region.setError("Informe a cidade, o bairro ou o CEP.");
            return null;
        }
        storage.edit().putString("quoteRegion", place).apply();
        return place;
    }

    private Uri mapsSearch(String type, String service, String region) {
        return Uri.parse("https://www.google.com/maps/search/").buildUpon()
            .appendQueryParameter("api", "1")
            .appendQueryParameter("query", MapsQuotes.searchQuery(type, service, region)).build();
    }

    private void showMapsQuestion(String type, String service, String region) {
        String question = MapsQuotes.question(type, service, region);
        new AlertDialog.Builder(this).setTitle("Pergunte ao Maps")
            .setMessage(question + "\n\nNo Google Maps, toque em «Pergunte ao Maps» e cole a pergunta.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Copiar e abrir Maps", (dialog, which) -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(
                    ClipData.newPlainText("Pergunta sobre oficinas", question));
                Intent maps = getPackageManager().getLaunchIntentForPackage(MapsQuotes.PACKAGE);
                if (maps != null) {
                    try {
                        startActivity(maps);
                        return;
                    } catch (ActivityNotFoundException error) {
                        // The Maps app may have been disabled after the package lookup.
                    }
                }
                openQuoteLink(mapsSearch(type, service, region));
            }).show();
    }

    private void renderQuotes(LinearLayout container, JSONObject vehicle, String service, String region, int order) {
        container.removeAllViews();
        List<JSONObject> matches = QuoteComparison.results(vehicle.optJSONArray("quotes"), service, region, order);
        if (order == QuoteComparison.BEST_VALUE) {
            label(container, "Nota mínima 4,0 e pelo menos 10 avaliações. O menor preço aparece primeiro.", 14, MUTED, false);
        } else if (order == QuoteComparison.TOP_RATED) {
            label(container, "Mostra propostas com nota e quantidade de avaliações registradas.", 14, MUTED, false);
        }
        if (matches.isEmpty()) {
            label(container, "Nenhuma proposta para os filtros atuais.", 15, MUTED, false);
            return;
        }
        for (JSONObject quote : matches) {
            LinearLayout card = panel(container, PAPER);
            heading(card, quote.optString("shop"), 17);
            label(card, String.format(BR, "R$ %,.2f", quote.optLong("cents") / 100.0), 20, GREEN, true);
            label(card, quote.optString("service") + " • " + quote.optString("region"), 14, MUTED, false);
            label(card, "Inclui: " + quote.optString("includes"), 14, INK, false);
            if (quote.has("rating")) {
                label(card, String.format(BR, "Nota %.1f de 5 • %d avaliações",
                    quote.optDouble("rating"), quote.optInt("reviews")), 14, MUTED, false);
            }
            label(card, "Registrado em " + LocalDate.parse(quote.optString("date")).format(DATE), 13, MUTED, false);
            button(card, "Editar proposta", false, () -> quoteForm(vehicle, quote, "", "",
                () -> renderQuotes(container, vehicle, service, region, order)));
        }
    }

    private void quoteForm(JSONObject vehicle, JSONObject existing, String serviceText, String regionText, Runnable refresh) {
        JSONObject quote = existing == null ? new JSONObject() : existing;
        LinearLayout form = fields();
        EditText shop = input(form, "Nome da oficina", quote.optString("shop"), InputType.TYPE_CLASS_TEXT);
        EditText service = input(form, "Serviço", quote.optString("service", serviceText), InputType.TYPE_CLASS_TEXT);
        EditText region = input(form, "Cidade, bairro ou CEP", quote.optString("region", regionText), InputType.TYPE_CLASS_TEXT);
        EditText amount = input(form, "Valor total em R$",
            existing == null ? "" : String.format(BR, "%.2f", quote.optLong("cents") / 100.0),
            InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText includes = input(form, "O que está incluído (peças, mão de obra e garantia)", quote.optString("includes"),
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        EditText stars = input(form, "Nota de 1 a 5 (opcional)", quote.has("rating") ? quote.optString("rating").replace('.', ',') : "",
            InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText count = input(form, "Quantidade de avaliações (opcional)", quote.optString("reviews"), InputType.TYPE_CLASS_NUMBER);

        dialog(existing == null ? "Registrar orçamento" : "Editar orçamento", form, () -> {
            String shopName = required(shop, "Informe o nome da oficina.");
            String serviceName = required(service, "Informe o serviço orçado.");
            String place = required(region, "Informe a cidade, o bairro ou o CEP.");
            long cents = QuoteComparison.totalInCents(value(amount));
            String coverage = required(includes, "Informe o que o preço inclui.");
            String rating = value(stars).replace(',', '.');
            String reviews = value(count);
            if (!rating.isEmpty() || !reviews.isEmpty()) {
                if (!rating.matches("[1-5]([.][0-9])?") || Double.parseDouble(rating) > 5
                    || !reviews.matches("[0-9]{1,8}") || Integer.parseInt(reviews) == 0) {
                    throw new IllegalArgumentException("Informe a nota de 1 a 5 e a quantidade de avaliações.");
                }
            }
            JSONArray quotes = vehicle.optJSONArray("quotes");
            if (quotes == null) {
                quotes = new JSONArray();
                vehicle.put("quotes", quotes);
            }
            quote.put("shop", shopName).put("service", serviceName).put("region", place)
                .put("cents", cents).put("includes", coverage)
                .put("rating", rating.isEmpty() ? null : Double.valueOf(rating))
                .put("reviews", reviews.isEmpty() ? null : Integer.valueOf(reviews));
            if (existing == null) {
                quote.put("date", LocalDate.now().toString());
                quotes.put(quote);
            }
            storage.edit().putString("quoteRegion", place).apply();
            refresh.run();
        }, existing == null ? null : () -> confirmDelete("Excluir proposta?", "O orçamento dessa oficina será removido.", () -> {
            JSONArray quotes = vehicle.optJSONArray("quotes");
            int index = indexOf(quotes, existing);
            if (index < 0) return;
            quotes.remove(index);
            persist();
            refresh.run();
        }));
    }

    private void requestQuote(JSONObject vehicle, String service) {
        LinearLayout form = fields();
        EditText phone = input(form, "Telefone da oficina com DDI e DDD", "", InputType.TYPE_CLASS_PHONE);
        EditText description = input(form, "Serviço", service, InputType.TYPE_CLASS_TEXT);
        android.app.AlertDialog request = new AlertDialog.Builder(this).setTitle("Pedir orçamento")
            .setView(form).setNegativeButton("Cancelar", null).setPositiveButton("Abrir WhatsApp", null).create();
        request.setOnShowListener(event -> request.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                String number = QuoteComparison.whatsappNumber(value(phone));
                String serviceName = required(description, "Informe o serviço que deseja orçar.");
                String message = "Olá! Gostaria de um orçamento para " + serviceName + " em um "
                    + vehicle.optString("name") + ". Qual o preço total com peças e mão de obra? "
                    + "O que está incluído, qual a garantia e qual o prazo?";
                Uri url = Uri.parse("https://wa.me/").buildUpon().appendPath(number)
                    .appendQueryParameter("text", message).build();
                openQuoteLink(url);
                request.dismiss();
            } catch (IllegalArgumentException error) {
                Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        request.show();
    }

    private void openQuoteLink(Uri url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, url));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "Nenhum app disponível para abrir o link.", Toast.LENGTH_LONG).show();
        }
    }

    private void showHistory(JSONObject item) {
        List<JSONObject> records = sortedServices(item);
        heading(content, "Registros (" + records.size() + ")", 21);
        if (records.isEmpty()) label(panel(content, Color.WHITE), "Nenhuma manutenção registrada.", 15, MUTED, false);
        for (JSONObject service : records) {
            LinearLayout card = panel(content, Color.WHITE);
            label(card, LocalDate.parse(service.optString("date")).format(DATE)
                + "  •  " + km(service.optLong("odometer")), 14, MUTED, false);
            heading(card, service.optString("name"), 18);
            if (service.has("cost")) {
                double cost = Double.parseDouble(service.optString("cost"));
                label(card, String.format(BR, "R$ %,.2f", cost), 16, GREEN, true);
            }
            if (!service.optString("notes").isEmpty()) label(card, service.optString("notes"), 15, MUTED, false);
            button(card, "Editar registro", false, () -> serviceForm(item, service));
            deleteRecordButton(card, item, service);
        }
    }

    private void deleteRecordButton(LinearLayout card, JSONObject vehicle, JSONObject service) {
        Button delete = action("Excluir registro", false, () -> confirmRecordDeletion(vehicle, service));
        delete.setTextColor(RED);
        delete.setBackground(new RippleDrawable(ColorStateList.valueOf(0x229c303a),
            background(0xfffae8ea, 12), null));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(5);
        params.bottomMargin = dp(5);
        card.addView(delete, params);
    }

    private void confirmRecordDeletion(JSONObject vehicle, JSONObject service) {
        String name = service.optString("name");
        String date = LocalDate.parse(service.optString("date")).format(DATE);
        confirmDelete("Excluir registro?", "O registro de " + name + " de " + date
            + " será removido do histórico de " + vehicle.optString("name") + ".", () -> {
                if (removeRecord(vehicle, service)) {
                    persist();
                    Toast.makeText(this, "Registro excluído.", Toast.LENGTH_SHORT).show();
                }
            });
    }

    static boolean removeRecord(JSONObject vehicle, JSONObject service) {
        JSONArray records = vehicle.optJSONArray("records");
        for (int i = 0; i < records.length(); i++) {
            if (records.optJSONObject(i) == service) {
                records.remove(i);
                return true;
            }
        }
        return false;
    }

    private boolean showPhoto(LinearLayout parent, JSONObject item, int height, boolean thumbnail) {
        Bitmap bitmap = VehiclePhotos.load(this, item.optString("id"), thumbnail);
        if (bitmap == null) return false;
        ImageView photo = new ImageView(this);
        photo.setContentDescription("Foto de " + item.optString("name"));
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setBackground(background(PAPER, 12));
        photo.setClipToOutline(true);
        photo.setImageBitmap(bitmap);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(height));
        params.bottomMargin = dp(11);
        parent.addView(photo, params);
        return true;
    }

    private void choosePhoto(JSONObject item) {
        photoVehicle = item.optString("id");
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(picker, PICK_PHOTO);
        } catch (ActivityNotFoundException error) {
            photoVehicle = null;
            Toast.makeText(this, "Seletor de fotos indisponível.", Toast.LENGTH_SHORT).show();
        }
    }

    private void showBackup() {
        LinearLayout form = fields();
        label(form, "Salve os veículos, as fotos e o histórico em um arquivo ZIP.", 15, MUTED, false);
        AlertDialog settings = new AlertDialog.Builder(this).setTitle("Backup e restauração")
            .setView(form).setNegativeButton("Fechar", null).create();
        button(form, "Exportar backup", true, () -> {
            settings.dismiss();
            openBackupPicker(EXPORT_BACKUP);
        });
        button(form, "Restaurar backup", false, () -> {
            settings.dismiss();
            openBackupPicker(IMPORT_BACKUP);
        });
        settings.show();
    }

    private void openBackupPicker(int request) {
        Intent picker = new Intent(request == EXPORT_BACKUP ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(request == EXPORT_BACKUP ? "application/zip" : "*/*");
        if (request == EXPORT_BACKUP) {
            picker.putExtra(Intent.EXTRA_TITLE, "garagem-em-dia-" + LocalDate.now() + ".zip");
        }
        try {
            startActivityForResult(picker, request);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "Seletor de arquivos indisponível.", Toast.LENGTH_LONG).show();
        }
    }

    private void exportBackup(Uri target) {
        AlertDialog working = backupProgress("Exportando backup…");
        GarageBackup.exportTo(this, target, vehicles.toString(), success -> {
            if (isDestroyed() || isFinishing()) return;
            working.dismiss();
            Toast.makeText(this, success ? "Backup exportado." : "Não foi possível salvar o backup completo.",
                Toast.LENGTH_LONG).show();
        });
    }

    private void importBackup(Uri source) {
        String previous = storage.getString("vehicles", "[]");
        AlertDialog working = backupProgress("Restaurando backup…");
        GarageBackup.importFrom(this, source, restored -> {
            if (isDestroyed() || isFinishing()) {
                if (restored != null) GarageBackup.removePhotos(this, restored);
                return;
            }
            working.dismiss();
            if (restored == null || !previous.equals(storage.getString("vehicles", "[]"))) {
                if (restored != null) GarageBackup.removePhotos(this, restored);
                Toast.makeText(this, "Restauração interrompida. Confira o arquivo e tente novamente.",
                    Toast.LENGTH_LONG).show();
                return;
            }
            if (!storage.edit().putString("vehicles", restored.toString()).commit()) {
                storage.edit().putString("vehicles", previous).apply();
                GarageBackup.removePhotos(this, restored);
                Toast.makeText(this, "O celular não conseguiu salvar a restauração.", Toast.LENGTH_LONG).show();
                return;
            }
            GarageBackup.removePhotos(this, vehicles);
            vehicles = restored;
            selected = null;
            historyVisible = false;
            GarageJobService.checkMaintenance(this, vehicles);
            render();
            Toast.makeText(this, "Backup restaurado. Veículos: " + vehicles.length(), Toast.LENGTH_LONG).show();
        });
    }

    private AlertDialog backupProgress(String message) {
        return new AlertDialog.Builder(this).setMessage(message).setCancelable(false).show();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == EXPORT_BACKUP || request == IMPORT_BACKUP) {
            if (result != RESULT_OK || data == null || data.getData() == null) return;
            Uri uri = data.getData();
            if (request == EXPORT_BACKUP) exportBackup(uri);
            else new AlertDialog.Builder(this).setTitle("Restaurar este backup?")
                .setMessage("A restauração substitui os veículos, fotos e histórico atuais por aqueles do arquivo.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Substituir", (dialog, which) -> importBackup(uri)).show();
            return;
        }
        if (request != PICK_PHOTO) return;
        String vehicleId = photoVehicle;
        photoVehicle = null;
        if (result != RESULT_OK || data == null || data.getData() == null || vehicleId == null) return;
        VehiclePhotos.importPhoto(this, vehicleId, data.getData(), success -> {
            if (isDestroyed() || isFinishing()) return;
            if (success) refreshPhoto();
            else Toast.makeText(this, "Não foi possível abrir a foto selecionada.", Toast.LENGTH_LONG).show();
        });
    }

    private void refreshPhoto() {
        if (!isDestroyed() && !isFinishing()) render();
    }

    private String plateSuffix(JSONObject item) {
        String plate = item.optString("plate");
        return plate.isEmpty() ? "" : "  •  " + plate;
    }

    private String km(long value) {
        return String.format(BR, "%,d km", value);
    }

    private static List<JSONObject> sortedServices(JSONObject item) {
        JSONArray records = item.optJSONArray("records");
        List<JSONObject> result = new ArrayList<>();
        for (int i = records.length() - 1; i >= 0; i--) result.add(records.optJSONObject(i));
        result.sort(Comparator.comparing((JSONObject service) -> service.optString("date"))
            .thenComparingLong(service -> service.optLong("odometer")).reversed());
        return result;
    }

    static List<JSONObject> currentSchedules(JSONObject item) {
        List<JSONObject> result = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (JSONObject service : sortedServices(item)) {
            String name = service.optString("name").toLowerCase(BR);
            if (seen.contains(name)) continue;
            seen.add(name);
            if (service.has("nextKm") || !service.optString("nextDate").isEmpty()) result.add(service);
        }
        return result;
    }

    static int severity(JSONObject item, JSONObject service) {
        return severity(item, service, LocalDate.now());
    }

    static int severity(JSONObject item, JSONObject service, LocalDate today) {
        long remaining = service.has("nextKm")
            ? service.optLong("nextKm") - item.optLong("odometer") : Long.MAX_VALUE;
        String value = service.optString("nextDate");
        LocalDate deadline = value.isEmpty() ? LocalDate.MAX : LocalDate.parse(value);
        if (remaining <= 0 || deadline.isBefore(today)) return 2;
        if (remaining <= 500 || !deadline.isAfter(today.plusDays(30))) return 1;
        return 0;
    }

    private interface SaveAction {
        void save() throws JSONException;
    }

    private LinearLayout fields() {
        LinearLayout form = column();
        form.setPadding(dp(20), dp(12), dp(20), dp(16));
        return form;
    }

    private void dialog(String title, LinearLayout form, SaveAction action, Runnable remove) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(title).setView(scroll)
            .setNegativeButton("Cancelar", null).setPositiveButton("Salvar", null);
        if (remove != null) builder.setNeutralButton("Excluir", (d, which) -> remove.run());
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                action.save();
                persist();
                dialog.dismiss();
            } catch (IllegalArgumentException error) {
                Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
            } catch (JSONException error) {
                Toast.makeText(this, "Não foi possível preparar o registro.", Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    private void confirmDelete(String title, String message, Runnable action) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Excluir", (dialog, which) -> action.run()).show();
    }

    private void persist() {
        storage.edit().putString("vehicles", vehicles.toString()).apply();
        GarageJobService.checkMaintenance(this, vehicles);
        render();
    }

    private int indexOf(JSONArray entries, JSONObject item) {
        for (int i = 0; i < entries.length(); i++) {
            if (entries.optJSONObject(i) == item) return i;
        }
        return -1;
    }

    private Spinner choice(LinearLayout parent, String title, String[] options, String current) {
        label(parent, title, 14, MUTED, true);
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        int index = adapter.getPosition(current);
        if (index >= 0) spinner.setSelection(index);
        spinner.setMinimumHeight(dp(48));
        parent.addView(spinner);
        return spinner;
    }

    private EditText input(LinearLayout parent, String title, String current, int kind) {
        TextView caption = label(parent, title, 14, MUTED, true);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setInputType(kind);
        field.setText(current);
        if ((kind & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0) field.setSingleLine(true);
        parent.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private static final class DateField {
        LocalDate date;
        DateField(LocalDate date) {
            this.date = date;
        }
    }

    private DateField dateField(LinearLayout parent, String title, String value, boolean optional) {
        DateField field = new DateField(value.isEmpty() ? null : LocalDate.parse(value));
        TextView caption = label(parent, "", 14, MUTED, true);
        Runnable update = () -> caption.setText(title + "  •  " +
            (field.date == null ? "Sem data" : field.date.format(DATE)));
        update.run();
        button(parent, "Escolher " + title.toLowerCase(BR), false, () -> {
            LocalDate seed = field.date == null ? LocalDate.now() : field.date;
            new DatePickerDialog(this, (picker, year, month, day) -> {
                field.date = LocalDate.of(year, month + 1, day);
                update.run();
            }, seed.getYear(), seed.getMonthValue() - 1, seed.getDayOfMonth()).show();
        });
        if (optional) button(parent, "Limpar próxima data", false, () -> {
            field.date = null;
            update.run();
        });
        return field;
    }

    private String value(EditText input) {
        return input.getText().toString().trim();
    }

    private String required(EditText input, String message) {
        String value = value(input);
        if (value.isEmpty()) throw new IllegalArgumentException(message);
        return value;
    }

    private long odometer(EditText input) {
        String number = value(input);
        if (!number.matches("[0-9]{1,9}")) {
            throw new IllegalArgumentException("Informe a quilometragem em números inteiros (até 9 dígitos).");
        }
        return Long.parseLong(number);
    }

    private void updateOdometer(JSONObject item) {
        LinearLayout form = fields();
        EditText field = input(form, "Leitura de hoje em km", item.optString("odometer"), InputType.TYPE_CLASS_NUMBER);
        dialog("Atualizar hodômetro", form, () -> {
            long mileage = odometer(field);
            validateMileage(item, mileage);
            DrivingForecast.record(item, mileage, LocalDate.now());
        }, null);
    }

    private void validateMileage(JSONObject item, long mileage) {
        for (JSONObject service : sortedServices(item)) {
            if (service.optLong("odometer") > mileage) {
                throw new IllegalArgumentException("A quilometragem atual deve cobrir todos os serviços registrados.");
            }
        }
    }

    private void vehicleForm(JSONObject existing) {
        JSONObject item = existing == null ? new JSONObject() : existing;
        LinearLayout form = fields();
        EditText name = input(form, "Nome do veículo", item.optString("name"), InputType.TYPE_CLASS_TEXT);
        Spinner type = choice(form, "Tipo", TYPES, item.optString("type"));
        EditText plate = input(form, "Placa (opcional)", item.optString("plate"), InputType.TYPE_CLASS_TEXT);
        EditText odometer = input(form, "Quilometragem atual", item.optString("odometer", "0"), InputType.TYPE_CLASS_NUMBER);
        dialog(existing == null ? "Cadastrar veículo" : "Editar veículo", form, () -> {
            String title = required(name, "Informe o nome do veículo.");
            long mileage = odometer(odometer);
            if (existing != null) validateMileage(item, mileage);
            item.put("name", title);
            item.put("type", type.getSelectedItem().toString());
            item.put("plate", value(plate).toUpperCase(BR));
            if (existing == null || item.optLong("odometer") != mileage) {
                DrivingForecast.record(item, mileage, LocalDate.now());
            }
            if (existing == null) {
                item.put("records", new JSONArray());
                item.put("id", java.util.UUID.randomUUID().toString());
                vehicles.put(item);
            }
            selected = item;
            if (existing == null) historyVisible = false;
        }, existing == null ? null : () -> confirmVehicleDeletion(item));
    }

    private void confirmVehicleDeletion(JSONObject vehicle) {
        confirmDelete("Excluir veículo?", "O veículo " + vehicle.optString("name")
            + ", sua foto e todo o histórico dele serão apagados.", () -> deleteVehicle(vehicle));
    }

    private void deleteVehicle(JSONObject vehicle) {
        JSONArray remaining = withoutVehicle(vehicles, vehicle);
        if (remaining.length() == vehicles.length()) return;

        String previous = vehicles.toString();
        if (!storage.edit().putString("vehicles", remaining.toString()).commit()) {
            storage.edit().putString("vehicles", previous).apply();
            Toast.makeText(this, "Não foi possível excluir o veículo.", Toast.LENGTH_LONG).show();
            return;
        }

        VehiclePhotos.remove(this, vehicle.optString("id"), null);
        vehicles = remaining;
        selected = null;
        historyVisible = false;
        GarageJobService.checkMaintenance(this, vehicles);
        render();
        Toast.makeText(this, "Veículo excluído.", Toast.LENGTH_SHORT).show();
    }

    static JSONArray withoutVehicle(JSONArray vehicles, JSONObject vehicle) {
        JSONArray remaining = new JSONArray();
        for (int i = 0; i < vehicles.length(); i++) {
            JSONObject item = vehicles.optJSONObject(i);
            if (item != vehicle) remaining.put(item);
        }
        return remaining;
    }

    private void serviceForm(JSONObject item, JSONObject existing) {
        serviceForm(item, existing, null);
    }

    private void serviceForm(JSONObject item, JSONObject existing, JSONObject previousService) {
        JSONObject service = existing == null ? new JSONObject() : existing;
        JSONArray records = item.optJSONArray("records");
        LinearLayout form = fields();
        JSONObject initial = previousService == null ? service : previousService;
        String initialCategory = initial.optString("category", initial.optString("name"));
        boolean known = initialCategory.isEmpty() || java.util.Arrays.asList(SERVICES).contains(initialCategory);
        Spinner category = choice(form, "Serviço", SERVICES, known ? initialCategory : SERVICES[SERVICES.length - 1]);
        EditText custom = input(form, "Nome para outro serviço",
            known ? initial.optString("custom", initial.optString("name")) : initial.optString("name"),
            InputType.TYPE_CLASS_TEXT);
        category.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                boolean other = position == SERVICES.length - 1;
                int visibility = other ? View.VISIBLE : View.GONE;
                custom.setVisibility(visibility);
                form.getChildAt(form.indexOfChild(custom) - 1).setVisibility(visibility);
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        DateField date = dateField(form, "Data do serviço", service.optString("date", LocalDate.now().toString()), false);
        EditText odometer = input(form, "Quilometragem no serviço",
            service.optString("odometer", item.optString("odometer")), InputType.TYPE_CLASS_NUMBER);
        EditText cost = input(form, "Valor em reais (opcional)", service.optString("cost").replace('.', ','),
            InputType.TYPE_CLASS_TEXT);
        heading(form, "Próximo vencimento", 18);
        label(form, existing == null
            ? "Deixe os intervalos em branco para reutilizar os do último serviço igual. Use 0 para desativar."
            : "Use 0 ou deixe em branco para desativar um intervalo.", 14, MUTED, false);
        EditText intervalMonths = input(form, "Repetir a cada quantos meses?", service.optString("intervalMonths"),
            InputType.TYPE_CLASS_NUMBER);
        EditText intervalKm = input(form, "Repetir a cada quantos km?", service.optString("intervalKm"),
            InputType.TYPE_CLASS_NUMBER);
        DateField next = dateField(form, "Próxima data manual", service.optBoolean("autoDate") ? "" : service.optString("nextDate"), true);
        EditText nextKm = input(form, "Próximo hodômetro manual (opcional)",
            service.optBoolean("autoKm") ? "" : service.optString("nextKm"), InputType.TYPE_CLASS_NUMBER);
        label(form, "Um prazo manual tem prioridade neste registro.", 14, MUTED, false);
        EditText notes = input(form, "Observações (opcional)", service.optString("notes"),
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        dialog(existing == null ? "Registrar manutenção" : "Editar manutenção", form, () -> {
            String categoryName = category.getSelectedItem().toString();
            boolean other = category.getSelectedItemPosition() == SERVICES.length - 1;
            String name = other ? required(custom, "Informe o nome do serviço.") : categoryName;
            if (date.date.isAfter(LocalDate.now())) throw new IllegalArgumentException("Use uma data de serviço que já ocorreu.");
            if (next.date != null && !next.date.isAfter(date.date)) {
                throw new IllegalArgumentException("A próxima data deve ser posterior à data do serviço.");
            }
            long mileage = odometer(odometer);
            JSONObject previous = new JSONObject();
            if (existing == null) {
                for (JSONObject record : sortedServices(item)) {
                    if (record.optString("name").equalsIgnoreCase(name) &&
                        !LocalDate.parse(record.optString("date")).isAfter(date.date)) {
                        previous = record;
                        break;
                    }
                }
            }
            long months = Recurrence.interval(value(intervalMonths), previous.optLong("intervalMonths"), Recurrence.MAX_MONTHS);
            long repeatKm = Recurrence.interval(value(intervalKm), previous.optLong("intervalKm"), Recurrence.MAX_KM);
            LocalDate nextDate = Recurrence.nextDate(date.date, next.date, months);
            Long manualMileage = value(nextKm).isEmpty() ? null : odometer(nextKm);
            Long nextMileage = Recurrence.nextMileage(mileage, manualMileage, repeatKm);
            if (nextMileage != null && nextMileage <= mileage) {
                throw new IllegalArgumentException("A próxima quilometragem deve ser maior que a do serviço.");
            }
            String amount = value(cost);
            if (!amount.isEmpty() && !amount.matches("[0-9]{1,9}([,.][0-9]{1,2})?")) {
                throw new IllegalArgumentException("Informe o valor no formato 150,00, sem separador de milhar.");
            }
            service.put("category", categoryName);
            service.put("name", name);
            service.put("custom", other ? name : "");
            service.put("date", date.date.toString());
            service.put("odometer", mileage);
            service.put("cost", amount.isEmpty() ? null : amount.replace(',', '.'));
            service.put("nextDate", nextDate == null ? "" : nextDate.toString());
            service.put("nextKm", nextMileage);
            service.put("intervalMonths", months == 0 ? null : Long.valueOf(months));
            service.put("intervalKm", repeatKm == 0 ? null : Long.valueOf(repeatKm));
            service.put("autoDate", next.date == null && nextDate != null);
            service.put("autoKm", manualMileage == null && nextMileage != null);
            service.put("notes", value(notes));
            item.put("odometer", Math.max(item.optLong("odometer"), mileage));
            if (existing == null) records.put(service);
            historyVisible = true;
        }, existing == null ? null : () -> confirmRecordDeletion(item, service));
    }
}
