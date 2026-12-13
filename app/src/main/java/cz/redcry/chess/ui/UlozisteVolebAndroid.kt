package cz.redcry.chess.ui

import android.content.Context

// Pamet voleb na Androidu (krok U23). Jediny soubor voleb, ktery zna
// android.*, takze GameViewModel zustava testovatelny v JVM.

/**
 * [Volby] v SharedPreferences "nastaveni" (tytez jako jazyk,
 * [UlozisteJazykaAndroid]), kazda volba pod vlastnim klicem (od U24/A
 * i tri klice hodin). Chybejici
 * klic = vychozi hodnota z [Volby]. apply() zapisuje na pozadi.
 */
class UlozisteVolebAndroid(context: Context) : UlozisteVoleb {
    private val prefs = context.applicationContext.getSharedPreferences("nastaveni", Context.MODE_PRIVATE)

    override fun cti(): Volby {
        val vychozi = Volby()
        return Volby(
            ukazovatHodnotu = prefs.getBoolean(UKAZOVAT_HODNOTU, vychozi.ukazovatHodnotu),
            // Krok U24/A. Rozsah se srovna, kdyby v souboru bylo cokoli.
            hodiny = NastaveniHodin(
                zapnuto = prefs.getBoolean(HODINY_ZAPNUTO, vychozi.hodiny.zapnuto),
                minuty = prefs.getInt(HODINY_MINUTY, vychozi.hodiny.minuty),
                pridavekS = prefs.getInt(HODINY_PRIDAVEK_S, vychozi.hodiny.pridavekS),
            ).vRozsahu(),
        )
    }

    override fun uloz(volby: Volby) {
        prefs.edit()
            .putBoolean(UKAZOVAT_HODNOTU, volby.ukazovatHodnotu)
            .putBoolean(HODINY_ZAPNUTO, volby.hodiny.zapnuto)
            .putInt(HODINY_MINUTY, volby.hodiny.minuty)
            .putInt(HODINY_PRIDAVEK_S, volby.hodiny.pridavekS)
            .apply()
    }

    private companion object {
        const val UKAZOVAT_HODNOTU = "ukazovat_hodnotu"
        const val HODINY_ZAPNUTO = "hodiny_zapnuto"
        const val HODINY_MINUTY = "hodiny_minuty"
        const val HODINY_PRIDAVEK_S = "hodiny_pridavek_s"
    }
}
