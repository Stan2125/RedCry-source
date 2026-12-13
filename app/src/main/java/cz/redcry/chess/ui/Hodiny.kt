package cz.redcry.chess.ui

import cz.redcry.chess.model.Side

// Sachove hodiny (krok U24/A, docs/POZNAMKY-UI.md): nastaveni, stav obou
// hodin a cas pocitace na tah. Cisty Kotlin bez Androidu a bez korutin -
// cas se vklada zvenci (monotonniMs v aplikaci, virtualni cas v testech),
// kdy hodiny bezi, rozhoduje GameViewModel.

/**
 * Nastaveni hodin: cas na partii a pridavek za tah (Fischerovy hodiny).
 * Zadne predvolby, jen tahle dve cisla (rozhodnuti uzivatele). Pamatuje se
 * ve [Volby]. [zapnuto] false = partie bez hodin; casy se pamatuji dal.
 */
data class NastaveniHodin(
    val zapnuto: Boolean = false,
    val minuty: Int = 10,
    val pridavekS: Int = 0,
) {
    val zakladMs: Long get() = minuty * 60_000L
    val pridavekMs: Long get() = pridavekS * 1000L

    /** Tytez nastaveni s casy srovnanymi do rozsahu (ulozena data, zadani cislem). */
    fun vRozsahu(): NastaveniHodin = copy(
        minuty = minuty.coerceIn(MIN_MINUT, MAX_MINUT),
        pridavekS = pridavekS.coerceIn(MIN_PRIDAVKU, MAX_PRIDAVKU),
    )

    companion object {
        const val MIN_MINUT = 1
        const val MAX_MINUT = 120
        const val MIN_PRIDAVKU = 0
        const val MAX_PRIDAVKU = 60
    }
}

/**
 * Stepper minut: do 10 po 1, dal po 5, v mezich 1-120. Hodnota zadana
 * cislem mimo mrizku (napr. 13) se srovna na sousedni bod mrizky
 * (nahoru 15, dolu 10), stejne jako [krokSekund].
 */
fun krokMinut(ted: Int, smer: Int): Int {
    val nova = if (smer > 0) {
        if (ted < 10) ted + 1 else (ted / 5 + 1) * 5
    } else {
        if (ted <= 10) ted - 1 else (ted - 1) / 5 * 5
    }
    return nova.coerceIn(NastaveniHodin.MIN_MINUT, NastaveniHodin.MAX_MINUT)
}

/** Stepper pridavku: po 1 s v mezich 0-60. */
fun krokPridavku(ted: Int, smer: Int): Int =
    (ted + smer.coerceIn(-1, 1)).coerceIn(NastaveniHodin.MIN_PRIDAVKU, NastaveniHodin.MAX_PRIDAVKU)

/**
 * Stav hodin po tahu, ktery vedl do pozice zaznamu (krok U24/A). Kazda
 * pozice v [ZaznamPartie] ma svuj. [spusteno] false = v partii jeste
 * nepadl tah, hodiny stoji (i vychozi pozice a pozice nactene partie).
 */
data class SnimekHodin(val bilyMs: Long, val cernyMs: Long, val spusteno: Boolean) {
    fun zbyva(strana: Side): Long = if (strana == Side.WHITE) bilyMs else cernyMs
}

/**
 * Hodiny na konci zaznamu partie: zbyvajici cas obou stran a cas, ktery
 * prave odecita. Vyprseni neni prohra (zjednoduseni proti FIDE): hodiny
 * strany, ktere cas dosel, zustanou na 0 a nic se jim nepricita.
 *
 * Kdy smi bezet, rozhoduje volajici pres [nastavBeh]; tady se jen pocita.
 * Odecita se vzdy strane [naTahu], ostatni hodiny stoji.
 *
 * @param cas  monotonni cas v ms (GameViewModel.hodiny)
 * @param naTahu  strana na tahu ve vychozi pozici
 */
class Hodiny(
    private val nastaveni: NastaveniHodin,
    private val cas: () -> Long,
    naTahu: Side,
) {
    private var bily = nastaveni.zakladMs
    private var cerny = nastaveni.zakladMs

    /** Uz padl prvni tah partie: hodiny se rozbehnou prvnim tahem. */
    var spusteno = false
        private set

    /** Strana, jejiz hodiny jsou na rade (na tahu na konci zaznamu). */
    var naTahu: Side = naTahu
        private set

    /** Hodiny [naTahu] prave odecitaji. */
    var bezi = false
        private set

    /** Od kdy se odecita (plati jen pri [bezi]). */
    private var od = 0L

    private fun ulozene(strana: Side) = if (strana == Side.WHITE) bily else cerny

    private fun nastav(strana: Side, ms: Long) {
        if (strana == Side.WHITE) bily = ms else cerny = ms
    }

    /** Zbyvajici cas strany ted, vcetne prave bezici casti; nikdy pod 0. */
    fun zbyva(strana: Side): Long {
        var z = ulozene(strana)
        if (bezi && strana == naTahu) z -= cas() - od
        return maxOf(0L, z)
    }

    /** Vyprsel strane cas? (Hodiny stoji na 0.) */
    fun vyprsel(strana: Side): Boolean = zbyva(strana) == 0L

    /** Prubezne odecte, co ubehlo od posledniho odectu. */
    fun odecti() {
        if (!bezi) return
        val ted = cas()
        nastav(naTahu, maxOf(0L, ulozene(naTahu) - (ted - od)))
        od = ted
    }

    /** Pusti nebo zastavi hodiny; co do te doby ubehlo, se odecte. */
    fun nastavBeh(beh: Boolean) {
        if (beh == bezi) return
        odecti()
        bezi = beh
        od = cas()
    }

    /**
     * Dokonceny tah strany [kdoTahl]: odecte jeji cas, pricte pridavek
     * (krome strany, ktere cas uz vyprsel - ta zustava na 0) a hodiny
     * prejdou na soupere. Prvni tah partie hodiny rozbehne.
     */
    fun poTahu(kdoTahl: Side) {
        odecti()
        val z = ulozene(kdoTahl)
        if (z > 0) nastav(kdoTahl, z + nastaveni.pridavekMs)
        spusteno = true
        naTahu = kdoTahl.other()
        od = cas()
    }

    /** Stav ted, pro zaznam partie. */
    fun snimek(): SnimekHodin = SnimekHodin(zbyva(Side.WHITE), zbyva(Side.BLACK), spusteno)

    /**
     * Pokracovani ze snimku drivejsi pozice (tah ze starsi pozice useknul
     * zaznam, nebo ⟳ vratil nactenou partii). [naTahu] = strana na tahu
     * v te pozici.
     */
    fun obnov(snimek: SnimekHodin, naTahu: Side) {
        bily = snimek.bilyMs
        cerny = snimek.cernyMs
        spusteno = snimek.spusteno
        this.naTahu = naTahu
        od = cas()
    }

    /** Snimek pozice bez tahu: plny cas, nespusteno. */
    fun vychozi(): SnimekHodin = SnimekHodin(nastaveni.zakladMs, nastaveni.zakladMs, false)
}

