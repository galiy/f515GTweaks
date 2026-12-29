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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ToggleButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String ID_WHEEL = "wheel_media";
    private static final String ID_COVER = "cluster_cover";
    private static final String ID_ENGINE = "cluster_engine";

    private static final class Card {
        String id;
        ToggleButton toggle;
        TextView status;
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<Card> cards = new ArrayList<Card>();
    private final Map<String, String> errors = new HashMap<String, String>();
    private volatile boolean busy;
    private boolean updating;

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
            startOperation(null, null);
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

    private ScrollView buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(18, 20, 24));
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(18, 20, 24));
        root.setPadding(dp(24), dp(24), dp(24), dp(24));
        scroll.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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

        addCard(root, ID_WHEEL, "Кнопки руля → музыка",
                "Кнопки руля «Предыдущий», «Стоп» и «Следующий» управляют активным медиаприложением (короткое нажатие).");
        addCard(root, ID_COVER, "Убрать обложку с приборки",
                "Скрывает штатную карточку трека (обложку) на правой половине приборной панели.");
        addCard(root, ID_ENGINE, "Тахометр и температура двигателя",
                "Стрелочный тахометр с дублированием цифрами и температурой двигателя на месте обложки на приборной панели.");

        TextView footer = new TextView(this);
        footer.setText("Твики применяются сразу, без перезагрузки. После перезагрузки ГУ включённые твики применяются автоматически.");
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        footer.setTextColor(Color.rgb(150, 158, 168));
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(14);
        root.addView(footer, footerParams);

        return scroll;
    }

    private void addCard(LinearLayout root, String id, String name, String description) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.rgb(30, 33, 38));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(16);
        root.addView(card, cardParams);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(labels, labelsParams);

        TextView nameView = new TextView(this);
        nameView.setText(name);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36);
        nameView.setTextColor(Color.rgb(245, 247, 250));
        labels.addView(nameView);

        TextView descView = new TextView(this);
        descView.setText(description);
        descView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        descView.setTextColor(Color.rgb(168, 176, 186));
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descParams.topMargin = dp(4);
        labels.addView(descView, descParams);

        final Card cardUi = new Card();
        cardUi.id = id;
        ToggleButton toggle = new ToggleButton(this);
        toggle.setTextOn("ВКЛ");
        toggle.setTextOff("ВЫКЛ");
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        toggle.setTextColor(Color.rgb(245, 247, 250));
        toggle.setBackground(buildToggleBackground());
        toggle.setPadding(dp(8), dp(4), dp(8), dp(4));
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(dp(80), dp(36));
        toggleParams.leftMargin = dp(16);
        row.addView(toggle, toggleParams);
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (MainActivity.this.updating || MainActivity.this.busy) {
                    return;
                }
                MainActivity.this.errors.remove(cardUi.id);
                startOperation(cardUi.id, Boolean.valueOf(isChecked));
            }
        });
        cardUi.toggle = toggle;
        card.addView(row);

        TextView status = new TextView(this);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        status.setTextColor(Color.rgb(225, 230, 236));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(14);
        card.addView(status, statusParams);
        cardUi.status = status;
        this.cards.add(cardUi);
    }

    private void startOperation(final String target, final Boolean wanted) {
        this.busy = true;
        if (target == null) {
            this.errors.clear();
        }
        for (Card card : this.cards) {
            card.toggle.setEnabled(false);
            if (target == null || card.id.equals(target)) {
                card.status.setText("Статус: Применяется…");
            }
        }
        try {
            this.executor.execute(new Runnable() {
                @Override
                public void run() {
                    String error = null;
                    String errorId = target;
                    try {
                        if (target == null) {
                            TweakManager.repairIfNeeded(MainActivity.this);
                        } else if (wanted != null) {
                            Privilege.Result result;
                            if (ID_WHEEL.equals(target)) {
                                result = wanted.booleanValue()
                                        ? TweakManager.applyWheelMedia(MainActivity.this)
                                        : TweakManager.disableWheelMedia(MainActivity.this);
                            } else if (ID_COVER.equals(target)) {
                                result = wanted.booleanValue()
                                        ? TweakManager.applyClusterCover(MainActivity.this)
                                        : TweakManager.disableClusterCover(MainActivity.this);
                            } else {
                                result = wanted.booleanValue()
                                        ? TweakManager.applyClusterEngine(MainActivity.this)
                                        : TweakManager.disableClusterEngine(MainActivity.this);
                            }
                            if (!result.ok) {
                                error = TweakManager.describeError(result);
                            }
                        }
                    } catch (Throwable t) {
                        String message = t.getMessage();
                        error = message == null || message.isEmpty() ? t.getClass().getSimpleName() : message;
                        errorId = target;
                    }
                    boolean wEnabled = TweakManager.isWheelMediaEnabled(MainActivity.this);
                    boolean cEnabled = TweakManager.isClusterCoverEnabled(MainActivity.this);
                    boolean eEnabled = TweakManager.isClusterEngineEnabled(MainActivity.this);
                    TweakManager.Status wStatus = TweakManager.readStatus(MainActivity.this);
                    TweakManager.CoverStatus cStatus = TweakManager.readCoverStatus(MainActivity.this);
                    TweakManager.EngineStatus eStatus = TweakManager.readEngineStatus(MainActivity.this);
                    final boolean fw = wEnabled;
                    final boolean fc = cEnabled;
                    final boolean fe = eEnabled;
                    final TweakManager.Status fws = wStatus;
                    final TweakManager.CoverStatus fcs = cStatus;
                    final TweakManager.EngineStatus fes = eStatus;
                    final String ferr = error;
                    final String ferrId = errorId;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            if (ferr != null && ferrId != null) {
                                errors.put(ferrId, ferr);
                            }
                            render(fw, fws, fc, fcs, fe, fes);
                        }
                    });
                }
            });
        } catch (Throwable t) {
            this.busy = false;
            this.errors.put(target != null ? target : ID_WHEEL, "не удалось запустить операцию");
            render(TweakManager.isWheelMediaEnabled(this), new TweakManager.Status(),
                    TweakManager.isClusterCoverEnabled(this), new TweakManager.CoverStatus(),
                    TweakManager.isClusterEngineEnabled(this), new TweakManager.EngineStatus());
        }
    }

    private void render(boolean wheelEnabled, TweakManager.Status wheelStatus,
                        boolean coverEnabled, TweakManager.CoverStatus coverStatus,
                        boolean engineEnabled, TweakManager.EngineStatus engineStatus) {
        this.updating = true;
        for (Card card : this.cards) {
            boolean enabled;
            boolean rootOk;
            boolean applied;
            String statusError;
            String provider = "";
            if (ID_WHEEL.equals(card.id)) {
                enabled = wheelEnabled;
                rootOk = wheelStatus.rootOk;
                applied = wheelStatus.applied();
                statusError = wheelStatus.error;
            } else if (ID_COVER.equals(card.id)) {
                enabled = coverEnabled;
                rootOk = coverStatus.rootOk;
                applied = coverStatus.applied();
                statusError = coverStatus.error;
                provider = coverStatus.provider;
            } else {
                enabled = engineEnabled;
                rootOk = engineStatus.rootOk;
                applied = engineStatus.applied();
                statusError = engineStatus.error;
            }
            card.toggle.setChecked(enabled);
            card.toggle.setEnabled(!this.busy);
            String error = this.errors.get(card.id);
            String text;
            if (error != null) {
                text = "Ошибка: " + error;
            } else if (!rootOk) {
                text = "Нет root-доступа (127.0.0.1:5555): " + statusError;
            } else if (enabled && applied) {
                String p = "";
                if ("toolbox".equals(provider)) {
                    p = "iSpace Toolbox";
                } else if ("evodesk".equals(provider)) {
                    p = "EvoDesk";
                }
                text = p.isEmpty() ? "Включено" : "Включено (" + p + ")";
            } else if (!enabled && !applied) {
                text = "Выключено";
            } else if (enabled) {
                text = "Включено, но не применено";
            } else {
                text = "Выключено, но есть следы применения";
            }
            card.status.setText("Статус: " + text);
        }
        this.updating = false;
    }
}
