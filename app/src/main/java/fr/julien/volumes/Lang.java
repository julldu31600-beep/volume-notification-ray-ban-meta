package fr.julien.volumes;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

/**
 * Choix de langue de l'interface (v1.3, bilingue français/anglais).
 *
 * Les textes vivent dans les ressources : values/ = anglais (défaut),
 * values-fr/ = français. Trois modes, stockés dans les préférences :
 *  - "auto" (défaut) : langue du téléphone — français si le téléphone
 *    est en français, anglais sinon (c'est le comportement natif des
 *    ressources Android, aucun contexte modifié) ;
 *  - "fr" / "en" : langue forcée, via un contexte dont la locale est
 *    remplacée.
 *
 * Changer de langue ne touche ni aux réglages de baisse ni à son état :
 * seule la locale du contexte d'affichage change, et l'écran est recréé.
 * Les entrées de journal écrites en arrière-plan passent aussi par
 * wrap() pour suivre le même choix ; les anciennes entrées gardent la
 * langue dans laquelle elles ont été écrites.
 */
final class Lang {

    static final String AUTO = "auto";
    static final String FRENCH = "fr";
    static final String ENGLISH = "en";

    private Lang() {}

    static String mode(Context context) {
        return Prefs.get(context).getString(Prefs.LANGUAGE, AUTO);
    }

    /** La langue effectivement affichée est-elle l'anglais ? */
    static boolean isEnglish(Context context) {
        String mode = mode(context);
        if (ENGLISH.equals(mode)) return true;
        if (FRENCH.equals(mode)) return false;
        return !"fr".equals(Locale.getDefault().getLanguage());
    }

    /**
     * Contexte à utiliser pour lire les textes : inchangé en mode auto,
     * locale forcée sinon. À appliquer dans attachBaseContext de
     * l'activité et avant tout getString en arrière-plan (journal).
     */
    static Context wrap(Context base) {
        String mode = mode(base);
        if (!FRENCH.equals(mode) && !ENGLISH.equals(mode)) {
            return base;
        }
        Locale locale = new Locale(mode);
        Configuration config = new Configuration(
                base.getResources().getConfiguration());
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }
}
