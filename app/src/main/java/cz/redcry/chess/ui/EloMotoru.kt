package cz.redcry.chess.ui

import cz.redcry.chess.engine.EngineId
import cz.redcry.chess.texty.Texty

// Elo motoru na jednom miste (krok U19/A): tabulka v okne (i) a dlazdice
// v okne Soupeř. Do U19/A byla cisla jen v tabulce v InfoOkno.kt.

/**
 * Elo jednoho motoru a odkud je.
 *
 * Zdroje cisel:
 *  - Light Red, RedMAX a Crafty: docs/MERENI-ELO.md, oddil Souhrn (E1/D,
 *    E1/C; Crafty je hruby prepocet E1 - 214, nemereny);
 *  - LightRed 2026: zatim nemereny (krok L6); mereni v kroku L7;
 *  - Stockfish: app/src/main/cpp/stockfish/search.h r. 251, "Skill 0 .. 19
 *    now covers CCRL Blitz Elo from 1320 to 3190, approximately" - meze
 *    se berou z [EngineId.minElo] a [EngineId.maxElo].
 */
internal sealed interface EloMotoru {
    data class Zmereno(val elo: Int, val odchylka: Int) : EloMotoru
    data object Nemereno : EloMotoru
    data class Prepocet(val elo: Int) : EloMotoru
    data class PodleNastaveni(val min: Int, val max: Int) : EloMotoru
}

internal fun eloMotoru(id: EngineId): EloMotoru = when (id) {
    EngineId.LIGHT_RED -> EloMotoru.Zmereno(1569, 65)
    EngineId.LIGHT_RED_2026 -> EloMotoru.Nemereno
    EngineId.RED_MAX -> EloMotoru.Zmereno(2415, 113)
    EngineId.CRAFTY -> EloMotoru.Prepocet(2600)
    EngineId.STOCKFISH -> EloMotoru.PodleNastaveni(id.minElo!!, id.maxElo!!)
}

/** Bunka Elo v tabulce okna (i): "1569 ± 65", "—", "≈ 2600", "1320–3190". */
internal fun eloVTabulce(e: EloMotoru): String = when (e) {
    is EloMotoru.Zmereno -> "" + e.elo + " ± " + e.odchylka
    EloMotoru.Nemereno -> "—"
    is EloMotoru.Prepocet -> "≈ " + e.elo
    is EloMotoru.PodleNastaveni -> "" + e.min + "–" + e.max
}

/** Treti sloupec tabulky okna (i): odkud cislo je. */
internal fun zdrojElo(e: EloMotoru, texty: Texty): String = when (e) {
    is EloMotoru.Zmereno -> texty.eloZmereno
    EloMotoru.Nemereno -> texty.eloNemereno
    is EloMotoru.Prepocet -> texty.eloPrepocet
    is EloMotoru.PodleNastaveni -> texty.eloUdajAutoru
}

/**
 * Sedy radek pod jmenem v dlazdici okna Soupeř: "Elo 1569", "Elo neměřeno",
 * "Elo ≈ 2600", "Elo 1320–3190 podle nastavení". Odchylka se v dlazdici
 * neukazuje (nahled U19).
 */
internal fun eloVDlazdici(e: EloMotoru, texty: Texty): String = when (e) {
    is EloMotoru.Zmereno -> "Elo " + e.elo
    EloMotoru.Nemereno -> texty.eloNemerenoDlazdice
    is EloMotoru.Prepocet -> "Elo ≈ " + e.elo
    is EloMotoru.PodleNastaveni -> texty.eloPodleNastaveni(e.min, e.max)
}
