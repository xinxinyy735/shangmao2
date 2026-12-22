package cn.tgu.shangmao2;

import org.json.JSONArray;
import org.json.JSONObject;

/** Standalone, no device and no network. Use org.json on the JVM. */
public final class CardBalancesTest {
    private static void expect(boolean ok) {
        if (!ok) throw new AssertionError("unexpected balance");
    }

    public static void main(String[] args) throws Exception {
        JSONObject card = new JSONObject().put("account","A").put("db_balance",0)
                .put("accinfo",new JSONArray()
                        .put(new JSONObject().put("name","补贴").put("balance",900))
                        .put(new JSONObject().put("name","电子账户").put("balance",425)));
        JSONArray cards = new JSONArray().put(card);
        JSONObject data = new JSONObject().put("retcode",0).put("card",cards).put("account",JSONObject.NULL);
        JSONObject reply = new JSONObject().put("success",true).put("code",200).put("data",data);
        CardBalances first = CardBalances.parse(reply);
        expect("0.00".equals(first.card) && "4.25".equals(first.electronic));
        cards.put(new JSONObject().put("account","B").put("db_balance","304"));
        expect(CardBalances.parse(reply) == null);
        data.put("account","X");
        expect(CardBalances.parse(reply) == null);
        data.put("account","B");
        expect("3.04".equals(CardBalances.parse(reply).card));
        data.put("retcode",5);
        expect(CardBalances.parse(reply) == null);
        data.put("retcode",0);
        reply.put("success",false);
        expect(CardBalances.parse(reply) == null);
        reply.put("success",true);
        JSONObject second = cards.getJSONObject(1);
        second.put("db_balance",JSONObject.NULL);
        expect(CardBalances.parse(reply) == null);
        second.put("elec_accamt","5");
        expect("0.05".equals(CardBalances.parse(reply).electronic));
        second.put("db_balance",true);
        expect(CardBalances.parse(reply).card == null);
        System.out.println("9 campus balance checks passed");
    }
}
