package cz.redcry.chess.ui

// Volby aplikace, ktere se pamatuji mezi spustenimi (krok U23): stejny vzor
// jako pamet jazyka (Jazyk.kt, UlozisteJazyka), jen pro vic voleb najednou.
// Android cast je v UlozisteVolebAndroid.kt, aby GameViewModel zustal
// testovatelny v JVM.

/**
 * Vsechny pamatovane volby krome jazyka. Rozhrani [UlozisteVoleb] cte
 * a uklada celou tridu, takze dalsi volba (nastaveni hodin, krok U24/A)
 * je jen dalsi vlastnost tady a dalsi klic v Android implementaci.
 * Vychozi hodnoty plati pri prvnim spusteni a v testech.
 */
data class Volby(
    /**
     * Krok U23: ukazovat hodnoceni pozice (stavovy radek a okno (i)).
     * Kdo hraje proti silnemu pocitaci, ho videt nemusi chtit.
     */
    val ukazovatHodnotu: Boolean = true,
    /** Krok U24/A: nastaveni hodin, vychozi vypnuto, 10 min, bez pridavku. */
    val hodiny: NastaveniHodin = NastaveniHodin(),
)

/**
 * Kde se pamatuji [Volby] (krok U23). V aplikaci SharedPreferences
 * ([UlozisteVolebAndroid]), v testech atrapa nebo [BezUlozeniVoleb].
 */
interface UlozisteVoleb {
    /** Ulozene volby; co ulozene neni, ma vychozi hodnotu z [Volby]. */
    fun cti(): Volby

    fun uloz(volby: Volby)
}

/** Nic neuklada a vraci vychozi volby - ViewModel v testech startuje jako pred U23. */
object BezUlozeniVoleb : UlozisteVoleb {
    override fun cti(): Volby = Volby()
    override fun uloz(volby: Volby) = Unit
}
