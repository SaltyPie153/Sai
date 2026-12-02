package app.sai.fasting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A local reference table. A result is complete only when every food and quantity parses. */
public final class FoodEstimate {
    public static final String SOURCE_URL = "https://various.foodsafetykorea.go.kr/nutrient/index.do";
    public static final String DINING_URL = "https://www.foodsafetykorea.go.kr/portal/board/boardDetail.do?bbs_no=bbs039&menu_grp=MENU_NEW03&menu_no=4847&ntctxt_no=22493";
    private static final String DINING_BOOK = "https://www.foodsafetykorea.go.kr/upload/20150824/20150824011539_1440389739434.pdf#page=";
    private static final String USDA_BOOKS = "https://www.ars.usda.gov/ARSUserFiles/80400525/Data/SR/SR28/reports/";

    public static final class Result {
        public final Integer kcal;
        public final String detail;

        final Double energy;

        private Result(Double energy, String detail) {
            this.energy = energy;
            this.kcal = energy == null ? null : (int) Math.round(energy);
            this.detail = detail;
        }
    }

    private static final class Food {
        final String name;
        final String source;
        final int referenceGrams;
        final int referenceKcal;
        final int portionGrams;
        final List<String> units;
        final String[] aliases;

        Food(String name, String source, int referenceGrams, int referenceKcal, int portionGrams, String units, String aliases) {
            this.name = name;
            this.source = source;
            this.referenceGrams = referenceGrams;
            this.referenceKcal = referenceKcal;
            this.portionGrams = portionGrams;
            this.units = Arrays.asList(units.split(" "));
            this.aliases = aliases.isEmpty() ? new String[0] : aliases.split(" ");
        }
    }

    private static Food per100(String name, String code, int kcal, int portion, String units, String aliases) {
        String link = code.startsWith("https://") ? code
                : "https://various.foodsafetykorea.go.kr/nutrient/general/food/detail.do?searchFoodCd="
                + code + "&searchMonthCd=AVG&searchRegionCd=ZZ";
        return new Food(name, link, 100, kcal, portion, units, aliases);
    }

    private static Food serving(String name, String link, int grams, int kcal, String units, String aliases) {
        return new Food(name, link, grams, kcal, grams, units, aliases);
    }

    // For per-100g entries the household portion is an app estimate of edible weight.
    // For serving entries the reference weight and kcal come from the same published serving.
    private static final Food[] FOODS = {
            per100("쌀밥", "D301-022000000-0001", 166, 210, "공기 그릇", "밥 흰밥 백미밥 공깃밥 공기밥"),
            per100("현미밥", "D101-050000000-0001", 172, 210, "공기 그릇", ""),
            per100("잡곡밥", "D101-032000000-0001", 146, 210, "공기 그릇", "혼합잡곡밥"),
            serving("비빔밥", DINING_URL, 500, 707, "그릇", ""),
            serving("볶음밥", DINING_URL, 400, 773, "그릇 접시", ""),
            serving("김치볶음밥", DINING_BOOK + "54", 500, 755, "그릇 접시", "김볶밥"),
            serving("제육덮밥", DINING_URL, 500, 782, "그릇", ""),
            serving("불고기덮밥", DINING_URL, 500, 669, "그릇", ""),
            serving("오므라이스", DINING_URL, 450, 730, "접시 그릇", "오무라이스"),
            serving("김밥", DINING_URL, 200, 318, "줄", "기본김밥 일반김밥"),
            serving("참치김밥", DINING_URL, 250, 418, "줄", ""),
            serving("김치찌개", DINING_URL, 400, 243, "그릇", "김치찌게"),
            serving("순두부찌개", DINING_URL, 400, 200, "그릇", "순두부찌게"),
            serving("된장찌개", DINING_BOOK + "22", 400, 145, "그릇", "된장찌게"),
            serving("갈비탕", DINING_URL, 600, 237, "그릇", ""),
            serving("삼계탕", DINING_URL, 1000, 918, "그릇", ""),
            per100("라면", "D103-148000000-0001", 82, 550, "그릇 봉지", "봉지라면 끓인라면"),
            serving("짜장면", DINING_URL, 650, 797, "그릇", "자장면"),
            serving("짬뽕", DINING_URL, 1000, 688, "그릇", ""),
            serving("우동", DINING_URL, 700, 422, "그릇", ""),
            serving("물냉면", DINING_URL, 800, 552, "그릇", ""),
            serving("비빔냉면", DINING_URL, 550, 623, "그릇", ""),
            per100("떡볶이", "D110-467000000-0001", 144, 180, "인분 접시", ""),
            per100("배추김치", "D315-670000000-0001", 38, 40, "접시", "김치"),
            per100("삶은 달걀", "R110-003000046-0000", 145, 50, "개 알", "삶은계란 달걀 계란"),
            per100("달걀프라이", USDA_BOOKS + "sr28fg01.pdf#page=381", 196, 46, "개 알", "계란후라이 달걀후라이 계란프라이"),
            per100("구운 닭가슴살", USDA_BOOKS + "sr28fg05.pdf#page=118", 165, 100, "인분", "닭가슴살"),
            per100("훈제 닭가슴살", "R109-008000417-0000", 114, 100, "인분", "조미훈제닭가슴살"),
            per100("닭가슴살 샐러드", "D114-640080000-0001", 135, 150, "접시 그릇", ""),
            per100("두부", "R121-043020300-0000", 97, 80, "인분", ""),
            per100("찐 고구마", "D107-128180000-0001", 139, 130, "개", "고구마"),
            per100("식빵", "D102-100000000-0001", 264, 35, "장 쪽", "흰식빵"),
            per100("사과", "R108-050000001-0000", 52, 200, "개", ""),
            per100("바나나", "R108-037000001-0000", 77, 100, "개", ""),
            per100("토마토", "R106-186000001-0000", 19, 150, "개", ""),
            per100("흰 우유", "R113-009000000-0000", 67, 200, "잔 컵", "우유"),
            per100("플레인 요거트", "R121-026061100-0000", 86, 100, "개", "플레인요구르트 플레인요거트"),
            per100("아메리카노", "D220-748000000-0905", 4, 250, "잔 컵", "아아 아이스아메리카노")
    };

