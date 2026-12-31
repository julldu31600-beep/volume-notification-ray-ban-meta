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
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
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
 * Interface bilingue français/anglais depuis la v1.3 : textes dans
 * les ressources (values = anglais, values-fr = français), langue
 * automatique (celle du téléphone) ou forcée via le sélecteur.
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
    private TextView modeText;
    private TextView outputText;
    // Section « Baisse automatique messages » (v1.1)
    private Switch autoSwitch;
    private SeekBar targetBar;
    private TextView targetValue;
    private CheckBox onlyBluetoothBox;
    private CheckBox smsBox;
    private CheckBox whatsappBox;
    private CheckBox messengerBox;
    private TextView accessText;
    private TextView smsPermissionText;
    private TextView journalText;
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
    protected void attachBaseContext(Context newBase) {
        // Langue forcée éventuelle (v1.3) ; en mode automatique, le
        // contexte est inchangé et Android choisit selon le téléphone.
        super.attachBaseContext(Lang.wrap(newBase));
    }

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

        TextView title = new TextView(this);
        title.setText("Volumes");
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        root.addView(title);

        TextView intro = new TextView(this);
        intro.setText(R.string.intro);
        intro.setTextSize(15);
        intro.setTextColor(MUTED);
        intro.setPadding(0, dp(6), 0, dp(4));
        root.addView(intro);

        modeText = new TextView(this);
        modeText.setTextSize(14);
        modeText.setTextColor(ACCENT);
        modeText.setPadding(0, dp(2), 0, dp(2));
        root.addView(modeText);

        outputText = new TextView(this);
        outputText.setTextSize(14);
        outputText.setTextColor(MUTED);
        outputText.setPadding(0, 0, 0, dp(10));
        root.addView(outputText);

        root.addView(buildLanguageCard());

        for (StreamDef def : streams) {
            root.addView(buildCard(def));
        }

        root.addView(buildAutoCard());

        Button refresh = new Button(this);
        refresh.setText(R.string.refresh_button);
        refresh.setAllCaps(false);
        refresh.setTextSize(16);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        rp.topMargin = dp(6);
        refresh.setLayoutParams(rp);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refreshAll(-1); }
        });
        root.addView(refresh);

        TextView note = new TextView(this);
        note.setText(R.string.note);
        note.setTextSize(13);
        note.setTextColor(MUTED);
        note.setPadding(0, dp(16), 0, 0);
        root.addView(note);

        return scroll;
    }

    /** Sélecteur de langue (v1.3) : automatique / français / anglais.
     *  Le changement est enregistré puis l'écran est recréé dans la
     *  nouvelle langue ; réglages et état de baisse sont intacts. */
    private View buildLanguageCard() {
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

        TextView label = new TextView(this);
        label.setText(R.string.language_title);
        label.setTextSize(19);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Color.WHITE);
        card.addView(label);

        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        final String[] modes = {Lang.AUTO, Lang.FRENCH, Lang.ENGLISH};
        int[] labels = {R.string.language_auto,
                R.string.language_french, R.string.language_english};
        String current = Lang.mode(this);
        for (int i = 0; i < modes.length; i++) {
            RadioButton button = new RadioButton(this);
            button.setId(View.generateViewId());
            button.setTag(modes[i]);
            button.setText(labels[i]);
            button.setTextSize(16);
            button.setTextColor(Color.WHITE);
            button.setChecked(modes[i].equals(current));
            group.addView(button);
        }
        group.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(RadioGroup g, int checkedId) {
                View chosen = g.findViewById(checkedId);
                if (chosen == null) return;
                String mode = (String) chosen.getTag();
                if (mode.equals(Lang.mode(MainActivity.this))) return;
                Prefs.get(MainActivity.this).edit()
                        .putString(Prefs.LANGUAGE, mode).apply();
                recreate();
            }
        });
        card.addView(group);
        return card;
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

        TextView label = new TextView(this);
        label.setText(R.string.auto_title);
        label.setTextSize(19);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Color.WHITE);
        card.addView(label);

        TextView desc = new TextView(this);
        desc.setText(R.string.auto_desc);
        desc.setTextSize(13);
        desc.setTextColor(MUTED);
        desc.setPadding(0, dp(4), 0, dp(8));
        card.addView(desc);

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

        onlyBluetoothBox = buildCheckBox(
                getString(R.string.only_bluetooth), Prefs.ONLY_BLUETOOTH);
        card.addView(onlyBluetoothBox);
        smsBox = buildCheckBox("SMS", Prefs.APP_SMS);
        card.addView(smsBox);
        whatsappBox = buildCheckBox("WhatsApp", Prefs.APP_WHATSAPP);
        card.addView(whatsappBox);
        messengerBox = buildCheckBox("Messenger", Prefs.APP_MESSENGER);
        card.addView(messengerBox);

        accessText = new TextView(this);
        accessText.setTextSize(14);
        accessText.setPadding(0, dp(12), 0, dp(6));
        card.addView(accessText);

        Button access = new Button(this);
        access.setText(R.string.access_button);
        access.setAllCaps(false);
        access.setTextSize(15);
        access.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        access.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(
                            Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this,
                            R.string.access_fallback,
                            Toast.LENGTH_LONG).show();
                }
            }
        });
        card.addView(access);

        smsPermissionText = new TextView(this);
        smsPermissionText.setTextSize(14);
        smsPermissionText.setPadding(0, dp(12), 0, dp(6));
        card.addView(smsPermissionText);

        Button smsPermission = new Button(this);
        smsPermission.setText(R.string.sms_button);
        smsPermission.setAllCaps(false);
        smsPermission.setTextSize(15);
        smsPermission.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        smsPermission.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (checkSelfPermission(Manifest.permission.RECEIVE_SMS)
                        == PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(MainActivity.this,
                            R.string.sms_already,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                // Sert uniquement à baisser le volume à temps, dès
                // l'arrivée du SMS. Le contenu n'est jamais lu.
                requestPermissions(
                        new String[]{Manifest.permission.RECEIVE_SMS}, 2);
            }
        });
        card.addView(smsPermission);

        Button simulate = new Button(this);
        simulate.setText(R.string.simulate_button);
        simulate.setAllCaps(false);
        simulate.setTextSize(15);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        sp.topMargin = dp(8);
        simulate.setLayoutParams(sp);
        simulate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long now = System.currentTimeMillis();
                String result = DuckManager.trigger(
                        MainActivity.this,
                        getString(R.string.simulation_label), "simulation",
                        now, 6, true);
                if (result == null) {
                    Toast.makeText(MainActivity.this,
                            Prefs.onlyBluetooth(MainActivity.this)
                                    ? R.string.simulate_no_bluetooth
                                    : R.string.simulate_failed,
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(MainActivity.this, result,
                            Toast.LENGTH_SHORT).show();
                }
                refreshAll(-1);
            }
        });
        card.addView(simulate);

        TextView journalLabel = new TextView(this);
        journalLabel.setText(R.string.journal_title);
        journalLabel.setTextSize(13);
        journalLabel.setTypeface(Typeface.DEFAULT_BOLD);
        journalLabel.setTextColor(Color.WHITE);
        journalLabel.setPadding(0, dp(14), 0, dp(4));
        card.addView(journalLabel);

        journalText = new TextView(this);
        journalText.setTextSize(13);
        journalText.setTextColor(MUTED);
        card.addView(journalText);

        TextView hyperos = new TextView(this);
        hyperos.setText(R.string.hyperos_note);
        hyperos.setTextSize(13);
        hyperos.setTextColor(MUTED);
        hyperos.setPadding(0, dp(12), 0, 0);
        card.addView(hyperos);

        return card;
    }

    private CheckBox buildCheckBox(String text, final String prefKey) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setTextSize(16);
        box.setTextColor(Color.WHITE);
        box.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                if (updatingAuto) return;
                Prefs.get(MainActivity.this).edit()
                        .putBoolean(prefKey, checked).apply();
            }
        });
        return box;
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
        onlyBluetoothBox.setChecked(Prefs.onlyBluetooth(this));
        smsBox.setChecked(Prefs.appSms(this));
        whatsappBox.setChecked(Prefs.appWhatsapp(this));
        messengerBox.setChecked(Prefs.appMessenger(this));
        updatingAuto = false;

        boolean granted = listenerAccessGranted();
        accessText.setText(granted
                ? R.string.access_granted
                : R.string.access_not_granted);
        accessText.setTextColor(granted ? ACCENT : Color.parseColor("#FF8A80"));

        boolean smsGranted = checkSelfPermission(Manifest.permission.RECEIVE_SMS)
                == PackageManager.PERMISSION_GRANTED;
        smsPermissionText.setText(smsGranted
                ? R.string.sms_granted
                : R.string.sms_not_granted);
        smsPermissionText.setTextColor(
                smsGranted ? ACCENT : Color.parseColor("#FF8A80"));

        journalText.setText(Prefs.journalText(this));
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
        updateModeText();
        updateOutputText();
        updateAutoSection();
    }

    private void updateValue(StreamDef def, int level) {
        int max = Math.max(1, audio.getStreamMaxVolume(def.stream));
        int percent = Math.round(level * 100f / max);
        def.value.setText(getString(
                R.string.stream_value, percent, level, max));
    }

    private void updateModeText() {
        int mode = audio.getRingerMode();
        String text;
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            text = getString(R.string.mode_silent);
        } else if (mode == AudioManager.RINGER_MODE_VIBRATE) {
            text = getString(R.string.mode_vibrate);
        } else {
            text = getString(R.string.mode_normal);
        }
        modeText.setText(text);
    }

    /** Affiche la sortie audio active : Bluetooth connecté ou haut-parleur. */
    private void updateOutputText() {
        if (outputText == null) return;
        String bluetoothName = null;
        boolean bluetooth = false;
        boolean wired = false;
        AudioDeviceInfo[] devices =
                audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        for (AudioDeviceInfo device : devices) {
            int type = device.getType();
            if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    || type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                bluetooth = true;
                CharSequence name = device.getProductName();
                if (name != null && name.length() > 0) {
                    bluetoothName = name.toString();
                }
            } else if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                wired = true;
            }
        }
        String text;
        if (bluetooth) {
            text = bluetoothName != null
                    ? getString(R.string.output_bluetooth_named, bluetoothName)
                    : getString(R.string.output_bluetooth);
        } else if (wired) {
            text = getString(R.string.output_wired);
        } else {
            text = getString(R.string.output_speaker);
        }
        outputText.setText(text);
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
