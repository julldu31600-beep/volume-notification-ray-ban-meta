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
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Volumes : un curseur par flux audio système.
 * Le but premier : régler les notifications sans toucher au volume
 * média (musique, YouTube). Aucun service, aucune permission :
 * l'app règle les volumes du système et se ferme.
 */
public class MainActivity extends Activity {

    private static final int ACCENT = Color.parseColor("#F5A623");
    private static final int MUTED = Color.parseColor("#B8C2D9");
    private static final int CARD = Color.parseColor("#1B2742");

    private static class StreamDef {
        final int stream;
        final String label;
        final String desc;
        final int testType;      // type RingtoneManager, -1 = pas de test
        final int testUsage;     // AudioAttributes usage pour le test
        SeekBar bar;
        TextView value;

        StreamDef(int stream, String label, String desc, int testType, int testUsage) {
            this.stream = stream;
            this.label = label;
            this.desc = desc;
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
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        streams.add(new StreamDef(AudioManager.STREAM_NOTIFICATION,
                "Notifications",
                "Messages, e-mails, alertes des applications",
                RingtoneManager.TYPE_NOTIFICATION,
                AudioAttributes.USAGE_NOTIFICATION));
        streams.add(new StreamDef(AudioManager.STREAM_MUSIC,
                "Média",
                "Musique, YouTube, vidéos, jeux",
                RingtoneManager.TYPE_NOTIFICATION,
                AudioAttributes.USAGE_MEDIA));
        streams.add(new StreamDef(AudioManager.STREAM_RING,
                "Sonnerie",
                "Appels entrants",
                RingtoneManager.TYPE_RINGTONE,
                AudioAttributes.USAGE_NOTIFICATION_RINGTONE));
        streams.add(new StreamDef(AudioManager.STREAM_ALARM,
                "Alarme",
                "Réveils et minuteurs",
                RingtoneManager.TYPE_ALARM,
                AudioAttributes.USAGE_ALARM));
        streams.add(new StreamDef(AudioManager.STREAM_VOICE_CALL,
                "Appels",
                "Voix pendant un appel téléphonique",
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
        intro.setText("Chaque curseur règle un son différent du téléphone. "
                + "Baisse les notifications sans toucher à la musique ou à YouTube.");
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

        for (StreamDef def : streams) {
            root.addView(buildCard(def));
        }

        root.addView(buildAutoCard());

        Button refresh = new Button(this);
        refresh.setText("Actualiser");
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
        note.setText("À savoir : sur certains téléphones, le constructeur lie "
                + "les notifications et la sonnerie. Si bouger l'un bouge "
                + "l'autre après actualisation, c'est le téléphone qui les "
                + "garde ensemble, et aucune application ne peut les séparer. "
                + "Le média, lui, reste indépendant.\n\n"
                + "Bluetooth : les curseurs règlent la sortie active, "
                + "lunettes comprises, et le bouton Tester joue dans cette "
                + "sortie. Certains appareils Bluetooth synchronisent leur "
                + "propre volume avec le flux média (volume absolu) : la "
                + "musique et les lunettes peuvent alors bouger ensemble, "
                + "mais les notifications restent réglables séparément.");
        note.setTextSize(13);
        note.setTextColor(MUTED);
        note.setPadding(0, dp(16), 0, 0);
        root.addView(note);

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
        label.setText(def.label);
        label.setTextSize(19);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Color.WHITE);
        labels.addView(label);

        TextView desc = new TextView(this);
        desc.setText(def.desc);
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
            test.setText("Tester");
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
        label.setText("Baisse automatique messages");
        label.setTextSize(19);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Color.WHITE);
        card.addView(label);

        TextView desc = new TextView(this);
        desc.setText("Quand un message arrive, le volume baisse tout seul "
                + "le temps que les lunettes le lisent, puis revient comme "
                + "avant. La musique ou YouTube baisse aussi pendant ces "
                + "quelques secondes. Le contenu des messages n'est jamais "
                + "lu, stocké ni affiché : pour un SMS, seul l'événement "
                + "d'arrivée est utilisé ; pour les autres applications, "
                + "seule la longueur du texte sert à estimer la durée.\n\n"
                + "SMS : avec la permission SMS ci-dessous, la baisse "
                + "part dès l'arrivée du SMS, avant la notification et "
                + "donc avant la lecture des lunettes. Sans elle, la "
                + "baisse risque d'arriver après la lecture.\n"
                + "WhatsApp et Messenger : il n'existe pas de signal plus "
                + "précoce que la notification, et Meta AI la reçoit en "
                + "même temps que Volumes. La première partie de la "
                + "lecture peut donc rester forte ; aucune application ne "
                + "peut garantir de passer avant.");
        desc.setTextSize(13);
        desc.setTextColor(MUTED);
        desc.setPadding(0, dp(4), 0, dp(8));
        card.addView(desc);

        autoSwitch = new Switch(this);
        autoSwitch.setText("Activer la baisse automatique");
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
        targetLabel.setText("Volume pendant la lecture");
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
                targetValue.setText(progress + " %");
                if (fromUser && !updatingAuto) {
                    Prefs.get(MainActivity.this).edit()
                            .putInt(Prefs.TARGET_PERCENT, progress).apply();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        card.addView(targetBar);

        onlyBluetoothBox = buildCheckBox("Seulement avec les lunettes Bluetooth",
                Prefs.ONLY_BLUETOOTH);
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
        access.setText("Donner l'accès aux notifications");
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
                            "Ouvre Paramètres > Applications > Accès spécial "
                                    + "> Accès aux notifications, puis active Volumes.",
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
        smsPermission.setText("Autoriser la détection des SMS");
        smsPermission.setAllCaps(false);
        smsPermission.setTextSize(15);
        smsPermission.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        smsPermission.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (checkSelfPermission(Manifest.permission.RECEIVE_SMS)
                        == PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(MainActivity.this,
                            "La détection des SMS est déjà autorisée.",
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
        simulate.setText("Simuler un message (baisse de 6 s)");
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
                        MainActivity.this, "Simulation", "simulation",
                        now, 6, true);
                if (result == null) {
                    Toast.makeText(MainActivity.this,
                            Prefs.onlyBluetooth(MainActivity.this)
                                    ? "Aucun appareil Bluetooth connecté : "
                                            + "connecte tes lunettes, ou décoche "
                                            + "« Seulement avec les lunettes Bluetooth »."
                                    : "La baisse n'a pas pu s'appliquer.",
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
        journalLabel.setText("Journal de diagnostic (heures précises et écarts — jamais le contenu)");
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
        hyperos.setText("Sur ton Redmi, indispensable pour ne pas arriver "
                + "en retard : batterie « Sans restriction » et démarrage "
                + "automatique pour Volumes, sinon HyperOS retarde "
                + "l'écouteur et la baisse arrive après la lecture. "
                + "Si l'accès aux notifications est refusé "
                + "avec un message sur les paramètres restreints : "
                + "Paramètres > Applications > Volumes > ⋮ > "
                + "« Autoriser les paramètres restreints », puis reviens "
                + "donner l'accès.");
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
        targetValue.setText(Prefs.targetPercent(this) + " %");
        onlyBluetoothBox.setChecked(Prefs.onlyBluetooth(this));
        smsBox.setChecked(Prefs.appSms(this));
        whatsappBox.setChecked(Prefs.appWhatsapp(this));
        messengerBox.setChecked(Prefs.appMessenger(this));
        updatingAuto = false;

        boolean granted = listenerAccessGranted();
        accessText.setText(granted
                ? "Accès aux notifications : accordé. La baisse peut "
                        + "détecter l'arrivée des messages."
                : "Accès aux notifications : pas encore accordé. Sans lui, "
                        + "l'application ne voit pas arriver les messages "
                        + "(la simulation, elle, fonctionne).");
        accessText.setTextColor(granted ? ACCENT : Color.parseColor("#FF8A80"));

        boolean smsGranted = checkSelfPermission(Manifest.permission.RECEIVE_SMS)
                == PackageManager.PERMISSION_GRANTED;
        smsPermissionText.setText(smsGranted
                ? "Détection des SMS : autorisée. La baisse part dès "
                        + "l'arrivée du SMS, avant la lecture des lunettes. "
                        + "Le contenu des SMS n'est jamais lu."
                : "Détection des SMS : pas encore autorisée. Sans elle, "
                        + "la baisse SMS ne part qu'à la notification et "
                        + "risque d'arriver après la lecture. Cette "
                        + "permission sert uniquement à baisser le volume "
                        + "à temps : le contenu des SMS n'est jamais lu, "
                        + "ni stocké, ni affiché.");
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
            Toast.makeText(this,
                    "Le téléphone refuse ce réglage pour le moment "
                            + "(mode Ne pas déranger ?).",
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
        def.value.setText(percent + " %  (" + level + "/" + max + ")");
    }

    private void updateModeText() {
        int mode = audio.getRingerMode();
        String text;
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            text = "Téléphone en mode silencieux : notifications et sonnerie "
                    + "ne feront aucun bruit, quel que soit le curseur.";
        } else if (mode == AudioManager.RINGER_MODE_VIBRATE) {
            text = "Téléphone en mode vibreur : notifications et sonnerie "
                    + "vibrent sans sonner.";
        } else {
            text = "Téléphone en mode sonore.";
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
            text = "Sortie audio : Bluetooth"
                    + (bluetoothName != null ? " — " + bluetoothName : "")
                    + ". Les curseurs règlent le son dans cet appareil.";
        } else if (wired) {
            text = "Sortie audio : casque filaire connecté.";
        } else {
            text = "Sortie audio : haut-parleur du téléphone.";
        }
        outputText.setText(text);
    }

    // ---------------------------------------------------------------- Test

    private void playTest(StreamDef def) {
        stopTest();
        Uri uri = RingtoneManager.getDefaultUri(def.testType);
        if (uri == null) {
            Toast.makeText(this, "Aucun son par défaut trouvé pour ce test.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Ringtone ringtone = RingtoneManager.getRingtone(this, uri);
        if (ringtone == null) {
            Toast.makeText(this, "Impossible de jouer le son de test.",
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
