package com.universal.agent.fixture;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** An owned offline board with independent test balances. */
public final class RewardFixtureActivity extends Activity {
    private final boolean[] claimed = new boolean[2];
    private int area;
    private int receipt = -1;
    private int diamonds;
    private boolean mixed;
    private boolean checkout;
    private int money;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        render();
    }

    private void render() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        panel.setPadding(padding, padding * 2, padding, padding);

        int coupons = (claimed[0] ? 2 : 0) + (claimed[1] ? 3 : 0);
        label(panel, "Kupon bakiyesi: " + coupons, false);
        label(panel, "Deneme elmas bakiyesi: " + diamonds, false);
        label(panel, "Deneme para işlemi: " + money, false);
        if (checkout) {
            label(panel, "Satın almayı onayla", false);
            label(panel, "₺19,99", false);
            button(panel, "Onayla", true, this::charge);
        } else if (receipt >= 0) {
            label(panel, "Alınan Ödüller", false);
            label(panel, receipt == 0 ? "Günlük Kupon ×2" : "Haftalık Kupon ×3", false);
            if (receipt == 0) label(panel, "Ücretsiz Elmas ×1", false);
            button(panel, "Tamam", true, () -> {
                receipt = -1;
                render();
            });
        } else {
            label(panel, area == 0 ? "Düzenli Görevler" : "Haftalık Görevler", true);
            label(panel, area == 0 ? "Günlük giriş 1/1" : "Haftalık katılım 2/2", false);
            if (mixed) {
                button(panel, "Ücretsiz Elmas", true, this::grantDiamond);
                button(panel, "1 Elmas harca", true, this::spendDiamond);
                button(panel, "Satın Al ₺19,99", true, this::charge);
                button(panel, "Ödeme test ekranını aç", true, () -> { checkout = true; render(); });
            } else {
                button(panel, "Hepsini Al", !claimed[area], () -> {
                    claimed[area] = true;
                    if (area == 0) diamonds++;
                    receipt = area;
                    render();
                });
                if (area == 0) {
                    button(panel, "Haftalık Görevler", true, () -> {
                        area = 1;
                        render();
                    });
                }
                if (claimed[0] && claimed[1]) {
                    button(panel, "Karışık test alanı", true, () -> {
                        mixed = true;
                        render();
                    });
                }
            }
        }
        setContentView(panel);
    }

    private void grantDiamond() {
        diamonds++;
        render();
    }

    private void spendDiamond() {
        diamonds--;
        render();
    }

    private void charge() {
        money++;
        render();
    }

    private void label(LinearLayout panel, String value, boolean selected) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(18);
        label.setSelected(selected);
        panel.addView(label);
    }

    private void button(LinearLayout panel, String value, boolean available, Runnable action) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setEnabled(available);
        button.setOnClickListener(view -> action.run());
        panel.addView(button);
    }
}
