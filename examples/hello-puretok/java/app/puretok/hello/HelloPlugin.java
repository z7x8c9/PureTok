package app.puretok.hello;

import android.content.Context;
import app.puretok.plugin.PurePlugin;

public final class HelloPlugin extends PurePlugin {
    @Override
    public void onStart(Context context) {
        puretok().log("HelloPlugin started");
        puretok().addSettingsAction(
                "Проверка HelloPlugin",
                "Показать диалог из DEX-плагина",
                new Runnable() {
                    @Override
                    public void run() {
                        puretok().showDialog("Hello PureTok", "DEX-плагин работает!");
                    }
                }
        );
    }
}
