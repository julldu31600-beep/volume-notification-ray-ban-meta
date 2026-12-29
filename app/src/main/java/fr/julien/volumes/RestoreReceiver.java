package fr.julien.volumes;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Récepteur de l'alarme de restauration : filet de sécurité si le
 * processus a été tué pendant la baisse. L'état est dans les
 * préférences, donc la restauration fonctionne quand même.
 */
public class RestoreReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        DuckManager.restore(context, false);
    }
}
