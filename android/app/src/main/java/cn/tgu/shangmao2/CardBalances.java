package cn.tgu.shangmao2;

import java.math.BigDecimal;
import org.json.JSONArray;
import org.json.JSONObject;

final class CardBalances {
    final String card;
    final String electronic;

    private CardBalances(String card, String electronic) {
        this.card = card;
        this.electronic = electronic;
    }

    private static String field(JSONObject item, String key) {
        return item.isNull(key) ? "" : item.optString(key, "").trim();
    }

    private static String money(String value) {
        if (!value.matches("-?[0-9]{1,10}")) return null;
        return BigDecimal.valueOf(Long.parseLong(value), 2).toPlainString();
    }

    static CardBalances parse(JSONObject reply) {
        if (reply == null || !reply.optBoolean("success", true) ||
                reply.optInt("code", 0) >= 400 || reply.optInt("code",0) < 0) return null;
        JSONObject data = reply.optJSONObject("data");
        if (data == null || !field(data,"retcode").matches("0?")) return null;
        JSONArray cards = data.optJSONArray("card");
        if (cards == null) return null;
        String owner = field(data, "account");
        JSONObject selected = null;
        for (int i = 0; i < cards.length(); i++) {
            JSONObject item = cards.optJSONObject(i);
            if (item == null) return null;
            if (!owner.isEmpty() && !owner.equals(field(item,"account"))) continue;
            if (selected != null) return null;
            selected = item;
        }
        if (selected == null) return null;
        String card = money(field(selected,"db_balance"));
        String wallet = money(field(selected,"elec_accamt"));
        JSONArray accounts = selected.optJSONArray("accinfo");
        for (int i = 0; accounts != null && i < accounts.length(); i++) {
            JSONObject item = accounts.optJSONObject(i);
            if (item != null && "电子账户".equals(field(item,"name"))) {
                String amount = money(field(item,"balance"));
                if (amount != null) wallet = amount;
                break;
            }
        }
        return card == null && wallet == null ? null : new CardBalances(card, wallet);
    }
}
