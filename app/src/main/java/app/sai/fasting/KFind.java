package app.sai.fasting;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read-only client for the Korean MFDS food nutrient database. Call from a worker thread. */
public final class KFind {
    private static final String BASE = "https://various.foodsafetykorea.go.kr/nutrient/general/food/";
    private static final int PAGE_SIZE = 20;
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final Pattern HIGHLIGHT = Pattern.compile("(?i)</?(?:em|b|strong|mark|span)\\b[^>]*>");
    private static final Pattern ENTITY = Pattern.compile("&(#(?:[xX][0-9A-Fa-f]{1,6}|[0-9]{1,7})|amp|lt|gt|quot|apos|nbsp|middot);");
    private static final Pattern BASIS = Pattern.compile(
            "(?i)<dt\\b[^>]*>\\s*영양성분\\s*함량\\s*기준량\\s*</dt>\\s*<dd\\b[^>]*>([^<]*)</dd>");
    private static final Pattern ENERGY_CELL = Pattern.compile(
            "(?i)<span\\b[^>]*>\\s*(?:<i\\b[^>]*>[^<]*</i>\\s*)?에너지\\s*</span>"
            + "\\s*<span\\b[^>]*>\\s*(?:<i\\b[^>]*>[^<]*</i>\\s*)?([^<]*)</span>");
    private static final String NUMBER = "((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]+)?)";
    private static final Pattern QUANTITY = Pattern.compile(NUMBER + "\\s*(mg|g|kg|ml|l)", Pattern.CASE_INSENSITIVE);
    private static final Pattern KCAL = Pattern.compile(NUMBER + "\\s*kcal", Pattern.CASE_INSENSITIVE);

    private KFind() {}

    public static final class Hit {
        public final String name;
        public final String description;
        public final String sourceUrl;

        private Hit(String name, String description, String sourceUrl) {
            this.name = name;
            this.description = description;
            this.sourceUrl = sourceUrl;
        }
    }

    public static final class Page {
        public final List<Hit> hits;
        public final boolean hasNext;
        public final int total;

        private Page(List<Hit> hits, boolean hasNext, int total) {
            this.hits = Collections.unmodifiableList(hits);
            this.hasNext = hasNext;
            this.total = total;
        }
    }

    public static final class Reference {
        public final double quantity;
        public final double kcal;
        public final String unit;

        private Reference(double quantity, double kcal, String unit) {
            this.quantity = quantity;
            this.kcal = kcal;
            this.unit = unit;
        }
    }

    public static Page search(String query, int page) throws IOException {
        if (query == null || query.trim().isEmpty() || page < 1) {
            throw new IOException("식품명과 검색 페이지를 확인해 주세요.");
        }
        String url = BASE + "listJson.do?searchText=" + encode(query.trim())
                + "&dbGrpCm=A&searchDetailMode=all&searchOrderby=CAL&pagesize=" + PAGE_SIZE
                + "&pagenum=" + page + "&searchThrs=N";
        return parsePage(read(url), page);
    }

