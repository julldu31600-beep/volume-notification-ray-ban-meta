package fr.julien.volumes;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Réglages et journal partagés entre l'écran et le service d'écoute. */
final class Prefs {
    static final String ENABLED = "auto_enabled";
    static final String TARGET_PERCENT = "auto_target_percent";
    static final String ONLY_BLUETOOTH = "auto_only_bluetooth";
    static final String APP_SMS = "auto_app_sms";
    static final String APP_WHATSAPP = "auto_app_whatsapp";
    static final String APP_MESSENGER = "auto_app_messenger";
    static final String LANGUAGE = "language";   // auto / fr / en (v1.3)

    static final String DUCK_ACTIVE = "duck_active";
    static final String DUCK_ORIGINAL = "duck_original";
    static final String DUCK_APPLIED = "duck_applied";
    static final String DUCK_DEADLINE = "duck_deadline";
    static final String JOURNAL = "journal";

    private Prefs() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences("volumes", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) { return get(c).getBoolean(ENABLED, true); }
    static int targetPercent(Context c) { return get(c).getInt(TARGET_PERCENT, 25); }
    static boolean onlyBluetooth(Context c) { return get(c).getBoolean(ONLY_BLUETOOTH, true); }
    static boolean appSms(Context c) { return get(c).getBoolean(APP_SMS, true); }
    static boolean appWhatsapp(Context c) { return get(c).getBoolean(APP_WHATSAPP, true); }
    static boolean appMessenger(Context c) { return get(c).getBoolean(APP_MESSENGER, false); }

    /**
     * Journal volontairement pauvre : heure, application et durée seulement.
     * Jamais le contenu d'un message.
     */
    /** Heure précise au millième, pour mesurer les écarts de timing.
     *  Séparateur selon la langue affichée (virgule en français). */
    static String time(Context context, long millis) {
        boolean english = Lang.isEnglish(context);
        return new SimpleDateFormat(english ? "HH:mm:ss.SSS" : "HH:mm:ss,SSS",
                english ? Locale.US : Locale.FRANCE)
                .format(new Date(millis));
    }

    static synchronized void journal(Context context, String line) {
        SharedPreferences prefs = get(context);
        String entry = time(context, System.currentTimeMillis()) + " — " + line;
        String old = prefs.getString(JOURNAL, "");
        String[] lines = old.isEmpty() ? new String[0] : old.split("\n");
        StringBuilder sb = new StringBuilder(entry);
        int keep = Math.min(lines.length, 29);
        for (int i = 0; i < keep; i++) {
            sb.append('\n').append(lines[i]);
        }
        prefs.edit().putString(JOURNAL, sb.toString()).apply();
    }

    static String journalText(Context context) {
        String text = get(context).getString(JOURNAL, "");
        return text.isEmpty()
                ? Lang.wrap(context).getString(R.string.journal_empty) : text;
    }
}
