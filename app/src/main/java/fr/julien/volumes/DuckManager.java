package fr.julien.volumes;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

/**
 * Baisse temporaire du volume média (celui qui pilote aussi le volume
 * Bluetooth absolu des lunettes) pendant la lecture d'un message, puis
 * restauration du niveau d'origine.
 *
 * Fiabilité écran éteint : double minuteur. Un Handler dans le processus
 * (le service d'écoute des notifications le garde vivant) et une alarme
 * AlarmManager.setAndAllowWhileIdle qui réveille l'app même si le
 * processus a été tué. L'état est persisté dans les préférences, donc la
 * restauration survit à un redémarrage du processus. Le premier minuteur
 * qui se déclenche restaure, l'autre ne trouve plus rien à faire.
 */
final class DuckManager {

    private static final Object LOCK = new Object();
    private static final int ALARM_REQUEST = 42;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Context appContext;

    private static final Runnable RESTORE_RUNNABLE = new Runnable() {
        @Override public void run() {
            if (appContext != null) restore(appContext, false);
        }
    };

    private DuckManager() {}

    /** Libellé de source dans la langue affichée (le code reçu, lui,
     *  ne change pas : "broadcast SMS", "notification", "simulation"). */
    private static String sourceLabel(Context context, String source) {
        Context localized = Lang.wrap(context);
        if ("broadcast SMS".equals(source)) {
            return localized.getString(R.string.source_sms_broadcast);
        }
        if ("simulation".equals(source)) {
            return localized.getString(R.string.source_simulation);
        }
        return localized.getString(R.string.source_notification);
    }

