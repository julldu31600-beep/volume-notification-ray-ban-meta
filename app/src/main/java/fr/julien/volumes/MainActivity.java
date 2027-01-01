package fr.julien.volumes;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.Manifest;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Volumes : un curseur par flux audio système, plus la baisse
 * automatique à l'arrivée d'un message (voir DuckManager).
 * Écran principal épuré depuis la v1.4 : les cinq curseurs, plus
 * l'interrupteur de baisse automatique et son curseur. Tout le reste
 * (applications concernées, simulation, autorisations, journal,
 * conseils) vit dans SettingsActivity, derrière la roue crantée.
 * Langue toujours automatique : celle du téléphone, repli anglais.
 */
public class MainActivity extends Activity {

    private static final int ACCENT = Color.parseColor("#F5A623");
    private static final int MUTED = Color.parseColor("#B8C2D9");
    private static final int CARD = Color.parseColor("#1B2742");

    private static class StreamDef {
        final int stream;
        final int labelRes;
        final int descRes;
        final int testType;      // type RingtoneManager, -1 = pas de test
        final int testUsage;     // AudioAttributes usage pour le test
        SeekBar bar;
        TextView value;

        StreamDef(int stream, int labelRes, int descRes, int testType, int testUsage) {
            this.stream = stream;
            this.labelRes = labelRes;
            this.descRes = descRes;
            this.testType = testType;
            this.testUsage = testUsage;
        }
    }

    private final List<StreamDef> streams = new ArrayList<>();
    private AudioManager audio;
    private TextView warningText;
    // Section « Baisse automatique messages » (v1.1)
    private Switch autoSwitch;
    private SeekBar targetBar;
    private TextView targetValue;
    private boolean updatingAuto;
    private int draggingStream = -1;
    private Ringtone playing;
    private final Handler handler = new Handler(Looper.getMainLooper());

