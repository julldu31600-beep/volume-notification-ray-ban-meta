package fr.julien.volumes;

import android.app.Notification;
import android.os.Bundle;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashSet;
import java.util.Set;

/**
 * Écoute l'arrivée des notifications de messagerie et demande la baisse
 * temporaire du volume pendant que les lunettes lisent le message.
 *
 * Confidentialité : seul le nombre de caractères du texte est lu, pour
 * estimer la durée de lecture. Le contenu n'est ni stocké, ni affiché,
 * ni journalisé.
 */
public class MessageListenerService extends NotificationListenerService {

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || !Prefs.enabled(this)) return;

        Notification notification = sbn.getNotification();
        if (notification == null) return;
        // Résumés de groupe et notifications permanentes : pas de message lu.
        if ((notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if ((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        if (Notification.CATEGORY_CALL.equals(notification.category)) return;

        String label = labelForPackage(sbn.getPackageName());
        if (label == null) return;

        int duration = estimateSeconds(notification);
        // postTime = heure où la notification a été postée. L'écart avec
        // l'application de la baisse, journalisé par DuckManager, montre
        // si HyperOS retarde notre écouteur face à Meta AI. Pour un SMS,
        // le broadcast SmsReceiver a normalement déjà baissé : ceci ne
        // fait alors que prolonger, sans réinitialiser le volume d'origine.
        DuckManager.trigger(this, label, "notification", sbn.getPostTime(),
                duration, false);
    }

    /** Libellé de l'application si elle est surveillée et cochée, sinon null. */
    private String labelForPackage(String pkg) {
        if (pkg == null) return null;
        if (Prefs.appWhatsapp(this)
                && (pkg.equals("com.whatsapp") || pkg.equals("com.whatsapp.w4b"))) {
            return "WhatsApp";
        }
        if (Prefs.appMessenger(this) && pkg.equals("com.facebook.orca")) {
            return "Messenger";
        }
        if (Prefs.appSms(this) && smsPackages().contains(pkg)) {
            return "SMS";
        }
        return null;
    }

    private Set<String> smsPackages() {
        Set<String> packages = new HashSet<>();
        // Application SMS par défaut du téléphone, détectée dynamiquement.
        try {
            String def = Telephony.Sms.getDefaultSmsPackage(this);
            if (def != null) packages.add(def);
        } catch (Exception ignored) {
        }
        // Replis connus (Google Messages, SMS AOSP/MIUI, Samsung…).
        packages.add("com.google.android.apps.messaging");
        packages.add("com.android.mms");
        packages.add("com.samsung.android.messaging");
        packages.add("com.xiaomi.mms");
        return packages;
    }

    /**
     * Durée estimée de lecture : environ 15 caractères par seconde,
     * plus 5 s de marge (3 s + 2 s ajoutées en v1.2 pour que la
     * restauration n'arrive pas pendant la lecture), entre 8 et 37 s.
     * Seule la longueur est lue.
     */
    private int estimateSeconds(Notification notification) {
        int length = 0;
        Bundle extras = notification.extras;
        if (extras != null) {
            length = Math.max(length, charLength(extras.getCharSequence(Notification.EXTRA_BIG_TEXT)));
            length = Math.max(length, charLength(extras.getCharSequence(Notification.EXTRA_TEXT)));
            CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if (lines != null) {
                for (CharSequence line : lines) {
                    length = Math.max(length, charLength(line));
                }
            }
            length += charLength(extras.getCharSequence(Notification.EXTRA_TITLE));
        }
        int seconds = 5 + (int) Math.ceil(length / 15f);
        return Math.max(8, Math.min(37, seconds));
    }

    private int charLength(CharSequence text) {
        return text == null ? 0 : text.length();
    }
}
