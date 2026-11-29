package cz.redcry.chess.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Rozmery obrazovky podle navrhu docs/navrhy/redcry-layout-v3.json.
// Vzniklo v kroku R1 presunem z GameScreen.kt.

/**
 * Rozvrzeni obrazovky podle navrhu `docs/navrhy/redcry-layout-v3.json`
 * (krok U5). Navrh je kresleny na platne 976 px na sirku; vsechny rozmery
 * nize jsou v pixelech toho platna a na dp se prepocitavaji pomerem
 * [dpNaPx] - na Pixelu 4a je to 393 dp / 976 px, tedy asi 0,40.
 *
 * Deska je jedina pruzna vec. V navrhu je oriznuta (886 x 807, prvni rada
 * chybi - je to prekresleny screenshot s odrolovanou obrazovkou), takze
 * velikost z nej vzit nejde. Je ctvercova a dostane, co zbyde po pevnych
 * radcich, nejvic [DESKA] na sirku. Na nizke obrazovce se tak zmensi deska,
 * ne ovladani, a nic se nemusi rolovat.
 *
 * Kdyby na desku nezbylo ani [DESKA_MIN] (rozlozeny Fold, obrazovka skoro
 * ctvercova), zmensi se cely navrh podle vysky a vycentruje se.
 *
 * Krok U6/A: rada Nova partie/Otocit desku zmizela a Nacist/Ulozit se
 * presunulo do menu Hra, radek Sila ELO je o pul radku vys. Vsechno
 * uvolnene misto dostala deska - porad nejvic [DESKA], tedy plna sirka obsahu.
 *
 * Kroky U15 a U16 skladaly pod dlazdice levy sloupec (jazyk a (i), Engine,
 * Plna sila, Sila ELO) a pravy s mezemi. Od kroku U21/A je cely blok od
 * horniho kraje dlazdic po radu tlacitek ([BLOK_OVLADANI]) rozdeleny na dva
 * sloupce siroke jako dlazdice ([SLOUPEC]): vlevo Nejlepsi tah, Hloubka
 * a karta Soupeř, vpravo CZ a (i), Max hloubka a Max sekund. Vyska bloku se
 * nezmenila, [PEVNE] ani deska taky ne.
 */
internal class Navrh(private val dpNaPx: Float, val deska: Dp) {

    fun px(n: Int): Dp = (n * dpNaPx).dp

    fun px(n: Float): Dp = (n * dpNaPx).dp

    companion object {
        const val PLATNO = 976
        /** Sirka obsahu: od x = 44 do x = 930. */
        const val OBSAH = 886
        const val DESKA = 886
        const val DESKA_MIN = 700

        // Svisle, shora dolu. Mezery jsou rozdily y sousednich prvku v JSON.
        const val NAHORE = 2
        const val MEZERA_TAH = 31        // board -> turnLeft
        const val TAH = 68               // turnLeft
        const val MEZERA_PREMYSLEJ = 24  // turnLeft -> think
        const val PREMYSLEJ = 132        // think
        const val MEZERA_DLAZDICE = 30   // think -> currentBox
        const val DLAZDICE = 113         // currentBox, depthBox
        /**
         * Krok U21/A: od horniho kraje dlazdic po horni kraj rady tlacitek.
         * Do U21 DLAZDICE + mezera 41 + blok ovladani 351 + mezera 26 - cislo
         * se nezmenilo, rada tlacitek zustala na miste.
         */
        const val BLOK_OVLADANI = 531
        /** Krok U21/A: mezi dlazdici Nejlepsi tah a Hloubka (pod sebou). */
        const val MEZERA_DLAZDIC = 25
        /** Krok U21/A: vyska karty Soupeř od horni po spodni caru ramecku. */
        const val KARTA = 196
        /**
         * Krok U21/A: mezera nad kartou Soupeř a pod ni, stejna - karta je
         * svisle na stredu mezi dlazdici Hloubka a radou tlacitek (42).
         * Popisek v horni care se do ni nepocita.
         */
        const val MEZERA_KARTY = (BLOK_OVLADANI - 2 * DLAZDICE - MEZERA_DLAZDIC - KARTA) / 2
        /**
         * Krok U21/A: od spodku tlacitek Max sekund po horni kraj rady
         * tlacitek (asi o 16 vys nez spodek karty).
         */
        const val POD_SEKUNDAMI = 59
        const val SIPKY = 100            // navBack .. navSave
        const val DOLE = 22              // spodni okraj pod radou tlacitek

        /** Pevne radky bez desky. */
        const val PEVNE = NAHORE + MEZERA_TAH + TAH + MEZERA_PREMYSLEJ + PREMYSLEJ +
            MEZERA_DLAZDICE + BLOK_OVLADANI + SIPKY + DOLE

        // Vodorovne.
        const val MEZERA_VEDLE = 26      // currentBox -> depthBox
        const val MEZERA_SIPEK = 18      // mezi tlacitky rady ‹ › ⟳ Hra
        /** Krok U21/A: sirka sloupce pod pruhem = sirka dlazdice (430). */
        const val SLOUPEC = (OBSAH - MEZERA_VEDLE) / 2
        /**
         * Krok U21/A: odsazeni Max hloubka a Max sekund od leveho kraje
         * praveho sloupce. Do U21 stal blok na x = 559 od kraje obsahu (103
         * od sloupce); od U21 o asi 11 dp (27 px na Pixelu 4a) vlevo.
         */
        const val ODSAZENI_MEZI = 76

        /** Vahy rady dole: tlacitka ‹ › ⟳ a Hra ve zbytku (krok U6/A). */
        const val VAHA_TLACITKA = 160f
        const val VAHA_HRA = 174f
        /**
         * Sirka tlacitek ‹, › a ⟳ v rade dole, asi 203,55 px. Prepinac
         * jazyka a (i) maji tutez (krok U15, od U21/A v pravem sloupci).
         */
        const val SIRKA_TLACITKA =
            (OBSAH - 3 * MEZERA_SIPEK) * VAHA_TLACITKA / (3 * VAHA_TLACITKA + VAHA_HRA)

        fun pro(sirka: Dp, vyska: Dp): Navrh {
            val dpNaPx = minOf(sirka.value / PLATNO, vyska.value / (PEVNE + DESKA_MIN))
            val deska = minOf(DESKA * dpNaPx, vyska.value - PEVNE * dpNaPx)
            return Navrh(dpNaPx, deska.dp)
        }
    }
}
