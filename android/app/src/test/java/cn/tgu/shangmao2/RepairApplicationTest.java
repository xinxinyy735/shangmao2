package cn.tgu.shangmao2;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.tgu.shangmao2.RepairApplication.*;

public final class RepairApplicationTest {
    public static void main(String[] args) throws Exception {
        JSONArray rows = new JSONArray().put(new JSONObject().put("id","a").put("name","信息化类维修").put("isParent",1))
                .put(new JSONObject().put("id","b").put("pId","a").put("name","网络").put("isParent",0));
        List<Option> options = leaves(rows,false);
        if (options.size()!=1 || !options.get(0).label.equals("信息化类维修 / 网络")) throw new AssertionError("leaves");
        if (!validate("13800000000",options.get(0).label,"A","","断网","",3).isEmpty()) throw new AssertionError("information");
        if (validate("13800000000","电工","A","","灯不亮","",1).isEmpty()) throw new AssertionError("location");
        if (validate("13800000000","电工","A","123","灯不亮","",0).isEmpty()) throw new AssertionError("photo");
        if (validate("13800000000","电工","A","123","灯不亮","",4).isEmpty()) throw new AssertionError("limit");
        if (!attachment(new JSONObject().put("code",1).put("data","error")).isEmpty()) throw new AssertionError("error");
        if (!attachment(new JSONObject().put("code",0)).isEmpty()) throw new AssertionError("missing");
        if (!attachment(new JSONObject().put("code","0").put("data",new JSONObject().put("fileId","test_01"))).equals("test_01"))
            throw new AssertionError("id");
        byte[] raw = multipart(Arrays.asList(new byte[]{0,-1,10},new byte[]{1,2}),"boundary","test");
        String wire = new String(raw,StandardCharsets.ISO_8859_1);
        if (!wire.contains("\0\u00ff\n") || !wire.contains("repair1.jpg") || !wire.endsWith("--boundary--\r\n"))
            throw new AssertionError("multipart");
        System.out.println("9 repair application checks passed");
    }
}
