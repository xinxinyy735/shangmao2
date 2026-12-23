package cn.tgu.shangmao2;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 首次进入 / 换账号时的登录页：学工号 + 密码 + 记住密码。
 * 密码用 Keystore 加密后存本机，门户、学工、学习通三处共用同一份凭据。
 */
public class LoginActivity extends CampusScreen {

    private EditText userInput;
    private EditText passInput;
    private CheckBox remember;
    private String mode = "admin";
    private boolean firstRun;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String m = getIntent().getStringExtra("mode");
        if (m != null) mode = m;
        firstRun = getIntent().getBooleanExtra("first", false);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.bg(this));
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(40), dp(22), dp(24));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 图标：固定用 App 图标（跟着安装包图标走），不受「我的 → 换 Logo」影响
        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setGravity(Gravity.CENTER);
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setColor(Color.parseColor("#FFFFFF"));
        iconBg.setCornerRadius(dp(22));
        iconBox.setBackground(iconBg);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setScaleType(ImageView.ScaleType.FIT_XY);
        iconBox.setClipToOutline(true);
        iconBox.addView(icon, new LinearLayout.LayoutParams(dp(58), dp(58)));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(dp(72), dp(72));
        root.addView(iconBox, ibLp);

        TextView title = new TextView(this);
        title.setText("cx".equals(mode) ? "学习通" : "商贸助手");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Ui.text(this));
        title.setPadding(0, dp(18), 0, dp(4));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("cx".equals(mode) ? "用学习通账号登录，抓作业和成绩" : "登录教务系统，导入本学期课表");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sub.setTextColor(Ui.sub(this));
        sub.setPadding(0, 0, 0, dp(22));
        root.addView(sub);

        // 卡片
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Ui.cardColor(this));
        cardBg.setCornerRadius(dp(24));
        card.setBackground(cardBg);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        root.addView(card);

        card.addView(label("学号"));
        userInput = input("请输入学号", InputType.TYPE_CLASS_TEXT);
        card.addView(userInput);

        card.addView(label("密码"));
        LinearLayout passRow = new LinearLayout(this);
        passRow.setOrientation(LinearLayout.HORIZONTAL);
        passRow.setGravity(Gravity.CENTER_VERTICAL);
        passInput = input("请输入密码", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(0, dp(50), 1f);
        passInput.setLayoutParams(pwLp);
        passRow.addView(passInput);

        final TextView eye = new TextView(this);
        eye.setText("👁");
        eye.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        eye.setPadding(dp(10), dp(8), dp(6), dp(8));
        eye.setOnClickListener(new View.OnClickListener() {
            private boolean shown;
            @Override
            public void onClick(View v) {
                shown = !shown;
                passInput.setInputType(InputType.TYPE_CLASS_TEXT
                        | (shown ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                         : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                passInput.setSelection(passInput.getText().length());
            }
        });
        passRow.addView(eye);
        card.addView(passRow);

        remember = new CheckBox(this);
        remember.setText("记住密码，下次导入免输入");
        remember.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        remember.setTextColor(Ui.text(this));
        remember.setChecked(true);
        remember.setPadding(0, dp(6), 0, dp(12));
        card.addView(remember);

        TextView btn = new TextView(this);
        btn.setText("登录");
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#1B4C8F"));
        btnBg.setCornerRadius(dp(30));
        btn.setElevation(dp(2));
        btn.setBackground(btnBg);
        btn.setPadding(0, dp(14), 0, dp(14));
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submit();
            }
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = dp(4);
        card.addView(btn, btnLp);

        TextView foot = new TextView(this);
        foot.setText("cx".equals(mode)
                ? "学习通账号单独保存，和门户账号互不影响\n可在「我的」里随时换账号"
                : "账号密码加密保存在本机，课表数据直连学校系统\n欢迎与初次设置 · 可在「我的」里随时换账号");
        foot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        foot.setTextColor(Ui.sub(this));
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(dp(6), dp(18), dp(6), 0);
        foot.setLineSpacing(dp(3), 1f);
        root.addView(foot);

        setContentView(scroll);

        String u = Creds.user(this, realm());
        String p = Creds.pass(this, realm());
        if (!u.isEmpty()) {
            userInput.setText(u);
            passInput.setText(p);
            remember.setChecked(Creds.has(this, realm()));
            if (p.isEmpty()) passInput.requestFocus();
        }
        if (firstRun) {
            sub.setText("cx".equals(mode) ? "第一次使用学习通：登录一次，之后自动抓取" : "第一次使用：登录一次，之后自动抓取");
            TextView skip = new TextView(this);
            skip.setText("先逛逛，稍后在「我的」里登录");
            skip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            skip.setTextColor(Ui.sub(this));
            skip.setGravity(Gravity.CENTER);
            skip.setPadding(0, dp(16), 0, 0);
            skip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setResult(RESULT_OK, new Intent());
                    finish();
                }
            });
            root.addView(skip);
        }
    }

    private String realm() {
        return "cx".equals(mode) ? Creds.CX : Creds.PORTAL;
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t.setTextColor(Ui.sub(this));
        t.setPadding(dp(2), dp(8), 0, dp(6));
        return t;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setSingleLine(true);
        e.setPadding(dp(14), 0, dp(14), 0);
        e.setBackground(roundRect(Ui.cardColor(this), Ui.line(this), dp(12)));
        e.setTextColor(Ui.text(this));
        e.setHintTextColor(Ui.sub(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        e.setLayoutParams(lp);
        return e;
    }

    private GradientDrawable roundRect(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    private void submit() {
        String u = userInput.getText().toString().trim();
        String p = passInput.getText().toString();
        if (u.isEmpty()) { toast("先填学工号"); return; }
        if (p.isEmpty()) { toast("先填密码"); return; }

        if (remember.isChecked()) Creds.save(this, realm(), u, p);
        else Creds.clear(this, realm());

        if ("cx".equals(mode)) {
            Intent i = new Intent(this, WebLoginActivity.class);
            i.putExtra(WebLoginActivity.EXTRA_MODE, mode);
            i.putExtra("user", u);
            i.putExtra("pass", p);
            i.putExtra(WebLoginActivity.EXTRA_AUTO, true);
            startActivityForResult(i, 2001);
            return;
        }
        // 纯接口登录（不走 WebView / HTML 页面）
        toast("正在通过接口登录…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject me = PortalApi.get().login(u, p);
                    JSONObject data = me.optJSONObject("data");
                    String name = data != null ? data.optString("userName", "") : "";
                    JSONArray courses = new JSONArray();
                    try {
                        String html = PortalApi.get().timetableHtml("2026-2027-1");
                        courses = PortalApi.get().parseTimetable(html);
                    } catch (Throwable t) { }
                    JSONObject res = new JSONObject();
                    JSONObject prof = new JSONObject();
                    prof.put("name", name);
                    res.put("profile", prof);
                    res.put("courses", courses);
                    final String json = res.toString();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            Intent out = new Intent();
                            out.putExtra(WebLoginActivity.EXTRA_RESULT, json);
                            setResult(RESULT_OK, out);
                            finish();
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        public void run() { toast("接口登录失败：" + t.getMessage()); }
                    });
                }
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 2001) {
            if (resultCode == RESULT_OK && data != null) setResult(RESULT_OK, data);
            finish();
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
