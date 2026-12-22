package cn.tgu.shangmao2;

import org.json.JSONObject;

public final class RepairRecordTest {
    public static void main(String[] args) throws Exception {
        RepairRecord first = new RepairRecord(new JSONObject().put("BXZT_DISPLAY", "处理中")
                .put("BXZT", 2).put("BXLXMC", "电器").put("BXSJ", "周一")
                .put("BXNR", "灯不亮").put("GZDD", "宿舍"));
        if (!first.display().equals("处理中 · 电器\n宿舍\n灯不亮\n周一")) throw new AssertionError("status");
        RepairRecord second = new RepairRecord(new JSONObject().put("BXZT_DISPLAY", JSONObject.NULL)
                .put("BXZT", 1).put("SQSJ", "周二").put("BXMC", "门锁").put("BZ", "锁芯故障"));
        if (!second.display().equals("1 · 门锁\n锁芯故障\n周二")) throw new AssertionError("fallback");
        if (!new RepairRecord(new JSONObject()).display().equals("状态待更新")) throw new AssertionError("empty");
        System.out.println("3 repair checks passed");
    }
}
