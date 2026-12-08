package br.com.garagememdia;

import java.text.Normalizer;
import java.util.Locale;

final class MapsQuotes {
    static final String PACKAGE = "com.google.android.apps.maps";

    private MapsQuotes() {}

    static String formatRegion(String region) {
        String place = region.trim();
        if (!place.matches("[0-9]{5}[- ]?[0-9]{3}")) return place;
        String digits = place.replaceAll("[- ]", "");
        return digits.substring(0, 5) + "-" + digits.substring(5);
    }

    static String searchQuery(String type, String service, String region) {
        String normalized = Normalizer.normalize(service.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").replace('-', ' ');
        String category;
        if ("Moto".equals(type)) {
            category = "oficinas de motos";
        } else if ("Caminhão".equals(type) || "Ônibus".equals(type)) {
            category = normalized.contains("ar condicionado") ? "ar-condicionado para veículos pesados" : "oficinas de veículos pesados";
        } else {
            category = normalized.contains("ar condicionado") ? "ar-condicionado automotivo" : "oficinas mecânicas";
        }
        return category + " perto de " + formatRegion(region);
    }

    static String question(String type, String service, String region) {
        String purpose = service.trim().isEmpty() ? "manutenção" : service.trim();
        return "Quais oficinas perto de " + formatRegion(region) + " fazem " + purpose
            + " para " + type.toLowerCase(Locale.ROOT)
            + "? Priorize boas avaliações recentes, indique a quantidade de avaliações e mostre telefone ou link para pedir orçamento.";
    }
}
