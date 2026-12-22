package cn.tgu.shangmao2;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;

final class DormHistory {
    private DormHistory() {}

    static JSONArray parse(JSONArray rows) throws Exception {
        ArrayList<JSONObject> records = new ArrayList<>();
        for (int i = 0; i < Math.min(30, rows.length()); i++) {
            JSONObject row = rows.getJSONObject(i);
            String date = field(row, "JCRQ");
            String building = field(row, "SSLMC");
            String number = field(row, "FJH");
            String room = building.isEmpty() ? number : number.isEmpty() ? building : building + "-" + number;
            double score = row.getDouble("FS");
            if (date.isEmpty() || room.isEmpty() || Double.isNaN(score) || Double.isInfinite(score)) {
                throw new Exception("宿舍卫生检查记录不完整");
            }
            records.add(new JSONObject().put("date", date).put("room", room).put("score", score));
        }
        Collections.sort(records, (a, b) -> b.optString("date").compareTo(a.optString("date")));
        return new JSONArray(records);
    }

    private static String field(JSONObject row, String name) {
        return row.isNull(name) ? "" : row.optString(name).trim();
    }
}
