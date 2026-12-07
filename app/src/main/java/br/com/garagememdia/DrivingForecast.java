package br.com.garagememdia;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

final class DrivingForecast {
    private static final String READINGS = "mileageReadings";
    private static final int MIN_DAYS = 7;
    private static final int WINDOW_DAYS = 90;
    private static final int MAX_READING_AGE = 30;
    private static final int MAX_FORECAST_DAYS = 365;

    private DrivingForecast() {}

    static void record(JSONObject vehicle, long mileage, LocalDate date) throws JSONException {
        JSONArray history = vehicle.optJSONArray(READINGS);
        JSONArray updated = new JSONArray();
        if (history != null && mileage >= vehicle.optLong("odometer")) {
            for (int i = 0; i < history.length(); i++) {
                JSONObject reading = history.optJSONObject(i);
                LocalDate observed = dateOf(reading);
                if (observed != null && observed.isBefore(date) && !observed.isBefore(date.minusDays(WINDOW_DAYS))) {
                    updated.put(reading);
                }
            }
        }
        updated.put(new JSONObject().put("date", date.toString()).put("km", mileage));
        vehicle.put(READINGS, updated);
        vehicle.put("odometer", mileage);
    }

    static LocalDate estimate(JSONObject vehicle, long limit, LocalDate today) {
        JSONArray history = vehicle.optJSONArray(READINGS);
        long current = vehicle.optLong("odometer");
        if (history == null || history.length() < 2 || limit <= current) return null;
        JSONObject latest = history.optJSONObject(history.length() - 1);
        LocalDate lastDate = dateOf(latest);
        if (lastDate == null || lastDate.isAfter(today) || lastDate.isBefore(today.minusDays(MAX_READING_AGE))
            || latest.optLong("km", -1) != current) return null;

        for (int i = 0; i < history.length() - 1; i++) {
            JSONObject previous = history.optJSONObject(i);
            LocalDate firstDate = dateOf(previous);
            if (firstDate == null || firstDate.isBefore(lastDate.minusDays(WINDOW_DAYS))) continue;
            long elapsed = ChronoUnit.DAYS.between(firstDate, lastDate);
            long firstMileage = previous.optLong("km", -1);
            long travelled = current - firstMileage;
            if (elapsed < MIN_DAYS || firstMileage < 0 || travelled <= 0) continue;

            long distance = limit - current;
            long days = (distance * elapsed + travelled - 1) / travelled;
            if (days > MAX_FORECAST_DAYS) return null;
            LocalDate estimate = lastDate.plusDays(days);
            return estimate.isBefore(today) ? today : estimate;
        }
        return null;
    }

    private static LocalDate dateOf(JSONObject reading) {
        if (reading == null) return null;
        try {
            return LocalDate.parse(reading.optString("date"));
        } catch (DateTimeException error) {
            return null;
        }
    }
}
