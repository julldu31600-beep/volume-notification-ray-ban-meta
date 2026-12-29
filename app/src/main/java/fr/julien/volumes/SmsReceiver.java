package fr.julien.volumes;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;

/**
 * Déclencheur précoce pour les SMS (v1.2).
 *
 * En v1.1, la baisse n'était demandée qu'à l'arrivée de la notification.
 * Or Meta AI écoute aussi les notifications et lance la lecture dans les
 * lunettes : les deux écouteurs sont en course, et le nôtre peut être
 * appelé après, surtout si HyperOS le bride. Résultat constaté par
 * Julien : lecture au volume fort, baisse environ 2 s après la fin.
 *
 * Le broadcast SMS_RECEIVED arrive avant que l'application SMS poste sa
 * notification, donc avant que Meta AI lance la lecture. Baisser dès ce
 * broadcast laisse le temps au volume Bluetooth de descendre.
 *
 * Confidentialité : le contenu du SMS n'est pas lu du tout (les PDUs de
 * l'intent sont ignorés), ni stocké, ni affiché. Seul l'événement
 * « un SMS vient d'arriver » est utilisé. La durée de baisse initiale est
 * donc une valeur par défaut ; la notification qui suit (écouteur)
 * prolonge ensuite selon la longueur du texte, sans réinitialiser le
 * volume d'origine.
 */
public class SmsReceiver extends BroadcastReceiver {

    /** Durée initiale, faute de connaître la longueur du SMS. */
    static final int DEFAULT_SECONDS = 12;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null
                || !Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) {
            return;
        }
        long eventTime = System.currentTimeMillis();
        if (!Prefs.enabled(context) || !Prefs.appSms(context)) return;
        // Ne pas lire les PDUs : aucun contenu, juste l'événement.
        DuckManager.trigger(context, "SMS", "broadcast SMS", eventTime,
                DEFAULT_SECONDS, false);
    }
}
