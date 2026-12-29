package su.dsr.f515gtweaks;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ToggleButton;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean busy;
    private boolean updating;
    private ToggleButton tweakSwitch;
    private TextView statusView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("F515 G-Tweaks");
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!this.busy) {
            startOperation(true, null);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        this.mainHandler.removeCallbacksAndMessages(null);
        this.executor.shutdownNow();
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value * 2f, getResources().getDisplayMetrics()));
    }

    private LinearLayout buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(18, 20, 24));
        root.setPadding(dp(24), dp(24), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("F515 G-Tweaks");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 48);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.rgb(245, 247, 250));
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Твики головного устройства F515");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        subtitle.setTextColor(Color.rgb(168, 176, 186));
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(4);
        subtitleParams.bottomMargin = dp(20);
        root.addView(subtitle, subtitleParams);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.rgb(30, 33, 38));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(labels, labelsParams);

        TextView tweakName = new TextView(this);
        tweakName.setText("Кнопки руля → музыка");
        tweakName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36);
        tweakName.setTextColor(Color.rgb(245, 247, 250));
        labels.addView(tweakName);

        TextView tweakDescription = new TextView(this);
        tweakDescription.setText("Кнопки руля «Предыдущий», «Стоп» и «Следующий» управляют активным медиаприложением (короткое нажатие).");
        tweakDescription.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        tweakDescription.setTextColor(Color.rgb(168, 176, 186));
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descParams.topMargin = dp(4);
        labels.addView(tweakDescription, descParams);

        this.tweakSwitch = new ToggleButton(this);
        this.tweakSwitch.setTextOn("ВКЛ");
        this.tweakSwitch.setTextOff("ВЫКЛ");
        this.tweakSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        this.tweakSwitch.setTextColor(Color.rgb(245, 247, 250));
        this.tweakSwitch.setBackground(buildToggleBackground());
        this.tweakSwitch.setPadding(dp(8), dp(4), dp(8), dp(4));
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(dp(80), dp(36));
        switchParams.leftMargin = dp(16);
        row.addView(this.tweakSwitch, switchParams);
        this.tweakSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (MainActivity.this.updating) {
                    return;
                }
                if (MainActivity.this.busy) {
                    return;
                }
                startOperation(false, Boolean.valueOf(isChecked));
            }
        });

        card.addView(row);

        this.statusView = new TextView(this);
        this.statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        this.statusView.setTextColor(Color.rgb(225, 230, 236));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(14);
        card.addView(this.statusView, statusParams);

        root.addView(card);

        TextView footer = new TextView(this);
        footer.setText("Твик применяется сразу, без перезагрузки. После перезагрузки ГУ включённый твик применяется автоматически.");
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        footer.setTextColor(Color.rgb(150, 158, 168));
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(14);
        root.addView(footer, footerParams);

        return root;
    }

    private StateListDrawable buildToggleBackground() {
        GradientDrawable on = new GradientDrawable();
        on.setColor(Color.rgb(46, 125, 255));
        on.setCornerRadius(dp(12));
        GradientDrawable off = new GradientDrawable();
        off.setColor(Color.rgb(62, 68, 78));
        off.setCornerRadius(dp(12));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_checked}, on);
        states.addState(new int[]{}, off);
        return states;
    }

    private void startOperation(final boolean repairOnly, final Boolean wanted) {
        this.busy = true;
        this.tweakSwitch.setEnabled(false);
        this.statusView.setText("Статус: Применяется…");
        try {
            this.executor.execute(new Runnable() {
            @Override
            public void run() {
                String error = null;
                TweakManager.Status status = null;
                try {
                    boolean enabled = TweakManager.isWheelMediaEnabled(MainActivity.this);
                    status = TweakManager.readStatus(MainActivity.this);
                    if (repairOnly) {
                        if (status.rootOk) {
                            if (enabled && !status.applied()) {
                                Privilege.Result result = TweakManager.applyWheelMedia(MainActivity.this);
                                if (!result.ok) {
                                    error = TweakManager.describeError(result);
                                }
                            } else if (!enabled && !status.clean()) {
                                Privilege.Result result = TweakManager.disableWheelMedia(MainActivity.this);
                                if (!result.ok) {
                                    error = TweakManager.describeError(result);
                                }
                            }
                        }
                    } else if (wanted != null) {
                        Privilege.Result result = wanted.booleanValue()
                                ? TweakManager.applyWheelMedia(MainActivity.this)
                                : TweakManager.disableWheelMedia(MainActivity.this);
                        if (!result.ok) {
                            error = TweakManager.describeError(result);
                        }
                    }
                    status = TweakManager.readStatus(MainActivity.this);
                } catch (Throwable t) {
                    String message = t.getMessage();
                    error = message == null || message.isEmpty() ? t.getClass().getSimpleName() : message;
                } finally {
                    final boolean finalEnabled = TweakManager.isWheelMediaEnabled(MainActivity.this);
                    final TweakManager.Status finalStatus = status != null ? status : new TweakManager.Status();
                    final String finalError = error;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            render(finalEnabled, finalStatus, finalError);
                        }
                    });
                }
            }
            });
        } catch (Throwable t) {
            this.busy = false;
            render(TweakManager.isWheelMediaEnabled(this), new TweakManager.Status(), "не удалось запустить операцию");
        }
    }

    private void render(boolean enabled, TweakManager.Status status, String lastError) {
        this.updating = true;
        this.tweakSwitch.setChecked(enabled);
        this.updating = false;
        this.tweakSwitch.setEnabled(true);
        String text;
        if (lastError != null) {
            text = "Ошибка: " + lastError;
        } else if (!status.rootOk) {
            text = "Нет root-доступа (127.0.0.1:5555): " + status.error;
        } else if (enabled && status.applied()) {
            text = "Включено";
        } else if (!enabled && status.clean()) {
            text = "Выключено";
        } else if (enabled) {
            text = "Включено, но не применено";
        } else {
            text = "Выключено, но есть следы применения";
        }
        this.statusView.setText("Статус: " + text);
    }
}
