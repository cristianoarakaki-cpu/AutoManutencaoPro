package br.com.garagememdia;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class GarageBackup {
    private static final String DATA_FILE = "garagem.json";
    private static final int DATA_LIMIT = 8 * 1024 * 1024;
    private static final int PHOTO_LIMIT = 3 * 1024 * 1024;
    private static final long ALL_PHOTOS_LIMIT = 160L * 1024 * 1024;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface ExportResult { void done(boolean success); }
    interface ImportResult { void done(JSONArray vehicles); }

    private GarageBackup() {}

    static void exportTo(Context context, Uri uri, String snapshot, ExportResult callback) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            boolean saved = false;
            try (OutputStream output = app.getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IOException("Arquivo indisponível");
                write(app, output, new JSONArray(snapshot));
                saved = true;
            } catch (IOException | JSONException | RuntimeException error) {
                Log.w("GaragemEmDia", "Falha ao exportar backup", error);
            }
            boolean result = saved;
            MAIN.post(() -> callback.done(result));
        });
    }

    static void importFrom(Context context, Uri uri, ImportResult callback) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            JSONArray restored = null;
            try (InputStream input = app.getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException("Arquivo indisponível");
                restored = read(app, input);
            } catch (IOException | JSONException | RuntimeException error) {
                if (restored != null) deletePhotos(app, restored);
                restored = null;
                Log.w("GaragemEmDia", "Falha ao validar backup", error);
            }
            JSONArray result = restored;
            MAIN.post(() -> callback.done(result));
        });
    }

    static void removePhotos(Context context, JSONArray vehicles) {
        Context app = context.getApplicationContext();
        IO.execute(() -> deletePhotos(app, vehicles));
    }

    private static void deletePhotos(Context app, JSONArray vehicles) {
        for (int i = 0; i < vehicles.length(); i++) {
            VehiclePhotos.file(app, vehicles.optJSONObject(i).optString("id")).delete();
        }
    }

    private static void write(Context app, OutputStream target, JSONArray vehicles) throws IOException, JSONException {
        JSONArray photos = new JSONArray();
        for (int i = 0; i < vehicles.length(); i++) {
            String id = vehicles.getJSONObject(i).getString("id");
            if (VehiclePhotos.file(app, id).getBaseFile().isFile()) photos.put(id);
        }
        byte[] json = new JSONObject().put("format", 1).put("vehicles", vehicles).put("photos", photos)
            .toString().getBytes(StandardCharsets.UTF_8);
        if (json.length > DATA_LIMIT) throw new IOException("Histórico acima do limite do backup");
        try (ZipOutputStream zip = new ZipOutputStream(target)) {
            zip.putNextEntry(new ZipEntry(DATA_FILE));
            zip.write(json);
            zip.closeEntry();
            long photoBytes = 0;
            for (int i = 0; i < photos.length(); i++) {
                String id = photos.getString(i);
                byte[] image;
                try (InputStream input = VehiclePhotos.file(app, id).openRead()) {
                    image = bounded(input, PHOTO_LIMIT);
                }
                photoBytes += image.length;
                if (photoBytes > ALL_PHOTOS_LIMIT) throw new IOException("Fotos acima do limite do backup");
                zip.putNextEntry(new ZipEntry("photos/" + id + ".jpg"));
                zip.write(image);
                zip.closeEntry();
            }
        }
    }

    private static JSONArray read(Context app, InputStream source) throws IOException, JSONException {
        JSONArray restored = null;
        try (ZipInputStream zip = new ZipInputStream(source)) {
            ZipEntry entry = zip.getNextEntry();
            if (entry == null || !DATA_FILE.equals(entry.getName())) throw new IOException("Backup desconhecido");
            JSONObject header = new JSONObject(new String(bounded(zip, DATA_LIMIT), StandardCharsets.UTF_8));
            if (header.getInt("format") != 1) throw new IOException("Formato incompatível");
            JSONArray vehicles = header.getJSONArray("vehicles");
            Map<String, String> photoTargets = new HashMap<>();
            for (int i = 0; i < vehicles.length(); i++) {
                JSONObject vehicle = vehicles.getJSONObject(i);
                validateVehicle(vehicle);
                String oldId = vehicle.getString("id");
                String id = UUID.randomUUID().toString();
                if (photoTargets.put("photos/" + oldId + ".jpg", id) != null) {
                    throw new IOException("Veículo duplicado");
                }
                vehicle.put("id", id);
            }
            JSONArray photos = header.getJSONArray("photos");
            Set<String> expected = new HashSet<>();
            for (int i = 0; i < photos.length(); i++) {
                String name = "photos/" + photos.getString(i) + ".jpg";
                if (!photoTargets.containsKey(name) || !expected.add(name)) throw new IOException("Lista de fotos inválida");
            }
            restored = vehicles;
            long photoBytes = 0;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                String id = photoTargets.get(name);
                if (id == null || !expected.remove(name)) throw new IOException("Foto inesperada no backup");
                byte[] photo = bounded(zip, PHOTO_LIMIT);
                photoBytes += photo.length;
                if (photoBytes > ALL_PHOTOS_LIMIT) throw new IOException("Fotos acima do limite do backup");
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(photo, 0, photo.length, options);
                if (!"image/jpeg".equals(options.outMimeType) || options.outWidth < 1 || options.outHeight < 1
                    || options.outWidth > 1200 || options.outHeight > 1200) {
                    throw new IOException("Foto inválida no backup");
                }
                AtomicFile file = VehiclePhotos.file(app, id);
                java.io.FileOutputStream output = file.startWrite();
                try {
                    output.write(photo);
                    file.finishWrite(output);
                } catch (IOException error) {
                    file.failWrite(output);
                    throw error;
                }
            }
            if (!expected.isEmpty()) throw new IOException("Backup incompleto");
            return restored;
        } catch (IOException | JSONException | RuntimeException error) {
            if (restored != null) deletePhotos(app, restored);
            throw error;
        }
    }

    private static void validateVehicle(JSONObject vehicle) throws IOException, JSONException {
        if (!vehicle.getString("id").matches("[a-f0-9-]{36}") || vehicle.getString("name").trim().isEmpty()) {
            throw new IOException("Veículo inválido");
        }
        vehicle.getString("type");
        long mileage = number(vehicle, "odometer", Recurrence.MAX_KM);
        JSONArray history = vehicle.getJSONArray("records");
        for (int i = 0; i < history.length(); i++) {
            JSONObject service = history.getJSONObject(i);
            if (service.getString("name").trim().isEmpty()) throw new IOException("Serviço inválido");
            LocalDate date = LocalDate.parse(service.getString("date"));
            long serviceKm = number(service, "odometer", mileage);
            if (service.has("nextKm") && number(service, "nextKm", Recurrence.MAX_KM) <= serviceKm) {
                throw new IOException("Quilometragem do serviço inválida");
            }
            String next = service.optString("nextDate");
            if (!next.isEmpty() && !LocalDate.parse(next).isAfter(date)) throw new IOException("Prazo inválido");
            if (service.has("cost") && !service.getString("cost").matches("[0-9]{1,9}(\\.[0-9]{1,2})?")) {
                throw new IOException("Custo inválido");
            }
            if (service.has("intervalMonths")) number(service, "intervalMonths", Recurrence.MAX_MONTHS);
            if (service.has("intervalKm")) number(service, "intervalKm", Recurrence.MAX_KM);
        }
        if (vehicle.has("quotes")) {
            JSONArray quotes = vehicle.getJSONArray("quotes");
            for (int i = 0; i < quotes.length(); i++) {
                JSONObject quote = quotes.getJSONObject(i);
                for (String field : new String[]{"shop", "service", "region", "includes"}) {
                    if (quote.getString(field).trim().isEmpty()) throw new IOException("Orçamento inválido");
                }
                LocalDate.parse(quote.getString("date"));
                long cents = quote.getLong("cents");
                if (cents <= 0 || cents > 99_999_999_999L) throw new IOException("Valor de orçamento inválido");
                if (quote.has("rating") || quote.has("reviews")) {
                    double rating = quote.getDouble("rating");
                    if (!(rating >= 1 && rating <= 5) || number(quote, "reviews", 99_999_999L) == 0) {
                        throw new IOException("Avaliação de oficina inválida");
                    }
                }
            }
        }
    }

    private static long number(JSONObject data, String field, long max) throws IOException, JSONException {
        String raw = data.getString(field);
        if (!raw.matches("[0-9]{1,9}") || Long.parseLong(raw) > max) throw new IOException("Número inválido");
        return Long.parseLong(raw);
    }

    private static byte[] bounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (data.size() + count > limit) throw new IOException("Arquivo acima do limite");
            data.write(buffer, 0, count);
        }
        return data.toByteArray();
    }
}
