package cn.tgu.shangmao2;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Only a matching order can confirm a finish. createTime is not a cycle start. */
final class WashOrderState {
    final String id, status;
    final long deadline;
    final boolean hasDevice;

    private WashOrderState(String id, String status, long deadline,boolean hasDevice) {
        this.hasDevice=hasDevice;
        this.id=id;
        this.status=status;
        this.deadline=deadline;
    }
    static String text(JSONObject row,String key) {
        return row==null || row.isNull(key) ? "" : row.optString(key,"").trim();
    }
    // trade/create returns an internal orderId and a separate tradeNo used
    // as orderNo by the payment service. Keep single-ID responses compatible.
    static String paymentNumber(JSONObject row) {
        for (String key : new String[]{"tradeNo","orderNo","orderId"}) {
            Object raw = row == null ? null : row.opt(key);
            if (!(raw instanceof Number || raw instanceof String)) continue;
            String value = text(row,key);
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) return value;
        }
        return "";
    }

    static WashOrderState parse(JSONObject row,String order,String goods,long now) {
        if(row==null) return null;
        String id="";
        boolean match=false;
        for(String key:new String[]{"id","orderId","orderNo","tradeNo"}){
            String value=text(row,key);
            if(value.isEmpty()) continue;
            if(id.isEmpty()) id=value;
            if(order.equals(value)) match=true;
        }
        if(id.isEmpty() || (!order.isEmpty() && !match)) return null;
        java.util.Set<String> devices=new java.util.HashSet<>();
        devices.add(text(row,"goodsId"));
        JSONArray lines=row.optJSONArray("lineItems");
        if(lines!=null) for(int i=0;i<lines.length();i++) devices.add(text(lines.optJSONObject(i),"goodsId"));
        devices.remove("");
        if(!devices.isEmpty() && !goods.isEmpty() && !devices.contains(goods)) return null;
        if(order.isEmpty() && !devices.contains(goods)) return null;
        String status=text(row,"orderStatus");
        if(!status.matches("[0-5]")) return null;
        long end="2".equals(status) ? timestamp(text(row,"completeTime")) : 0;
        return new WashOrderState(id,status,end>now && end-now<=86400000L?end:0,!devices.isEmpty());
    }
    String resolveStatus(String machine, boolean observedZero) {
        if ("3".equals(status)) return "idle".equals(machine) && observedZero ? "completed" : "verifying";
        if ("145".contains(status)) return "closed";
        if ("2".equals(status) && "idle".equals(machine)) return "running";
        return machine;
    }
    // When a device reports substantially more time, keep its live estimate.
    long estimatedEnd(int minutes, long measured) {
        return minutes > 0 && measured + minutes * 60000L > deadline + 120000L ? 0 : deadline;
    }
    private static long timestamp(String s) {
        if(s.matches("[0-9]{10}")) return Long.parseLong(s)*1000;
        if(s.matches("[0-9]{13}")) return Long.parseLong(s);
        if(s.isEmpty()) return 0;
        for(String pattern:new String[]{"yyyy-MM-dd HH:mm:ss","yyyy-MM-dd'T'HH:mm:ssXXX"}){
            SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.US);
            f.setLenient(false);
            f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
            java.text.ParsePosition pos=new java.text.ParsePosition(0);
            Date d=f.parse(s,pos);
            if(d!=null && pos.getIndex()==s.length()) return d.getTime();
        }
        return 0;
    }
}
