package cn.tgu.shangmao2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

final class LifeRepairCard extends LinearLayout {
    LifeRepairCard(Activity screen, Runnable progress) {
        super(screen);
        setOrientation(VERTICAL);
        setLayoutParams(Ui.margin(Ui.lp(-1, -2), 0, 0, 0, Ui.dp(screen, 10)));
        LinearLayout box = Ui.card(screen);
        TextView title = Ui.text(screen, 16, Ui.text(screen), true);
        title.setText("🛠️  我的报修");
        box.addView(title);
        LinearLayout actions = Ui.lifeActions(screen, "申请报修", () -> apply(screen), "报修进度", progress);
        box.addView(actions, Ui.margin(Ui.lp(-1, -2), 0, Ui.dp(screen, 12), 0, 0));
        addView(box, Ui.lp(-1, -2));
    }

    private static void apply(Activity screen) {
        Uri form = Uri.parse(PortalApi.CLIENT + PortalApi.XG + "/xsfw/sys/ssbxapp/*default/index.do#/wybx");
        Intent open = new Intent(Intent.ACTION_VIEW, form);
        // Use a Custom Tab where available. The browser handles sign-in and attachments.
        Bundle extras = new Bundle();
        extras.putBinder("android.support.customtabs.extra.SESSION", null);
        open.putExtras(extras);
        try {
            screen.startActivity(open);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(screen, "无法打开学校报修页面，请检查浏览器", Toast.LENGTH_LONG).show();
        }
    }

    static void showProgress(Activity screen, String user, String password) {
        AlertDialog dialog = new AlertDialog.Builder(screen)
                .setTitle("报修进度")
                .setMessage("正在查询报修进度…")
                .setNegativeButton("刷新", null)
                .setPositiveButton("关闭", null)
                .show();
        Button refresh = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        refresh.setOnClickListener(v -> load(screen, user, password, dialog, refresh));
        load(screen, user, password, dialog, refresh);
    }

    private static void load(Activity screen, String user, String password,
                             AlertDialog dialog, Button refresh) {
        if (!user.equals(Creds.user(screen, Creds.PORTAL))) {
            dialog.setMessage("账号已变更，请重新打开报修进度。");
            return;
        }
        refresh.setEnabled(false);
        dialog.setMessage("正在查询报修进度…");
        new Thread(() -> {
            String message;
            try {
                PortalApi api = new PortalApi();
                JSONObject identity = api.login(user, password).optJSONObject("data");
                if (identity == null || identity.optString("userName", "").trim().isEmpty()) {
                    throw new IllegalStateException("未获取到门户身份");
                }
                JSONArray rows = api.repairList(user);
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < Math.min(rows.length(), 12); i++) {
                    if (i > 0) text.append("\n\n");
                    text.append(new RepairRecord(rows.getJSONObject(i)).display());
                }
                message = rows.length() == 0 ? "暂无报修记录" : text.toString();
            } catch (Exception e) {
                message = "暂时无法读取报修进度，请刷新重试。";
            }
            final String result = message;
            screen.runOnUiThread(() -> {
                if (screen.isFinishing() || screen.isDestroyed() || !dialog.isShowing()) return;
                dialog.setMessage(user.equals(Creds.user(screen, Creds.PORTAL))
                        ? result : "账号已变更，请重新打开报修进度。");
                refresh.setEnabled(true);
            });
        }, "repair-progress").start();
    }
}