    private static final Map<String, Food> BY_NAME = new HashMap<>();
    private static final Pattern FOOD_NAME;

    static {
        for (Food food : FOODS) {
            BY_NAME.put(compact(food.name), food);
            for (String alias : food.aliases) BY_NAME.put(alias, food);
        }
        List<String> names = new ArrayList<>(BY_NAME.keySet());
        names.sort(Comparator.comparingInt(String::length).reversed());
        List<String> patterns = new ArrayList<>();
        for (String name : names) {
            // Aliases contain Korean syllables only. Allow spaces inside a name.
            patterns.add(String.join("[ \\t]*", name.split("")));
        }
        FOOD_NAME = Pattern.compile(String.join("|", patterns));
    }

    private static final String NUMBER = "[0-9]+ +[0-9]+/[0-9]+|[0-9]+/[0-9]+|[0-9]+(?:\\.[0-9]+)?|하나|둘|셋|넷|다섯|한|두|세|네|반";
    private static final Pattern QUANTITY = Pattern.compile("\\s*(" + NUMBER
            + ")\\s*(킬로그램|밀리리터|그램|kg|ml|g|인분|공기|그릇|접시|봉지|개|알|줄|잔|컵|장|쪽)(?:\\s*(반))?");
    private static final Pattern SPOKEN_COUNT = Pattern.compile("\\s*(하나|둘|셋|넷|다섯|반)");
    private static final Pattern JOIN = Pattern.compile("\\s*(?:그리고|이랑|하고|랑|및|과|와)\\s*|\\s+");
    private static final Pattern MEAL_PREFIX = Pattern.compile("^(?:(?:오늘|어제)\\s*)?(?:아침|점심|저녁|간식|야식)(?:으로|에|은|는)?\\s*");
    private static final Pattern ENDING = Pattern.compile("(?:을|를)?\\s*(?:먹었어요|먹었어|먹었습니다|먹었다|먹음|마셨어요|마셨어|마셨습니다|마셨다|마심)[.!~]*$");
    private static final Pattern LIST_BREAK = Pattern.compile("[,+、·;\\r\\n]+");

    private FoodEstimate() {}

    public static String examples() {
        return "예) 밥 반 공기, 삶은 달걀 2개\n닭가슴살 120g + 바나나 1개";
    }

    public static String supportedFoods() {
        List<String> names = new ArrayList<>();
        for (Food food : FOODS) names.add(food.name);
        return String.join(", ", names);
    }

    /** Accepts a catalog name or alias. Returns the food-specific official source URL. */
    public static String sourceUrl(String foodName) {
        Food food = foodName == null ? null : BY_NAME.get(compact(foodName));
        return food == null ? null : food.source;
    }

