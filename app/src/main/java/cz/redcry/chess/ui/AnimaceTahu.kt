package cz.redcry.chess.ui

import cz.redcry.chess.model.Move
import cz.redcry.chess.model.Piece
import cz.redcry.chess.model.PieceType
import cz.redcry.chess.model.Position
import cz.redcry.chess.model.Square

// Krok U22/C: animace tahu na desce. Ciste funkce a fronta bez Compose,
// kvuli JVM testum. Kresli BoardCanvas, kdy animovat rozhoduje GameViewModel
// (GameUiState.krokyDesky). Viz docs/POZNAMKY-UI.md.

/** Delka animace jednoho tahu v ms. */
internal const val ANIMACE_TAHU_MS = 180

/**
 * Jedna figura pri zmene pozice. [figura] je figura ze stare pozice (pri
 * promene tedy pesec, pri tahu zpet z promeny dama).
 * - [z] i [na]: figura jede ze [z] na [na];
 * - [na] null: figura na [z] zmizela bez paru, je brana - stoji, dokud
 *   tahnouci figura nedosedne, pak zmizi;
 * - [z] null: figura se na [na] objevila bez paru (tah zpet pres braní) -
 *   stoji tam od zacatku, tahnouci figura ji odkryje.
 */
data class Pohyb(val figura: Piece, val z: Square?, val na: Square?)

/**
 * Co se pohnulo mezi pozicemi [stara] a [nova]. Jen porovnani poli, zadne
 * sachove pravidlo (ta jsou jen v C++):
 * - figura, ktera zmizela z pole, se sparuje s figurou stejne barvy
 *   a typu, ktera se objevila jinde (pri vic moznostech nejblizsi);
 * - kdyz stejny typ chybi, jde o promenu: pesec se sparuje s novou figurou
 *   stejne barvy (a pri tahu zpet figura s novym pescem);
 * - co zbyde, zmizelo bez paru (brana figura), nebo se objevilo bez paru.
 *
 * Tim vyjde rosada (kral i vez jedou), braní mimochodem (pesec zmizi),
 * promena i tah zpet. Poradi vysledku: nejdriv pohyby podle [z], pak
 * zmizele, pak objevene.
 */
fun pohybyMeziPozicemi(stara: Position, nova: Position): List<Pohyb> {
    val zmizele = ArrayList<Pair<Square, Piece>>()
    val objevene = ArrayList<Pair<Square, Piece>>()
    for (sq in 0 until 64) {
        val a = stara[sq]
        val b = nova[sq]
        if (a == b) continue
        if (a != null) zmizele += sq to a
        if (b != null) objevene += sq to b
    }

    val pohyby = ArrayList<Pohyb>()
    fun sparuj(pasuje: (Piece, Piece) -> Boolean) {
        val it = zmizele.iterator()
        while (it.hasNext()) {
            val (z, figura) = it.next()
            val kandidat = objevene
                .filter { (_, nova) -> pasuje(figura, nova) }
                .minByOrNull { (na, _) -> vzdalenost(z, na) }
                ?: continue
            objevene.remove(kandidat)
            it.remove()
            pohyby += Pohyb(figura, z, kandidat.first)
        }
    }
    // Nejdriv stejny typ, az pak promena - jinak by se pesec pri rosade
    // nebo braní mohl sparovat s cizi figurou.
    sparuj { a, b -> a == b }
    sparuj { a, b ->
        a.side == b.side && ((a.type == PieceType.PAWN) != (b.type == PieceType.PAWN))
    }

    pohyby.sortBy { it.z }
    zmizele.forEach { (z, figura) -> pohyby += Pohyb(figura, z, null) }
    objevene.forEach { (na, figura) -> pohyby += Pohyb(figura, null, na) }
    return pohyby
}

/** Sachovnicova vzdalenost poli (jen kvuli vyberu pri vic kandidatech). */
private fun vzdalenost(a: Square, b: Square): Int =
    maxOf(kotlin.math.abs(a / 8 - b / 8), kotlin.math.abs(a % 8 - b % 8))

/**
 * Zmena zobrazene pozice o jeden tah, kterou ma deska animovat. Vyrabi ji
 * jen GameViewModel. [po] je TYTEZ objekt jako [GameUiState.position] po
 * zmene (deska porovnava identitou, Position nema equals). [tahPo] je tah,
 * ktery vedl do [po] - pro zvyrazneni behem animace.
 */
class KrokDesky(
    val poradi: Long,
    val pred: Position,
    val po: Position,
    val tahPo: Move?,
)

/** Kolik kroku nejvys nese [GameUiState.krokyDesky]: bezici a jeden cekajici. */
internal const val KROKU_VE_STAVU = 2

/**
 * Fronta animaci desky. Prvni krok bezi, nejvys jeden ceka. Bez Compose,
 * kvuli JVM testu; BoardCanvas ji drzi v remember a vola [prijmi] pri
 * kazde zmene pozice nebo kroku ve stavu.
 *
 * Proc fronta: tah pocitace z knihovny prijde hned po tahu cloveka
 * (synchronne), StateFlow mezistav spolkne a deska uvidi oba kroky
 * najednou. Musi je prehrat za sebou.
 */
internal class FrontaDesky(pozice: Position, kroky: List<KrokDesky>) {
    /** Posledni krok, ktery deska uz videla - starsi ve stavu ignoruje. */
    private var videno: Long = kroky.maxOfOrNull { it.poradi } ?: 0L

    /** Pozice, na ktere deska skonci, az dobehne fronta. */
    private var cil: Position = pozice

    private val fronta = ArrayDeque<KrokDesky>()

    /** Krok, ktery se prave animuje; null = deska stoji na [cil]. */
    val bezi: KrokDesky? get() = fronta.firstOrNull()

    /** Pocet kroku ve fronte (bezici + cekajici), kvuli testum. */
    val delka: Int get() = fronta.size

    /**
     * Novy stav: [pozice] na desce a [kroky] z [GameUiState.krokyDesky].
     * Animuje se, jen kdyz nove kroky navazuji na to, co deska ukazuje
     * (nebo na konec fronty), konci prave v [pozice] a fronta tim nepreroste
     * bezici + jeden cekajici. Jinak deska skoci rovnou na [pozice].
     */
    fun prijmi(pozice: Position, kroky: List<KrokDesky>) {
        val nove = kroky.filter { it.poradi > videno }
        kroky.maxOfOrNull { it.poradi }?.let { if (it > videno) videno = it }
        if (nove.isEmpty() && pozice === cil) return

        val navazuje = nove.isNotEmpty() &&
            nove.last().po === pozice &&
            nove.first().pred === cil &&
            nove.zipWithNext().all { (a, b) -> a.po === b.pred } &&
            fronta.size + nove.size <= KROKU_VE_STAVU
        if (navazuje) fronta.addAll(nove) else fronta.clear()
        cil = pozice
    }

    /** Animace [krok] dobehla. Jiny krok (fronta mezitim skocila) nic. */
    fun dokonceno(krok: KrokDesky) {
        if (fronta.firstOrNull() === krok) fronta.removeFirst()
    }
}