/**
 * Cas pocitace na jeden tah, kdyz se partie hraje s hodinami (krok U24/A).
 * Kazde hledani v partii: pocitac hraje sam i Premyslet, analyza ne.
 *
 *     cas = (zbyvaMs - 1000) / 30 + pridavekMs
 *     vysledek = min(maxSekund * 1000, max(100, cas))
 *
 * Proc 1/30: pocitac si bere zlomek zbytku, takze cas nikdy nevycerpa
 * (kazdy dalsi tah dostane 1/30 mensiho zbytku), sekunda rezervy kryje
 * rezii mezi tahy. Pri delsim case rozhoduje Max sekund - s 10 min na
 * partii vychazi 20 s na tah, pocitac tedy hraje jako bez hodin a cas
 * zkracuje az v casove tisni. Dolni mez 100 ms, aby motor stihl aspon
 * prvni hloubku.
 *
 * Proc v Kotlinu a ne pres `wtime`/`btime` v UCI: stejne pravidlo pro
 * vsech pet motoru. Prevedene motory (LightRed, RedMAX, Crafty) casove
 * rizeni z hodin nemaji nebo jen v puvodni podobe, takze motor dostava
 * dal `go depth … movetime …` jako bez hodin.
 *
 * Kdyz strane na tahu cas vyprsel (zbyvaMs = 0), hraje se dal s Max
 * sekund - vyprseni neni prohra. [maxSekund] 0 (bez omezeni) horni mez
 * nema; vysledek 0 pak znamena `go` bez movetime, stejne jako bez hodin.
 */
fun casNaTahMs(zbyvaMs: Long, pridavekMs: Long, maxSekund: Int): Int {
    val strop = maxSekund * 1000L
    if (zbyvaMs <= 0L) return strop.toInt()
    val cas = maxOf(MIN_CAS_NA_TAH_MS, (zbyvaMs - 1000) / 30 + pridavekMs)
    return (if (strop > 0) minOf(strop, cas) else cas).toInt()
}

/** Dolni mez [casNaTahMs]. */
const val MIN_CAS_NA_TAH_MS = 100L

/**
 * Zbyvajici cas zaokrouhleny dolu na to, co ukazuji hodiny (krok U24/A):
 * od 10 s cele sekundy, pod 10 s desetiny. Obrazovka tak dostane novou
 * hodnotu jen tehdy, kdyz se zmeni text.
 */
fun kvantujMs(ms: Long): Long = when {
    ms <= 0L -> 0L
    ms >= 10_000L -> ms - ms % 1000
    else -> ms - ms % 100
}

/**
 * Stav hodin pro obrazovku (krok U24/A). Null v [GameUiState.hodiny] =
 * partie bez hodin.
 *
 * @param bilyMs, cernyMs  ukazovany cas ke chvili zapisu stavu; bezici
 *                         hodiny prubezne dava [GameViewModel.casyHodin]
 * @param bezi    hodiny, ktere prave odecitaji; null = stoji
 * @param aktivni strana na tahu, kdyz je na desce posledni pozice partie;
 *                null pri listovani (obe hodiny bez zvyrazneni)
 * @param pauza   uzivatel hodiny zastavil klepnutim
 */
data class HodinyUi(
    val bilyMs: Long,
    val cernyMs: Long,
    val bezi: Side?,
    val aktivni: Side?,
    val pauza: Boolean,
) {
    fun ms(strana: Side): Long = if (strana == Side.WHITE) bilyMs else cernyMs
}

/** Jak casto obrazovka prekresli bezici hodiny ([GameViewModel.casyHodin]). */
const val TIK_HODIN_MS = 100L

/**
 * Hodnota znacky PGN TimeControl (krok U24/A): sekundy na partii a pridavek,
 * "600+5", bez pridavku "600+0". Nacteni PGN ji necte.
 */
fun timeControl(n: NastaveniHodin): String = "" + n.minuty * 60 + "+" + n.pridavekS
