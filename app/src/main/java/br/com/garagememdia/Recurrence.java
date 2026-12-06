package br.com.garagememdia;

import java.time.LocalDate;

final class Recurrence {
    static final int MAX_MONTHS = 1200;
    static final long MAX_KM = 999_999_999L;

    private Recurrence() {}

    static long interval(String input, long previous, long limit) {
        if (input.isEmpty()) return previous;
        if (!input.matches("[0-9]{1,9}") || Long.parseLong(input) > limit) {
            throw new IllegalArgumentException("Informe um intervalo inteiro entre 0 e " + limit + ".");
        }
        return Long.parseLong(input);
    }

    static LocalDate nextDate(LocalDate serviceDate, LocalDate manual, long months) {
        return manual != null ? manual : months > 0 ? serviceDate.plusMonths(months) : null;
    }

    static Long nextMileage(long mileage, Long manual, long interval) {
        if (manual != null) return manual;
        if (interval == 0) return null;
        long next = mileage + interval;
        if (next > MAX_KM) throw new IllegalArgumentException("O próximo hodômetro ultrapassa 999.999.999 km.");
        return next;
    }
}
