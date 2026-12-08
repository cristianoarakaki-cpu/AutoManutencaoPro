package br.com.garagememdia;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

final class QuoteComparison {
    static final int LOWEST_PRICE = 0;
    static final int TOP_RATED = 1;
    static final int BEST_VALUE = 2;
    static final double MIN_RATING = 4.0;
    static final int MIN_REVIEWS = 10;

    private QuoteComparison() {}

    static long totalInCents(String amount) {
        if (!amount.matches("[0-9]{1,9}([,.][0-9]{1,2})?")) {
            throw new IllegalArgumentException("Informe o valor total como 250,00, sem separador de milhar.");
        }
        long cents = new BigDecimal(amount.replace(',', '.')).movePointRight(2).longValueExact();
        if (cents <= 0) throw new IllegalArgumentException("O valor do orçamento deve ser maior que zero.");
        return cents;
    }

    static String whatsappNumber(String value) {
        String number = value.replaceAll("[+() .-]", "");
        if (!number.matches("[1-9][0-9]{9,14}")) {
            throw new IllegalArgumentException("Informe o telefone com DDI e DDD. Exemplo: 5567999999999.");
        }
        return number;
    }

    static List<JSONObject> results(JSONArray quotes, String service, String region, int order) {
        List<JSONObject> result = new ArrayList<>();
        if (quotes == null) return result;
        String serviceFilter = normalize(service);
        String regionFilter = normalize(region);
        for (int i = 0; i < quotes.length(); i++) {
            JSONObject quote = quotes.optJSONObject(i);
            if (quote == null || quote.optLong("cents", 0) <= 0
                || !normalize(quote.optString("service")).contains(serviceFilter)
                || !normalize(quote.optString("region")).contains(regionFilter)) continue;
            double rating = quote.optDouble("rating", -1);
            int reviews = quote.optInt("reviews");
            if (order == TOP_RATED && !(rating > 0 && rating <= 5 && reviews > 0)) continue;
            if (order == BEST_VALUE && !(rating >= MIN_RATING && rating <= 5 && reviews >= MIN_REVIEWS)) continue;
            result.add(quote);
        }
        Comparator<JSONObject> price = Comparator.comparingLong(quote -> quote.optLong("cents"));
        Comparator<JSONObject> rating = Comparator.comparingDouble((JSONObject quote) -> quote.optDouble("rating", -1))
            .reversed().thenComparing(Comparator.comparingInt((JSONObject quote) -> quote.optInt("reviews")).reversed());
        result.sort(order == TOP_RATED ? rating.thenComparing(price) : price.thenComparing(rating));
        return result;
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "");
    }
}
