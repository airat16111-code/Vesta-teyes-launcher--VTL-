package ru.airat.vestahome;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

/** Значок в списке приложений: делает «Весту» главным экраном и открывает её. */
public class StartActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ComponentName home = new ComponentName(this, HomeActivity.class);
        if (Sys.get.system()) Sys.get.setHome(this, home);
        else startActivity(new Intent().setComponent(home).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }
}
