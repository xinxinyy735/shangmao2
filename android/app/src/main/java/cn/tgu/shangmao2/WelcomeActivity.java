package cn.tgu.shangmao2;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 第一次进来先打个招呼，让用户起个名字；存进 prefs 后回首页显示「好，<名字>」。
 * 只在没有昵称时出现，之后不再打扰。
 */
public class WelcomeActivity extends Activity {

    public static final String PREF_NICK = "nick_name";
    /** 欢迎页是否走完过一次（走完就不再自动弹） */
    public static final String PREF_DONE = "welcome_done";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F4F4F7"));
        root.setPadding(dp(26), dp(56), dp(26), dp(26));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        // 固定用 App 图标（跟着安装包图标走），不受「我的 → 换 Logo」影响
        android.widget.ImageView logo = new android.widget.ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(dp(24));
        box.setColor(Color.WHITE);
        logo.setBackground(box);
        logo.setClipToOutline(true);
        root.addView(logo, new LinearLayout.LayoutParams(dp(96), dp(96)));

        TextView title = new TextView(this);
        title.setText("欢迎使用商贸助手");
        title.setTextSize(23);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#1B1B20"));
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(22);
        root.addView(title, tlp);

        TextView sub = new TextView(this);
        sub.setText("先给自己起个名字，首页会用它跟你打招呼");
        sub.setTextSize(13.5f);
        sub.setTextColor(Color.parseColor("#7B7B85"));
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(8);
        root.addView(sub, slp);

        EditText name = new EditText(this);
        name.setHint("欢迎同学，写下你的名字");
        name.setTextSize(16);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        name.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(Color.WHITE);
        name.setBackground(bg);
        name.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(24);
        root.addView(name, nlp);

        final Button go = new Button(this);
        go.setText("开始使用");
        go.setAllCaps(false);
        go.setTextSize(16);
        go.setTextColor(Color.WHITE);
        GradientDrawable bb = new GradientDrawable();
        bb.setCornerRadius(dp(14));
        bb.setColor(Color.parseColor("#2C5BD6"));
        go.setBackground(bb);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        glp.topMargin = dp(18);
        root.addView(go, glp);

        final TextView hi = new TextView(this);
        hi.setTextSize(18);
        hi.setTextColor(Color.parseColor("#1B1B20"));
        hi.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(18);
        root.addView(hi, hlp);

        View.OnClickListener submit = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String n = name.getText().toString().trim();
                if (n.isEmpty()) {
                    Toast.makeText(WelcomeActivity.this, "先起个名字吧", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (n.length() > 8) n = n.substring(0, 8);
                getSharedPreferences("tgu", MODE_PRIVATE).edit()
                        .putString(PREF_NICK, n)
                        .putBoolean(PREF_DONE, true)
                        .apply();
                // 「好，<名字>」先给用户看一眼，再进首页
                hi.setText("好，" + n + "。");
                go.setEnabled(false);
                go.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        Intent li = new Intent(WelcomeActivity.this, LoginActivity.class);
                        li.putExtra("first", true);
                        li.putExtra("mode", "admin");
                        startActivityForResult(li, 9001);
                    }
                }, 700);
            }
        };
        go.setOnClickListener(submit);
        name.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submit.onClick(v);
                    return true;
                }
                return false;
            }
        });

        setContentView(root);
        name.requestFocus();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 9001) {
            Intent m = new Intent(this, NativeMain.class);
            if (data != null && data.getStringExtra(WebLoginActivity.EXTRA_RESULT) != null) {
                m.putExtra(WebLoginActivity.EXTRA_RESULT, data.getStringExtra(WebLoginActivity.EXTRA_RESULT));
            }
            startActivity(m);
            finish();
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
