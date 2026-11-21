// ---------------------------------------------------------------------------
//  LightRed 2026 - hodnoceni pozice
//
//  Vlastni motor uzivatele nad jadrem LightRedu (light_red_core). Jadro se
//  nemeni; tahle vrstva ho jen pouziva.
//
//  Krok L1: ciste material v setinach pesce, staticky soucet pres desku.
//  Zamerne se NEpreberou bonus za rosadu (hodnota_rosady), bonus za drivejsi
//  zisk ani zahajovaci tabulka LightRedu - viz docs/POZNAMKY-LIGHTRED-2026.md.
//
//  Krok L5: pozicni hodnoceni - 12 kriterii rozhodnutych uzivatelem
//  (20. 11. 2026), kazde zvlast pro stredni hru (SH) a koncovku (K),
//  smichane podle faze. Definice a vahy v deniku, oddil L5.
// ---------------------------------------------------------------------------

#pragma once

#include "light_red_core.h"

namespace lightred2026 {

// Hodnoty figur v setinach pesce, indexovane enumem lightred::Figura.
// Jadrova tabulka hodnota_figur (double) se nepouziva.
constexpr int HODNOTA_FIGURY[7] = {
    0,      // ZADNA
    100,    // PESEC
    350,    // JEZDEC
    350,    // STRELEC
    550,    // VEZ
    1000,   // DAMA
    0,      // KRAL
};

// Faze: soucet hodnot jezdcu, strelcu, vezi a dam obou stran, nejvys tato
// hodnota (= vychozi postaveni). FAZE_MAX = cista stredni hra, 0 = koncovka.
constexpr int FAZE_MAX = 7000;

// Pocet kriterii pozicniho hodnoceni (cisluji se 1..12, index 0 se nepouziva).
constexpr int POCET_KRITERII = 12;

// Rozpis hodnoceni po kriteriich - pro testy a denik. Vsechno z pohledu
// dane strany (kladne = lepsi pro ni), strana 0 = bily, 1 = cerny.
struct RozpisHodnoceni {
    int material[2] = {0, 0};
    int sh[2][POCET_KRITERII + 1] = {};   // stredni hra, [strana][kriterium]
    int k[2][POCET_KRITERII + 1] = {};    // koncovka
    int sh_celkem[2] = {0, 0};
    int k_celkem[2] = {0, 0};
    int faze = 0;
    int bily_minus_cerny = 0;             // vysledek z pohledu bileho
};

// Material + pozicni hodnoceni z pohledu strany na tahu (p.na_tahu_je):
// kladne = lepsi pro ni. 'rozpis' (nullptr = bez rozpisu) dostane rozpis po
// kriteriich; hodnota je v obou pripadech stejna.
int hodnoceni(const lightred::Pozice& p, RozpisHodnoceni* rozpis = nullptr);

}  // namespace lightred2026
