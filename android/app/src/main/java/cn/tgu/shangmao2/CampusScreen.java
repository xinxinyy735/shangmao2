package cn.tgu.shangmao2;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;

public abstract class CampusScreen extends Activity {
    static final String STYLE = "appearance";

    @Override protected void attachBaseContext(Context base) {
        int mode = base.getSharedPreferences("local_features",MODE_PRIVATE).getInt(STYLE,0);
        if (mode == 1 || mode == 2) {
            Configuration config = new Configuration();
            config.uiMode = mode == 2 ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
            base = base.createConfigurationContext(config);
        }
        super.attachBaseContext(base);
    }

    @Override protected void onCreate(Bundle saved) {
        setTheme(Ui.dark(this) ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(saved);
        Ui.systemBars(this);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) return;
        View decor = getWindow().getDecorView();
        int mask=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (android.os.Build.VERSION.SDK_INT>=26) mask |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int flags=decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(Ui.dark(this) ? flags & ~mask : flags | mask);
    }
}
