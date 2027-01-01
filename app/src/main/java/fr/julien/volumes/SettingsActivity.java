package fr.julien.volumes;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Réglages (v1.4), derrière la roue crantée de l'écran principal :
 * applications concernées par la baisse automatique, option Bluetooth,
 * simulation, autorisations, console (journal de diagnostic),
 * conseils HyperOS, langue détectée et version. L'écran principal ne
 * garde que les curseurs, l'interrupteur et le curseur de baisse.
 * La langue est toujours automatique : celle du téléphone.
 */
public class SettingsActivity extends Activity {

    private static final int ACCENT = Color.parseColor("#F5A623");
    private static final int MUTED = Color.parseColor("#B8C2D9");
    private static final int CARD = Color.parseColor("#1B2742");

    private CheckBox onlyBluetoothBox;
    private CheckBox smsBox;
    private CheckBox whatsappBox;
    private CheckBox messengerBox;
    private TextView accessText;
    private TextView smsPermissionText;
    private TextView journalText;
    private TextView modeText;
    private TextView outputText;
    private boolean updating;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refresh();
    }

    // ------------------------------------------------------------------ UI

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText("←");
        back.setTextSize(22);
        back.setTextColor(MUTED);
        back.setBackgroundColor(Color.TRANSPARENT);
        back.setContentDescription(getString(R.string.back_button));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        header.addView(back);
        TextView title = new TextView(this);
        title.setText(R.string.settings_title);
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        header.addView(title);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.bottomMargin = dp(12);
        header.setLayoutParams(hp);
        root.addView(header);

        root.addView(buildAutoCard());
        root.addView(buildPermissionsCard());
        root.addView(buildJournalCard());
        root.addView(buildInfoCard());
        return scroll;
    }

    private LinearLayout card() {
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
        return card;
    }

    private TextView sectionTitle(int res) {
        TextView label = new TextView(this);
        label.setText(res);
        label.setTextSize(19);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Color.WHITE);
        return label;
    }

    private TextView body(int res) {
        TextView text = new TextView(this);
        text.setText(res);
        text.setTextSize(13);
        text.setTextColor(MUTED);
        text.setPadding(0, dp(6), 0, 0);
        return text;
    }

    private Button fullButton(int res) {
        Button button = new Button(this);
        button.setText(res);
        button.setAllCaps(false);
        button.setTextSize(15);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        bp.topMargin = dp(8);
        button.setLayoutParams(bp);
        return button;
    }

    /** Baisse automatique : explication, applications, Bluetooth, test. */
    private View buildAutoCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(R.string.auto_title));
        card.addView(body(R.string.auto_desc));

        onlyBluetoothBox = buildCheckBox(
                getString(R.string.only_bluetooth), Prefs.ONLY_BLUETOOTH);
        card.addView(onlyBluetoothBox);
        smsBox = buildCheckBox("SMS", Prefs.APP_SMS);
        card.addView(smsBox);
        whatsappBox = buildCheckBox("WhatsApp", Prefs.APP_WHATSAPP);
        card.addView(whatsappBox);
        messengerBox = buildCheckBox("Messenger", Prefs.APP_MESSENGER);
        card.addView(messengerBox);

        Button simulate = fullButton(R.string.simulate_button);
        simulate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long now = System.currentTimeMillis();
                String result = DuckManager.trigger(
                        SettingsActivity.this,
                        getString(R.string.simulation_label), "simulation",
                        now, 6, true);
                if (result == null) {
                    Toast.makeText(SettingsActivity.this,
                            Prefs.onlyBluetooth(SettingsActivity.this)
                                    ? R.string.simulate_no_bluetooth
                                    : R.string.simulate_failed,
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(SettingsActivity.this, result,
                            Toast.LENGTH_SHORT).show();
                }
                refresh();
            }
        });
        card.addView(simulate);
        return card;
    }

    private CheckBox buildCheckBox(String text, final String prefKey) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setTextSize(16);
        box.setTextColor(Color.WHITE);
        box.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                if (updating) return;
                Prefs.get(SettingsActivity.this).edit()
                        .putBoolean(prefKey, checked).apply();
            }
        });
        return box;
    }

    /** Autorisations : accès notifications et détection SMS. */
    private View buildPermissionsCard() {
        LinearLayout card = card();

        accessText = new TextView(this);
        accessText.setTextSize(14);
        card.addView(accessText);

        Button access = fullButton(R.string.access_button);
        access.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(
                            Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(SettingsActivity.this,
                            R.string.access_fallback,
                            Toast.LENGTH_LONG).show();
                }
            }
        });
        card.addView(access);

        smsPermissionText = new TextView(this);
        smsPermissionText.setTextSize(14);
        smsPermissionText.setPadding(0, dp(12), 0, 0);
        card.addView(smsPermissionText);

        Button smsPermission = fullButton(R.string.sms_button);
        smsPermission.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (checkSelfPermission(Manifest.permission.RECEIVE_SMS)
                        == PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(SettingsActivity.this,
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

        card.addView(body(R.string.hyperos_note));
        return card;
    }

    /** La console : journal de diagnostic horodaté. */
    private View buildJournalCard() {
        LinearLayout card = card();
        TextView label = new TextView(this);
        label.setText(R.string.journal_title);
        label.setTextSize(13);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Color.WHITE);
        label.setPadding(0, 0, 0, dp(4));
        card.addView(label);
        journalText = new TextView(this);
        journalText.setTextSize(13);
        journalText.setTextColor(MUTED);
        card.addView(journalText);
        return card;
    }

    /** Infos : langue détectée, mode/sortie audio, aide, version. */
    private View buildInfoCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(R.string.language_title));
        Locale locale = Locale.getDefault();
        TextView language = new TextView(this);
        language.setText(getString(R.string.language_detected,
                locale.getDisplayLanguage(locale)));
        language.setTextSize(15);
        language.setTextColor(MUTED);
        language.setPadding(0, dp(6), 0, 0);
        card.addView(language);

        card.addView(body(R.string.intro));
        modeText = new TextView(this);
        modeText.setTextSize(13);
        modeText.setTextColor(ACCENT);
        modeText.setPadding(0, dp(8), 0, 0);
        card.addView(modeText);
        outputText = new TextView(this);
        outputText.setTextSize(13);
        outputText.setTextColor(MUTED);
        outputText.setPadding(0, dp(2), 0, 0);
        card.addView(outputText);
        card.addView(body(R.string.note));

        TextView version = new TextView(this);
        String versionName = "";
        try {
            versionName = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        version.setText(getString(R.string.version_label, versionName));
        version.setTextSize(13);
        version.setTextColor(MUTED);
        version.setPadding(0, dp(14), 0, 0);
        card.addView(version);
        return card;
    }

    // -------------------------------------------------------------- État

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

    private void refresh() {
        if (onlyBluetoothBox == null) return;
        updating = true;
        onlyBluetoothBox.setChecked(Prefs.onlyBluetooth(this));
        smsBox.setChecked(Prefs.appSms(this));
        whatsappBox.setChecked(Prefs.appWhatsapp(this));
        messengerBox.setChecked(Prefs.appMessenger(this));
        updating = false;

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
        updateAudioInfo();
    }

    private void updateAudioInfo() {
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return;
        int mode = audio.getRingerMode();
        modeText.setText(mode == AudioManager.RINGER_MODE_SILENT
                ? R.string.mode_silent
                : mode == AudioManager.RINGER_MODE_VIBRATE
                        ? R.string.mode_vibrate
                        : R.string.mode_normal);

        String bluetoothName = null;
        boolean bluetooth = false;
        boolean wired = false;
        for (AudioDeviceInfo device
                : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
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
        outputText.setText(bluetooth
                ? bluetoothName != null
                        ? getString(R.string.output_bluetooth_named, bluetoothName)
                        : getString(R.string.output_bluetooth)
                : wired
                        ? getString(R.string.output_wired)
                        : getString(R.string.output_speaker));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