    static boolean bluetoothConnected(Context context) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return false;
        AudioDeviceInfo[] devices = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        for (AudioDeviceInfo device : devices) {
            int type = device.getType();
            if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    || type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                return true;
            }
        }
        return false;
    }

    /**
     * Déclenche ou prolonge la baisse.
     * @param source d'où vient l'événement (« broadcast SMS »,
     *               « notification », « simulation »), pour le journal.
     * @param eventTimeMillis heure de l'événement d'origine (réception du
     *               broadcast, ou postTime de la notification) : l'écart
     *               avec l'application de la baisse est journalisé, pour
     *               savoir où le temps se perd face à la lecture Meta.
     * @return message à afficher, ou null si rien n'a été fait (pas de Bluetooth).
     */
    static String trigger(Context context, String appLabel, String source,
                          long eventTimeMillis, int durationSeconds,
                          boolean simulated) {
        synchronized (LOCK) {
            appContext = context.getApplicationContext();
            long callbackTime = System.currentTimeMillis();
            if (Prefs.onlyBluetooth(context) && !bluetoothConnected(context)) {
                if (!simulated) {
                    Prefs.journal(context, Lang.wrap(context).getString(
                            R.string.journal_no_bluetooth,
                            appLabel, sourceLabel(context, source),
                            Prefs.time(context, eventTimeMillis)));
                }
                return null;
            }
            AudioManager audio =
                    (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return null;

            SharedPreferences prefs = Prefs.get(context);
            int max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            int target = Math.round(Prefs.targetPercent(context) * max / 100f);
            target = Math.max(0, Math.min(max, target));

            boolean wasActive = prefs.getBoolean(Prefs.DUCK_ACTIVE, false);
            int original;
            if (wasActive) {
                int appliedBefore = prefs.getInt(Prefs.DUCK_APPLIED, current);
                if (current != appliedBefore) {
                    // Julien a touché au volume pendant la baisse : son niveau
                    // actuel devient la nouvelle référence à restaurer.
                    original = current;
                    Prefs.journal(context, Lang.wrap(context).getString(
                            R.string.journal_manual_new_reference, appLabel));
                } else {
                    original = prefs.getInt(Prefs.DUCK_ORIGINAL, current);
                }
            } else {
                original = current;
            }

            // Ne jamais monter le volume : si la musique est déjà plus basse
            // que la cible, on la laisse tranquille.
            int applied = Math.min(original, target);
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, applied, 0);
            } catch (SecurityException e) {
                Prefs.journal(context, Lang.wrap(context).getString(
                        R.string.journal_refused_duck, appLabel));
                return null;
            }

            long now = System.currentTimeMillis();
            long deadline = now + durationSeconds * 1000L;
            if (wasActive) {
                deadline = Math.max(deadline, prefs.getLong(Prefs.DUCK_DEADLINE, 0));
            }
            prefs.edit()
                    .putBoolean(Prefs.DUCK_ACTIVE, true)
                    .putInt(Prefs.DUCK_ORIGINAL, original)
                    .putInt(Prefs.DUCK_APPLIED, applied)
                    .putLong(Prefs.DUCK_DEADLINE, deadline)
                    .apply();
            scheduleRestore(context, deadline);

            int remaining = (int) Math.max(1, Math.round((deadline - now) / 1000f));
            long appliedTime = System.currentTimeMillis();
            Context localized = Lang.wrap(context);
            Prefs.journal(context, localized.getString(
                    R.string.journal_duck,
                    appLabel, sourceLabel(context, source),
                    simulated ? localized.getString(R.string.simulation_suffix) : "",
                    Prefs.time(context, eventTimeMillis),
                    Prefs.time(context, callbackTime),
                    Prefs.time(context, appliedTime),
                    Math.max(0, appliedTime - eventTimeMillis),
                    wasActive ? localized.getString(R.string.extension_suffix) : "",
                    Prefs.targetPercent(context), remaining,
                    Prefs.time(context, deadline)));
            return localized.getString(R.string.duck_toast,
                    Prefs.targetPercent(context), remaining);
        }
    }

    /** Restaure le volume d'origine si l'échéance est atteinte. */
    static void restore(Context context, boolean force) {
        synchronized (LOCK) {
            appContext = context.getApplicationContext();
            SharedPreferences prefs = Prefs.get(context);
            if (!prefs.getBoolean(Prefs.DUCK_ACTIVE, false)) return;

            long deadline = prefs.getLong(Prefs.DUCK_DEADLINE, 0);
            long now = System.currentTimeMillis();
            if (!force && now < deadline - 400) {
                // Minuteur déclenché trop tôt (prolongation) : on reprogramme.
                scheduleRestore(context, deadline);
                return;
            }

            int original = prefs.getInt(Prefs.DUCK_ORIGINAL, -1);
            int applied = prefs.getInt(Prefs.DUCK_APPLIED, -1);
            prefs.edit().putBoolean(Prefs.DUCK_ACTIVE, false).apply();
            HANDLER.removeCallbacks(RESTORE_RUNNABLE);
            cancelAlarm(context);

            AudioManager audio =
                    (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null || original < 0) return;
            int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (current != applied) {
                // Julien a réglé le volume lui-même pendant la baisse :
                // on n'écrase pas son choix.
                Prefs.journal(context, Lang.wrap(context).getString(
                        R.string.journal_manual_restore_abandoned));
                return;
            }
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, original, 0);
                Prefs.journal(context, Lang.wrap(context).getString(
                        R.string.journal_restored,
                        Prefs.time(context, System.currentTimeMillis()),
                        Prefs.time(context, deadline)));
            } catch (SecurityException e) {
                Prefs.journal(context, Lang.wrap(context).getString(
                        R.string.journal_refused_restore));
            }
        }
    }

    private static void scheduleRestore(Context context, long deadlineMillis) {
        HANDLER.removeCallbacks(RESTORE_RUNNABLE);
        long delay = Math.max(0, deadlineMillis - System.currentTimeMillis());
        HANDLER.postDelayed(RESTORE_RUNNABLE, delay);

        AlarmManager alarms =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) {
            // setAndAllowWhileIdle : réveille l'app même en mode Doze,
            // sans permission d'alarme exacte. Précision à la seconde
            // près non garantie, mais le Handler couvre le cas normal.
            alarms.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, deadlineMillis, alarmIntent(context));
        }
    }

    private static void cancelAlarm(Context context) {
        AlarmManager alarms =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) alarms.cancel(alarmIntent(context));
    }

    private static PendingIntent alarmIntent(Context context) {
        Intent intent = new Intent(context, RestoreReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, ALARM_REQUEST, intent, flags);
    }
}