    public static Result calculate(String foods) {
        if (foods == null || foods.trim().isEmpty()) return new Result(null, "먹은 음식을 입력해 주세요.");
        // Separate a mixed vulgar fraction before NFKC would turn 1½ into 11/2.
        String text = Normalizer.normalize(foods.replaceAll("(\\p{Nd})(?=[¼½¾⅐-⅞])", "$1 "), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replace('⁄', '/').trim();
        List<String> lines = new ArrayList<>();
        double total = 0;
        for (String part : LIST_BREAK.split(text)) {
            String item = part.trim();
            if (item.isEmpty()) continue;
            item = MEAL_PREFIX.matcher(item).replaceFirst("");
            item = ENDING.matcher(item).replaceFirst("").trim();
            if (item.isEmpty()) return new Result(null, "음식 이름을 입력해 주세요.");
            int cursor = 0;
            while (cursor < item.length()) {
                Matcher name = FOOD_NAME.matcher(item).region(cursor, item.length());
                if (!name.lookingAt()) return unrecognized(item.substring(cursor));
                Food food = BY_NAME.get(compact(name.group()));
                int end = name.end();
                double grams = food.portionGrams;
                String portion = "기본 1" + food.units.get(0) + " ≈ ";
                boolean hasQuantity = false;
                Matcher quantity = QUANTITY.matcher(item).region(end, item.length());
                if (quantity.lookingAt()) {
                    hasQuantity = true;
                    double count = number(quantity.group(1));
                    String unit = quantity.group(2);
                    if (quantity.group(3) != null) count += 0.5;
                    if (!Double.isFinite(count) || count <= 0) return invalidQuantity(food);
                    if (unit.equals("g") || unit.equals("그램") || unit.equals("kg") || unit.equals("킬로그램")) {
                        grams = count * ((unit.equals("kg") || unit.equals("킬로그램")) ? 1000 : 1);
                        portion = "";
                    } else if (unit.equals("ml") || unit.equals("밀리리터")) {
                        if (!food.units.contains("잔")) return invalidQuantity(food);
                        grams = count;
                        portion = format(count) + "mL ≈ ";
                    } else {
                        if (!unit.equals("인분") && !food.units.contains(unit)) return invalidQuantity(food);
                        grams = count * food.portionGrams;
                        portion = format(count) + unit + " ≈ ";
                    }
                    end = quantity.end();
                } else {
                    Matcher spoken = SPOKEN_COUNT.matcher(item).region(end, item.length());
                    if (spoken.lookingAt()) {
                        double count = number(spoken.group(1));
                        grams *= count;
                        hasQuantity = true;
                        portion = format(count) + food.units.get(0) + " ≈ ";
                        end = spoken.end();
                    }
                }
                if (end < item.length()) {
                    Matcher join = JOIN.matcher(item).region(end, item.length());
                    if (!join.lookingAt()) return unrecognized(item.substring(cursor));
                    // 바나나 우유 can mean one flavored drink. Bare names need an explicit separator.
                    if (!hasQuantity && join.group().trim().isEmpty()) return unrecognized(item.substring(cursor));
                    end = join.end();
                    if (end == item.length()) return new Result(null, "뒤에 이어지는 음식 이름을 입력해 주세요.");
                }
                double energy = grams * food.referenceKcal / food.referenceGrams;
                total += energy;
                if (!Double.isFinite(total) || total >= Integer.MAX_VALUE) return invalidQuantity(food);
                lines.add(food.name + " · " + portion + format(grams) + "g · " + format(energy) + " kcal");
                cursor = end;
            }
        }
        if (lines.isEmpty()) return new Result(null, "먹은 음식을 입력해 주세요.");
        return new Result(total, String.join("\n", lines));
    }

    private static double number(String value) {
        switch (value) {
            case "한": case "하나": return 1;
            case "두": case "둘": return 2;
            case "세": case "셋": return 3;
            case "네": case "넷": return 4;
            case "다섯": return 5;
            case "반": return 0.5;
            default:
                int space = value.indexOf(' ');
                if (space >= 0) return Double.parseDouble(value.substring(0, space)) + number(value.substring(space).trim());
                int slash = value.indexOf('/');
                if (slash < 0) return Double.parseDouble(value);
                return Double.parseDouble(value.substring(0, slash)) / Double.parseDouble(value.substring(slash + 1));
        }
    }

    private static String format(double number) {
        return BigDecimal.valueOf(number).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String compact(String name) {
        return name.replace(" ", "").replace("\t", "");
    }

    private static Result invalidQuantity(Food food) {
        return new Result(null, food.name + "의 양을 확인해 주세요. 예) " + food.name + " 100g");
    }

    private static Result unrecognized(String text) {
        String sample = text.length() > 32 ? text.substring(0, 32) + "…" : text;
        return new Result(null, "‘" + sample + "’의 음식이나 양을 확인해 주세요. 여러 음식은 쉼표로 구분해 주세요.");
    }
}
