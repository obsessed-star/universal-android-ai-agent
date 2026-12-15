package com.universal.agent.fixture;

import android.app.Activity;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.TextView;

/** Emulator-only receiver. It does not use a map service or any network. */
public final class MapFixtureActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String data=getIntent().getDataString();
        String prefix="geo:0,0?q=";
        if(!Build.HARDWARE.contains("ranchu") || data==null || !data.startsWith(prefix)){
            finish();
            return;
        }
        TextView view=new TextView(this);
        view.setTextSize(22);
        view.setText("QA map received: "+Uri.decode(data.substring(prefix.length())));
        setContentView(view);
    }
    @Override protected void onPause() {
        super.onPause();
        getPackageManager().setComponentEnabledSetting(getComponentName(),
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            android.content.pm.PackageManager.DONT_KILL_APP);
    }
}