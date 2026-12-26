package cn.tgu.shangmao2;

public final class WashTimingTest {
    public static void main(String[] args) throws Exception {
        WashTiming clock = new WashTiming();
        if (!"verifying".equals(clock.confirmedStatus("completed",0))
                || !"verifying".equals(clock.confirmedStatus("completed",1000))
                || !"running".equals(clock.confirmedStatus("running",12000))
                || !"verifying".equals(clock.confirmedStatus("completed",25000))
                || !"completed".equals(clock.confirmedStatus("completed",37000)))
            throw new AssertionError("require separate zero readings");
        clock.clearConfirmation();
        clock.update(12, 0);
        clock.update(12, 40000);
        if (!clock.remaining(92000).equals("10:28")) throw new AssertionError("resume");
        if (!clock.remaining(720000).isEmpty()) throw new AssertionError("expired");
        clock.update(12, 730000);
        if (!clock.remaining(730000).isEmpty()) throw new AssertionError("stale repeated minutes");
        clock.update(3, 100000);
        if (!clock.remaining(104000).equals("02:56")) throw new AssertionError("correction");
        clock.update(0, 105000);
        if (!clock.remaining(106000).isEmpty()) throw new AssertionError("unknown");
        long now=7200000L;
        org.json.JSONObject trade=new org.json.JSONObject().put("orderId",11).put("tradeNo","pay-11");
        if(!"pay-11".equals(WashOrderState.paymentNumber(trade)))throw new AssertionError("distinct trade number");
        trade.remove("tradeNo");
        if(!"11".equals(WashOrderState.paymentNumber(trade)))throw new AssertionError("older trade response");
        trade.put("orderNo","pay-11");
        if(!"pay-11".equals(WashOrderState.paymentNumber(trade)))throw new AssertionError("payment alias");
        org.json.JSONObject row=new org.json.JSONObject()
            .put("id","11").put("orderNo","a").put("orderStatus",2)
            .put("lineItems",new org.json.JSONArray().put(new org.json.JSONObject().put("goodsId",82)))
            .put("createTime","1970-01-01 09:20:00").put("markMinutes",30).put("completeTime","1970-01-01 10:20:00");
        if(WashOrderState.parse(row,"12","82",now)!=null || WashOrderState.parse(row,"11","83",now)!=null)
            throw new AssertionError("wrong device or order");
        for(String number:new String[]{"a","11",""}){
            WashOrderState active=WashOrderState.parse(row,number,"82",now);
            if(!"11".equals(active.id))throw new AssertionError("canonical order ID");
            if(active.estimatedEnd(40,now)!=0 || active.estimatedEnd(20,now)!=active.deadline)
                throw new AssertionError("prefer device if order estimate is too early");
            clock.setEnd(active.deadline,now);
            if(!clock.remaining(now).equals("20:00"))throw new AssertionError("actual deadline");
        }
        row.put("completeTime","1970-01-01 09:59:00");
        WashOrderState late=WashOrderState.parse(row,"11","82",now);
        if(late.deadline!=0 || !"2".equals(late.status))throw new AssertionError("not completed");
        row.remove("completeTime");
        if(WashOrderState.parse(row,"11","82",now).deadline!=0)throw new AssertionError("no estimate from creation");
        row.put("orderStatus",3);
        WashOrderState done=WashOrderState.parse(row,"11","82",now);
        if(!"verifying".equals(done.resolveStatus("running",false))
            || !"verifying".equals(done.resolveStatus("idle",false))
            || !"completed".equals(done.resolveStatus("idle",true)))
            throw new AssertionError("conflicting device status");
        row.remove("lineItems");
        if(WashOrderState.parse(row,"","82",now)!=null)throw new AssertionError("ambiguous device");
        row.put("orderStatus",99);
        if(WashOrderState.parse(row,"11","82",now)!=null)throw new AssertionError("unknown status");
        System.out.println("Wash timing, delayed start, identity and status checks passed");
    }
}