    static Page parsePage(String response, int page) throws IOException {
        try {
            JSONObject result = new JSONObject(response).getJSONObject("returnMap");
            int total = result.getJSONObject("cntMap").getInt("totalCnt");
            JSONArray rows = result.getJSONArray("dataList");
            List<Hit> hits = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                String officialName = field(row, "foodNmKr");
                String name = field(row, "orderNm");
                if (name.isEmpty()) name = officialName;
                String code = field(row, "foodCd");
                if (name.isEmpty() || code.isEmpty()) continue;

                LinkedHashSet<String> parts = new LinkedHashSet<>();
                Collections.addAll(parts, field(row, "makerNm"), officialName, field(row, "foodOrNm"),
                        field(row, "groupNm"), field(row, "nationNm"));
                String month = field(row, "samplingMonthCd");
                String region = field(row, "samplingRegionCd");
                if (!month.isEmpty() && !month.equals("AVG")) parts.add(field(row, "samplingMonthName"));
                if (!region.isEmpty() && !region.equals("ZZ")) parts.add(field(row, "samplingRegionName"));
                parts.remove("");
                parts.remove(name);
                String source = BASE + "detail.do?searchFoodCd=" + encode(code)
                        + "&searchMonthCd=" + encode(month) + "&searchRegionCd=" + encode(region);
                hits.add(new Hit(name, String.join(" · ", parts), source));
            }
            if (rows.length() > 0 && hits.isEmpty()) throw new IOException("식품 검색 결과를 읽을 수 없어요.");
            return new Page(hits, rows.length() > 0 && (long) page * PAGE_SIZE < total, total);
        } catch (JSONException e) {
            throw new IOException("식품 검색 결과를 읽을 수 없어요.", e);
        }
    }

    public static Reference detail(Hit hit) throws IOException {
        return parseReference(read(hit.sourceUrl));
    }

    static Reference parseReference(String html) throws IOException {
        // The site's hidden accessibility label says 100g even for mL products.
        // The metadata gives the actual basis. The first energy cell contains its kcal.
        Matcher basis = BASIS.matcher(html);
        Matcher cell = ENERGY_CELL.matcher(html);
        if (!basis.find() || !cell.find()) throw missingReference();
        Matcher quantity = QUANTITY.matcher(normalizeNumberText(basis.group(1)));
        Matcher energy = KCAL.matcher(normalizeNumberText(cell.group(1)));
        if (!quantity.matches() || !energy.matches()) throw missingReference();

        double amount = Double.parseDouble(quantity.group(1).replace(",", ""));
        double kcal = Double.parseDouble(energy.group(1).replace(",", ""));
        String sourceUnit = quantity.group(2);
        if (sourceUnit.equalsIgnoreCase("mg")) amount /= 1000;
        if (sourceUnit.equalsIgnoreCase("kg") || sourceUnit.equalsIgnoreCase("l")) amount *= 1000;
        if (amount <= 0 || !Double.isFinite(amount) || !Double.isFinite(kcal)) throw missingReference();
        String unit = sourceUnit.equalsIgnoreCase("ml") || sourceUnit.equalsIgnoreCase("l") ? "mL" : "g";
        return new Reference(amount, kcal, unit);
    }

    private static IOException missingReference() {
        return new IOException("이 식품의 열량 또는 기준량(g·mL)을 확인할 수 없어요.");
    }

    private static String normalizeNumberText(String raw) {
        return Normalizer.normalize(decodeEntities(raw), Normalizer.Form.NFKC).trim();
    }

    private static String field(JSONObject row, String key) {
        if (row.isNull(key)) return "";
        String text = decodeEntities(row.optString(key));
        return HIGHLIGHT.matcher(text).replaceAll("").replace('\u00a0', ' ').trim();
    }

    private static String decodeEntities(String text) {
        Matcher entities = ENTITY.matcher(text);
        StringBuffer result = new StringBuffer();
        while (entities.find()) {
            String key = entities.group(1);
            String value;
            switch (key) {
                case "amp": value = "&"; break;
                case "lt": value = "<"; break;
                case "gt": value = ">"; break;
                case "quot": value = "\""; break;
                case "apos": value = "'"; break;
                case "nbsp": value = " "; break;
                case "middot": value = "·"; break;
                default:
                    boolean hex = key.regionMatches(true, 1, "x", 0, 1);
                    int code = Integer.parseInt(key.substring(hex ? 2 : 1), hex ? 16 : 10);
                    value = Character.isValidCodePoint(code) ? new String(Character.toChars(code)) : entities.group();
            }
            entities.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        return entities.appendTail(result).toString();
    }

    private static String encode(String text) throws IOException {
        return URLEncoder.encode(text, "UTF-8");
    }

    private static String read(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setInstanceFollowRedirects(false);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("식약처 서버의 응답을 받지 못했어요.");
            }
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (bytes.size() + size > MAX_BYTES) throw new IOException("식약처 응답이 너무 커요.");
                    if (Thread.currentThread().isInterrupted()) throw new IOException("조회를 중단했어요.");
                    bytes.write(buffer, 0, size);
                }
                return bytes.toString(StandardCharsets.UTF_8.name());
            }
        } catch (SocketTimeoutException e) {
            throw new IOException("식약처 응답이 지연되고 있어요. 다시 시도해 주세요.", e);
        } catch (UnknownHostException e) {
            throw new IOException("인터넷 연결을 확인하고 다시 시도해 주세요.", e);
        } finally {
            connection.disconnect();
        }
    }
}
