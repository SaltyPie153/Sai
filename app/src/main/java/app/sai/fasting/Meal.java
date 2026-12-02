package app.sai.fasting;

final class Meal {
    final long id;
    final long eatenAt;
    final String foods;
    final Integer kcal;
    final String dbFoods;

    Meal(long id, long eatenAt, String foods, Integer kcal, String dbFoods) {
        this.id = id;
        this.eatenAt = eatenAt;
        this.foods = foods;
        this.kcal = kcal;
        this.dbFoods = dbFoods;
    }
    String summary() {
        if ("[]".equals(dbFoods)) return foods;
        java.util.StringJoiner items=new java.util.StringJoiner(", ");
        if (!foods.isEmpty()) items.add(foods);
        for (DbFood item:DbFood.decode(dbFoods)) items.add(item.summary());
        return items.toString();
    }
}