    /** Resynchronise les curseurs quand le volume change ailleurs. */
    private final ContentObserver volumeObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            refreshAll(draggingStream);
        }
    };

    /** Quand la sortie change (lunettes Bluetooth connectées/retirées),
     *  les niveaux peuvent différer : on relit tout. */
    private final AudioDeviceCallback deviceCallback = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            refreshAll(-1);
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            refreshAll(-1);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        streams.add(new StreamDef(AudioManager.STREAM_NOTIFICATION,
                R.string.stream_notifications,
                R.string.stream_notifications_desc,
                RingtoneManager.TYPE_NOTIFICATION,
                AudioAttributes.USAGE_NOTIFICATION));
        streams.add(new StreamDef(AudioManager.STREAM_MUSIC,
                R.string.stream_media,
                R.string.stream_media_desc,
                RingtoneManager.TYPE_NOTIFICATION,
                AudioAttributes.USAGE_MEDIA));
        streams.add(new StreamDef(AudioManager.STREAM_RING,
                R.string.stream_ringtone,
                R.string.stream_ringtone_desc,
                RingtoneManager.TYPE_RINGTONE,
                AudioAttributes.USAGE_NOTIFICATION_RINGTONE));
        streams.add(new StreamDef(AudioManager.STREAM_ALARM,
                R.string.stream_alarm,
                R.string.stream_alarm_desc,
                RingtoneManager.TYPE_ALARM,
                AudioAttributes.USAGE_ALARM));
        streams.add(new StreamDef(AudioManager.STREAM_VOICE_CALL,
                R.string.stream_calls,
                R.string.stream_calls_desc,
                -1, 0));

        setContentView(buildUi());
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            // Sert uniquement à afficher le nom de l'appareil Bluetooth
            // connecté (ex. les lunettes). Refusée, l'app marche pareil,
            // avec un libellé générique.
            requestPermissions(
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshAll(-1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        getContentResolver().registerContentObserver(
                Settings.System.CONTENT_URI, true, volumeObserver);
        audio.registerAudioDeviceCallback(deviceCallback, handler);
        refreshAll(-1);
    }

    @Override
    protected void onPause() {
        super.onPause();
        getContentResolver().unregisterContentObserver(volumeObserver);
        audio.unregisterAudioDeviceCallback(deviceCallback);
        stopTest();
    }

    // ------------------------------------------------------------------ UI

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        // En-tête : titre + petite roue crantée vers les réglages.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Volumes");
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        Button gear = new Button(this);
        gear.setText("\u2699");
        gear.setTextSize(22);
        gear.setTextColor(MUTED);
        gear.setBackgroundColor(Color.TRANSPARENT);
        gear.setContentDescription(getString(R.string.settings_open));
        gear.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        gear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(
                        MainActivity.this, SettingsActivity.class));
            }
        });
        header.addView(gear);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.bottomMargin = dp(12);
        header.setLayoutParams(hp);
        root.addView(header);

        // Bandeau discret, visible seulement si la baisse automatique
        // est activée mais qu'une autorisation indispensable manque.
        warningText = new TextView(this);
        warningText.setText(R.string.permission_warning);
        warningText.setTextSize(14);
        warningText.setTextColor(Color.parseColor("#FF8A80"));
        warningText.setBackgroundColor(CARD);
        warningText.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.bottomMargin = dp(12);
        warningText.setLayoutParams(wp);
        warningText.setVisibility(View.GONE);
        warningText.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(
                        MainActivity.this, SettingsActivity.class));
            }
        });
        root.addView(warningText);

        for (StreamDef def : streams) {
            root.addView(buildCard(def));
        }

        root.addView(buildAutoCard());
        return scroll;
    }

    private View buildCard(final StreamDef def) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(CARD);
        int pad = dp(16);
        card.setPadding(pad, dp(12), pad, dp(12));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.bottomMargin = dp(12);
        card.setLayoutParams(cp);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView label = new TextView(this);
        label.setText(def.labelRes);
        label.setTextSize(19);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Color.WHITE);
        labels.addView(label);

        TextView desc = new TextView(this);
        desc.setText(def.descRes);
        desc.setTextSize(13);
        desc.setTextColor(MUTED);
        labels.addView(desc);
        header.addView(labels);

        def.value = new TextView(this);
        def.value.setTextSize(17);
        def.value.setTypeface(Typeface.DEFAULT_BOLD);
        def.value.setTextColor(ACCENT);
        def.value.setGravity(Gravity.END);
        header.addView(def.value);

        if (def.testType >= 0) {
            Button test = new Button(this);
            test.setText(R.string.test_button);
            test.setAllCaps(false);
            test.setTextSize(14);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
            tp.leftMargin = dp(10);
            test.setLayoutParams(tp);
            test.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { playTest(def); }
            });
            header.addView(test);
        }
        card.addView(header);

        def.bar = new SeekBar(this);
        def.bar.setMax(Math.max(1, audio.getStreamMaxVolume(def.stream)));
        def.bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        def.bar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        def.bar.setPadding(dp(8), dp(18), dp(8), dp(14));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        def.bar.setLayoutParams(bp);
        def.bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                updateValue(def, progress);
                if (fromUser) {
                    applyVolume(def, progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                draggingStream = def.stream;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                draggingStream = -1;
                // Si le constructeur lie deux flux (notifications/sonnerie),
                // l'autre curseur doit refléter le changement.
                handler.postDelayed(new Runnable() {
                    @Override public void run() { refreshAll(-1); }
                }, 200);
            }
        });
        card.addView(def.bar);
        return card;
    }

    // ------------------------------------- Baisse automatique messages

    private View buildAutoCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(CARD);
        int pad = dp(16);
        card.setPadding(pad, dp(12), pad, dp(12));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.bottomMargin = dp(12);
        card.setLayoutParams(cp);

        autoSwitch = new Switch(this);
        autoSwitch.setText(R.string.auto_enable);
        autoSwitch.setTextSize(16);
        autoSwitch.setTextColor(Color.WHITE);
        autoSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                if (updatingAuto) return;
                Prefs.get(MainActivity.this).edit()
                        .putBoolean(Prefs.ENABLED, checked).apply();
                if (!checked) DuckManager.restore(MainActivity.this, true);
            }
        });
        card.addView(autoSwitch);

        LinearLayout targetHeader = new LinearLayout(this);
        targetHeader.setOrientation(LinearLayout.HORIZONTAL);
        targetHeader.setGravity(Gravity.CENTER_VERTICAL);
        targetHeader.setPadding(0, dp(12), 0, 0);
        TextView targetLabel = new TextView(this);
        targetLabel.setText(R.string.target_label);
        targetLabel.setTextSize(16);
        targetLabel.setTextColor(Color.WHITE);
        targetLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        targetHeader.addView(targetLabel);
        targetValue = new TextView(this);
        targetValue.setTextSize(17);
        targetValue.setTypeface(Typeface.DEFAULT_BOLD);
        targetValue.setTextColor(ACCENT);
        targetHeader.addView(targetValue);
        card.addView(targetHeader);

        targetBar = new SeekBar(this);
        targetBar.setMax(100);
        targetBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        targetBar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        targetBar.setPadding(dp(8), dp(18), dp(8), dp(14));
        targetBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                targetValue.setText(getString(R.string.percent_value, progress));
                if (fromUser && !updatingAuto) {
                    Prefs.get(MainActivity.this).edit()
                            .putInt(Prefs.TARGET_PERCENT, progress).apply();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        card.addView(targetBar);

        return card;
    }

    /** L'accès aux notifications est-il accordé à Volumes ? */
    private boolean listenerAccessGranted() {
        String enabled = Settings.Secure.getString(
                getContentResolver(), "enabled_notification_listeners");
        if (enabled == null) return false;
        ComponentName mine = new ComponentName(this, MessageListenerService.class);
        for (String part : enabled.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(part);
            if (cn != null && cn.getPackageName().equals(getPackageName())) {
                return true;
            }
            if (part.equals(mine.flattenToString())) return true;
        }
        return false;
    }

    private void updateAutoSection() {
        if (autoSwitch == null) return;
        updatingAuto = true;
        autoSwitch.setChecked(Prefs.enabled(this));
        targetBar.setProgress(Prefs.targetPercent(this));
        targetValue.setText(getString(
                R.string.percent_value, Prefs.targetPercent(this)));
        updatingAuto = false;

        // Bandeau seulement en cas de vrai problème : baisse activée
        // mais le canal choisi ne peut pas être détecté.
        boolean smsGranted = checkSelfPermission(
                Manifest.permission.RECEIVE_SMS)
                == PackageManager.PERMISSION_GRANTED;
        boolean needsListener = Prefs.appWhatsapp(this)
                || Prefs.appMessenger(this);
        boolean problem = Prefs.enabled(this) && (
                (!Prefs.appSms(this) && !needsListener)
                || (Prefs.appSms(this) && !smsGranted)
                || (needsListener && !listenerAccessGranted()));
        warningText.setVisibility(problem ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------- Volumes

    private void applyVolume(StreamDef def, int level) {
        try {
            audio.setStreamVolume(def.stream, level, 0);
        } catch (SecurityException e) {
            // Peut arriver si le mode Ne pas déranger verrouille la sonnerie.
            Toast.makeText(this, R.string.volume_refused,
                    Toast.LENGTH_LONG).show();
            refreshAll(-1);
        }
    }

    /** Relit tous les volumes système et remet les curseurs à jour. */
    private void refreshAll(int skipStream) {
        for (StreamDef def : streams) {
            if (def.bar == null || def.stream == skipStream) continue;
            int max = Math.max(1, audio.getStreamMaxVolume(def.stream));
            int current = audio.getStreamVolume(def.stream);
            def.bar.setMax(max);
            def.bar.setProgress(current);
            updateValue(def, current);
        }
        updateAutoSection();
    }

    private void updateValue(StreamDef def, int level) {
        int max = Math.max(1, audio.getStreamMaxVolume(def.stream));
        int percent = Math.round(level * 100f / max);
        def.value.setText(getString(
                R.string.stream_value, percent, level, max));
    }

    // ---------------------------------------------------------------- Test

    private void playTest(StreamDef def) {
        stopTest();
        Uri uri = RingtoneManager.getDefaultUri(def.testType);
        if (uri == null) {
            Toast.makeText(this, R.string.no_default_sound,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Ringtone ringtone = RingtoneManager.getRingtone(this, uri);
        if (ringtone == null) {
            Toast.makeText(this, R.string.test_sound_failed,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        ringtone.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(def.testUsage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build());
        playing = ringtone;
        ringtone.play();
        // Le son de sonnerie/alarme peut être long : on coupe après 3 s.
        handler.postDelayed(new Runnable() {
            @Override public void run() { stopTest(); }
        }, 3000);
    }

    private void stopTest() {
        if (playing != null) {
            try {
                if (playing.isPlaying()) playing.stop();
            } catch (Exception ignored) {
            }
            playing = null;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
