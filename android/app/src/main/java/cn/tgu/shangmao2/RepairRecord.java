package cn.tgu.shangmao2;

import org.json.JSONObject;

final class RepairRecord {
    final String status;
    final String location;
    final String date;
    final String category;
    final String detail;

    RepairRecord(JSONObject row) {
        String state = field(row, "BXZT_DISPLAY", "BXZTMC", "BXZT");
        status = state.isEmpty() ? "状态待更新" : state;
        location = field(row, "GZDD", "BXDD");
        date = field(row, "BXSJ", "SQSJ", "BXRQ");
        category = field(row, "BXLXMC", "BXLX_DISPLAY", "BXMC");
        detail = field(row, "BXNR", "GZMS", "BZ");
    }

    private static String field(JSONObject row, String... keys) {
        for (String key : keys) {
            Object raw = row.opt(key);
            if (!(raw instanceof String || raw instanceof Number)) continue;
            String value = raw.toString().trim();
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) return value;
        }
        return "";
    }

    String display() {
        StringBuilder text = new StringBuilder(status);
        if (!category.isEmpty()) text.append(" · ").append(category);
        if (!location.isEmpty()) text.append("\n").append(location);
        if (!detail.isEmpty()) text.append("\n").append(detail);
        if (!date.isEmpty()) text.append("\n").append(date);
        return text.toString();
    }
}
