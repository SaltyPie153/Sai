package app.sai.fasting;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** The source values used at the time a meal was recorded. */
final class DbFood {
    final String name, description, sourceUrl, unit;
    final double basis, basisKcal, quantity;

    DbFood(String name,String description,String sourceUrl,double basis,String unit,double basisKcal,double quantity) {
        this.name=name; this.description=description; this.sourceUrl=sourceUrl;
        this.basis=basis; this.unit=unit; this.basisKcal=basisKcal; this.quantity=quantity;
    }
    double energy() { return quantity/basis*basisKcal; }
    boolean valid() {
        return !name.isEmpty() && ("g".equals(unit) || "mL".equals(unit))
                && Double.isFinite(basis) && basis>0 && Double.isFinite(basisKcal) && basisKcal>=0
                && Double.isFinite(quantity) && quantity>0 && Double.isFinite(energy()) && energy()<Integer.MAX_VALUE;
    }
    DbFood withQuantity(double value) {
        return new DbFood(name,description,sourceUrl,basis,unit,basisKcal,value);
    }
    static String number(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
    String summary() { return name+" "+number(quantity)+unit; }
    static String encode(List<DbFood> foods) {
        JSONArray items=new JSONArray();
        try {
            for (DbFood f:foods)
                items.put(new JSONObject().put("name",f.name).put("description",f.description)
                        .put("source",f.sourceUrl).put("basis",f.basis).put("unit",f.unit)
                        .put("basisKcal",f.basisKcal).put("quantity",f.quantity));
        } catch (JSONException invalidNumber) { throw new IllegalArgumentException(invalidNumber); }
        return items.toString();
    }
    static List<DbFood> decode(String json) {
        List<DbFood> foods=new ArrayList<>();
        try {
            JSONArray items=new JSONArray(json);
            for (int i=0;i<items.length();i++) {
                JSONObject v=items.getJSONObject(i);
                DbFood f=new DbFood(v.getString("name"),v.optString("description"),v.getString("source"),
                        v.getDouble("basis"),v.getString("unit"),v.getDouble("basisKcal"),v.getDouble("quantity"));
                if (!f.valid()) throw new IllegalArgumentException("Invalid stored food portion");
                foods.add(f);
            }
        } catch (JSONException invalidData) { throw new IllegalArgumentException(invalidData); }
        return foods;
    }
}
