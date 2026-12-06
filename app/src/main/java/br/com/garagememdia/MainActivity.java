package br.com.garagememdia;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    static final String SHOW_UPDATES = "showUpdates";
    private static final int DARK = 0xff123f35;
    private static final int GREEN = 0xff116952;
    private static final int INK = 0xff182c26;
    private static final int MUTED = 0xff50665c;
    private static final int PAPER = 0xfff2f6f3;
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
    }

    @Override
    public void onBackPressed() {
        if (selected != null) {
            selected = null;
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

    private void button(LinearLayout parent, String title, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextColor(primary ? Color.WHITE : DARK);
        button.setBackgroundTintList(ColorStateList.valueOf(primary ? GREEN : 0xffdcece3));
        button.setMinHeight(dp(48));
        button.setOnClickListener(view -> action.run());
        parent.addView(button, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout panel(LinearLayout parent, int color) {
        LinearLayout card = column();
        card.setPadding(dp(18), dp(16), dp(18), dp(14));
        card.setBackground(background(color, 20));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(13);
        parent.addView(card, params);
        return card;
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PAPER);
        content = column();
        content.setPadding(dp(18), dp(18), dp(18), dp(24));
        scroll.addView(content);
        setContentView(scroll);
        if (selected == null) garage(); else vehicle();
    }

    private void garage() {
        LinearLayout hero = panel(content, DARK);
        label(hero, "GARAGEM EM DIA", 13, 0xffb8f4d9, true);
        label(hero, "Meus veículos", 32, Color.WHITE, true);
        label(hero, "Manutenções e próximos vencimentos", 16, 0xffdeefe8, false);
        button(content, "Cadastrar veículo", true, () -> vehicleForm(null));
        button(content, "Configurar notificações", false, this::configureNotifications);
        button(content, "Atualizações do app", false, this::showUpdateSettings);
        if (vehicles.length() == 0) {
            LinearLayout empty = panel(content, Color.WHITE);
            label(empty, "Sua garagem está vazia", 19, INK, true);
            label(empty, "Cadastre um veículo para registrar a primeira manutenção.", 15, MUTED, false);
        }
        for (int i = 0; i < vehicles.length(); i++) {
            JSONObject item = vehicles.optJSONObject(i);
            LinearLayout card = panel(content, Color.WHITE);
            label(card, item.optString("type") + "  •  " + km(item.optLong("odometer")), 14, MUTED, false);
            label(card, item.optString("name"), 23, INK, true);
            int alerts = 0;
            for (JSONObject service : currentSchedules(item)) {
                if (severity(item, service) > 0) alerts++;
            }
            if (alerts > 0) label(card, alerts == 1 ? "1 serviço exige atenção" :
                alerts + " serviços exigem atenção", 14, 0xff8c4300, true);
            button(card, "Ver manutenções", false, () -> {
                selected = item;
                render();
            });
        }
    }

    private void vehicle() {
        JSONObject item = selected;
        button(content, "Voltar para a garagem", false, () -> onBackPressed());
        LinearLayout hero = panel(content, DARK);
        label(hero, item.optString("type"), 14, 0xffb8f4d9, true);
        label(hero, item.optString("name"), 29, Color.WHITE, true);
        label(hero, km(item.optLong("odometer")) + plateSuffix(item), 17, 0xffdeefe8, false);
        button(content, "Registrar manutenção", true, () -> serviceForm(item, null));
        button(content, "Editar veículo e quilometragem", false, () -> vehicleForm(item));

        label(content, "Próximas manutenções", 22, INK, true);
        List<JSONObject> schedules = currentSchedules(item);
        schedules.sort(Comparator.comparingInt((JSONObject service) -> severity(item, service)).reversed());
        if (schedules.isEmpty()) {
            label(panel(content, Color.WHITE), "Defina a próxima data ou quilometragem ao registrar um serviço.", 15, MUTED, false);
        }
        for (JSONObject service : schedules) {
            LinearLayout card = panel(content, Color.WHITE);
            int severity = severity(item, service);
            label(card, service.optString("name"), 18, INK, true);
            String date = service.optString("nextDate");
            if (!date.isEmpty()) label(card, LocalDate.parse(date).format(DATE), 15, MUTED, false);
            if (service.has("nextKm")) label(card, km(service.optLong("nextKm")), 15, MUTED, false);
            String status = severity == 2 ? "Vencida" : severity == 1 ? "Vence em breve" : "Em dia";
            label(card, status, 14, severity == 2 ? 0xffa4262c : severity == 1 ? 0xff8c4300 : GREEN, true);
        }

        label(content, "Histórico", 22, INK, true);
        List<JSONObject> records = sortedServices(item);
        if (records.isEmpty()) label(panel(content, Color.WHITE), "Nenhuma manutenção registrada.", 15, MUTED, false);
        for (JSONObject service : records) {
            LinearLayout card = panel(content, Color.WHITE);
            label(card, service.optString("name"), 18, INK, true);
            label(card, LocalDate.parse(service.optString("date")).format(DATE)
                + "  •  " + km(service.optLong("odometer")), 15, MUTED, false);
            if (service.has("cost")) {
                double cost = Double.parseDouble(service.optString("cost"));
                label(card, String.format(BR, "R$ %,.2f", cost), 15, INK, false);
            }
            if (!service.optString("notes").isEmpty()) label(card, service.optString("notes"), 15, MUTED, false);
            button(card, "Editar registro", false, () -> serviceForm(item, service));
        }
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
        long remaining = service.has("nextKm")
            ? service.optLong("nextKm") - item.optLong("odometer") : Long.MAX_VALUE;
        LocalDate today = LocalDate.now();
        String value = service.optString("nextDate");
        LocalDate deadline = value.isEmpty() ? LocalDate.MAX : LocalDate.parse(value);
        if (remaining <= 0 || !deadline.isAfter(today)) return 2;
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
            .setPositiveButton("Excluir", (dialog, which) -> {
                action.run();
                persist();
            }).show();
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
            for (JSONObject service : existing == null ? new ArrayList<JSONObject>() : sortedServices(item)) {
                if (service.optLong("odometer") > mileage) {
                    throw new IllegalArgumentException("A quilometragem atual deve cobrir todos os serviços registrados.");
                }
            }
            item.put("name", title);
            item.put("type", type.getSelectedItem().toString());
            item.put("plate", value(plate).toUpperCase(BR));
            item.put("odometer", mileage);
            if (existing == null) {
                item.put("records", new JSONArray());
                item.put("id", java.util.UUID.randomUUID().toString());
                vehicles.put(item);
            }
            selected = item;
        }, existing == null ? null : () -> confirmDelete("Excluir veículo?", "O histórico deste veículo também será excluído.", () -> {
            vehicles.remove(indexOf(vehicles, item));
            selected = null;
        }));
    }

    private void serviceForm(JSONObject item, JSONObject existing) {
        JSONObject service = existing == null ? new JSONObject() : existing;
        JSONArray records = item.optJSONArray("records");
        LinearLayout form = fields();
        Spinner category = choice(form, "Serviço", SERVICES, service.optString("category"));
        EditText custom = input(form, "Nome para outro serviço", service.optString("custom"), InputType.TYPE_CLASS_TEXT);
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
        DateField next = dateField(form, "Próxima data", service.optString("nextDate"), true);
        EditText nextKm = input(form, "Próxima quilometragem (opcional)", service.optString("nextKm"),
            InputType.TYPE_CLASS_NUMBER);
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
            Long nextMileage = value(nextKm).isEmpty() ? null : odometer(nextKm);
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
            service.put("nextDate", next.date == null ? "" : next.date.toString());
            service.put("nextKm", nextMileage);
            service.put("notes", value(notes));
            item.put("odometer", Math.max(item.optLong("odometer"), mileage));
            if (existing == null) records.put(service);
        }, existing == null ? null : () -> confirmDelete("Excluir manutenção?", "Este registro será removido do histórico.",
            () -> records.remove(indexOf(records, service))));
    }
}
