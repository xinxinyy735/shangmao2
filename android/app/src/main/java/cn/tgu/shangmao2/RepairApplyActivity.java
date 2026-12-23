package cn.tgu.shangmao2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import org.json.*;
import static cn.tgu.shangmao2.RepairApplication.*;

public final class RepairApplyActivity extends CampusScreen {
    private static final int PICK = 83;
    private final PortalApi api = new PortalApi();
    private final List<byte[]> photos = new ArrayList<>();
    private LinearLayout page, previews;
    private TextView choose, type, area, send;
    private EditText phone, place, detail, note;
    private List<Option> types, areas;
    private String user, reference, initialPhone;
    private Option selectedType, selectedArea;
    private boolean busy;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.bg(this));
        page = Ui.col(this);
        page.setPadding(dp(18),dp(16),dp(18),dp(38));
        scroll.addView(page);
        setContentView(scroll);
        user = Creds.user(this,Creds.PORTAL);
        load();
    }

    private int dp(int n) { return Ui.dp(this,n); }
    private void add(View v,int height) {
        page.addView(v,Ui.margin(Ui.lp(-1,height),0,dp(10),0,0));
    }
    private TextView text(String value,int size,boolean bold) {
        TextView t = Ui.text(this,size,Ui.text(this),bold);
        t.setText(value);
        return t;
    }
    private void header() {
        page.removeAllViews();
        LinearLayout row = Ui.row(this);
        row.addView(text("申请报修",24,true),Ui.lp(0,-2,1));
        TextView close = Ui.lifeAction(this,"关闭",false);
        close.setOnClickListener(v -> onBackPressed());
        row.addView(close,Ui.lp(dp(74),dp(42)));
        add(row,-2);
    }
    private JSONObject get(String name) throws Exception {
        return api.xgPost(BASE+"repairApply/"+name+".do?enlink-vpn","data=%7B%7D");
    }
    private void load() {
        header();
        String password = Creds.pass(this,Creds.PORTAL);
        if (user==null || user.isEmpty() || password==null || password.isEmpty()) {
            add(text("请先在「我的」登录融合门户。",16,false),-2);
            return;
        }
        add(text("正在加载报修表单…",15,false),-2);
        new Thread(() -> {
            try {
                JSONObject identity = api.login(user,password).getJSONObject("data");
                if (identity.optString("userName","").trim().isEmpty()) throw new JSONException("login");
                api.prepareRepair();
                reference = get("getInitBxbm").getJSONObject("data").optString("BXBM","");
                if (reference.isEmpty()) throw new JSONException("reference");
                JSONObject info = get("getCurUserPhone").optJSONObject("data");
                if (info!=null && !info.optString("XGH","").isEmpty() && !user.equals(info.optString("XGH")))
                    throw new JSONException("identity");
                initialPhone = info==null ? "" : info.optString("SJH","");
                areas = leaves(get("getStudentCanRepairArea").getJSONArray("data"),true);
                types = leaves(api.xgPost("/xsfw/code/64bfd69f-dc69-413d-b2de-33b99c8861f9.do?enlink-vpn","data=%7B%7D")
                        .getJSONObject("datas").getJSONObject("code").getJSONArray("rows"),false);
                if (types.isEmpty() || areas.isEmpty()) throw new JSONException("options");
                runOnUiThread(() -> { if (!isDestroyed() && !isFinishing()) form(); });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    header();
                    add(text("无法加载学校报修表单，请检查门户登录或网络。",15,false),-2);
                    TextView retry = Ui.lifeAction(this,"重新加载",true);
                    retry.setOnClickListener(v -> load());
                    add(retry,dp(46));
                });
            }
        },"repair-form").start();
    }

    private EditText field(String title,String hint,String value) {
        add(text(title,14,true),-2);
        EditText input = Sheets.input(this,hint,value);
        input.setSaveEnabled(false);
        add(input,-2);
        return input;
    }

    private TextView selector(String title,List<Option> values,boolean isType) {
        add(text(title,14,true),-2);
        TextView view = text("请选择   ›",15,false);
        view.setBackground(Ui.round(this,Ui.cardColor(this),15));
        view.setPadding(dp(14),dp(14),dp(14),dp(14));
        String[] labels = new String[values.size()];
        for (int i=0;i<labels.length;i++) labels[i]=values.get(i).label;
        view.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(title)
                .setItems(labels,(dialog,index) -> {
                    Option choice = values.get(index);
                    if (isType) {
                        selectedType = choice;
                        place.setHint(choice.label.contains("信息化类维修") ? "选填" : "楼栋及门牌号");
                    } else selectedArea = choice;
                    view.setText(choice.label+"   ›");
                }).show());
        add(view,-2);
        return view;
    }

    private void form() {
        header();
        phone = field("联系手机号","11 位手机号",initialPhone);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        type = selector("报修类型",types,true);
        area = selector("报修区域",areas,false);
        place = field("详细地点","楼栋及门牌号","");
        detail = field("问题描述","请注明损坏物品及数量","");
        detail.setSingleLine(false);
        detail.setMinLines(3);
        detail.setGravity(Gravity.TOP|Gravity.START);
        note = field("备注（选填）","其他需要说明的情况","");
        add(text("故障照片 · 必填，最多 3 张",14,true),-2);
        previews = Ui.row(this);
        add(previews,-2);
        choose = Ui.lifeAction(this,"选择照片",false);
        choose.setOnClickListener(v -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
            try { startActivityForResult(picker,PICK); }
            catch (android.content.ActivityNotFoundException e) { toast("未找到系统图片选择器"); }
        });
        add(choose,dp(46));
        send = Ui.lifeAction(this,"提交报修",true);
        send.setOnClickListener(v -> confirm());
        add(send,dp(48));
    }

    private void toast(String msg) { Toast.makeText(this,msg,Toast.LENGTH_LONG).show(); }
    private void lock(boolean value,String hint) {
        busy = value;
        for (View v:new View[]{phone,type,area,place,detail,note,choose,send}) v.setEnabled(!value);
        send.setText(value ? hint : "提交报修");
    }
    @Override public void onBackPressed() {
        if (busy) toast("请等待当前操作完成");
        else super.onBackPressed();
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=PICK || result!=RESULT_OK || data==null || choose==null) return;
        List<Uri> items = new ArrayList<>();
        if (data.getClipData()!=null) {
            for (int i=0;i<data.getClipData().getItemCount();i++) items.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData()!=null) items.add(data.getData());
        if (items.size()>3 || items.isEmpty()) { toast("请选择 1 至 3 张照片"); return; }
        lock(true,"正在处理图片…");
        new Thread(() -> {
            List<byte[]> images = new ArrayList<>();
            List<Bitmap> thumbs = new ArrayList<>();
            try {
                for (Uri uri:items) {
                    if (uri==null || !"content".equals(uri.getScheme())) throw new IllegalArgumentException();
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inJustDecodeBounds = true;
                    try (InputStream stream = getContentResolver().openInputStream(uri)) {
                        BitmapFactory.decodeStream(stream,null,options);
                    }
                    options.inJustDecodeBounds = false;
                    options.inSampleSize = 1;
                    while (Math.max(options.outWidth,options.outHeight)/options.inSampleSize>1920) options.inSampleSize*=2;
                    Bitmap bmp;
                    try (InputStream stream = getContentResolver().openInputStream(uri)) {
                        bmp = BitmapFactory.decodeStream(stream,null,options);
                    }
                    if (bmp==null) throw new IllegalArgumentException();
                    if (android.os.Build.VERSION.SDK_INT >= 24) bmp = orient(uri,bmp);
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    if (!bmp.compress(Bitmap.CompressFormat.JPEG,84,out) || out.size()>5242880)
                        throw new IllegalArgumentException();
                    images.add(out.toByteArray());
                    Bitmap preview = android.media.ThumbnailUtils.extractThumbnail(bmp,160,160);
                    if (preview!=bmp) bmp.recycle();
                    thumbs.add(preview);
                }
            } catch (Exception e) { images.clear(); }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                lock(false,"");
                if (images.isEmpty()) { toast("图片处理失败，请重新选择照片"); return; }
                photos.clear();
                photos.addAll(images);
                previews.removeAllViews();
                for (Bitmap thumb:thumbs) {
                    ImageView image = new ImageView(this);
                    image.setImageBitmap(thumb);
                    previews.addView(image,Ui.margin(Ui.lp(dp(72),dp(72)),0,0,dp(8),0));
                }
                choose.setText("重新选择照片");
            });
        },"repair-photos").start();
    }

    // Phone cameras often store orientation in EXIF. Apply it before stripping metadata.
    @android.annotation.TargetApi(24)
    private Bitmap orient(Uri uri, Bitmap bitmap) {
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            android.media.ExifInterface exif = new android.media.ExifInterface(stream);
            int orientation = exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1);
            android.graphics.Matrix matrix = new android.graphics.Matrix();
            switch (orientation) {
                case 2: matrix.setScale(-1,1); break;
                case 3: matrix.setRotate(180); break;
                case 4: matrix.setScale(1,-1); break;
                case 5: matrix.setRotate(90); matrix.postScale(-1,1); break;
                case 6: matrix.setRotate(90); break;
                case 7: matrix.setRotate(-90); matrix.postScale(-1,1); break;
                case 8: matrix.setRotate(-90); break;
                default: return bitmap;
            }
            Bitmap corrected = Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),matrix,true);
            if (corrected!=bitmap) bitmap.recycle();
            return corrected;
        } catch (Exception ignored) { return bitmap; }
    }

    private String value(EditText input) { return input.getText().toString().trim(); }
    private void confirm() {
        if (busy) return;
        String error = validate(value(phone),selectedType==null ? "" : selectedType.label,
                selectedArea==null ? "" : selectedArea.label,value(place),value(detail),value(note),photos.size());
        if (!error.isEmpty()) { toast(error); return; }
        new AlertDialog.Builder(this).setTitle("确认提交报修？")
                .setMessage(selectedType.label+"\n"+selectedArea.label+" "+value(place)+"\n"+value(phone)+" · "+photos.size()+" 张照片")
                .setNegativeButton("取消",null).setPositiveButton("确认提交",(dialog,index) -> submit()).show();
    }

    private void checkUser() throws Exception {
        if (!user.equals(Creds.user(this,Creds.PORTAL))) throw new IllegalStateException();
    }
    private void submit() {
        if (busy) return;
        lock(true,"正在检查并提交…");
        JSONObject form = new JSONObject();
        try {
            form.put("BXBM",reference).put("BXR",user).put("SJH",value(phone)).put("XMDM",selectedType.id)
                    .put("QYDM",selectedArea.id).put("GZDD",value(place)).put("GZMS",value(detail))
                    .put("BZ",value(note)).put("BXXN","").put("BXZT","").put("SJLY","");
        } catch (JSONException e) { finishForm("请核对填写内容",false); return; }
        new Thread(() -> {
            boolean sent = false;
            String failure = "未能检查报修规则，请确认门户登录后重试。";
            try {
                checkUser();
                String gate = get("getssbxpjkgInfo").getJSONObject("data").getString("PJKG");
                if ("1".equals(gate)) {
                    JSONArray rows = api.xgPost(BASE+"bxjl/bxjlcxbg.do?enlink-vpn","BXR="+URLEncoder.encode(user,"UTF-8")
                            +"&BXZT=4&pageSize=50&pageNumber=1").getJSONObject("datas").getJSONObject("bxjlcxbg").getJSONArray("rows");
                    for (int i=0;i<rows.length();i++) if ("4".equals(rows.getJSONObject(i).optString("BXZT"))) {
                        finishForm("有已完成的报修尚未评价，请先完成评价。",false);
                        return;
                    }
                } else if (!"0".equals(gate)) throw new JSONException("gate");
                checkUser();
                failure = "学校没有返回有效的照片附件编号，报修未提交。请稍后重试。";
                String token = api.uploadRepair(photos,reference);
                if (token.isEmpty()) throw new JSONException("attachment");
                form.put("GZTP",token);
                String body = "data="+URLEncoder.encode(form.toString(),"UTF-8");
                checkUser();
                sent = true;
                JSONObject response = api.xgPost(BASE+"repairApply/repairApplyAdd.do?enlink-vpn",body);
                String code = response.optString("code","");
                if ("0".equals(code)) finishForm("报修已提交，可在「报修进度」查看。",true);
                else if (code.isEmpty()) throw new JSONException("unknown");
                else finishForm(response.optString("msg","学校未受理，请核对内容。"),false);
            } catch (Exception e) {
                finishForm(sent ? "提交结果未确认，请先查看「报修进度」，避免重复提交。" : failure,sent);
            }
        },"repair-submit").start();
    }
    private void finishForm(String message,boolean terminal) {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            lock(false,"");
            if (terminal) { photos.clear(); header(); add(text(message,16,true),-2); }
            else new AlertDialog.Builder(this).setTitle("申请报修").setMessage(message).setPositiveButton("好",null).show();
        });
    }
}
