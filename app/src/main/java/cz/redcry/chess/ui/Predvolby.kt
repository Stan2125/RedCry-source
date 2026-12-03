package cz.redcry.chess.ui

import cz.redcry.chess.engine.EngineId
import cz.redcry.chess.texty.Texty

// Predefinovana obtiznost v okne Soupeř (krok U19/A). Od U22/B sest stupnu
// podle orientacniho mereni v docs/MERENI-ELO.md: Zacatecnik je LightRed
// hloubka 1, Hospodsky hrac LightRed 2026 hloubka 1 (driv Stockfish 1320).

/**
 * Predvolba soupere: motor, max hloubka a Elo (null = plna sila). Max sekund
 * predvolba nema - plati vychozi motoru a pri porovnani se nepocita, viz
 * [predvolbaPro].
 *
 * Poradi je poradi radku v okne, od nejslabsi.
 */
enum class Predvolba(val motor: EngineId, val hloubka: Int, val elo: Int?) {
    ZACATECNIK(EngineId.LIGHT_RED, 1, null),
    HOSPODSKY_HRAC(EngineId.LIGHT_RED_2026, 1, null),
    KLUBOVY_HRAC(EngineId.STOCKFISH, EngineId.STOCKFISH.vychoziHloubka, 1700),
    SILNY_KLUBOVY_HRAC(EngineId.STOCKFISH, EngineId.STOCKFISH.vychoziHloubka, 2100),
    MISTR(EngineId.STOCKFISH, EngineId.STOCKFISH.vychoziHloubka, 2500),
    PLNA_SILA(EngineId.STOCKFISH, EngineId.STOCKFISH.vychoziHloubka, null),
}

/**
 * Ktere predvolbe odpovida nastaveni motoru? Shoda motoru, max hloubky
 * a Elo; [MezeHledani.maxSekund] se zamerne NEPOROVNAVA - zmena casu na tah
 * z klubového hrace nedela jineho soupere. Null = zadne.
 */
fun predvolbaPro(motor: EngineId, meze: MezeHledani): Predvolba? =
    Predvolba.entries.firstOrNull {
        it.motor == motor && it.hloubka == meze.maxHloubka && it.elo == meze.elo
    }

/**
 * Krok U21/A: 2. a 3. radek karty Soupeř pod jmenem motoru. [radek3] null
 * = karta ma jen dva radky.
 */
data class PopisSoupere(val radek2: String, val radek3: String?)

/**
 * Texty karty Soupeř (krok U21/A, do U19/A jediny radek s "(Elo N)" za
 * nazvem predvolby):
 * - 2. radek: nazev predvolby ([predvolbaPro]); jinak u motoru ve vychozim
 *   nastaveni (vychozi hloubka, plna sila) "Bez omezení"; jinak "Vlastní
 *   nastavení". [MezeHledani.maxSekund] se nepocita, stejne jako u predvoleb;
 * - 3. radek: jen u Stockfishe s Elo "Elo N", jinak null.
 */
fun popisSoupere(motor: EngineId, meze: MezeHledani, texty: Texty): PopisSoupere {
    val p = predvolbaPro(motor, meze)
    val radek2 = when {
        p != null -> texty.nazevPredvolby(p)
        meze.maxHloubka == motor.vychoziHloubka && meze.elo == null -> texty.bezOmezeni
        else -> texty.vlastniNastaveni
    }
    val radek3 = if (motor == EngineId.STOCKFISH && meze.elo != null) "Elo " + meze.elo else null
    return PopisSoupere(radek2, radek3)
}
