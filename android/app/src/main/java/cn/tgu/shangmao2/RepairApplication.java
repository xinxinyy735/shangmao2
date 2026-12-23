package cn.tgu.shangmao2;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class RepairApplication {
    static final String BASE = "/xsfw/sys/ssbxapp/modules/";
    static final class Option {
        final String id, label;
        Option(String id,String label) { this.id=id; this.label=label; }
        public String toString() { return label; }
    }

    static List<Option> leaves(JSONArray rows, boolean area) throws JSONException {
        String key = area ? "QYDM" : "id", parent = area ? "LS" : "pId";
        Map<String,String> names = new LinkedHashMap<>(), parents = new HashMap<>();
        Set<String> branches = new HashSet<>();
        for (int i=0;i<rows.length();i++) {
            JSONObject row = rows.getJSONObject(i);
            String id = row.optString(key,"");
            if (id.isEmpty()) continue;
            String p = row.optString(parent,"");
            names.put(id,row.optString(area ? "QYMC" : "name",""));
            parents.put(id,p);
            branches.add(p);
            if (row.optInt("isParent")==1 || row.optBoolean("isParent") || row.optInt("SFSY",1)==0)
                branches.add(id);
        }
        List<Option> result = new ArrayList<>();
        for (String id:names.keySet()) {
            String title = names.get(id);
            if (branches.contains(id) || title.isEmpty()) continue;
            Set<String> seen = new HashSet<>();
            for (String p=parents.get(id); names.containsKey(p) && seen.add(p); p=parents.get(p)) {
                String prefix = names.get(p);
                if (!title.startsWith(prefix)) title = prefix + " / " + title;
            }
            result.add(new Option(id,title));
        }
        return result;
    }

    static String validate(String phone,String type,String area,String place,String detail,String note,int count) {
        if (!phone.matches("1[3-9][0-9]{9}")) return "请填写正确的 11 位手机号";
        if (type.isEmpty() || area.isEmpty()) return "请选择报修类型和区域";
        if (!type.contains("信息化类维修") && place.isEmpty()) return "请填写详细地点";
        if (detail.isEmpty()) return "请描述故障";
        if (place.length()>200 || detail.length()>3000 || note.length()>3000)
            return "地点最多 200 字，描述和备注各最多 3000 字";
        if (count<1 || count>3) return "请选择 1 至 3 张故障照片";
        return "";
    }

    static String attachment(JSONObject r) {
        if (!"0".equals(r.optString("code","0")) || !r.optBoolean("success",true) ||
                !"#E000000000000".equals(r.optString("returnCode","#E000000000000"))) return "";
        JSONObject fields = r.optJSONObject("data");
        if (fields == null) fields = r;
        for (String key:new String[]{"GZTP","attachmentId","fileId","token","id","data"}) {
            Object raw = fields.opt(key);
            if (raw instanceof String && raw.toString().matches("[a-zA-Z0-9_-]{1,40}")) return raw.toString();
        }
        return "";
    }

    static byte[] multipart(List<byte[]> pictures,String boundary,String reference) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"BXBM\"\r\n\r\n"+reference+"\r\n").getBytes(StandardCharsets.UTF_8));
        int i = 0;
        for (byte[] image:pictures) {
            out.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"repair"+i++
                    +".jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(image);
            out.write('\r');
            out.write('\n');
        }
        out.write(("--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }
}
