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
import android.widget.Button;
import android.widget.CheckBox;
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
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor();
    private TextView updateInfoView;
    private TextView updateStatusView;
    private Button updateButton;
    private CheckBox autoUpdateCheck;
    private volatile boolean updateBusy;
    private boolean updatingUpdate;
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
        if (UpdateManager.isAutoUpdateEnabled(this)) {
            UpdateJobService.scheduleAutoUpdate(this);
        }
        startUpdateCheck();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        this.mainHandler.removeCallbacksAndMessages(null);
        this.executor.shutdownNow();
        this.updateExecutor.shutdownNow();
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

        addUpdateBar(root);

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

    private void addUpdateBar(LinearLayout root) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.rgb(30, 33, 38));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(16);
        root.addView(card, cardParams);

        this.updateInfoView = new TextView(this);
        this.updateInfoView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        this.updateInfoView.setTextColor(Color.rgb(235, 240, 246));
        this.updateInfoView.setText("Обновление версии. Текущая " + UpdateManager.currentVersion(this) + ". Доступная —");
        card.addView(this.updateInfoView);

        this.updateStatusView = new TextView(this);
        this.updateStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        this.updateStatusView.setTextColor(Color.rgb(160, 176, 190));
        LinearLayout.LayoutParams stParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stParams.topMargin = dp(4);
        card.addView(this.updateStatusView, stParams);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(10);
        card.addView(row, rowParams);

        this.updateButton = new Button(this);
        this.updateButton.setText("Обновить");
        this.updateButton.setAllCaps(false);
        this.updateButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        this.updateButton.setTextColor(Color.rgb(245, 247, 250));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(46, 125, 255));
        bg.setCornerRadius(dp(10));
        this.updateButton.setBackground(bg);
        this.updateButton.setPadding(dp(14), dp(6), dp(14), dp(6));
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row.addView(this.updateButton, btnParams);
        this.updateButton.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                startManualUpdate();
            }
        });

        this.autoUpdateCheck = new CheckBox(this);
        this.autoUpdateCheck.setText("Автообновление");
        this.autoUpdateCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        this.autoUpdateCheck.setTextColor(Color.rgb(225, 232, 240));
        LinearLayout.LayoutParams cbParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbParams.leftMargin = dp(14);
        row.addView(this.autoUpdateCheck, cbParams);
        this.updatingUpdate = true;
        this.autoUpdateCheck.setChecked(UpdateManager.isAutoUpdateEnabled(this));
        this.updatingUpdate = false;
        this.autoUpdateCheck.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (MainActivity.this.updatingUpdate) return;
                UpdateManager.setAutoUpdateEnabled(MainActivity.this, isChecked);
                if (isChecked) {
                    UpdateJobService.scheduleAutoUpdate(MainActivity.this);
                } else {
                    UpdateJobService.cancelAutoUpdate(MainActivity.this);
                }
                MainActivity.this.updateStatusView.setText(isChecked
                        ? "Автообновление включено (проверка раз в час)"
                        : "Автообновление выключено");
            }
        });
    }

    private void renderUpdate(UpdateManager.Info info, String message) {
        String cur = UpdateManager.currentVersion(this);
        String avail = (info != null && info.latestVersion != null && !info.latestVersion.isEmpty()) ? info.latestVersion : "—";
        this.updateInfoView.setText("Обновление версии. Текущая " + cur + ". Доступная " + avail);
        String st;
        if (message != null) {
            st = message;
        } else if (info == null) {
            st = "";
        } else if (info.error != null) {
            st = "Ошибка проверки: " + info.error;
        } else if (info.latestVersion == null || info.latestVersion.isEmpty()) {
            st = "Версия релиза не определена";
        } else if (info.newer) {
            st = "Доступно обновление " + info.latestVersion;
        } else if (UpdateManager.compareVersions(info.latestVersion, cur) == 0) {
            st = "Установлена последняя версия";
        } else {
            st = "Текущая версия новее релиза";
        }
        this.updateStatusView.setText(st);
    }

    private void startUpdateCheck() {
        if (this.updateBusy) return;
        this.updateBusy = true;
        this.updateButton.setEnabled(false);
        this.autoUpdateCheck.setEnabled(false);
        this.updateStatusView.setText("Проверка обновлений…");
        this.updateExecutor.execute(new Runnable() {
            @Override
            public void run() {
                UpdateManager.cleanupLeftovers(MainActivity.this);
                final UpdateManager.Info info = UpdateManager.checkCached(MainActivity.this);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        updateBusy = false;
                        updateButton.setEnabled(true);
                        autoUpdateCheck.setEnabled(true);
                        renderUpdate(info, null);
                    }
                });
            }
        });
    }

    private void startManualUpdate() {
        if (this.updateBusy) return;
        this.updateBusy = true;
        this.updateButton.setEnabled(false);
        this.autoUpdateCheck.setEnabled(false);
        this.updateStatusView.setText("Проверка и установка обновления…");
        this.updateExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final UpdateManager.Outcome outcome = UpdateManager.runUpdate(MainActivity.this);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        updateBusy = false;
                        updateButton.setEnabled(true);
                        autoUpdateCheck.setEnabled(true);
                        renderUpdate(outcome.info, outcome.message);
                    }
                });
            }
        });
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
